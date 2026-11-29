# Phase 3 checkpoint

Phase 3 implementation and synthetic verification are complete in the existing
repository. Physical validation remains outstanding. No Phase 4 work started.
Packet fields, application ID, attribution and fallback flooding are preserved.

## Delivered behavior

Offline scripts compare a seeded Decision Tree and Random Forest, split by whole
run, report accuracy/F1/importance, export a bounded plain-data model and generate
pure Kotlin inference. OPTIMIZED uses existing targeted sends to at most K peers
on successful scored forwarding. It preserves signed source routes and has
fallbacks for tiny networks, unavailable features/scorer, invalid scores, errors
and failed targeted sends. Priority metadata bypasses scoring; no SOS/priority
wire field is introduced until Phase 4. Release/watch adapters stay inert.

The bundled model is a synthetic 31-node decision tree, version
phase3-synthetic-155ec5695a9a. The invented dataset has 1,920 rows/24 runs: 18
train and 6 holdout runs. Both models achieve synthetic holdout accuracy 0.94583
and F1 0.93299, so the compact tree wins the declared complexity preference.
These scores are neither measured delivery rates nor real candidate quality.
No private real capture was used. The selection holdout is not final validation.

## Changed files

New:

* tools/mesh_analysis/train_relay_model.py
* tools/mesh_analysis/export_model_kotlin.py
* tools/mesh_analysis/requirements-training.txt
* tools/mesh_analysis/test_train_relay_model.py
* app/src/main/java/com/bitchat/android/mesh/RelayModel.kt (generated)
* app/src/main/java/com/bitchat/android/mesh/RelayDecisionLogger.kt
* app/src/test/kotlin/com/bitchat/android/mesh/RelayModelTest.kt
* app/src/test/kotlin/com/bitchat/android/mesh/OptimizedRelayTest.kt
* app/src/test/kotlin/com/bitchat/android/mesh/RelayDecisionLoggerTest.kt
* app/src/test/resources/mesh/relay_model_golden.csv
* docs/PHASE3_OPTIMIZATION.md
* docs/PHASE3_CHECKPOINT.md

Updated:

* tools/mesh_analysis/analyze_runs.py (--compare and --synthetic-input)
* tools/mesh_analysis/export_csvs.py (optional decision evidence)
* tools/mesh_analysis/test_analyze_runs.py
* tools/mesh_analysis/README.md
* app/src/main/java/com/bitchat/android/mesh/RelayExperiment.kt
* app/src/main/java/com/bitchat/android/mesh/PacketRelayManager.kt
* app/src/main/java/com/bitchat/android/mesh/PacketProcessor.kt
* app/src/main/java/com/bitchat/android/mesh/BluetoothConnectionManager.kt
* app/src/main/java/com/bitchat/android/mesh/BluetoothMeshService.kt
* app/src/main/java/com/bitchat/android/mesh/RelayCandidateLogger.kt
* app/src/main/java/com/bitchat/android/ui/debug/DebugSettingsManager.kt
* app/src/debug/java/com/bitchat/android/mesh/experiment/Phase1Hooks.kt
* app/src/release/java/com/bitchat/android/mesh/experiment/Phase1Hooks.kt
* app/src/debug/java/com/bitchat/android/ui/experiment/ExperimentSettingsSection.kt
* app/src/test/kotlin/com/bitchat/android/mesh/RelayExperimentTest.kt (fallback name)
* app/src/testDebug/kotlin/com/bitchat/android/ui/debug/Phase1SettingsRobolectricTest.kt
* docs/TEST_PLAN.md (current OPTIMIZED behavior)

No Android ML dependency or manual copies in wear/src were introduced. Wear uses
the existing generated shared-source include mechanism.

## CSV changes

Existing relay_events_v3.csv and relay_candidates_v3.csv headers stay unchanged.
Candidate priority reflects local metadata. Scored forwarding logs RELAY with
outcome SCORED_TOP_K. The optional relay_decisions_v3.csv has seven columns:

```text
timestamp_ms,message_id,relay_mode,outcome,score,selected_count,model_version
```

The scored row stores maximum selected score and target count; fallbacks and
suppressed adaptive/RANDOM decisions record policy outcomes. No selected peer
identity is logged. All experiment I/O is opt-in, bounded and asynchronous;
queue/storage/process failures can lose evidence. There is no durable exactly-once
or acknowledged-radio-send guarantee.

comparison.csv includes all three modes, metrics, availability, provenance and
an explicit real-device-validation note. Synthetic capture fixtures do not
contain an OPTIMIZED run, so that row remains unavailable with blank metrics.
No optimized performance is fabricated.

## Executed verification

| Check | Actual result |
| --- | --- |
| Focused Android Phase 1/2/3 Gradle tests | 43 passed |
| Python analysis/training/export pytest tests | 25 passed |
| Existing Python coverage/release-gate tests | 19 passed |
| Python-to-Kotlin score parity | Passed ordinary, missing and threshold vectors at 1e-12 |
| Top-K, priority, source-route and fallback tests | Passed, using synthetic in-memory delegates |
| Group split and deterministic training/export | Passed; no train/holdout run overlap |
| Plain forest vs sklearn probabilities | Passed |
| Phone debug APK assembly | Passed; universal debug APK packaged |
| Phone release Kotlin compilation | Passed |
| Wear debug Kotlin compilation | Passed |
| Complete app debug unit suite | 651 total: 625 passed, 23 failed, 3 skipped |
| Lint debug task | Completed successfully under non-blocking configuration; not clean |

The complete app suite still fails in the previously observed Nostr timeout,
Robolectric database, conversation/admission and media test areas. Prior baseline
copies showed 22-24 failures on this host. All new Phase 3 tests pass; this does
not turn the full suite into a passing suite. Existing skips remain.

Lint reports 305 errors, 351 warnings and 17 hints, plus baseline filtering.
Successful lint task completion reflects the repository's non-blocking lint
configuration, not zero findings. Findings in modified Kotlin files concern
existing permissions/hardware-ID/debug-context/locale areas; the generated
model and new decision logger have no reported findings. No broad unrelated
lint cleanup or suppression was introduced. Raw lint/test output stays local.

## Run locally

Use JDK 21 and the configured Android SDK; use gradlew.bat on Windows:

```sh
python -m pip install -r tools/mesh_analysis/requirements-training.txt
python -m pytest tools/mesh_analysis -q
python -m unittest tools.coverage.test_check_changed_coverage tools.release_gate.test_release_gate
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug :app:compileReleaseKotlin :wear:compileDebugKotlin
```

To isolate research checks from known unrelated suite failures:

```sh
./gradlew :app:testDebugUnitTest --tests '*RelayModelTest' --tests '*OptimizedRelayTest' --tests '*RelayDecisionLoggerTest' --tests '*RelayCandidateLoggerTest' --tests '*RelayEventLoggerTest' --tests '*RelayExperimentTest' --tests '*PacketRelayManagerTest' --tests '*RescueNodeAnnouncementTest' --tests '*Phase1SettingsRobolectricTest'
```

Training, export, golden refresh and comparison commands are in
PHASE3_OPTIMIZATION.md. The demo archive contains only generated synthetic data,
model/report/golden vectors, two-mode capture fixtures, comparison and charts.

## Limits and next checkpoint

No physical phone/watch was accessed. Radio top-K delivery, actual link failure
recovery, candidate freshness, source-route interop, battery use, clock accuracy,
adb extraction and Wi-Fi Aware radio behavior remain unverified. UI interaction,
instrumented tests, full Wear APK assembly and release signing/R8 were not tested.
Physical Mesh Lab validation remains required before claiming routing reliability.

Tiny networks (active-peer count <=3) intentionally flood. A successful scored
decision targets at most K, but fallback/priority broadcasts can exceed K and
create duplicates. A synthetic top-K policy can reduce delivery; real experiments
are essential. Model outputs are weak prototype scores, not causal probabilities.
No distance, location, movement, personal IDs or message content are model inputs.
No application ID, icon or release configuration decision is required here.
Stop after Phase 3 and await direction before Phase 4.
