# Phase 2 local mesh analysis

Phase 3 adds offline training/export and --compare. See
docs/PHASE3_OPTIMIZATION.md for the feature contract and fallback policy. Use
requirements-training.txt only for training; no ML dependency is added to Android.

The analyzer uses pandas plus Python's standard library. Matplotlib is used only
by the separate charts script; pytest is used only for tests. No dependency is
added to Android. Run commands from the repository root:

```sh
python -m pip install -r tools/mesh_analysis/requirements.txt
python tools/mesh_analysis/analyze_runs.py work/phase2_demo/runs --demo --out work/phase2_demo/results
python tools/mesh_analysis/charts.py work/phase2_demo/results/summary.csv --out work/phase2_demo/charts
python -m pytest tools/mesh_analysis -q
```

The demo generates ten deterministic synthetic runs: five FLOODING and five
RANDOM runs on a three-node chain. The synthetic values are examples, not a
simulation of Android radios or evidence of real delivery improvement. Outputs
carry a data_source column and charts explicitly say SYNTHETIC DEMO. Demo
generation overwrites its named synthetic fixtures; use a dedicated empty folder.

## Input layout

```text
runs/
  line3_FLOODING_run1/
    A/relay_events_v3.csv
    B/relay_events_v3.csv
    B/relay_candidates_v3.csv
    C/relay_events_v3.csv
  line3_RANDOM_run1/
    A/relay_events_v3.csv
    B/relay_events_v3.csv
    B/relay_candidates_v3.csv
    C/relay_events_v3.csv
```

Use neutral node aliases and layouts only. Never use names, identifiers, paths,
addresses, coordinates, distances or movement descriptions as run/node labels.
Run folders follow `<layout>_<MODE>_run<N>`, where MODE is FLOODING, RANDOM or
OPTIMIZED. All files in a run must contain the same mode as the folder. CSVs
must have the exact documented headers; unexpected fields are rejected.
Do not mix restarts, clock adjustments or modes within a run. Stop recording,
allow the asynchronous writer to drain, then force-stop before extraction.
There is no flush acknowledgement: compare counts and retain capture-loss caveats.

For real locally collected experiments, omit --demo:

```sh
python tools/mesh_analysis/analyze_runs.py work/mesh_runs --out work/mesh_results
```

The default delivery criterion is **RESCUE_DELIVERED**, so a public message
displayed on the relay cannot masquerade as delivery at the destination. Measure
short private texts to the rescue endpoint. `--delivery any` accepts the earliest
DELIVERED observation anywhere, which is useful for public propagation but is
not proof that every intended recipient received a broadcast.

## Output definitions

* messages.csv: one row per run and packet tag, originated flag, delivered flag,
  first qualifying delivery time and estimated hops, TX count, duplicate RX count.
* summary.csv: run and mode scopes, unique SENT denominator, delivery rate,
  mean/median time, mean hops, total TX, TX per delivered message, battery drop
  by neutral node alias and mean battery drop. Mode metrics pool all messages;
  per-run rows preserve layout differences. Orphan tags without SENT are retained
  in messages.csv; they add observed TX overhead but not denominator deliveries.
* battery_drop.csv: first minus last observed battery percentage per node/run,
  with sample count. Charging gives negative drop. Unknown/fewer than two samples
  stay blank. This is not a controlled energy measurement or idle-time estimate.
* training_candidates.csv: one row per forwarding decision (RELAY), not per peer.
  Features: rssi, my_battery, direct_neighbours, network_size, ttl, hops_est,
  transport, priority, copy_count. RSSI is the candidate mean when snapshots exist;
  Phase 1 fallback uses the event's RSSI. Split by run for any later model training.
* candidate_features.csv: original per-candidate features plus neutral node/run.
  `decision_id` joins to training_candidates.csv within run/node. Candidate index
  is valid only within that decision; it is not a persistent neighbour identity.
* analysis_notes.txt: provenance, denominator and interpretation limitations.

Duplicate RX = sum(max(RX count on each node - 1, 0)); first reception on two
different nodes is not a duplicate. TX = per-link BLE queue acceptance, not radio
acknowledgement. Hops = 7 minus observed TTL, i.e. intermediate-relay estimate.
Message tags correlate packet bytes, not necessarily a complete user message:
fragments and encrypted/control packets may have separate tags. Short texts and
established Noise sessions keep experiments interpretable. Clock synchronization
is required for time and temporal labels; missing/negative latency stays blank.

The label is 1 only if a qualifying delivery was observed **at or after** the
decision timestamp in that same run; otherwise 0. This is a weak observational
label, not causal attribution to a candidate. Missing receiver captures, unfinished
queues, RANDOM decisions that decline relaying and incomplete recording bias the
dataset. Only performed forwarding decisions are represented; there is no dataset
of suppressed decisions. Zero is interpretable as failure only with complete capture.
Do not train or claim an improved policy from the demo. Training is Phase 3.

## Candidate logger contract

relay_events_v3.csv stays unchanged. The new optional companion file is:

```text
timestamp_ms,message_id,decision_id,candidate_index,relay_mode,rssi,my_battery,direct_neighbours,network_size,ttl,hops_est,transport,priority,copy_count,candidate_battery,connection_duration_ms,previous_send_success
```

Each performed RELAY snapshots observed live BLE links, including an ingress
link if still connected. These are neighbour observations, not a list of selected
targets or proof that all links received the packet. direct_neighbours counts
observed links; parallel links may belong to the same peer. Candidate battery,
previous-send success and copy count are blank because the base app does not
provide trustworthy corresponding telemetry; no announcement changes are made.
my_battery is the writer's local sample (percent). Duration is elapsed wall-clock
time since link creation, clamped to zero after a backwards clock adjustment.
Wi-Fi Aware remains gated during recording. No persistent neighbour tokens,
identities, radio addresses, message content or prohibited sensor data are written.
Queue overflow and write failures can lose evidence without affecting transport.

Candidate capture is debug-only and uses the existing opt-in experiment switch.
Release/watch adapters remain inert. Candidate snapshots and RELAY rows share
the packet tag; a random decision token distinguishes repeated forwarding.
Missing companion files fall back to RELAY event features. A mismatch between
available decision counts and RELAY counts is rejected as incomplete capture.

See docs/TEST_PLAN.md for the physical experiment procedure and
docs/PHASE2_CHECKPOINT.md for actual verification results.
