# Phase 3: local model and optimized relay

The phone debug prototype ranks eligible connected BLE peers and sends the top K
using existing targeted sends. No Android ML dependency, packet field, announcement
change or payload inspection was added. FLOODING remains default. Release/watch
adapters are inert. Bundled data/model metrics are **synthetic**, not evidence
of improved radio delivery. No Phase 4 SOS/rebranding work is included.

## Train and export

From the repository root:

```sh
python -m pip install -r tools/mesh_analysis/requirements-training.txt
python tools/mesh_analysis/train_relay_model.py work/phase3_demo/training_candidates.csv --demo --out work/phase3_demo/model
python tools/mesh_analysis/export_model_kotlin.py work/phase3_demo/model/relay_model.json --out app/src/main/java/com/bitchat/android/mesh/RelayModel.kt
```

Use a dedicated folder: --demo writes synthetic rows at the dataset path. It
generates 1,920 rows in 24 runs using an invented noisy link-quality rule, not a
physical-radio simulation. No dataset or model is uploaded.

A Decision Tree (depth <=4) and Random Forest (24 trees, depth <=4) use seed 73.
GroupShuffleSplit holds out 25 percent of whole runs: 18 train runs/1,440 rows and
6 holdout runs/480 rows for the demo. No run spans both partitions. Both classes
must exist in both partitions; at least three runs and explicit provenance are
required. An inadequate dataset is rejected, never split by individual rows.
training_report.json includes accuracy, F1, feature importance and split counts.

| Synthetic holdout | Accuracy | F1 |
| --- | --- | --- |
| Decision Tree | 0.94583 | 0.93299 |
| Random Forest | 0.94583 | 0.93299 |

Choose the compact tree unless forest F1 exceeds it by more than .03. The chosen
tree has 31 nodes, with at most four comparisons per score. This selection holdout
is not an independent final evaluation. The numbers recover an invented rule;
they are not delivery rates or calibrated relay-success probabilities.

For Phase 2 data, omit --demo and use its training_candidates.csv. Optional
`--candidate-features work/mesh_results/candidate_features.csv` enriches by
run/node/decision_id, replacing aggregate RSSI with candidate RSSI. Decision keys
must be unique and present. Candidates inherit the same weak eventual-delivery
label, not proof of causal success. Incomplete receiver captures bias zero labels.
Real/mixed provenance is never reported as synthetic.

The exporter validates exact feature order, bounded tree count/size and acyclic
trees. Output is plain Kotlin arrays with fingerprinted version/provenance, not
an executable pickle or an on-phone ML runtime. A missing runtime scorer provider
falls back; deleting generated Kotlin is a build error, not a disable switch.
After regenerating, update the matching golden fixture and run parity tests:

```sh
cp work/phase3_demo/model/relay_model_golden.csv app/src/test/resources/mesh/relay_model_golden.csv
./gradlew :app:testDebugUnitTest --tests '*RelayModelTest'
```

Use Copy-Item and gradlew.bat on Windows. Different data/dependency versions can
change the fingerprint. Keep real datasets and models local.

## Feature-order contract

| Index | Feature | Encoding |
| --- | --- | --- |
| 0 | rssi | candidate BLE RSSI, dBm; required at runtime |
| 1 | my_battery | forwarding phone cached battery percent |
| 2 | direct_neighbours | observed live BLE link count |
| 3 | network_size | existing active-peer count |
| 4 | ttl | TTL after normal decrement |
| 5 | hops_est | 7 minus TTL, intermediate-relay estimate |
| 6 | transport | ble=0, wifi_aware=1 |
| 7 | priority | normal=0, high=1, emergency=2 |
| 8 | copy_count | unknown without trustworthy local evidence |
| 9 | candidate_battery | unknown without compatible telemetry |
| 10 | connection_duration_ms | time since link creation, clamped to zero |
| 11 | previous_send_success | 0/1 if known, otherwise unknown |

Unknowns become -999. Kotlin accepts NaN as unknown; infinity or bad vector length
returns no score. Inputs round to float32 before comparisons, matching sklearn.
The golden CSV includes ordinary, missing and threshold-boundary vectors; JVM
parity tolerance is 1e-12. PeerManager RSSI has connection-tracker fallback. Battery
is sampled asynchronously; routing reads a cache, with no sensor/filesystem I/O.
No location, distance, movement, names, identities, addresses or content enter a
model/new CSV. Existing routing handles stay in memory only.

## Forwarding and fallback

1. Existing security/dedup, local-recipient, own-origin, TTL and relay-enable
   checks remain. TTL decreases once; route, signature, payload, recipient and
   timestamp are not rewritten. Initial originated broadcasts are unchanged.
2. FLOODING/RANDOM retain prior behavior. OPTIMIZED is opt-in debug-only. K defaults
   to 2; UI offers 1/2/3 and configuration clamps to 1-8. Successful scored selection
   sends to at most K distinct peers.
3. HIGH/EMERGENCY local metadata bypasses scoring and broadcasts even at low TTL.
   Expired packets/malformed routes remain rejected. Priority is a delegate seam;
   ordinary app traffic currently uses NORMAL. No SOS/priority wire flag is added
   until Phase 4. Encrypted content is not inspected for priority.
4. Signed source routes retain their intended next hop. Failed source sends use
   existing adaptive flooding, never a rewritten signed route.
5. Only route-free MESSAGE and NOISE_ENCRYPTED packets are scored. Control,
   fragment, file and voice traffic keeps existing behavior. Fragments cannot
   independently select inconsistent paths. Recording still gates Wi-Fi Aware.
6. Active-peer count <=3 uses flooding. Exclude self, origin and known ingress
   peer/link, collapse parallel links, ignore unmapped links. An already-connected
   final recipient is preferred over a ranked detour.
7. Evaluate all scores before sending. Missing scorer/RSSI/targets, null, NaN,
   infinity, out-of-range scores or exceptions use the old flooding policy,
   including its low-TTL/large-network probabilities. Fallback is not a delivery
   guarantee.
8. Any selected-send failure triggers fallback. Fallback/priority broadcasts may
   exceed K and create duplicate RX, handled by existing dedup. K bounds successful
   scored selection, not total radio traffic during recovery.

The optimizer does not replace BLE, Noise, source routing, dedup or the existing
store-and-forward mechanisms. Synthetic scoring can reduce real delivery; physical
experiments are required before claiming reliability or improvement.

## Evidence and comparison

Existing event/candidate CSV headers are unchanged. Successful scored forwarding
logs RELAY with outcome SCORED_TOP_K. Candidate priority follows local metadata.
The new relay_decisions_v3.csv is:

```text
timestamp_ms,message_id,relay_mode,outcome,score,selected_count,model_version
```

SCORED_TOP_K stores the maximum selected score and target count. Fallbacks record
their reason; declined adaptive fallback and RANDOM decisions get evidence too.
No target identity is serialized. I/O stays asynchronous/bounded; overflow/storage
failure can lose evidence without interrupting delivery. The export helper copies
the optional decisions file too. Release/watch adapters perform no experiment I/O.

```sh
python tools/mesh_analysis/analyze_runs.py work/phase3_demo/runs --demo --compare --out work/phase3_demo/comparison
python tools/mesh_analysis/charts.py work/phase3_demo/comparison/summary.csv --out work/phase3_demo/charts
```

comparison.csv includes all three modes and delivery, time, hops, TX and battery.
The capture demo only contains FLOODING/RANDOM, so OPTIMIZED remains unavailable
with blank metrics. No optimized performance is fabricated. Use --synthetic-input
for existing synthetic fixtures without regenerating; otherwise captures are
marked local_experiment_unverified. Outputs require real-device runs for final claims.

Repeat TEST_PLAN.md for all three modes with equal layouts/counts/windows, at
least five runs each. A three-phone chain usually tests tiny-network fallback;
ranking needs active-peer count >3 and multiple eligible next hops. Inspect local
SCORED_TOP_K rows, numeric score and selected_count<=K. Include failed-link,
unavailable-feature and control tests. Record no distance, location or movement.

```sh
python -m pytest tools/mesh_analysis -q
python -m unittest tools.coverage.test_check_changed_coverage tools.release_gate.test_release_gate
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug :app:compileReleaseKotlin :wear:compileDebugKotlin
```

See PHASE3_CHECKPOINT.md for exact verification and unverified work. No physical
device or private real capture was read. Stop after Phase 3.
