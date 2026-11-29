# Phase 1 checkpoint

Implementation is limited to Phase 1 in the supplied existing repository. No
new project, dependency, applicationId, packet type or packet-version change.
No model training or Phase 2 work was started.

## Delivered

- New RelayEventLogger v3 (the supplied source had no v2 logger), with KDoc,
  15-column CSV, local anonymous packet correlation, failure containment,
  background writing and in-process SENT/DELIVERED deduplication.
- Origin hooks for public/private text and parent media packets; BLE ingress,
  per-link send queue, relay and post-admission delivery hooks.
- Debug-only experiment controls in DebugSettingsManager and the existing debug
  sheet. Recording starts OFF; Wi-Fi Aware is gated while recording. Wi-Fi Aware
  event instrumentation itself is not implemented, using the permitted fallback.
- FLOODING default, seeded injectable RANDOM p=.5, OPTIMIZED placeholder with
  RelayScorer seam and the existing flooding fallback.
- Persisted debug rescue setting, optional existing capability TLV bit 11,
  signed announcements and normal private delivery at the designated destination.
- Manual clock synchronization instructions and the A-B-C demo with expected
  CSV evidence in PHASE1_PROTOTYPE.md.

CSV additions requested: transport, relay_mode, sender_timestamp_raw and
message_priority. The complete ordered header is in PHASE1_PROTOTYPE.md and
RelayEventLogger KDoc. Unknown features are blank. TX means queue acceptance;
hops are estimated. Exactly-once evidence is in-process, not crash-durable.

## Executed verification

| Check | Result |
| --- | --- |
| Focused Kotlin/JUnit: RelayEventLoggerTest | 9 passed |
| Focused Kotlin/JUnit: RelayExperimentTest | 4 passed |
| Focused Kotlin/JUnit: PacketRelayManagerTest | 7 passed |
| Focused Kotlin/JUnit: RescueNodeAnnouncementTest | 4 passed |
| Focused Kotlin/JUnit: existing IdentityAnnouncementTest | 6 passed |
| Gradle Phase 1-focused debug unit tests | 26 passed |
| Gradle debug APK assembly | Passed |
| Debug experiment adapter Kotlin compilation with platform stubs | Passed |
| Existing Python coverage/release-gate tooling tests | 19 passed |
| Full Gradle app unit-test task | 634 executed: 609 passed, 3 skipped, 22 pre-existing/environment-sensitive failures |

The 30 focused JVM tests used the cached Kotlin compiler and JUnit libraries,
real production policy/logger/relay-manager/protocol/announcement sources, and
temporary lightweight Android/Parcelize/UI-settings stubs. The relay manager
used the inert experiment adapter. This checks deterministic JVM logic, not
Android integration, Parcelable generation or hardware. The separate debug
adapter compilation used temporary Context, battery and Aware-controller stubs.
Those temporary harnesses and raw logs are not part of the shipped app.

The Android SDK and Gradle wrapper became available later. The app and debug
unit-test sources compile, and all 26 Phase 1-focused Gradle tests pass. The full
suite still fails in database, Nostr, message-admission and media suites. The
untouched source copy fails in the same areas (612 executed, 24 failed, 3
skipped), confirming these are not Phase 1 regressions on this Windows host.

Not verified: Compose settings UI, release/watch builds, lint, APK installation,
real BLE delivery, clock accuracy, Wi-Fi Aware shutdown/restart on radios,
cross-client rescue-bit interoperability, and the physical Mesh Lab / three-phone
demo. No physical device or personal data was accessed for these checks.

## Re-run in a working Android development environment

```sh
./gradlew :app:testDebugUnitTest
python -m unittest tools.coverage.test_check_changed_coverage tools.release_gate.test_release_gate
```

Use `gradlew.bat` on Windows. Configure the SDK locally as usual. The supplied
machine-specific wrapper URL was replaced with the official distribution URL
at the same version and checksum. Existing license and attribution are retained.

## Risks and next checkpoint

- Physical Mesh Lab validation is required by AGENTS.md before claiming routing
  or transport behavior is proven. Follow the local-only demo/runbook.
- The experimental rescue bit must be coordinated before broader rollout. The
  role is informational and never authorizes access or replaces encryption.
- Wait for old Aware work to settle before measured BLE traffic; do not switch
  experiment modes during a run.
- Storage failure, queue saturation or process death can lose evidence without
  affecting delivery. Check the local evidence-error count before accepting a run.
- Clock drift and freshly encrypted retry tags limit latency/correlation claims.
  The short single-attempt demo avoids the latter ambiguity.

No further decision is required for this source checkpoint. Stop after Phase 1;
wait for explicit continuation before starting another phase.

## Changed files

- `app/src/debug/java/com/bitchat/android/mesh/experiment/Phase1Hooks.kt`
- `app/src/debug/java/com/bitchat/android/ui/experiment/ExperimentSettingsSection.kt`
- `app/src/main/java/com/bitchat/android/BitchatApplication.kt`
- `app/src/main/java/com/bitchat/android/mesh/BluetoothMeshService.kt`
- `app/src/main/java/com/bitchat/android/mesh/BluetoothPacketBroadcaster.kt`
- `app/src/main/java/com/bitchat/android/mesh/MeshCore.kt`
- `app/src/main/java/com/bitchat/android/mesh/MessageHandler.kt`
- `app/src/main/java/com/bitchat/android/mesh/PacketProcessor.kt`
- `app/src/main/java/com/bitchat/android/mesh/PacketRelayManager.kt`
- `app/src/main/java/com/bitchat/android/mesh/RelayEventLogger.kt`
- `app/src/main/java/com/bitchat/android/mesh/RelayExperiment.kt`
- `app/src/main/java/com/bitchat/android/mesh/UnifiedMeshService.kt`
- `app/src/main/java/com/bitchat/android/model/IdentityAnnouncement.kt`
- `app/src/main/java/com/bitchat/android/model/PeerCapabilities.kt`
- `app/src/main/java/com/bitchat/android/ui/debug/DebugSettingsManager.kt`
- `app/src/main/java/com/bitchat/android/ui/debug/DebugSettingsSheet.kt`
- `app/src/main/java/com/bitchat/android/wifi-aware/WifiAwareController.kt`
- `app/src/main/java/com/bitchat/android/wifi-aware/WifiAwareMeshService.kt`
- `app/src/release/java/com/bitchat/android/mesh/experiment/Phase1Hooks.kt`
- `app/src/release/java/com/bitchat/android/ui/experiment/ExperimentSettingsSection.kt`
- `app/src/test/kotlin/com/bitchat/android/mesh/MessageHandlerTest.kt`
- `app/src/test/kotlin/com/bitchat/android/mesh/PacketRelayManagerTest.kt`
- `app/src/test/kotlin/com/bitchat/android/mesh/RelayEventLoggerTest.kt`
- `app/src/test/kotlin/com/bitchat/android/mesh/RelayExperimentTest.kt`
- `app/src/test/kotlin/com/bitchat/android/model/RescueNodeAnnouncementTest.kt`
- `app/src/testDebug/kotlin/com/bitchat/android/ui/debug/Phase1SettingsRobolectricTest.kt`
- `docs/PHASE1_CHECKPOINT.md`
- `docs/PHASE1_PROTOTYPE.md`
- `gradle/wrapper/gradle-wrapper.properties`
- `wear/build.gradle.kts`
