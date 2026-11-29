# RelayAid — Project Context and Continuation Guide

This file summarizes the project work and the latest conversation checkpoint.
It is a handoff document, not a transcript or a claim of production readiness.
It deliberately excludes credentials, actual account labels, temporary tunnel
addresses, personal information, device identifiers and raw logs.

## 1. Project purpose

RelayAid is an offline-first emergency communication Android prototype based on
the existing upstream mesh app. Work extends the existing repository rather than
creating a replacement Android project. The user-facing name and launcher icon
were changed to RelayAid; package identity, wire compatibility, license and
required upstream attribution remain intact.

The system combines:

- Nearby Bluetooth mesh public/private messaging and public SOS submission.
- Research relay modes, anonymous experiment CSVs and synthetic model tooling.
- Persistent emergency requests, offline resources and bundled safety guides.
- Optional account-based backend synchronization.
- A coordinator web portal for responder approval, incidents and resources.

Offline mesh operation does not require an online account. Backend approval is
required for protected responder assignments. The public mesh rescue-listener
setting and an approved responder account are separate capabilities.

## 2. Mandatory working rules

Read `AGENTS.md` before continuing. For Android changes also read `README.md`,
`docs/SOURCE_ROUTING.md`, `docs/testing-conventions.md` and relevant source code.

- Keep developer data and raw evidence local; external disclosure needs explicit
  authorization for the particular data and destination.
- Use only synthetic, non-identifying demo/test data.
- Never access, derive, record or expose real location or movement data.
- Keep personal identifiers, device names, credentials, local absolute paths and
  network/device metadata out of documentation, fixtures and shared artifacts.
- Preserve packet compatibility, cryptography, admission checks, deduplication,
  TTL handling and safe flooding fallbacks.
- Keep research recording opt-in and off by default. Release/watch experiment
  adapters remain inert where documented.
- Distinguish queued/submitted messages from actual receipt, acknowledgement,
  assignment and resolution. Do not fabricate lifecycle evidence.

## 3. Research implementation history

### Phase 1: instrumentation and relay-policy seams

Implemented the RelayEventLogger v3 CSV/KDoc, origin SENT hooks, BLE transmission,
reception, relay and delivery observations, in-process deduplication, experiment
settings and a RelayScorer hook. Modes began as FLOODING by default, seeded
RANDOM with probability 0.5 and an OPTIMIZED placeholder that flooded.

Added a persistent rescue-node flag through a backward-compatible optional
capability announcement and rescue-bound delivery evidence. Added clock-sync
guidance and a three-phone A-to-B-to-C demonstration plan.

The permitted Wi-Fi Aware fallback was used: gate that transport during recording
rather than claim complete Aware event instrumentation. Exactly-once logger
evidence is process-local, not crash-durable; TX means queue acceptance and hop
counts are estimates.

References: `docs/PHASE1_CHECKPOINT.md`, `docs/PHASE1_PROTOTYPE.md`.

### Phase 2: analysis and candidate observations

Added local CSV analysis, packet/run joins, delivery/time/hop/TX/battery summaries,
charts, synthetic examples and a privacy-limited relay-candidate companion CSV.
Missing features remain unknown rather than invented. Temporal labels are weak
observational correlations, not proof of next-hop effectiveness.

References: `docs/PHASE2_CHECKPOINT.md`, `tools/mesh_analysis/README.md`.

### Phase 3: synthetic optimization prototype

Added seeded tree/forest training and comparison, bounded model export, generated
Kotlin inference and OPTIMIZED forwarding to selected candidates when scoring is
usable. Small networks, missing features, bad scores, errors or failed targeted
sends retain flooding fallbacks. Priority traffic bypasses scoring.

The bundled model was trained on synthetic data. Its reported synthetic metrics
do not establish improved real-world delivery or rescue outcomes.

References: `docs/PHASE3_CHECKPOINT.md`, `docs/PHASE3_OPTIMIZATION.md`.

### Phase 4: emergency prototype and release-readiness work

Added public BLE SOS, cooldown behavior, a persistent rescue role/inbox,
priority-policy handling, diagnostics, privacy/release documentation and a local
signing helper. Subsequent work addressed phone discovery and changed branding
to RelayAid with a shield/mesh icon.

References: `docs/PHASE4_CHECKPOINT.md`, `docs/PHASE4_RELEASE_READINESS.md`,
`docs/PHASE4_BLUETOOTH_FIX.md`, `docs/PHASE4_MANUAL_DEMO.md`,
`docs/RELAYAID_BRANDING.md`.

## 4. Later emergency-app upgrade

The later upgrade introduced Normal User and Rescue Agent navigation, structured
SOS categories, optional descriptions, persistent request history and honest
lifecycle views. Requests can be retained locally and handed to the mesh when
peers become available. A handoff is not a delivery confirmation.

It also added account registration/login screens, responder approval and scoped
assignments/actions, explicit synchronization consent, account-scoped outboxes,
resource creation/editing, conflict handling, six bundled English safety guides
and protected local persistence/token storage.

Originally the APK had no account server configured. Rescue-agent screens
correctly displayed that registration, login and coordinator assignments were
unavailable. This led to the portal/backend implementation below.

References: `docs/EMERGENCY_UPGRADE_CHECKPOINT.md`,
`docs/EMERGENCY_APP_ARCHITECTURE.md`, `docs/EMERGENCY_APP_TESTING.md`.

## 5. Coordinator portal and backend

Implementation lives in `portal/`:

| File | Purpose |
| --- | --- |
| `portal/server.py` | FastAPI emergency API, coordinator routes and SQLite persistence |
| `portal/requirements.txt` | Python server dependencies |
| `portal/static/index.html` | Authenticated coordinator portal |
| `portal/static/app.js` | Portal API calls and workflows |
| `portal/static/styles.css` | Portal styling |
| `portal/static/preview.html` | Separate synthetic visual preview |
| `portal/README.md` | Setup, limitations and Android endpoint configuration |
| `docs/EMERGENCY_BACKEND_API.md` | Mobile/coordinator API contract |

The live portal covers dashboard totals, SOS requests, rescue-agent applications,
approval, assignment, coordinator lifecycle events and resource listings. The
synthetic preview is separate and does not approve real accounts.

The backend implements mobile registration/login, account status, incident sync,
resource sync, responder availability, assignments and assignment actions. It
uses role/approval/ownership checks, revision checks, scoped retry/idempotency
handling, finite bearer sessions, hashed tokens, scrypt password hashes and HMAC
account-label lookup. Coordinator accounts are provisioned interactively; no
default credentials are embedded.

The portal token is held in tab memory. Refreshing requires signing in again.
The database directory is `relayaid-data/`, outside the public static directory
and excluded from version control. Backend incident/resource descriptions are
readable SQLite data; this prototype does not encrypt that database at rest.

There is no automatic mesh-to-server gateway: a phone explicitly synchronizes
its own request before that request can appear in the portal. The emergency API
has no geohash, GPS, location, movement or peer/device-identity field.

## 6. Local setup and temporary HTTPS demo

Run these commands from the repository root, not a generic home folder:

```powershell
py -3 -m venv portal\.venv
portal\.venv\Scripts\python.exe -m pip install -r portal\requirements.txt
portal\.venv\Scripts\python.exe portal\server.py --create-coordinator
portal\.venv\Scripts\python.exe portal\server.py
```

Create the coordinator only when needed; use a non-personal demo account label
and a private password. Keep the server terminal running. See `portal/README.md`
for the local browser address and details. A pip update notice is informational;
successful dependency installation does not require upgrading pip.

The user explicitly approved Cloudflare for temporary demo portal/API traffic.
Cloudflare Quick Tunnel was installed, started and reached from a phone. This is
a temporary public connection, not a permanent production deployment. Keep both
the backend and tunnel running. Do not retain its actual address in this file.

The Android client requires HTTPS and a trailing slash on its configured base
URL. From the repository root, rebuild using the currently approved demo origin:

```powershell
.\gradlew.bat :app:assembleDebug "-PemergencyApiBaseUrl=https://<approved-demo-host>/"
```

Replace the placeholder with the current approved address. The default build
leaves the API URL empty. If the temporary origin changes, the existing APK does
not discover the replacement automatically; rebuild/reinstall with the new URL.

APK outputs are under `app/build/outputs/apk/debug/`. Use the current build's
universal APK when generated, or the correct architecture-specific debug APK.
If a file was moved, use its actual current location. Do not select a stale APK
from an old source copy or an unsigned release APK.

## 7. Troubleshooting learned during setup

- **Requirements file missing:** the terminal was outside the repository root.
  Change to the root before using relative `portal/` commands.
- **APK file not found:** the original output file had been moved. Correct the
  input path; this error says nothing about APK compatibility.
- **Installer conflict:** matching displayed version names alone do not establish
  the cause. Preserve existing data and obtain the actual installer failure.
- **INSTALL_FAILED_VERIFICATION_FAILURE:** the phone verifier blocked installation.
  The user successfully installed after temporarily disabling the development
  setting “Verify apps over USB.” Re-enable that setting after installation;
  confirmation that it was restored was not recorded.
- **“Server has a newer version; resolve conflict” during registration:** the
  Android client maps HTTP 409/412 to a generic revision-conflict message. The
  registration route also returns 409 for an existing account label, so this
  message can be misleading. Log in to an existing mobile account or register a
  new demo label; do not reuse the coordinator account for the phone role.
- **Synchronization:** explicitly consent to account-data synchronization for the
  synthetic online demo. Offline mesh use remains a separate path.

## 8. Verification and evidence boundaries

### Historical repository checkpoint results

Earlier checkpoint files record focused Phase 1–3 verification and a Phase 4
full debug suite of 662 passing tests. The emergency-upgrade checkpoint records
705 debug tests, 704 release tests, selected Wear tests, phone/watch builds and
an inherited non-clean lint result of 305 errors, 355 warnings and 19 hints.

These are historical documented results, not fresh results for the later portal
integration. Read the checkpoint files for scope and caveats. The portal server
passed a Python syntax compilation check; no complete portal/API/phone automated
integration suite was run during the backend-connection conversation. A Git diff
check was unavailable because the working source directory lacked Git metadata.

### User-reported manual results

The user reported the following during step-by-step testing:

- Nearby phone discovery/message exchange working after the discovery fix.
- SOS cooldown, restart behavior and rescue-off behavior passed.
- Private messaging, reconnection, long messages and message order passed.
- Portal login/dashboard opened.
- A synthetic resource listing remained after refresh/sign-in.
- Temporary HTTPS portal opened on a phone.
- Endpoint-configured debug APK build succeeded and APK installation succeeded.
- Rescue-agent account became approved.
- The earlier synthetic resource listing appeared on the phone after sync.

These reports confirm those observed flows. They do not establish three-phone
multi-hop behavior, every responder lifecycle action, transport capacity,
production security or real emergency delivery.

## 9. Latest checkpoint — resume here

The user has confirmed that a portal-created resource appears on the phone.
The next requested test is the opposite direction: a phone-created SOS request
synchronized to the coordinator portal. Its result has not been reported yet.

Continue one short step at a time:

1. Keep the backend and approved temporary HTTPS tunnel running.
2. On the phone, create a synthetic SOS such as “Demo assistance request.”
3. Explicitly synchronize the request if the UI requires it.
4. Refresh SOS Requests in the coordinator portal and confirm it appears.
5. Only after confirmation, exercise coordinator assignment to an approved,
   available responder and the responder's permitted actions.
6. Check actual lifecycle evidence on the originating phone. Agent RESOLVE is a
   request; coordinator/backend evidence controls final resolution.

Do not mark steps 4–6 passed until observed. Use synthetic content throughout.

## 10. Geohash and Bluetooth clarifications

The inherited optional geohash chat uses public Nostr internet relays. Geohash
tags are visible in those channel events, and selected-channel/conversation
routing information can be stored locally. Live location defaults off, though a
saved setting can enable it; manual geohash channel selection can still use the
internet. This was determined from source inspection, not phone traffic capture.
The rescue portal/backend does not ingest those geohashes. Offline BLE chat and
the SOS path do not require geohash data.

There is no verified fixed BLE simultaneous-peer capacity for this prototype or
the user's phones. The earlier conversational “2–5” estimate was not measured
and must not be presented as a supported limit. Capacity depends on controller,
OS, central/peripheral roles, app policy and radio workload. More devices in a
mesh does not require every device to connect directly to every other device.

## 11. Outstanding limitations and follow-up

- Confirm phone-to-portal SOS sync, then assignment/action/resolution round trip.
- Improve the misleading registration-conflict wording in a future scoped fix.
- Complete three-phone multi-hop and physical Mesh Lab evaluation.
- Complete hardware, accessibility and inherited-feature privacy validation.
- Resolve/review inherited lint findings; do not call the build lint-clean.
- Review real responder identity/eligibility, deployment authorization, HTTPS,
  database/backups, retention, monitoring, audit and deployment rate limits before
  real use. A temporary tunnel is a demo connection, not production hosting.
- No store publication or permanent public deployment has been performed.
- No official emergency service is contacted by this prototype.

The user prefers brief, concrete instructions and one test at a time. Keep
future guidance focused on the latest unconfirmed step rather than repeating
the full setup or assuming an unreported test passed.
