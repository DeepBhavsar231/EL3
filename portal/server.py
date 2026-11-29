"""RelayAid emergency API and coordinator portal server.

Run only on a trusted development host until HTTPS termination, access policy,
backups, monitoring and identity/retention review are configured.
"""
from __future__ import annotations

import argparse
import hashlib
import hmac
import json
import os
import re
import secrets
import sqlite3
import string
import threading
import time
import uuid
from contextlib import contextmanager
from datetime import datetime, timezone
from getpass import getpass
from pathlib import Path
from typing import Annotated, Literal

from fastapi import Depends, FastAPI, Header, HTTPException, Request
from fastapi.responses import JSONResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel, ConfigDict, Field, field_validator

ROOT = Path(__file__).resolve().parent
DATA_DIR = Path(os.environ.get("RELAYAID_DATA_DIR", ROOT.parent / "relayaid-data")).resolve()
DB_PATH = DATA_DIR / "relayaid.sqlite3"
WEB_DIR = ROOT / "static"
ACCOUNT_ROLES = {"NORMAL_USER", "RESCUE_AGENT"}
APPROVALS = {"PENDING", "APPROVED", "REJECTED", "SUSPENDED"}
INCIDENT_CATEGORIES = {"MEDICAL", "TRAPPED", "FLOOD", "FIRE", "EVACUATION", "OTHER"}
RESOURCE_CATEGORIES = {"DRINKING_WATER", "FOOD", "MEDICAL_SUPPLIES", "SHELTER", "CHARGING", "OTHER"}
ASSIGNMENT_ACTIONS = {"ACCEPT", "REJECT", "START", "RESOLVE"}
SESSION_MS = 12 * 60 * 60 * 1000
APPROVAL_EVENTS = {"ACKNOWLEDGED", "ASSIGNED", "IN_PROGRESS", "RESOLVED"}


class InputModel(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)


class AuthInput(InputModel):
    account: str = Field(min_length=1, max_length=200)
    password: str = Field(min_length=8, max_length=256)
    requestedRole: Literal["NORMAL_USER", "RESCUE_AGENT"]


class CoordinatorAuthInput(InputModel):
    account: str = Field(min_length=1, max_length=200)
    password: str = Field(min_length=8, max_length=256)


class IncidentInput(InputModel):
    id: str
    category: str
    description: str = Field(max_length=280)
    createdAt: int = Field(gt=0)
    meshSubmittedAt: int | None = None
    knownRevision: int = Field(ge=0)

    @field_validator("id")
    @classmethod
    def valid_uuid(cls, value: str) -> str:
        return str(uuid.UUID(value))

    @field_validator("category")
    @classmethod
    def valid_category(cls, value: str) -> str:
        if value not in INCIDENT_CATEGORIES:
            raise ValueError("Unknown incident category")
        return value

    @field_validator("description")
    @classmethod
    def plain_description(cls, value: str) -> str:
        if any(ord(char) < 32 or ord(char) == 127 for char in value):
            raise ValueError("Use plain text")
        return value


class ResourceInput(InputModel):
    id: str
    category: str
    description: str = Field(min_length=1, max_length=280)
    available: bool
    quantity: int | None = Field(default=None, ge=0, le=1_000_000)
    updatedAt: int = Field(gt=0)
    expectedRevision: int = Field(ge=0)

    @field_validator("id")
    @classmethod
    def valid_uuid(cls, value: str) -> str:
        return str(uuid.UUID(value))

    @field_validator("category")
    @classmethod
    def valid_category(cls, value: str) -> str:
        if value not in RESOURCE_CATEGORIES:
            raise ValueError("Unknown resource category")
        return value

    @field_validator("description")
    @classmethod
    def plain_description(cls, value: str) -> str:
        if any(ord(char) < 32 or ord(char) == 127 for char in value):
            raise ValueError("Use plain text")
        return value


class AssignmentActionInput(InputModel):
    operationId: str
    assignmentId: str
    action: str
    reason: str = Field(default="", max_length=280)
    expectedRevision: int = Field(ge=1)

    @field_validator("operationId", "assignmentId")
    @classmethod
    def valid_uuid(cls, value: str) -> str:
        return str(uuid.UUID(value))

    @field_validator("action")
    @classmethod
    def valid_action(cls, value: str) -> str:
        if value not in ASSIGNMENT_ACTIONS:
            raise ValueError("Unknown assignment action")
        return value


class AvailabilityInput(InputModel):
    available: bool


class ApprovalInput(InputModel):
    approval: Literal["PENDING", "APPROVED", "REJECTED", "SUSPENDED"]


class AssignmentCreateInput(InputModel):
    agentId: str
    priority: Literal["LOW", "MEDIUM", "HIGH", "URGENT"]


class AdminResourceInput(InputModel):
    category: str
    description: str = Field(min_length=1, max_length=280)
    available: bool
    quantity: int | None = Field(default=None, ge=0, le=1_000_000)

    @field_validator("category")
    @classmethod
    def valid_category(cls, value: str) -> str:
        if value not in RESOURCE_CATEGORIES:
            raise ValueError("Unknown resource category")
        return value

    @field_validator("description")
    @classmethod
    def plain_description(cls, value: str) -> str:
        if any(ord(char) < 32 or ord(char) == 127 for char in value):
            raise ValueError("Use plain text")
        return value


class CoordinatorIncidentEventInput(InputModel):
    event: Literal["ACKNOWLEDGED", "RESOLVED"]


def now_ms() -> int:
    return time.time_ns() // 1_000_000


def account_key(account: str, pepper: bytes) -> str:
    normalized = account.strip().casefold()
    if not normalized or any(ord(char) < 32 or ord(char) == 127 for char in normalized):
        raise HTTPException(422, "Enter a valid account identifier")
    return hmac.new(pepper, normalized.encode("utf-8"), hashlib.sha256).hexdigest()


def password_hash(password: str, salt: bytes) -> bytes:
    return hashlib.scrypt(password.encode("utf-8"), salt=salt, n=2**14, r=8, p=1, dklen=64)


def token_hash(token: str) -> str:
    return hashlib.sha256(token.encode("ascii")).hexdigest()


def opaque_token() -> str:
    return secrets.token_urlsafe(32)


def connect() -> sqlite3.Connection:
    db = sqlite3.connect(DB_PATH, timeout=10, isolation_level=None, factory=ClosingConnection)
    db.row_factory = sqlite3.Row
    db.execute("PRAGMA foreign_keys=ON")
    db.execute("PRAGMA busy_timeout=10000")
    return db


class ClosingConnection(sqlite3.Connection):
    def __exit__(self, exception_type, exception, traceback):
        try:
            return super().__exit__(exception_type, exception, traceback)
        finally:
            self.close()


@contextmanager
def transaction():
    with connect() as db:
        db.execute("BEGIN IMMEDIATE")
        try:
            yield db
        except Exception:
            db.rollback()
            raise
        else:
            db.commit()


def initialize() -> None:
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    try:
        os.chmod(DATA_DIR, 0o700)
    except OSError:
        pass
    with connect() as db:
        db.execute("PRAGMA journal_mode=WAL")
        db.executescript("""
            CREATE TABLE IF NOT EXISTS meta (key TEXT PRIMARY KEY, value BLOB NOT NULL);
            CREATE TABLE IF NOT EXISTS accounts (
                id TEXT PRIMARY KEY, account_key TEXT NOT NULL UNIQUE, password_salt BLOB NOT NULL,
                password_hash BLOB NOT NULL, role TEXT NOT NULL, approval TEXT NOT NULL,
                available INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS sessions (
                token_hash TEXT PRIMARY KEY, account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
                expires_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS incidents (
                id TEXT NOT NULL, owner_id TEXT NOT NULL REFERENCES accounts(id), category TEXT NOT NULL,
                description TEXT NOT NULL, created_at INTEGER NOT NULL, mesh_submitted_at INTEGER,
                revision INTEGER NOT NULL, PRIMARY KEY(owner_id,id)
            );
            CREATE TABLE IF NOT EXISTS incident_events (
                evidence_id TEXT PRIMARY KEY, owner_id TEXT NOT NULL, incident_id TEXT NOT NULL,
                stage TEXT NOT NULL, occurred_at INTEGER NOT NULL,
                FOREIGN KEY(owner_id,incident_id) REFERENCES incidents(owner_id,id) ON DELETE CASCADE
            );
            CREATE TABLE IF NOT EXISTS resources (
                id TEXT PRIMARY KEY, owner_id TEXT NOT NULL REFERENCES accounts(id), category TEXT NOT NULL,
                description TEXT NOT NULL, available INTEGER NOT NULL, quantity INTEGER, updated_at INTEGER NOT NULL,
                revision INTEGER NOT NULL, verified INTEGER NOT NULL DEFAULT 0
            );
            CREATE TABLE IF NOT EXISTS resource_operations (
                operation_key TEXT PRIMARY KEY, owner_id TEXT NOT NULL, request_hash TEXT NOT NULL,
                result_json TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS assignments (
                id TEXT PRIMARY KEY, incident_id TEXT NOT NULL, owner_id TEXT NOT NULL REFERENCES accounts(id),
                priority TEXT NOT NULL, description TEXT NOT NULL, state TEXT NOT NULL,
                revision INTEGER NOT NULL, allowed_actions TEXT NOT NULL,
                UNIQUE(incident_id)
            );
            CREATE TABLE IF NOT EXISTS operations (
                operation_id TEXT PRIMARY KEY, owner_id TEXT NOT NULL, request_hash TEXT NOT NULL,
                result_json TEXT NOT NULL
            );
            CREATE INDEX IF NOT EXISTS incidents_created ON incidents(created_at DESC);
            CREATE INDEX IF NOT EXISTS accounts_review ON accounts(role,approval,created_at);
            CREATE INDEX IF NOT EXISTS sessions_expiry ON sessions(expires_at);
        """)
        db.execute("INSERT OR IGNORE INTO meta(key,value) VALUES('pepper',?)", (secrets.token_bytes(32),))
    for file in (DB_PATH, Path(f"{DB_PATH}-wal"), Path(f"{DB_PATH}-shm")):
        if file.exists():
            try:
                os.chmod(file, 0o600)
            except OSError:
                pass


def pepper_bytes() -> bytes:
    with connect() as db:
        row = db.execute("SELECT value FROM meta WHERE key='pepper'").fetchone()
    if row is None:
        raise RuntimeError("Database initialization is required")
    return bytes(row["value"])


def bootstrap_coordinator() -> None:
    initialize()
    account = input("Coordinator account identifier: ").strip()
    password = getpass("Coordinator password (at least 14 characters): ")
    if len(password) < 14 or len(password) > 256:
        raise SystemExit("Choose a password between 14 and 256 characters.")
    salt = secrets.token_bytes(16)
    with transaction() as db:
        if db.execute("SELECT 1 FROM accounts WHERE role='COORDINATOR'").fetchone():
            raise SystemExit("A coordinator account already exists.")
        db.execute("INSERT INTO accounts(id,account_key,password_salt,password_hash,role,approval,available,created_at) VALUES(?,?,?,?,?,?,?,?)",
                   (str(uuid.uuid4()), account_key(account, pepper_bytes()), salt,
                    password_hash(password, salt), "COORDINATOR", "APPROVED", 0, now_ms()))
    print("Coordinator account created. Keep the password private.")


class AuthThrottle:
    """Short global backoff for the unauthenticated password endpoints."""
    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._events: list[float] = []

    def check(self) -> None:
        current = time.monotonic()
        with self._lock:
            self._events = [value for value in self._events if current - value < 60]
            if len(self._events) >= 30:
                raise HTTPException(429, "Please wait before trying again")
            self._events.append(current)


throttle = AuthThrottle()
app = FastAPI(title="RelayAid Emergency API", docs_url=None, redoc_url=None, openapi_url=None)


@app.middleware("http")
async def privacy_headers(request: Request, call_next):
    response = await call_next(request)
    response.headers["X-Content-Type-Options"] = "nosniff"
    response.headers["Referrer-Policy"] = "no-referrer"
    response.headers["X-Frame-Options"] = "DENY"
    response.headers["Permissions-Policy"] = "geolocation=(), camera=(), microphone=()"
    response.headers["Cache-Control"] = "no-store" if request.url.path.startswith("/v1/") else "no-cache"
    response.headers["Content-Security-Policy"] = "default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'"
    return response


@app.exception_handler(sqlite3.IntegrityError)
async def handle_integrity_error(request: Request, error: sqlite3.IntegrityError):
    return JSONResponse(status_code=409, content={"detail": "This update conflicts with current server state"})


@app.on_event("startup")
def startup() -> None:
    initialize()


def bearer_session(authorization: str | None, role: str | None = None) -> sqlite3.Row:
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(401, "Authentication required")
    token = authorization[7:].strip()
    if len(token) > 256:
        raise HTTPException(401, "Authentication required")
    with connect() as db:
        row = db.execute("SELECT s.expires_at,a.* FROM sessions s JOIN accounts a ON a.id=s.account_id WHERE s.token_hash=?",
                         (token_hash(token),)).fetchone()
        if row is None or row["expires_at"] <= now_ms():
            if row is not None:
                db.execute("DELETE FROM sessions WHERE token_hash=?", (token_hash(token),))
            raise HTTPException(401, "Session expired")
        if role is not None and row["role"] != role:
            raise HTTPException(403, "This operation is not permitted")
        return row


def make_session(account: sqlite3.Row, raw_token: str | None = None) -> dict:
    token = raw_token or opaque_token()
    expires = now_ms() + SESSION_MS
    with connect() as db:
        db.execute("INSERT INTO sessions(token_hash,account_id,expires_at) VALUES(?,?,?)",
                   (token_hash(token), account["id"], expires))
        db.execute("DELETE FROM sessions WHERE expires_at<=?", (now_ms(),))
    return {"accessToken": token, "subject": account["id"], "role": account["role"],
            "approval": account["approval"], "expiresAt": expires, "available": bool(account["available"])}


def required_bearer(authorization: Annotated[str | None, Header()] = None) -> sqlite3.Row:
    return bearer_session(authorization)


def required_coordinator(authorization: Annotated[str | None, Header()] = None) -> sqlite3.Row:
    return bearer_session(authorization, "COORDINATOR")


def insert_event(db: sqlite3.Connection, owner_id: str, incident_id: str, stage: str) -> dict:
    occurred = now_ms()
    evidence = str(uuid.uuid4())
    db.execute("INSERT INTO incident_events(evidence_id,owner_id,incident_id,stage,occurred_at) VALUES(?,?,?,?,?)",
               (evidence, owner_id, incident_id, stage, occurred))
    return {"stage": stage, "occurredAt": occurred, "evidenceId": evidence}


def incident_receipt(db: sqlite3.Connection, owner_id: str, incident_id: str) -> dict:
    incident = db.execute("SELECT revision FROM incidents WHERE owner_id=? AND id=?", (owner_id, incident_id)).fetchone()
    events = db.execute("SELECT stage,occurred_at,evidence_id FROM incident_events WHERE owner_id=? AND incident_id=? ORDER BY occurred_at,evidence_id",
                        (owner_id, incident_id)).fetchall()
    return {"id": incident_id, "revision": incident["revision"],
            "events": [{"stage": row["stage"], "occurredAt": row["occurred_at"], "evidenceId": row["evidence_id"]} for row in events]}


def resource_json(row: sqlite3.Row, editable: bool) -> dict:
    return {"id": row["id"], "category": row["category"], "description": row["description"],
            "available": bool(row["available"]), "quantity": row["quantity"], "updatedAt": row["updated_at"],
            "revision": row["revision"], "verified": bool(row["verified"]), "editable": editable,
            "ownerScope": None, "sync": "SYNCED"}


def assignment_json(row: sqlite3.Row) -> dict:
    return {"id": row["id"], "incidentId": row["incident_id"], "priority": row["priority"],
            "description": row["description"], "state": row["state"], "revision": row["revision"],
            "allowedActions": json.loads(row["allowed_actions"])}


def account_read(row: sqlite3.Row, token: str | None = None) -> dict:
    # The subject is an opaque random server key, never the supplied account label.
    return {"accessToken": token or "", "subject": row["id"], "role": row["role"],
            "approval": row["approval"], "expiresAt": row["expires_at"] if "expires_at" in row.keys() else now_ms() + SESSION_MS,
            "available": bool(row["available"])}


@app.post("/v1/auth/register")
def register(data: AuthInput):
    throttle.check()
    key = account_key(data.account, pepper_bytes())
    salt = secrets.token_bytes(16)
    role = data.requestedRole
    account_id = str(uuid.uuid4())
    with connect() as db:
        try:
            db.execute("INSERT INTO accounts(id,account_key,password_salt,password_hash,role,approval,created_at) VALUES(?,?,?,?,?,?,?)",
                       (account_id, key, salt, password_hash(data.password, salt), role,
                        "PENDING" if role == "RESCUE_AGENT" else "APPROVED", now_ms()))
        except sqlite3.IntegrityError:
            raise HTTPException(409, "Account could not be registered")
        row = db.execute("SELECT * FROM accounts WHERE id=?", (account_id,)).fetchone()
    return make_session(row)


@app.post("/v1/auth/login")
def login(data: AuthInput):
    throttle.check()
    key = account_key(data.account, pepper_bytes())
    with connect() as db:
        row = db.execute("SELECT * FROM accounts WHERE account_key=?", (key,)).fetchone()
    dummy_salt = b"relayAidDummySalt"
    expected = row["password_hash"] if row else password_hash("invalid-password-work", dummy_salt)
    salt = row["password_salt"] if row else dummy_salt
    valid = hmac.compare_digest(password_hash(data.password, salt), expected)
    if not row or not valid or row["role"] != data.requestedRole or row["approval"] in {"REJECTED", "SUSPENDED"}:
        raise HTTPException(401, "Account or password was not accepted")
    return make_session(row)


@app.get("/v1/account")
def get_account(session: Annotated[sqlite3.Row, Depends(required_bearer)],
                authorization: Annotated[str | None, Header()] = None):
    token = authorization[7:].strip() if authorization and authorization.startswith("Bearer ") else ""
    with connect() as db:
        row = db.execute("SELECT a.*,s.expires_at FROM accounts a JOIN sessions s ON s.account_id=a.id WHERE s.token_hash=?",
                         (token_hash(token),)).fetchone()
    if row is None or row["expires_at"] <= now_ms():
        raise HTTPException(401, "Session expired")
    return account_read(row, token)


@app.post("/v1/incidents/sync")
def sync_incident(data: IncidentInput, authorization: Annotated[str | None, Header()] = None,
                  idempotency_key: Annotated[str | None, Header(alias="Idempotency-Key")] = None):
    account = bearer_session(authorization)
    if idempotency_key != data.id:
        raise HTTPException(400, "Idempotency key must match request ID")
    with transaction() as db:
        existing = db.execute("SELECT * FROM incidents WHERE owner_id=? AND id=?", (account["id"], data.id)).fetchone()
        if existing is None:
            db.execute("INSERT INTO incidents(id,owner_id,category,description,created_at,mesh_submitted_at,revision) VALUES(?,?,?,?,?,?,1)",
                       (data.id, account["id"], data.category, data.description, data.createdAt, data.meshSubmittedAt))
            insert_event(db, account["id"], data.id, "SYNCHRONIZED_WITH_BACKEND")
        elif existing["category"] != data.category or existing["description"] != data.description or existing["created_at"] != data.createdAt:
            raise HTTPException(409, "Request ID already belongs to a different record")
        return incident_receipt(db, account["id"], data.id)


@app.get("/v1/resources")
def get_resources(session: Annotated[sqlite3.Row, Depends(required_bearer)]):
    with connect() as db:
        rows = db.execute("SELECT * FROM resources ORDER BY updated_at DESC LIMIT 1000").fetchall()
    return {"items": [resource_json(row, row["owner_id"] == session["id"]) for row in rows]}


@app.post("/v1/resources/sync")
def put_resource(data: ResourceInput, authorization: Annotated[str | None, Header()] = None,
                 idempotency_key: Annotated[str | None, Header(alias="Idempotency-Key")] = None):
    account = bearer_session(authorization)
    if idempotency_key != f"{data.id}:{data.updatedAt}":
        raise HTTPException(400, "Invalid idempotency key")
    request_hash = hashlib.sha256(data.model_dump_json().encode()).hexdigest()
    with transaction() as db:
        prior = db.execute("SELECT * FROM resource_operations WHERE operation_key=?", (idempotency_key,)).fetchone()
        if prior:
            if prior["owner_id"] != account["id"] or prior["request_hash"] != request_hash:
                raise HTTPException(409, "Resource operation ID was already used")
            return json.loads(prior["result_json"])
        row = db.execute("SELECT * FROM resources WHERE id=?", (data.id,)).fetchone()
        if row is None:
            if data.expectedRevision != 0:
                raise HTTPException(409, "Resource revision changed")
            revision = 1
            db.execute("INSERT INTO resources(id,owner_id,category,description,available,quantity,updated_at,revision) VALUES(?,?,?,?,?,?,?,?)",
                       (data.id, account["id"], data.category, data.description, int(data.available), data.quantity, data.updatedAt, revision))
        else:
            if row["owner_id"] != account["id"]:
                raise HTTPException(403, "This resource belongs to another account")
            if row["revision"] != data.expectedRevision:
                raise HTTPException(409, "Resource revision changed")
            revision = row["revision"] + 1
            db.execute("UPDATE resources SET category=?,description=?,available=?,quantity=?,updated_at=?,revision=? WHERE id=?",
                       (data.category, data.description, int(data.available), data.quantity, data.updatedAt, revision, data.id))
        updated = db.execute("SELECT * FROM resources WHERE id=?", (data.id,)).fetchone()
        result = resource_json(updated, True)
        db.execute("INSERT INTO resource_operations(operation_key,owner_id,request_hash,result_json) VALUES(?,?,?,?)",
                   (idempotency_key, account["id"], request_hash, json.dumps(result)))
        return result


@app.get("/v1/agent/assignments")
def get_assignments(session: Annotated[sqlite3.Row, Depends(required_bearer)]):
    if session["role"] != "RESCUE_AGENT" or session["approval"] != "APPROVED" or session["expires_at"] <= now_ms():
        raise HTTPException(403, "Approved rescue-agent access is required")
    with connect() as db:
        rows = db.execute("SELECT * FROM assignments WHERE owner_id=? ORDER BY rowid DESC LIMIT 1000", (session["id"],)).fetchall()
    return {"items": [assignment_json(row) for row in rows]}


@app.post("/v1/agent/assignments/actions")
def assignment_action(data: AssignmentActionInput, authorization: Annotated[str | None, Header()] = None,
                      idempotency_key: Annotated[str | None, Header(alias="Idempotency-Key")] = None):
    account = bearer_session(authorization)
    if idempotency_key != data.operationId:
        raise HTTPException(400, "Invalid idempotency key")
    if account["role"] != "RESCUE_AGENT" or account["approval"] != "APPROVED":
        raise HTTPException(403, "Approved rescue-agent access is required")
    if data.action == "REJECT" and not data.reason.strip():
        raise HTTPException(422, "A reason is required to reject an assignment")
    request_hash = hashlib.sha256(data.model_dump_json().encode()).hexdigest()
    with transaction() as db:
        prior = db.execute("SELECT * FROM operations WHERE operation_id=?", (data.operationId,)).fetchone()
        if prior:
            if prior["owner_id"] != account["id"] or prior["request_hash"] != request_hash:
                raise HTTPException(409, "Operation ID was already used")
            return json.loads(prior["result_json"])
        row = db.execute("SELECT * FROM assignments WHERE id=? AND owner_id=?", (data.assignmentId, account["id"])).fetchone()
        if row is None:
            raise HTTPException(404, "Assignment not found")
        if row["revision"] != data.expectedRevision:
            raise HTTPException(409, "Assignment revision changed")
        allowed = set(json.loads(row["allowed_actions"]))
        if data.action not in allowed:
            raise HTTPException(403, "This assignment action is not allowed")
        transitions = {
            "ACCEPT": ("ACCEPTED", ["START", "REJECT"]),
            "REJECT": ("REJECTED", []),
            "START": ("IN_PROGRESS", ["RESOLVE"]),
            "RESOLVE": ("RESOLUTION_REQUESTED", []),
        }
        state, actions = transitions[data.action]
        revision = row["revision"] + 1
        db.execute("UPDATE assignments SET state=?,revision=?,allowed_actions=? WHERE id=?",
                   (state, revision, json.dumps(actions), row["id"]))
        if data.action == "START":
            incident = db.execute("SELECT owner_id FROM incidents WHERE id=?", (row["incident_id"],)).fetchone()
            if incident:
                insert_event(db, incident["owner_id"], row["incident_id"], "IN_PROGRESS")
                db.execute("UPDATE incidents SET revision=revision+1 WHERE owner_id=? AND id=?", (incident["owner_id"], row["incident_id"]))
        updated = db.execute("SELECT * FROM assignments WHERE id=?", (row["id"],)).fetchone()
        result = assignment_json(updated)
        db.execute("INSERT INTO operations(operation_id,owner_id,request_hash,result_json) VALUES(?,?,?,?)",
                   (data.operationId, account["id"], request_hash, json.dumps(result)))
        return result


@app.put("/v1/agent/availability")
def set_availability(data: AvailabilityInput, session: Annotated[sqlite3.Row, Depends(required_bearer)],
                     authorization: Annotated[str | None, Header()] = None):
    if session["role"] != "RESCUE_AGENT" or session["approval"] != "APPROVED":
        raise HTTPException(403, "Approved rescue-agent access is required")
    with connect() as db:
        db.execute("UPDATE accounts SET available=? WHERE id=?", (int(data.available), session["id"]))
        row = db.execute("SELECT a.*,s.expires_at FROM accounts a JOIN sessions s ON s.account_id=a.id WHERE s.token_hash=?",
                         (token_hash(authorization[7:].strip()),)).fetchone()
    return account_read(row, authorization[7:].strip())


@app.post("/v1/admin/login")
def admin_login(data: CoordinatorAuthInput):
    throttle.check()
    key = account_key(data.account, pepper_bytes())
    with connect() as db:
        row = db.execute("SELECT * FROM accounts WHERE account_key=? AND role='COORDINATOR'", (key,)).fetchone()
    dummy_salt = b"relayAidDummySalt"
    salt = row["password_salt"] if row else dummy_salt
    expected = row["password_hash"] if row else password_hash("invalid-password-work", dummy_salt)
    if not row or not hmac.compare_digest(password_hash(data.password, salt), expected):
        raise HTTPException(401, "Coordinator account or password was not accepted")
    return make_session(row)


@app.get("/v1/admin/session")
def admin_session(session: Annotated[sqlite3.Row, Depends(required_coordinator)],
                  authorization: Annotated[str | None, Header()] = None):
    token = authorization[7:].strip()
    with connect() as db:
        row = db.execute("SELECT a.*,s.expires_at FROM accounts a JOIN sessions s ON s.account_id=a.id WHERE s.token_hash=?",
                         (token_hash(token),)).fetchone()
    if row is None or row["expires_at"] <= now_ms():
        raise HTTPException(401, "Session expired")
    return {"subject": row["id"], "expiresAt": row["expires_at"]}


def application_item(row: sqlite3.Row, index: int) -> dict:
    return {"id": row["id"], "label": f"Application {index:02d}", "status": row["approval"],
            "appliedAt": row["created_at"]}


@app.get("/v1/admin/agents")
def admin_agents(session: Annotated[sqlite3.Row, Depends(required_coordinator)]):
    with connect() as db:
        rows = db.execute("SELECT * FROM accounts WHERE role='RESCUE_AGENT' ORDER BY created_at,id LIMIT 1000").fetchall()
        assignments = db.execute("SELECT owner_id,COUNT(*) AS count FROM assignments GROUP BY owner_id").fetchall()
    count_by_agent = {row["owner_id"]: row["count"] for row in assignments}
    pending, approved, inactive = [], [], []
    index = 0
    for row in rows:
        index += 1
        item = {**application_item(row, index), "available": bool(row["available"]),
                "assignmentCount": count_by_agent.get(row["id"], 0)}
        if row["approval"] == "PENDING": pending.append(item)
        elif row["approval"] == "APPROVED":
            item["label"] = f"Responder {index:02d}"
            approved.append(item)
        else: inactive.append(item)
    return {"pending": pending, "agents": approved, "inactive": inactive}


@app.put("/v1/admin/agents/{agent_id}/approval")
def review_agent(agent_id: str, data: ApprovalInput,
                 session: Annotated[sqlite3.Row, Depends(required_coordinator)]):
    try: agent_id = str(uuid.UUID(agent_id))
    except ValueError: raise HTTPException(404, "Application not found")
    with transaction() as db:
        row = db.execute("SELECT * FROM accounts WHERE id=? AND role='RESCUE_AGENT'", (agent_id,)).fetchone()
        if row is None: raise HTTPException(404, "Application not found")
        db.execute("UPDATE accounts SET approval=?,available=CASE WHEN ?='APPROVED' THEN available ELSE 0 END WHERE id=?",
                   (data.approval, data.approval, agent_id))
        if data.approval != "APPROVED":
            db.execute("DELETE FROM assignments WHERE owner_id=?", (agent_id,))
            db.execute("DELETE FROM sessions WHERE account_id=?", (agent_id,))
    return {"id": agent_id, "status": data.approval}


def portal_incident(db: sqlite3.Connection, row: sqlite3.Row) -> dict:
    events = db.execute("SELECT stage,occurred_at,evidence_id FROM incident_events WHERE owner_id=? AND incident_id=? ORDER BY occurred_at,evidence_id",
                        (row["owner_id"], row["id"])).fetchall()
    assignment = db.execute("SELECT id,owner_id,state FROM assignments WHERE incident_id=?", (row["id"],)).fetchone()
    agent_label = None
    assignment_priority = None
    if assignment:
        agent_row = db.execute("SELECT created_at FROM accounts WHERE id=?", (assignment["owner_id"],)).fetchone()
        ordinal = db.execute("SELECT COUNT(*) FROM accounts WHERE role='RESCUE_AGENT' AND (created_at<? OR (created_at=? AND id<=?))",
                             (agent_row["created_at"], agent_row["created_at"], assignment["owner_id"])).fetchone()[0]
        agent_label = f"Responder {ordinal:02d}"
        assignment_priority = db.execute("SELECT priority FROM assignments WHERE id=?", (assignment["id"],)).fetchone()["priority"]
    return {"id": row["id"], "category": row["category"], "description": row["description"],
            "createdAt": row["created_at"], "revision": row["revision"],
            "events": [{"stage": event["stage"], "occurredAt": event["occurred_at"], "evidenceId": event["evidence_id"]} for event in events],
            "assignment": {"state": assignment["state"], "agent": agent_label, "priority": assignment_priority} if assignment else None}


@app.get("/v1/admin/incidents")
def admin_incidents(session: Annotated[sqlite3.Row, Depends(required_coordinator)]):
    with connect() as db:
        rows = db.execute("SELECT * FROM incidents ORDER BY created_at DESC LIMIT 1000").fetchall()
        items = [portal_incident(db, row) for row in rows]
    return {"items": items}


@app.post("/v1/admin/incidents/{incident_id}/assign")
def assign_incident(incident_id: str, data: AssignmentCreateInput,
                    session: Annotated[sqlite3.Row, Depends(required_coordinator)]):
    try: incident_id = str(uuid.UUID(incident_id)); agent_id = str(uuid.UUID(data.agentId))
    except ValueError: raise HTTPException(404, "Request or responder not found")
    with transaction() as db:
        incident = db.execute("SELECT * FROM incidents WHERE id=? ORDER BY created_at DESC LIMIT 1", (incident_id,)).fetchone()
        agent = db.execute("SELECT * FROM accounts WHERE id=? AND role='RESCUE_AGENT' AND approval='APPROVED'", (agent_id,)).fetchone()
        if incident is None or agent is None: raise HTTPException(404, "Request or approved responder not found")
        existing = db.execute("SELECT * FROM assignments WHERE incident_id=?", (incident_id,)).fetchone()
        if existing and existing["state"] != "REJECTED":
            raise HTTPException(409, "This request already has an active assignment")
        if existing:
            assignment_id = existing["id"]
            db.execute("UPDATE assignments SET owner_id=?,priority=?,description=?,state='ASSIGNED',revision=revision+1,allowed_actions=? WHERE id=?",
                       (agent_id, data.priority, incident["description"], json.dumps(["ACCEPT", "REJECT"]), assignment_id))
        else:
            assignment_id = str(uuid.uuid4())
            db.execute("INSERT INTO assignments(id,incident_id,owner_id,priority,description,state,revision,allowed_actions) VALUES(?,?,?,?,?,?,1,?)",
                       (assignment_id, incident_id, agent_id, data.priority, incident["description"], "ASSIGNED", json.dumps(["ACCEPT", "REJECT"])))
        db.execute("UPDATE incidents SET revision=revision+1 WHERE owner_id=? AND id=?", (incident["owner_id"], incident_id))
        insert_event(db, incident["owner_id"], incident_id, "ASSIGNED")
        row = db.execute("SELECT * FROM assignments WHERE id=?", (assignment_id,)).fetchone()
        return assignment_json(row)


@app.post("/v1/admin/incidents/{incident_id}/events")
def add_coordinator_event(incident_id: str, data: CoordinatorIncidentEventInput,
                          session: Annotated[sqlite3.Row, Depends(required_coordinator)]):
    try: incident_id = str(uuid.UUID(incident_id))
    except ValueError: raise HTTPException(404, "Request not found")
    with transaction() as db:
        rows = db.execute("SELECT owner_id FROM incidents WHERE id=?", (incident_id,)).fetchall()
        if not rows: raise HTTPException(404, "Request not found")
        event_inserted = False
        for item in rows:
            existing = db.execute("SELECT 1 FROM incident_events WHERE owner_id=? AND incident_id=? AND stage=? LIMIT 1",
                                  (item["owner_id"], incident_id, data.event)).fetchone()
            if existing is None:
                insert_event(db, item["owner_id"], incident_id, data.event)
                db.execute("UPDATE incidents SET revision=revision+1 WHERE owner_id=? AND id=?", (item["owner_id"], incident_id))
                event_inserted = True
        if data.event == "RESOLVED" and event_inserted:
            db.execute("UPDATE assignments SET state='RESOLVED',allowed_actions='[]',revision=revision+1 WHERE incident_id=?", (incident_id,))
    return {"id": incident_id, "event": data.event}


@app.get("/v1/admin/resources")
def admin_resources(session: Annotated[sqlite3.Row, Depends(required_coordinator)]):
    with connect() as db:
        rows = db.execute("SELECT * FROM resources ORDER BY updated_at DESC LIMIT 1000").fetchall()
    return {"items": [resource_json(row, True) for row in rows]}


@app.post("/v1/admin/resources", status_code=201)
def admin_add_resource(data: AdminResourceInput,
                       session: Annotated[sqlite3.Row, Depends(required_coordinator)]):
    resource_id = str(uuid.uuid4())
    timestamp = now_ms()
    with transaction() as db:
        db.execute("INSERT INTO resources(id,owner_id,category,description,available,quantity,updated_at,revision,verified) VALUES(?,?,?,?,?,?,?,1,1)",
                   (resource_id, session["id"], data.category, data.description, int(data.available), data.quantity, timestamp))
        row = db.execute("SELECT * FROM resources WHERE id=?", (resource_id,)).fetchone()
        return resource_json(row, True)


@app.get("/v1/admin/summary")
def admin_summary(session: Annotated[sqlite3.Row, Depends(required_coordinator)]):
    with connect() as db:
        return {
            "openRequests": db.execute("SELECT COUNT(*) FROM incidents i WHERE NOT EXISTS (SELECT 1 FROM incident_events e WHERE e.owner_id=i.owner_id AND e.incident_id=i.id AND e.stage='RESOLVED')").fetchone()[0],
            "pendingAgents": db.execute("SELECT COUNT(*) FROM accounts WHERE role='RESCUE_AGENT' AND approval='PENDING'").fetchone()[0],
            "approvedAgents": db.execute("SELECT COUNT(*) FROM accounts WHERE role='RESCUE_AGENT' AND approval='APPROVED'").fetchone()[0],
            "resources": db.execute("SELECT COUNT(*) FROM resources").fetchone()[0],
        }


@app.post("/v1/admin/logout")
def admin_logout(session: Annotated[sqlite3.Row, Depends(required_coordinator)],
                 authorization: Annotated[str | None, Header()] = None):
    token = authorization[7:].strip()
    with connect() as db:
        db.execute("DELETE FROM sessions WHERE token_hash=?", (token_hash(token),))
    return {"ok": True}


if WEB_DIR.is_dir():
    app.mount("/", StaticFiles(directory=WEB_DIR, html=True), name="portal")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Run the RelayAid local API and portal")
    parser.add_argument("--create-coordinator", action="store_true", help="create the first coordinator interactively")
    parser.add_argument("--host", default="127.0.0.1", help="development bind address (default: loopback only)")
    parser.add_argument("--port", type=int, default=8765)
    arguments = parser.parse_args()
    if arguments.create_coordinator:
        bootstrap_coordinator()
    else:
        initialize()
        with connect() as db:
            if not db.execute("SELECT 1 FROM accounts WHERE role='COORDINATOR'").fetchone():
                raise SystemExit("Create the first coordinator with: python portal/server.py --create-coordinator")
        import uvicorn
        uvicorn.run(app, host=arguments.host, port=arguments.port, access_log=False)
