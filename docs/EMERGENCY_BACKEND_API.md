# RelayAid emergency backend contract

The Android client contract and a local FastAPI/SQLite implementation are in
`portal/`. The implementation has not been deployed, and the default Android
API URL remains empty. Before any real use, the deployment owner must approve
an exact HTTPS destination and data-handling policy, then configure
`emergencyApiBaseUrl` when building. Never embed credentials. Nothing has been
deployed or uploaded.

## Common rules

- JSON, UTF-8; enum names are uppercase as in the source models. Millisecond
  timestamps use UTC epoch time. Description/reason maximum: 280 plain characters.
- Authenticated routes use `Authorization: Bearer <access-token>`. Tokens are
  finite-lived; expiry requires login again. No refresh-token endpoint is assumed.
- TLS only. Redirects are refused. Responses are bounded to 1 MiB. Collection
  views contain at most 1000 items; add a reviewed paging contract before expansion.
- 401 means expired/invalid authentication; 403 means authorization refused;
  409 or 412 means revision conflict. Network/5xx failures retain local work.
- The server must enforce approval, role, object ownership and permitted actions
  on every request, including rejecting unrelated incident/assignment access.
  UI gates are never an authorization boundary.
- Client metadata, especially a mesh-submission timestamp, must never be promoted
  to rescue receipt/acknowledgement evidence by the server without real events.
- All examples below are synthetic. The contract has no location, movement,
  peer/device ID, contact or chat-history field.

## Routes

| Method / route | Request | Response |
| --- | --- | --- |
| POST `v1/auth/register` | account, password, requestedRole | AccountSession; rescue registration starts pending unless independently authorized by the backend. |
| POST `v1/auth/login` | account, password, requestedRole | AccountSession; requestedRole is a request, never self-granted permission. |
| GET `v1/account` | Bearer token | AccountSession, including current role/approval/expiry and the same bearer token. |
| POST `v1/incidents/sync` | Incident input below; Idempotency-Key = incident UUID | Receipt with current revision and real lifecycle events. Polling the same UUID must not create another incident. |
| GET `v1/resources` | Bearer token | `{ "items": [Resource] }` visible to that account. Return a bounded current view. |
| POST `v1/resources/sync` | Resource input, expectedRevision; Idempotency-Key = UUID:update-time | Canonical Resource with increased revision. Reject stale edits with 409/412. |
| GET `v1/agent/assignments` | Approved responder token | `{ "items": [Assignment] }` containing only that account's accessible assignments. |
| POST `v1/agent/assignments/actions` | operationId, assignmentId, action, reason, expectedRevision; Idempotency-Key = operationId | Canonical Assignment with increased revision. Same operation returns the same result. |
| PUT `v1/agent/availability` | `{ "available": true }` | Current AccountSession; update requires a live approved account. No optimistic/offline availability change is shown. |

Coordinator-only routes implemented by the local server:

| Method / route | Purpose |
| --- | --- |
| POST `v1/admin/login` | Sign in to a coordinator account created locally by the server operator. |
| GET `v1/admin/session` / POST `v1/admin/logout` | Validate or end coordinator session. |
| GET `v1/admin/summary`, `v1/admin/incidents`, `v1/admin/agents`, `v1/admin/resources` | Read coordination totals and server records. |
| PUT `v1/admin/agents/{agentId}/approval` | Approve, reject or suspend a rescue-agent account. |
| POST `v1/admin/incidents/{incidentId}/assign` | Assign an incident to an approved account and set coordinator priority. |
| POST `v1/admin/incidents/{incidentId}/events` | Record coordinator acknowledgement or resolution. |
| POST `v1/admin/resources` | Create a coordinator-owned verified resource listing. |

All coordinator routes require the separate coordinator role. The local server
binds to loopback by default and serves the portal and APIs from the same
origin. Setup, data location and limits before hosting are documented in
`../portal/README.md`.

Authentication input:

```json
{"account":"synthetic-account","password":"synthetic-password","requestedRole":"RESCUE_AGENT"}
```

AccountSession:

```json
{"accessToken":"synthetic-token","subject":"synthetic-account","role":"RESCUE_AGENT","approval":"PENDING","expiresAt":9999999999999,"available":false}
```

Roles: `NORMAL_USER`, `RESCUE_AGENT`. Approval: `PENDING`, `APPROVED`, `REJECTED`,
`SUSPENDED`. The backend validates identity/approval independently. The client
does not supply an approval field during registration/login.

Incident input:

```json
{"id":"00000000-0000-0000-0000-000000000001","category":"MEDICAL","description":"Synthetic assistance","createdAt":1000,"meshSubmittedAt":1001,"knownRevision":0}
```

Categories: `MEDICAL`, `TRAPPED`, `FLOOD`, `FIRE`, `EVACUATION`, `OTHER`.
Nullable `meshSubmittedAt` is local API-handoff information only. The backend
binds a new incident to the authenticated account, ignores client attempts to
claim authoritative state, and returns only incidents that account can access.

IncidentReceipt:

```json
{"id":"00000000-0000-0000-0000-000000000001","revision":1,"events":[{"stage":"SYNCHRONIZED_WITH_BACKEND","occurredAt":2000,"evidenceId":"synthetic-receipt"}]}
```

Event names: `QUEUED_LOCALLY`, `FORWARDED_THROUGH_MESH`,
`RECEIVED_BY_RESCUE_NODE`, `SYNCHRONIZED_WITH_BACKEND`, `ACKNOWLEDGED`, `ASSIGNED`,
`IN_PROGRESS`, `RESOLVED`. Every server event needs a stable nonempty evidence ID
(up to 128 characters) and actual event time. Receipts retain the request UUID,
use positive monotonic revisions, and never invent missing stages. Each incident
view is bounded to 1000 events. Older revisions cannot regress local facts.

Resource input:

```json
{"id":"00000000-0000-0000-0000-000000000002","category":"DRINKING_WATER","description":"Synthetic bottled supplies","available":true,"quantity":12,"updatedAt":1000,"expectedRevision":0}
```

Resource response uses the same description fields plus `revision`, `verified`
and `editable`. Verification/edit permission come from the backend, not client
input. The client ignores remote local-cache ownership/sync flags. Category names:
`DRINKING_WATER`, `FOOD`, `MEDICAL_SUPPLIES`, `SHELTER`, `CHARGING`, `OTHER`.
Quantity is nullable or an integer 0–1000000. A zero initial revision means create.
Idempotency records must be scoped to account, object and operation and must not
return another account's objects. For existing records, enforce expectedRevision.

Assignment response:

```json
{"id":"synthetic-assignment","incidentId":"synthetic-incident","priority":"HIGH","description":"Synthetic assistance","state":"ASSIGNED","revision":1,"allowedActions":["ACCEPT","REJECT"]}
```

Action input:

```json
{"operationId":"00000000-0000-0000-0000-000000000003","assignmentId":"synthetic-assignment","action":"REJECT","reason":"Synthetic capacity limit","expectedRevision":1}
```

Actions: `ACCEPT`, `REJECT`, `START`, `RESOLVE`. Rejection requires a reason.
`RESOLVE` is a request; the backend controls whether and when an incident becomes
resolved. Reassignment, revocation or version mismatch must reject stale updates.
The client refreshes assignment authorization before replay and leaves conflicts
visible until the user explicitly discards the stale action and decides again.

## Before real deployment

The local prototype implements these routes, but it is not a hosted or production
service. A deployment owner still needs to provide trusted identity and responder
eligibility checks, HTTPS hosting, protected database backups, rate limiting,
access auditing, monitoring and a defined retention policy. Validate the mobile
client against the hosted service before using actual accounts.

This client syncs its own requests/resources only. A gateway that imports public
mesh requests would require a separately approved API, consent/security policy,
validation and acknowledgement design. No such gateway is deployed or implied
by a phone's internet/Bluetooth connectivity. Offline resource listings currently
sync via this backend contract, not a new mesh-resource protocol.
