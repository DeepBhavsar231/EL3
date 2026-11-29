# Phase 1 prototype checkpoint

This modifies the existing bitchat Android repository. Its license and attribution
remain unchanged. Phase 2 datasets, model training, optimized next-hop selection,
SOS flows, rebranding and release work are intentionally outside this checkpoint.
The supplied source did not contain the research v2 logger described in the prompt;
v3 is added here rather than migrated from a v2 file.

## Privacy and experiment scope

Use synthetic messages and controlled test phones only. No GPS, geohash, distance
estimates, accelerometer, movement, device names, contact information, peer IDs,
radio addresses or message content are written by the new CSV logger. The
literature report's suggestions to use distance or movement are not implemented.
Do not upload CSVs, raw build logs, radio traces or device evidence. Existing
upstream debug screens and logcat can contain identifying information; keep them
local and do not use them as exported research evidence.

Phone debug builds expose **Phase 1 experiments** in the existing debug sheet.
Logging starts OFF on each process start and is never enabled in release builds.
Release and watch builds use an inert adapter. The rescue flag is persisted only
in the phone debug app's private preferences. Relay mode is process-local and
defaults to FLOODING; choose the same mode on every phone before a run.

## Controls and forwarding behavior

- **Record BLE experiment** enables local CSV recording and stops Wi-Fi Aware.
  Aware startup/restart is gated while this switch is on, and UnifiedMeshService
  cannot select its service. Turning recording off allows Aware to resume only
  if its existing transport setting permits it. Leave BLE enabled throughout.
  Wait for previous Aware connections to close before starting synthetic traffic.
- **FLOODING** preserves the existing policy: after decrementing TTL, relay at
  TTL >= 4 or network size <= 10; otherwise use the existing probability tiers
  .85 / .70 / .55 / .40. Existing source routes still try their next hop first
  and fall back to this policy when unavailable.
- **RANDOM** makes one p=.5 decision for each otherwise eligible relay packet,
  including source-routed packets. Origin sends and local delivery are not
  sampled. TTL, address checks and upstream security/dedup still apply. Random
  rejection may deliberately interrupt a small chain. The policy and manager
  accept an injected seeded Kotlin Random for reproducible JVM tests; normal
  phone runs use Random.Default and are not reproducible from a recorded seed.
- **OPTIMIZED** is a flooding placeholder. The RelayScorer interface accepts
  TTL and network size only. Missing, throwing or low-valued scorers cannot
  suppress forwarding. There is no trained model or candidate selection yet.
- The existing packet-relay master switch now gates source-route forwarding too.

Wi-Fi Aware RX/TX/RELAY/DELIVERED instrumentation is **not implemented**. The
permitted BLE-only experiment switch is used instead. `wifi_aware` is reserved
in the CSV transport contract; this checkpoint's recorded rows all say `ble`.
Do not claim measured dual-transport coverage from these files.

## Rescue destinations and packet compatibility

The rescue toggle adds bit 11 (`0x0800`) to the existing little-endian
capability bitfield in IdentityAnnouncement TLV `0x05`. The base PRIVATE_MEDIA
capability remains set. With rescue on, the capability TLV ends in the literal
bytes `05 02 00 09`; with rescue off the original default remains unchanged.
No new packet type, recipient encoding, payload field or protocol version is
introduced. Older clients ignore unknown capability bits, and clients ignoring
the entire optional TLV can still read mandatory announcement fields. This is
an experimental local role assignment, not a claim of upstream bit allocation.
Coordinate its allocation before any broader interoperability rollout.

The role is included in BLE and MeshCore announcements and authenticated peer
state. Normal signature/key checks still govern learning peer capabilities.
The toggle sends a fresh BLE announcement; periodic announcements propagate it
to indirect peers. Existing peer state retains the capability bit. The role
does not establish trust, bypass encryption, grant permissions or intercept
messages addressed to another phone.

To send rescue-bound traffic in Phase 1, send an ordinary private message to
the peer designated as C. There is no automatic “nearest rescue” selection or
special rescue address. A successfully decrypted/admitted private message at C
is logged as DELIVERED with outcome RESCUE_DELIVERED. Public delivery and
private delivery at other phones use ACCEPTED. No new rescue-specific UI inbox
or SOS message format is added.

## CSV v3 contract

File: `relay_events_v3.csv` in the debug app's private files directory. Header
and order are also documented in RelayEventLogger KDoc:

```csv
timestamp_ms,event,message_id,rssi,battery,neighbours,network_size,ttl,hops,delivery_time_ms,outcome,transport,relay_mode,sender_timestamp_raw,message_priority
```

The new requested columns are transport, relay_mode, sender_timestamp_raw and
message_priority. All rows have 15 fields. Commas and CR/LF inside string cells
are replaced so a cell cannot inject extra rows or columns. Missing metrics are
empty cells, never fabricated zeroes.

| Field | Meaning |
| --- | --- |
| timestamp_ms | Local wall-clock observation time, captured before queueing |
| event | SENT, RX, RELAY, TX or DELIVERED |
| message_id | SHA-256 of packet type, sender timestamp and payload; excludes peer IDs, signatures, route and TTL |
| rssi | BLE ingress RSSI if known for the direct previous hop, in dBm; otherwise blank |
| battery | Local percentage sampled by the background writer; blank if unavailable |
| neighbours | Verified direct-neighbour count at raw BLE ingress; blank elsewhere |
| network_size | Active-peer count when supplied by ingress/relay; excludes the local phone |
| ttl | Packet TTL at the event |
| hops | Estimate max(0, 7 - TTL), not a measured path length |
| delivery_time_ms | Receiver time minus sender time on DELIVERED, subject to clock caveats below |
| outcome | ORIGINATED, OBSERVED, REASSEMBLED, QUEUED, FLOOD, SOURCE_ROUTE, ACCEPTED or RESCUE_DELIVERED |
| transport | ble in this experiment; wifi_aware reserved |
| relay_mode | FLOODING, RANDOM or OPTIMIZED at observation |
| sender_timestamp_raw | Original packet timestamp, unchanged and in milliseconds |
| message_priority | normal; no priority wire flag is added |

SENT is emitted at public/private text origination after packet construction,
before fragmentation/broadcast, including encrypted private text. Parent public
files, committed private media and live voice sends also receive SENT. Handshake,
ACK, read receipt and authenticated state packets do not generate user SENT rows.
An attempted private send without an established Noise session only triggers
the existing handshake behavior; it is not yet an originated message and does
not get a fabricated SENT row.

The writer suppresses repeated SENT for a private logical message ID within the
process, even if retried with fresh ciphertext. Public SENT is deduplicated by
packet tag. Repeated identical packets from one origin at the same millisecond
are already indistinguishable upstream. The anonymous tag also cannot separate
two origins using identical type/payload/timestamp values, because peer identity
is deliberately excluded. Tags are correlation aids, not authentication. Use
distinct synthetic text for every test message across all phones.

RX records physical ingress, including duplicate packets before security/dedup;
it does not prove signature validity or successful decryption. Reassembled parent
packets get RX/REASSEMBLED as well. RELAY describes an approved forward decision
after TTL decrement, not successful radio delivery. TX means one accepted
per-link BLE queue insertion, including directed and link-specific sends, not a
GATT acknowledgement. Queue callback retries do not generate extra TX rows.
Encrypted control packets can have RX/TX/RELAY rows without a user SENT row.

DELIVERED is emitted only after message parsing, verification/decryption and
IncomingMessageAdmission acceptance, and deduplicated by packet tag. It is local
application delivery, not an acknowledgement observed at the sender. Live voice
frames do not produce timeline DELIVERED events. Fragment tags differ from their
parent tag; do not merge them as if each were another complete user message.
Freshly encrypted retries have different packet tags; the once-only logical SENT
does not map every later attempt. Phase 1's demo uses short, single-attempt texts.

A bounded non-blocking channel feeds one background writer. No file operation
runs on a mesh send/receive callback. Queue pressure, process death or storage
failure can lose rows; forwarding continues. `Phase1Hooks.droppedEvents` counts
queue/adapter/write failures locally. Exactly-once SENT describes normal
in-process evidence generation, not durable transactional logging across crashes.
Do not treat an incomplete CSV as proof that the mesh dropped a message.

## Clock synchronization before every run

1. Before isolating the phones, manually synchronize all three to the same
   trusted time reference using the Android date/time settings. No app network
   time service, location source or sensor is used by this implementation.
2. Check the clocks side by side against that reference. Use a local synthetic
   run note for the estimated maximum mismatch; do not record device identities.
3. Isolate the phones and run the demo promptly, since clocks can drift. Check
   again afterward. Discard latency comparisons if drift exceeds the precision
   needed by the experiment. Repeat sync before comparing relay modes.

delivery_time_ms = receiver observation time - sender_timestamp_raw. A receiver
clock ahead overstates latency; one behind can understate latency even when the
result is positive. Future/overflowing sender timestamps leave latency blank.
Positive values are not proof of synchronization. Do not compare one-way latency
without measured clock-error bounds. Hop and delivery evidence do not require
assuming accurate one-way latency. Manual sync is the Phase 1 clock helper.

## Three-phone A -> B -> C demo (physical validation still required)

A/B/C are synthetic experiment labels, not device names or recorded identities.
Use only local synthetic text. Keep raw evidence local. Follow the existing Mesh
Lab runbook for device validation; never publish its raw artifacts.

1. Install the debug build on three controlled phones. Disable cellular and
   internet connectivity; enable Bluetooth. Leave the existing required Android
   Bluetooth permissions intact. Do not enable GPS/location collection.
2. Synchronize clocks as above. Open the debug sheet on every phone, enable BLE
   experiment recording, select FLOODING and ensure packet relay is enabled.
   Keep the experiment switch on until the run ends. Wait for Aware to stop.
3. Set rescue destination ON only on C. Allow announcements to propagate.
4. Arrange the radios so A can connect to B and B to C, while A and C have no
   direct radio link. Do not measure or record location, movement or distance.
   Confirm the A-C absence from local topology/connection state only. Do not
   export screenshots containing peer metadata.
5. Establish a private Noise session with C through the existing UI. Initial
   sends may initiate a handshake without producing a user message. Wait until
   encryption is ready before the measured private send.
6. From A send a unique public synthetic text, then a unique private synthetic
   text addressed to C. Verify public display at B/C and private display only at
   C. Keep every measured text short enough to avoid fragmentation.
7. Extract only the new CSV while the app is idle, using the local debug package
   and device placeholders below. Inspect locally for the expected evidence.
8. As a negative control, stop B's relay and repeat with new synthetic text.
   C should not receive it while A-C remains disconnected. Re-enable B relay.
9. Restart into a clean run for RANDOM, then OPTIMIZED. RANDOM can intentionally
   lose messages; OPTIMIZED should follow the same policy as FLOODING, without
   claiming any ML improvement. Do not change modes in the middle of a run.

```sh
adb -s <device-a> exec-out run-as <debug-package> cat files/relay_events_v3.csv > A.csv
adb -s <device-b> exec-out run-as <debug-package> cat files/relay_events_v3.csv > B.csv
adb -s <device-c> exec-out run-as <debug-package> cat files/relay_events_v3.csv > C.csv
```

For a clean run, force-stop the app before removing only this experiment file:

```sh
adb -s <device-a> shell am force-stop <debug-package>
adb -s <device-a> shell run-as <debug-package> rm -f files/relay_events_v3.csv
```

Repeat locally for B/C, relaunch, and re-enable recording. Do not clear identity,
conversation or security storage. The v3 file otherwise appends across launches;
one header is retained, but in-memory dedup starts fresh each process.

Expected evidence for each short single-attempt text:

| Phone | Expected rows sharing the packet tag |
| --- | --- |
| A | Exactly one SENT at TTL 7, followed by at least one TX if a link accepted it |
| B | RX at TTL 7, RELAY at TTL 6 and TX at TTL 6; public text may also be DELIVERED locally |
| C | RX at TTL 6 and DELIVERED at TTL 6, with hops estimate 1; private text outcome RESCUE_DELIVERED |

Two radio links A-B-C involve one intermediate forwarding node, hence the hops
estimate of 1 at C. Duplicates can add RX/TX rows. Public broadcasts can continue
relaying after local delivery; this is retained upstream behavior. Preserve the
out-of-range check and B-disabled negative control: rows alone do not prove
that a direct A-C path was impossible.

## Tests and verification

```sh
./gradlew :app:testDebugUnitTest
python -m unittest tools.coverage.test_check_changed_coverage tools.release_gate.test_release_gate
```

On Windows use `gradlew.bat` for the same Gradle task. The wrapper distribution
URL is made portable at the already-pinned version and checksum. No dependency
or applicationId change was introduced. Supply Android SDK configuration locally;
machine-specific local.properties, IDE metadata and caches are not deliverables.

See the accompanying checkpoint for the exact executed test results. Full Android
compilation, Compose UI integration, release/watch builds, real BLE delivery,
radio Aware teardown/restart and the three-phone demo must not be inferred from
standalone JVM results. Physical Mesh Lab validation remains a prerequisite for
claiming the radio behavior is proven. Stop here; no Phase 2 work is included.
