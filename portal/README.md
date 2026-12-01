# RelayAid coordinator portal and emergency API

The portal and API serve from one origin. The Android client already speaks the
mobile routes in `../docs/EMERGENCY_BACKEND_API.md`; this server implements
those routes and adds coordinator sign-in, application review, incident
assignment, progress events and resource management. The in-memory preview is
available separately at `/preview.html`.

## Run locally on Windows

From the repository root, use PowerShell:

```powershell
py -3 -m venv portal\.venv
portal\.venv\Scripts\python.exe -m pip install -r portal\requirements.txt
portal\.venv\Scripts\python.exe portal\server.py --create-coordinator
portal\.venv\Scripts\python.exe portal\server.py
```

The first command creates the local environment; the second installs the
listed server packages. The coordinator setup prompts for an account label
and password without showing the password as it is typed. Pick a non-personal
account label. Passwords and account labels are not stored in plain text.

Open `http://127.0.0.1:8765`. The portal keeps its bearer token in the current
tab's memory; refreshing or closing the tab requires signing in again. The
server binds to loopback by default, so it is reachable from this computer
only. Stop it with Ctrl+C. Server data lives in
`relayaid-data/`, outside the public web folder and ignored by Git.

## Connect a phone build

The phone app only sends emergency API requests after it is built with an
approved HTTPS URL. Put the approved server root (ending in `/`) in the local
PowerShell session, then build:

```powershell
$env:RELAYAID_BACKEND_URL = "https://your-approved-host/"
.\gradlew.bat :app:assembleDebug "-PemergencyApiBaseUrl=$env:RELAYAID_BACKEND_URL"
```

Do not replace the example with a real service until its owner has approved the
destination, HTTPS certificate and data-handling policy. The phone client
refuses plain HTTP. A coordinator portal running on a different origin needs a
reviewed same-origin proxy; the server does not enable permissive cross-origin
access.

## What the current implementation does

- Mobile registration and login; responder registrations start pending.
- Coordinator-only review and approval of rescue-agent accounts.
- Authenticated SOS synchronization and genuine server receipt evidence.
- Coordinator assignment to an approved agent; agent assignment actions are
scoped to that account and checked against the current assignment revision.
- Coordinator acknowledgement/resolution events and resource listings.
- Account-scoped resource edits with revision conflict checks and idempotent
mobile incident and assignment-action retries.
- Opaque bearer tokens, scrypt password hashes, account-label HMAC lookup,
finite sessions, role checks, input bounds and loopback-only default binding.

The backend is an early local prototype. Its SQLite database stores incident
and resource descriptions in readable form and is not encrypted by this
prototype; protect the data directory and backups before using real data. It is
not deployed, independently security-audited, or configured for public access.
Before real use, configure HTTPS and trusted hosting, restricted coordinator
provisioning, protected backups, deployment-appropriate rate limits, monitoring
and retention rules, and review responder identity and eligibility checks.
Offline mesh requests appear in
the portal only after a phone account explicitly synchronizes them. A message
seen by a mesh peer is not automatically delivered to this server. The backend
does not ingest peer messages or location data.



## Run the rescue simulator offline

1. Download [RelayAid-Rescue-Simulation.html](RelayAid-Rescue-Simulation.html) and open the saved file in your browser.
2. Select **Synthetic exercise** and click **Compare dispatch** to compare dispatch strategies.
3. Select **Live relay network** and click **Send test packet** to watch the browser relay chain.

