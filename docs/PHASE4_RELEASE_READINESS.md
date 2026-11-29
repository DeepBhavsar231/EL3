# Phase 4: emergency prototype and release readiness

This checkpoint implements the emergency workflow within the existing repository.
It is not certification for disaster use or approval to publish. The prototype
now uses RelayAid branding; see [branding notes](RELAYAID_BRANDING.md). The
existing application ID, license and upstream attribution remain intact.

## SOS and compatibility

The one-tap composer control submits this exact public-text preset directly to
BluetoothMeshService, never to the selected private/channel/Nostr destination:

```text
SOS: Assistance requested. No location attached.
```

It is the existing signed MESSAGE type, not a new packet type or reserved bit.
Old clients render it as ordinary text. Updated relays recognize only the exact
UTF-8 public preset, after existing security/duplicate processing. Encrypted or
private payloads are not inspected to infer SOS. Any peer can originate the same
public preset; a rescue role is not authority or identity verification.

SOS bypasses RANDOM, model top-K and new low-battery suppression in all modes.
TTL is decremented once, TTL zero never forwards, malformed source routes remain
rejected, relay-disable and existing signature/dedup checks remain authoritative.
Origin TTL stays at the existing maximum 7. Normal public messages already use
7, so exceeding that cap to claim a higher SOS TTL would violate compatibility.
No packet/signature bytes are rewritten to create priority metadata.

SOS is highlighted in the ordinary timeline as well as the rescue inbox. The
button has a 10-second local debounce using an injected monotonic clock. The UI
says submission was requested, not delivered: the existing asynchronous mesh
send/sign/queue path can still fail later. It does not notify official emergency
services. There is no location appended and no private transport fallback.

## Rescue role and history

RescueNodeSettings moves the device role out of debug-only state while retaining
the existing preference and optional announcement capability. Main UI and debug
controls share the same state. Toggling updates the signed announcement; release
supports the role without including research recording/model selection.

The inbox filters already admitted public SOS messages, excludes the local sender,
deduplicates and displays at most the latest 100. It is not a second message store.
Disabling the role hides the view; existing message-history retention still applies.
Panic clear resets the role/send-controller state and uses existing history wipe.
Research CSV secure erasure is not newly promised or implemented.

## Battery protection

The process-wide PowerManager still owns radio schedules. Its existing bands
(low <=20%, critical <=10%) and charging state supply a normal-public-message
forwarding budget: 1.0 normally/charging, .5 low, .25 critical. Randomness remains
injectable for deterministic tests. This budget is additional to existing adaptive
flooding probabilities and can lower ordinary delivery.

SOS bypasses this budget. Encrypted/control traffic is exempt because a relay
cannot safely determine encrypted content priority without changing the protocol.
Missing/invalid budget information fails over to existing behavior. Known candidate
battery <=20/<=10 scales model scores by .5/.25; unknown battery is neutral and
remains blank in telemetry. No new battery announcement or sensor input is added.
Existing scan/connection schedules are not overridden to promise immediate SOS
wake-up; radio behavior and energy savings need physical tests.

## Privacy and release configuration

The visible diagnostics switch starts OFF. Debug builds opt in to existing local
research metrics and gate Wi-Fi Aware during capture. Release builds exclude that
implementation: the visible switch is disabled/OFF rather than silently enabling
release logging. This deliberately preserves AGENTS.md's separation of debug hooks.
Read the research addendum in PRIVACY_POLICY.md for fields, visibility and retention.
The inherited optional Nostr/geohash functionality is not relabeled location-free.

Existing release minification/resource shrinking and ProGuard rules are reused.
Unit tests are enabled for both debug and release to exercise the inert release
adapter. AGP 9 defaults to the tested build type only; the explicit Gradle
property follows the [official AGP behavior notes](https://developer.android.com/build/releases/agp-9-0-0-release-notes).
RELEASE_SIGNING.properties.example is a documentation-only template, never loaded
automatically and containing no real key. Configure signing privately using the
maintainer release guide. Do not use debug keys for a public release or commit
keystores/passwords. An unsigned release APK is not directly installable as a
trusted published artifact. No production signing identity or store account is accessed.

The RelayAid launcher uses original shield-and-mesh vector and legacy artwork.
Emergency controls now include translations for all 33 existing localized
resource folders, with format-placeholder/completeness checks. Linguistic review
and real-device large-font/RTL/TalkBack testing remain separate from compilation.
PLAY_STORE_LISTING.md is a draft; DATA_SAFETY_CHECKLIST.md is an audit worksheet,
not completed Play Console declarations. No store upload or publication occurs.

PHASE4_SIGNING_WINDOWS.md provides an opt-in local helper for already reviewed
prototype APKs. It verifies the input hash, alignment, deterministic signing and
the owner's expected certificate, with secure password prompts. Six integration
checks passed using a generated synthetic fixture key; no production key was
read and no synthetic signed artifact is delivered as a release.

## Verify

From the existing project root (gradlew.bat on Windows):

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug :app:assembleRelease :wear:compileDebugKotlin
./gradlew :app:lintDebug
python -m pytest tools/mesh_analysis -q
python -m unittest tools.coverage.test_check_changed_coverage tools.release_gate.test_release_gate
```

Focused new state/routing checks:

```sh
./gradlew :app:testDebugUnitTest --tests '*EmergencyPolicyTest' --tests '*RescueNodeSettingsRobolectricTest'
```

Tests use only synthetic data, injected clocks/randomness and local JVM fixtures.
No physical device/location is read by automated verification. The golden preset
vector plus existing packet round-trip checks verify compatibility without new
wire flags. DEVICE_TEST_MATRIX.md lists denied permissions, font/accessibility,
radio, SOS/rescue, legacy-client, Wear and release scenarios still requiring a
physical Mesh Lab run. See PHASE4_CHECKPOINT.md for exact execution results.
