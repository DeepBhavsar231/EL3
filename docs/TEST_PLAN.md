# Phase 2 device test plan

Use synthetic short private texts and neutral aliases A-E only. Do not collect
location, coordinates, geohashes, distance, movement, device names, addresses,
peer IDs, message content or personal data. No physical device has been read by
the automated Phase 2 checks. Raw evidence stays local.

## Layouts and repetitions

| Layout label | Required logical connections | Runs per mode |
| --- | --- | --- |
| line3 | A-B-C; no A-C link | At least 5 |
| line4 | A-B-C-D; no shortcut | At least 5 |
| line5 | A-B-C-D-E; no shortcut | At least 5 |
| triangle | A-B-C-A | At least 5 |
| star | A connected to B/C/D; spokes not mutually connected | At least 5 |
| cluster | Multiple permitted links among A-E | At least 5 |
| interrupted | Fixed three-node chain; disable B relay for a planned segment | At least 5 |

Repeat each layout in FLOODING and RANDOM. Alternate mode order across repeats
to reduce battery/order confounding. For Phase 3 also repeat OPTIMIZED under the
same controls. See PHASE3_OPTIMIZATION.md: tiny networks still flood, and
synthetic scores do not establish a better real-device baseline.

The original research brief suggests measured distances and a moving phone.
Those conflict with the repository's stronger privacy constraints. This plan
uses connection adjacency rather than distance and a fixed-device relay toggle
to exercise an interruption. No walking or movement collection is required.
The toggle is a routing-availability experiment, not a claim of mobility emulation.

## Before a run

1. Install the same Phase 2 debug APK on all participating phones. Enable BLE,
   packet relay and experiment recording; disable Wi-Fi Aware. Use no public
   relays or network services for measured messages. Verify mesh transport in CSV.
2. Manually synchronize clocks as in PHASE1_PROTOTYPE.md before going offline.
   Never change clocks during a run. Duration and label ordering depend on them.
3. Mark only the intended destination as rescue. Establish its private Noise
   session before the measured texts. Keep the texts short to avoid fragmentation.
4. Verify the intended connections locally; do not export UI screenshots with
   identifiers. Verify a line's negative control with B relaying disabled: the
   destination must not receive A's fresh text through an unintended shortcut.
5. Stop the app and remove only the two experiment CSVs from the previous run.
   Preserve identity, security keys and conversation storage. Relaunch and select
   one mode for the entire run. Retain a neutral operator note of planned sends,
   capture completeness and whether a radio shortcut was excluded.

## During and after a run

1. Use the same planned number and cadence of synthetic private texts per run
   (for example, 20 short texts at operator-controlled intervals). Keep the app
   awake under the same conditions. Do not record exact physical placement.
2. Allow the same bounded observation window after the last text in every mode.
   Record battery before/after using experiment samples only. The analyzer's
   battery percentage difference covers sampled events, not the full idle window.
3. Keep the app idle to allow buffered evidence to drain, then force-stop and
   extract both files from every phone. There is no flush acknowledgement; if
   counters do not reconcile, mark capture incomplete and repeat, without claiming
   a delivery failure from absent evidence.
4. Save each run as `<layout>_<MODE>_run<N>` with neutral node subfolders A-E.
   Extract fresh complete files each time. Never concatenate different runs.

## Local extraction

The logger uses private internal storage. Prefer debug `run-as`, which avoids
making telemetry broadly accessible. On a shell with byte-preserving redirection:

```sh
adb -s <device> exec-out run-as <debug-package> cat files/relay_events_v3.csv > work/mesh_runs/line3_FLOODING_run1/A/relay_events_v3.csv
adb -s <device> exec-out run-as <debug-package> cat files/relay_candidates_v3.csv > work/mesh_runs/line3_FLOODING_run1/A/relay_candidates_v3.csv
```

On Windows PowerShell, use the binary-safe helper (requires Python and adb):

```sh
python tools/mesh_analysis/export_csvs.py --serial <device> --package <debug-package> --out work/mesh_runs/line3_FLOODING_run1/A
```

A source-only phone may have no candidate file. This is expected. An actual
adb/permission/transport failure is reported as an export error, not an empty CSV.
Replace placeholders locally only; never commit device values or command output.

If an operator requires adb pull, stage only these experiment files into the
app's own external files directory while it is stopped (where Android permits):

```sh
adb -s <device> shell run-as <debug-package> mkdir -p /sdcard/Android/data/<debug-package>/files
adb -s <device> shell run-as <debug-package> cp files/relay_events_v3.csv /sdcard/Android/data/<debug-package>/files/relay_events_v3.csv
adb -s <device> pull /sdcard/Android/data/<debug-package>/files/relay_events_v3.csv work/mesh_runs/line3_FLOODING_run1/A/relay_events_v3.csv
```

Repeat for relay_candidates_v3.csv when present. Scoped-storage restrictions may
block this staging on some Android versions; use the run-as helper then. Remove
only staged experiment files after copying. No external-storage permission or
automatic export was added to the app.

## Acceptance evidence

Run analyze_runs.py and charts.py as described in tools/mesh_analysis/README.md.
Check one SENT per originated packet, intermediate RX/RELAY/TX, endpoint
RESCUE_DELIVERED, candidate rows for recorded forwarding, and expected loss in
the negative control. Confirm modes, message counts and node capture completeness.
Reconcile discrepancies before interpreting delivery rate. For the short A-B-C
case the intermediate-hop estimate at C is 1, not 2. Missing metrics remain unknown.
Five repeats establish a baseline dataset, not proof of disaster readiness or
statistical superiority. Keep synthetic demos separate from device results.
