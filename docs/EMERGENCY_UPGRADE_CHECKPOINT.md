# RelayAid emergency upgrade checkpoint

The client upgrade is implemented in the existing repository. The app remains
**RelayAid**, with the same application identity/signing setup for in-place
prototype updates. No new project, server deployment or publication was created.

## Implemented

- Compose landing screen with distinct Normal User and Rescue Agent paths;
  existing mesh chat, notification destinations and verification links remain
  reachable inside the new navigation shell.
- Normal-user dashboard with one-tap SOS, structured emergency categories,
  optional short public description, request UUID/time and persistent history.
  Requests created with no mesh peers stay encrypted on disk and are handed off
  when a peer becomes available, including after restart. Replays retain their
  request payload and origin timestamp. Existing signing, packet admission,
  seven-hop TTL, routing, battery policy and packet deduplication remain active.
- SOS lifecycle views show only recorded facts. Local creation is Queued locally;
  mesh-API handoff is explicitly not delivery confirmation. The other seven
  lifecycle states require actual backend evidence. No rescue acknowledgement or
  assignment is fabricated.
- Login/registration forms, approval display and protected responder screens;
  selecting a role or enabling the existing public mesh listener grants no
  assignment permissions. Approved, unexpired accounts can view server-scoped
  assignments and queue server-permitted accept/reject/start/resolve actions.
  Rejection requires a reason; pending actions never optimistically change the
  coordinator's state. Revision conflicts block stale updates.
- Offline resource board: six categories, create/edit, availability, optional
  quantity/capacity, last-updated time, unverified/stale indicators, encrypted
  persistence and explicit conflict resolution for backend synchronization.
- Six searchable, bundled English safety guides, with source links and review
  dates. Opening/searching the guide needs no internet download.
- Dedicated HTTPS API/service layer, encrypted bearer-token storage bound to its
  backend destination, account-scoped outboxes, explicit synchronization opt-in,
  network/retry triggers, sign-out/panic protection against stale responses and
  extended panic clearing. No new dependency or permission was added.

## Executed verification

| Check | Actual result |
| --- | --- |
| Full `:app:testDebugUnitTest` | **705 passed**, zero failures/errors/skips. |
| Full `:app:testReleaseUnitTest` | **704 passed**, zero failures/errors/skips. |
| New emergency-feature tests | **38 passed in each app variant**, included in the totals above. |
| Selected Wear SOS/relay-policy tests | **13 passed**, zero failures/errors/skips. |
| Phone `:app:assembleDebug` | Passed; universal debug APK supplied. |
| Phone `:app:assembleRelease` | Passed, including R8/resource shrinking; unsigned release built locally. |
| `:wear:assembleDebug` | Passed; watch debug APK supplied. |
| Release JSON-schema inspection | Seven emergency model class/field schemas retained in the actual shrunk DEX. |
| APK inspection | All 92 packaged phone application labels are RelayAid; application ID and signing certificate match the previous prototype. |
| Offline guide/package check | Debug APK CRC and all six bundled guide entries verified. |
| Source packaging | ZIP CRC checked; source/APK/document hashes supplied. |
| `:app:lintDebug` | Completed; **305 errors, 355 warnings, 19 hints**. Not a clean lint result. |

The 305 lint errors are the same inherited error count recorded before this
upgrade. The new emergency module has no lint errors and two non-blocking
warnings: an empty superclass call and an unused UI string. No baseline or
suppression was changed to conceal findings.

The first API-test harness needed the project's Robolectric runner for Android's
logging API. New stale-version/account-scope regressions were fixed and rerun.
Wear's shared-test selector was corrected to exclude the phone-only onboarding
permission test, which references unavailable phone classes. That test remains
in both complete phone suites; this was not a skipped or disabled phone test.
The selected shared Wear tests were then rerun successfully.

The full JVM suites verify business/API/outbox/transport contracts, not physical
UI layout. Final SOS button placement and informational wording were rebuilt
into both phone APK variants afterward. The new storage tests use synthetic
AES-GCM test keys; they do not constitute physical Android Keystore validation.
No real accounts, messages, device identities or locations were used as fixtures.

## Backend boundary and required endpoints

**No emergency backend was supplied or deployed.** The default APK leaves that
service unconfigured. It cannot actually register/login, approve responders,
obtain assignments or contact a central portal. It shows this limitation and
keeps normal offline features available. No fake authentication success, demo
assignment or hardcoded credential was put into production screens.

The implemented client expects authentication/account, incident synchronization,
resource listing/synchronization, agent assignment/action and availability
endpoints. Exact request/response formats, authorization responsibilities,
idempotency keys and revision rules are in
[EMERGENCY_BACKEND_API.md](EMERGENCY_BACKEND_API.md). The deployment owner must
provide and approve an actual HTTPS destination before enabling it.

Resource listings currently exchange through that future backend integration;
they are not automatically shared between isolated phones over a new mesh
protocol. This client syncs its own requests/resources, not other peers' public
requests as an internet gateway. No gateway or live assignment workflow is
claimed to be operational.

## Not verified / remaining limits

- No physical phone/watch installation, new-screen interaction, TalkBack,
  keyboard/large-font/rotation, radio or three-phone multi-hop tests were run
  for this update. Earlier phone results apply to earlier APKs and must be
  repeated on this version.
- No real-backend authentication, approval, incident lifecycle, assignment
  authorization, conflict exchange or gateway synchronization was tested.
- No owner signing key was used, no store bundle was published and no official
  release was issued. The installable deliverable is a debug prototype.
- New emergency screens/guides are English-only pending reviewed translations.
  Existing whole-app lint issues and a complete inherited-feature privacy audit
  remain outside this upgrade.
- Optional location fields in the brief were omitted under `AGENTS.md`. No
  location/movement collection was added. Existing optional inherited features
  were not represented as entirely location-free or re-audited by this work.
- No guarantee of delivery, disaster suitability or official emergency-service
  response follows from unit tests or a successful build.

Install the new debug APK **as an update**, preserving data. Start with the role
landing screen, then follow [EMERGENCY_APP_TESTING.md](EMERGENCY_APP_TESTING.md)
one scenario at a time. Architecture/integration details are in
[EMERGENCY_APP_ARCHITECTURE.md](EMERGENCY_APP_ARCHITECTURE.md). The exact changed
source/document files are listed in [EMERGENCY_CHANGED_FILES.txt](EMERGENCY_CHANGED_FILES.txt).
