# Phase 2 checkpoint

Phase 2 software and synthetic verification are complete. Physical multi-device
experiments remain operator work. No Phase 3 model training or optimized routing
was implemented. The existing packet format, application ID, fallback flooding,
license and attribution are retained.

## Changes

* tools/mesh_analysis/analyze_runs.py: strict v3 inputs, run-isolated packet joins,
  per-message evidence, run/mode summaries, battery deltas, weak temporal delivery
  labels, aggregate decision features and separate candidate-level features.
* tools/mesh_analysis/charts.py: delivery, time, hops, TX and battery PNGs by mode;
  synthetic source is clearly visible in titles.
* tools/mesh_analysis/export_csvs.py: binary-safe local extraction of only the two
  experiment files; errors do not print raw adb/device metadata.
* tools/mesh_analysis/README.md, requirements.txt, test_analyze_runs.py and
  test_export_csvs.py: reproducible setup, metric/label definitions, limitations
  and synthetic regression tests. Analysis uses only pandas plus the standard
  library; matplotlib is chart-only and pytest is test-only.
* app/src/main/java/com/bitchat/android/mesh/RelayCandidateLogger.kt: optional
  privacy-limited companion CSV and candidate feature data class.
* PacketRelayManager.kt and PacketProcessor.kt in that package: optional snapshots
  when forwarding is recorded; snapshot failure cannot interrupt packet routing.
* BluetoothConnectionManager.kt and BluetoothMeshService.kt in that package:
  anonymous observed BLE link features (available RSSI and connection duration).
* app/src/debug/java/com/bitchat/android/mesh/experiment/Phase1Hooks.kt: bounded
  asynchronous candidate writer, behind the existing off-by-default recording
  gate; local battery sample included. No file I/O on the relay path.
* app/src/release/java/com/bitchat/android/mesh/experiment/Phase1Hooks.kt: inert
  candidate method for release/watch compatibility.
* app/src/test/kotlin/com/bitchat/android/mesh/RelayCandidateLoggerTest.kt:
  schema, unknown fields, sanitizer, header and failure containment tests.
* wear/build.gradle.kts: include the inert adapter through syncSharedAppSources.
  The earlier java-only source root did not reach the Wear Kotlin compilation.
* docs/TEST_PLAN.md and this checkpoint: logical layouts, repetition controls,
  capture procedure, privacy constraints and exact verification.

## CSV contract

relay_events_v3.csv has no column changes. The new relay_candidates_v3.csv has
17 ordered columns:

```text
timestamp_ms,message_id,decision_id,candidate_index,relay_mode,rssi,my_battery,direct_neighbours,network_size,ttl,hops_est,transport,priority,copy_count,candidate_battery,connection_duration_ms,previous_send_success
```

No persistent candidate/node identity is logged. decision_id is a random token
for a forwarding observation; candidate_index exists only inside that decision.
Missing battery announcements, copy counts and send-history data remain blank.
No new protocol field or announcement is introduced. These are observations of
live links, not selected-next-hop annotations; the ingress link may be present.
Candidate rows reflect only performed forwarding, not suppressed RANDOM decisions.

The standard delivery criterion is RESCUE_DELIVERED for short private-text tests.
Public delivery elsewhere does not count as successful rescue delivery. The
alternative --delivery any is explicitly an observation-anywhere measure.
Labels are weak temporal correlations, not causal evidence of candidate success.
Incomplete capture can turn missing evidence into a misleading zero label.

## Executed verification

| Check | Result |
| --- | --- |
| Phase 1/2 focused Gradle debug unit tests | 29 passed |
| Python analysis/export pytest tests | 14 passed |
| Existing Python coverage/release-gate tests | 19 passed |
| Synthetic demo | 10 runs, 40 packet outcomes, 35 decisions, 70 candidate rows |
| Demo charts | 5 PNGs generated; delivery chart visually inspected |
| Phone debug APK assembly | Passed; universal debug APK packaged |
| Phone release Kotlin compilation | Passed; no signed release APK produced |
| Wear debug Kotlin compilation | Passed after source mirror correction |
| Full app debug unit suite | 637 total: 610 passed, 24 failed, 3 skipped |

Full-suite failures occur in the same Nostr timeout, Robolectric database,
conversation/admission and media suites that failed in the untouched source
copy during Phase 1 verification (24 failures there too). Their count has varied
between 22 and 24 on this host. No Phase 2-focused test fails. The complete
suite is still failing; focused success must not be represented as full-suite
success. Existing skips are preserved.

The demo purposely includes successful and lost packets, forwarding without
delivery, duplicate RX and unavailable features. Repeated message tags across
runs test isolation. Synthetic FLOODING delivery fraction is 1 and RANDOM .5
because those outcomes are constructed fixtures, not measured policy performance.

## Reproduce locally

From the repository root (use gradlew.bat on Windows):

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug :app:compileReleaseKotlin :wear:compileDebugKotlin
python -m pip install -r tools/mesh_analysis/requirements.txt
python -m pytest tools/mesh_analysis -q
python -m unittest tools.coverage.test_check_changed_coverage tools.release_gate.test_release_gate
python tools/mesh_analysis/analyze_runs.py work/phase2_demo/runs --demo --out work/phase2_demo/results
python tools/mesh_analysis/charts.py work/phase2_demo/results/summary.csv --out work/phase2_demo/charts
```

Focused Android check:

```sh
./gradlew :app:testDebugUnitTest --tests '*RelayCandidateLoggerTest' --tests '*RelayEventLoggerTest' --tests '*RelayExperimentTest' --tests '*PacketRelayManagerTest' --tests '*RescueNodeAnnouncementTest' --tests '*Phase1SettingsRobolectricTest'
```

## Not verified and decisions

No physical phone/watch was accessed. Real BLE candidate acquisition, radio
delivery, source-route forwarding, clock accuracy, battery behavior, adb extraction
on devices and Wi-Fi Aware teardown need physical validation under TEST_PLAN.md.
Lint, instrumented/UI tests, full Wear assembly/tests and release signing/R8 were
not run. CSV copies may lose evidence through queue overflow or process termination;
there is no crash-safe flush or durable exactly-once guarantee.

The original distance/walking suggestion is omitted under AGENTS.md privacy
rules: use logical connectivity and a fixed-device relay toggle instead.
This is not a measured mobility experiment. No location/movement data, device
names, personal IDs, messages or raw device logs were used in synthetic tests or
packaged demos. No data was published externally. No user decision is needed for
this checkpoint. Stop after Phase 2; await direction before Phase 3.
