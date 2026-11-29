# RelayAid emergency application

## Repository audit and integration points

This extends the existing project, using its Kotlin/Jetpack Compose phone UI,
Material theme, Activity/ViewModel lifecycle, signed messages, packet admission,
deduplication, gossip recovery, battery policy and seven-hop TTL. No new project,
transport, account server or wire-level packet type was introduced.

| Existing area | Integration |
| --- | --- |
| `MainActivity` | Hosts `RelayAidApp` around the existing onboarding/chat screen. |
| `ChatViewModel` | Existing one-tap SOS and cooldown call a durable SOS dispatcher. |
| `EmergencyPolicy` / `PacketRelayManager` | Recognize both the original SOS and a strictly validated structured text envelope; existing priority and security gates apply. |
| `BluetoothMeshService.sendMessage` | Accepts an optional stable origin timestamp for recovering an unsubmitted SOS. Other callers retain their original behavior. |
| `AppStateStore` | Remains the admitted-message source for the public rescue listener. |
| `ConversationStorageCipher` | Existing Android Keystore AES-GCM envelope reused with a separate emergency key and separate associated-data identities. |
| Existing panic clear | Also clears emergency state and the bearer token; a failed emergency wipe does not prevent the other wipes and prevents normal transport resumption. |
| Wear shared-source generation | Picks up the shared SOS codec and policy through the existing include list. No copied/generated Kotlin was hand-edited. |

## Implemented screens

- Landing: distinct Normal User / Rescue Agent choices, icons and descriptions.
- Normal dashboard: one-tap SOS, emergency category, optional short public
  description, mesh peer count, SOS history, resources, guide and existing chat.
- Account: shared login/registration form, server approval state, sign-out,
  separate approval refresh, explicit data-sync opt-in and an offline exit.
- Rescue dashboard: approved, unexpired responder accounts only; server-returned
  assignments, priority, details, availability and server-permitted actions.
  Without a backend it shows a locked explanatory state, with no sample incidents.
- Resources: local create/edit, categories, availability, optional quantity,
  update time, unverified/stale labels, pending/conflict state and explicit
  discard-local-edit conflict recovery. Listings are not claimed to be mesh-shared.
- Safety: six searchable bundled English guides with review date and source
  references. Opening/searching them makes no internet request.

The module uses theme colors, bounded page width, lazy lists, scrollable forms,
keyboard-aware spacing, labeled inputs, native focusable controls, heading
semantics and polite status announcements. New module text and guide content are
English-only until reviewed translations are available. Physical layout,
TalkBack, large-font and keyboard testing remain manual release checks.
Existing chat-notification and verification intents explicitly open the chat
inside the new shell, rather than leaving the destination behind the landing page.

## SOS persistence and evidence

An incident gets a random per-request UUID, category, description and device
creation time. It is encrypted and atomically persisted before mesh handoff.
With no connected mesh peers, requests remain queued on disk. Failed handoffs
also remain queued. The coordinator recovers them on startup and on mesh peer
availability, without requiring backend login.
Recovered requests use the same payload and origin timestamp, retaining existing
packet deduplication for the same mesh identity. The public rescue view also
deduplicates structured messages by verified sender and request UUID. Admission signatures and
verification still establish the sender; a UUID is not responder authorization.

The structured envelope is readable text in an existing signed public MESSAGE:

```text
SOS: Assistance requested. No location attached.
RelayAid SOS/1
Request: 00000000-0000-0000-0000-000000000001
Category: MEDICAL
Created: 1000
Details: Synthetic assistance
```

The original exact SOS literal remains supported. Older clients display the new
text as an ordinary public message; only updated policy recognizes its emergency
priority. This is payload compatibility, not a claim that older implementations
have new prioritization behavior. Private/encrypted packets and malformed
envelopes never gain public-SOS classification. No forwarding gates are bypassed
other than the existing emergency-priority probability exemption.

The only local lifecycle fact is **Queued locally**. A separate timestamp means
**Submitted to the mesh API**, not radio transmission or rescue delivery. The
other lifecycle states require real, revisioned backend events with stable
evidence IDs. Missing intermediate events are not filled in. A coordinator's
acknowledgement, assignment, progress or resolution is never inferred from a
button tap, local echo, selected role or Bluetooth connection.

After handoff, the existing mesh/gossip system performs best-effort forwarding;
this module does not claim guaranteed delivery or an end-to-end acknowledgement.
Changing the mesh identity can change packet deduplication identity. Device wall
clocks may differ; timestamps are not synchronization proof. Resource data older
than six hours, or apparently from the future, is marked stale.

## Authentication and synchronization

No emergency backend was present in the repository or supplied with the task.
`EmergencyApi` defines the boundary, `HttpEmergencyApi` implements the documented
HTTPS contract and `UnconfiguredEmergencyApi` is the production default. The
default APK makes no new emergency API requests and never creates fake sessions.
No credentials, endpoint, server or approval are hardcoded.

Once an approved deployment explicitly configures a backend, the client uses
standard HTTPS validation, refuses redirects, bounds response sizes, avoids
HTTP logging, and stores only the bearer token in encrypted no-backup storage.
Passwords remain transient and are cleared from the form on submission. The
token/JSON models retain their schema names under shrinking. Session debug
representations redact credentials.
Stored tokens are bound to the configured backend scope. Changing the endpoint
cannot send a token from the previous destination to the new one.

Offline normal-user features do not require authentication. Responder access
requires a backend-validated account, the rescue role, approval and an unexpired
session. Selecting a role or turning on the existing **public mesh rescue
listener** grants no assignment privileges. A restarted client revalidates its
token before showing assignments; inability to revalidate leaves them locked.

Backend data sync requires an authenticated account and explicit opt-in, which
resets on process restart/sign-out. Anonymous local items bind to that account
on first opt-in; bound records never upload into a different account. Private
chat history, peer/device identifiers and account passwords are not in the
incident/resource upload DTOs. Sync runs on demand, network availability and
periodic retries while the app's ViewModel is alive; it is not an always-on
background gateway. In-flight requests cannot be retracted after opt-out.

Assignment actions are queued only from server-permitted actions, with an
operation UUID, owner scope and expected assignment revision. They do not
optimistically alter server state. Refresh precedes replay. Changed versions,
revoked permissions, reassignment or missing assignments block replay and surface
a conflict. Explicit discard then refresh permits a new decision. Authentication
or authorization refusal removes account/assignment visibility; local SOS stays.
Generation checks reject stale in-flight responses after sign-out or panic clear.

## Privacy and boundaries

This feature introduces no location/movement API, coordinate field, mapping,
contact picker, device-name collection or additional permission. Optional
location fields in the supplied brief are deliberately omitted to honor
`AGENTS.md`. Descriptions explicitly ask for non-identifying supply/emergency
details. Public SOS text is visible to mesh peers and should contain no personal
or location information. Existing inherited optional features have not been
re-audited or represented as entirely location-free.

No operational backend, actual account approval, real assignment workflow or
gateway was deployed. The API contract must be implemented and reviewed by the
backend owner. No live user/device data was accessed for testing. Re-test direct
messaging, SOS, rescue listener, cooldown, restart/recovery, and three-phone relay
on the updated APK before any operational claim.

The shared Wear test selector excludes the phone-only onboarding/permission
test, which imports phone classes unavailable on the watch. That test remains in
both complete phone suites; shared SOS codec and relay-policy tests run on Wear.

## Changed source areas

- `app/src/main/java/com/bitchat/android/emergency/`: models, encrypted storage,
  repository, outbox dispatcher, API client, runtime and ViewModel.
- `app/src/main/java/com/bitchat/android/emergency/ui/`: landing/navigation,
  normal and responder dashboards, account form, resource board and guide.
- `MainActivity`, `ChatViewModel`, `EmergencyControls`: integrate without
  replacing the existing chat.
- `mesh/EmergencySosCodec`, `EmergencyPolicy`, `BluetoothMeshService`: bounded
  text envelope, backward compatibility, stable timestamp for outbox recovery.
- `app/build.gradle.kts`, default strings and bundled guide: no added dependency.
- `app/src/test/kotlin/.../emergency/` and `mesh/EmergencySosCodecTest`: synthetic
  persistence, authorization, API, synchronization, conflict and wire tests.
- `docs/EMERGENCY_BACKEND_API.md`, `EMERGENCY_APP_TESTING.md`: integration and demo.
