"""Local-only Phase 2 analysis. pandas is the sole analysis dependency."""
import argparse
import json
import re
from pathlib import Path

import pandas as pd

RUN = re.compile(r"(?P<layout>[a-zA-Z0-9-]+)_(?P<mode>FLOODING|RANDOM|OPTIMIZED)_run(?P<number>\d+)$")
EVENT_COLUMNS = "timestamp_ms,event,message_id,rssi,battery,neighbours,network_size,ttl,hops,delivery_time_ms,outcome,transport,relay_mode,sender_timestamp_raw,message_priority".split(",")
CANDIDATE_COLUMNS = "timestamp_ms,message_id,decision_id,candidate_index,relay_mode,rssi,my_battery,direct_neighbours,network_size,ttl,hops_est,transport,priority,copy_count,candidate_battery,connection_duration_ms,previous_send_success".split(",")
FEATURES = "rssi,my_battery,direct_neighbours,network_size,ttl,hops_est,transport,priority,copy_count".split(",")
NUMERIC = set(EVENT_COLUMNS + CANDIDATE_COLUMNS) - set("event,message_id,outcome,transport,relay_mode,message_priority,decision_id,priority".split(","))


def load_csv(path, columns, mode):
    frame = pd.read_csv(path, dtype=str, keep_default_na=False)
    if list(frame.columns) != columns:
        raise ValueError("CSV header does not match the documented v3 schema")
    if not frame.relay_mode.eq(mode).all():
        raise ValueError("Mixed modes or folder/CSV mode mismatch")
    if frame.message_id.eq("").any():
        raise ValueError("Missing message correlation tag")
    for column in set(columns) & NUMERIC:
        original = frame[column]
        frame[column] = pd.to_numeric(original.replace("", None), errors="coerce")
        if (original.ne("") & frame[column].isna()).any():
            raise ValueError("Non-numeric metric in CSV")
    if "delivery_time_ms" in frame:
        frame.loc[frame.delivery_time_ms.lt(0), "delivery_time_ms"] = float("nan")
    if frame.timestamp_ms.isna().any():
        raise ValueError("Missing observation timestamp")
    return frame


def read_run(folder, mode):
    """Node subfolders contain the two original filenames. Node names are never exported."""
    frames, candidates = [], []
    paths = sorted(folder.glob("*/relay_events_v3.csv"))
    if not paths:
        raise ValueError("Run needs node subfolders containing relay_events_v3.csv")
    for index, path in enumerate(paths, 1):
        node = f"node{index}"
        frame = load_csv(path, EVENT_COLUMNS, mode)
        if not frame.event.isin(["SENT", "RX", "RELAY", "TX", "DELIVERED"]).all():
            raise ValueError("Unknown event")
        frame["node"] = node
        frames.append(frame)
        candidate_path = path.with_name("relay_candidates_v3.csv")
        if candidate_path.exists():
            candidate = load_csv(candidate_path, CANDIDATE_COLUMNS, mode)
            candidate["node"] = node
            candidates.append(candidate)
    return pd.concat(frames, ignore_index=True), (
        pd.concat(candidates, ignore_index=True) if candidates else pd.DataFrame()
    )


def delivery_rows(events, delivery):
    rows = events[events.event.eq("DELIVERED")]
    return rows[rows.outcome.eq("RESCUE_DELIVERED")] if delivery == "rescue" else rows


def summarize(frame, scope, mode, run=""):
    sent = frame[frame.originated.eq(True)]
    delivered = sent[sent.delivered.eq(True)]
    transmissions = int(frame.tx_count.sum())
    return dict(scope=scope, run=run, relay_mode=mode, sent_messages=len(sent),
                delivered_messages=len(delivered), delivery_rate=len(delivered) / len(sent) if len(sent) else None,
                mean_delivery_time_ms=delivered.delivery_time_ms.mean(),
                median_delivery_time_ms=delivered.delivery_time_ms.median(),
                mean_hops=delivered.hops.mean(), total_transmissions=transmissions,
                transmissions_per_delivered=transmissions / len(delivered) if len(delivered) else None,
                duplicate_rx_count=int(frame.duplicate_rx_count.sum()))


def analyze_run(folder, match, delivery):
    mode, layout = match["mode"], match["layout"]
    events, candidates = read_run(folder, mode)
    rows, batteries = [], []
    for tag, group in events.groupby("message_id", sort=True):
        received = group[group.event.eq("RX")].groupby("node").size()
        delivered = delivery_rows(group, delivery).sort_values("timestamp_ms")
        first = delivered.iloc[0] if len(delivered) else None
        rows.append(dict(run=folder.name, layout=layout, relay_mode=mode, message_id=tag,
                         originated=group.event.eq("SENT").any(), delivered=first is not None,
                         delivery_time_ms=first.delivery_time_ms if first is not None else None,
                         hops=first.hops if first is not None else None,
                         tx_count=int(group.event.eq("TX").sum()),
                         duplicate_rx_count=int((received - 1).clip(lower=0).sum())))
    messages = pd.DataFrame(rows, columns=["run", "layout", "relay_mode", "message_id", "originated", "delivered", "delivery_time_ms", "hops", "tx_count", "duplicate_rx_count"])
    for node, group in events.groupby("node"):
        values = group.sort_values("timestamp_ms").battery.dropna()
        batteries.append(dict(run=folder.name, relay_mode=mode, node=node,
                              battery_drop_pp=float(values.iloc[0] - values.iloc[-1]) if len(values) >= 2 else None,
                              samples=len(values)))
    training = []
    if not candidates.empty:
        # Feature timestamp precedes eventual observation; never join between runs.
        for (node, decision_id), decision in candidates.groupby(["node", "decision_id"], sort=False):
            first = decision.iloc[0]
            if decision.message_id.nunique() != 1 or decision.timestamp_ms.nunique() != 1:
                raise ValueError("Inconsistent candidate decision")
            if decision.candidate_index.dropna().duplicated().any():
                raise ValueError("Duplicate candidate index within decision")
            relays = events[events.node.eq(node) & events.message_id.eq(first.message_id) & events.event.eq("RELAY")]
            if relays.empty:
                raise ValueError("Candidate decision lacks its RELAY event")
            delivered = delivery_rows(events[events.message_id.eq(first.message_id)], delivery)
            label = int(delivered.timestamp_ms.ge(first.timestamp_ms).any())
            # One row per decision; candidate details are kept separately below.
            item = {name: first[name] for name in FEATURES}
            item["rssi"] = decision.rssi.mean()  # aggregate, not candidate selection
            item.update(run=folder.name, layout=layout, relay_mode=mode, node=node,
                        message_id=first.message_id, decision_id=decision_id,
                        label=label, label_kind="eventual_observation_after_relay",
                        candidate_count=int(decision.candidate_index.notna().sum()))
            training.append(item)
        for (node, tag), group in candidates.groupby(["node", "message_id"]):
            relays = events[events.node.eq(node) & events.message_id.eq(tag) & events.event.eq("RELAY")]
            if group.decision_id.nunique() != len(relays):
                raise ValueError("Incomplete candidate/RELAY capture")
    # Phase 1 and mixed captures remain usable; absent companion data stays unknown.
    for _, relay in events[events.event.eq("RELAY")].iterrows():
        if not candidates.empty and (
            candidates.node.eq(relay.node) & candidates.message_id.eq(relay.message_id)
        ).any():
            continue
        delivered = delivery_rows(events[events.message_id.eq(relay.message_id)], delivery)
        training.append(dict(run=folder.name, layout=layout, relay_mode=mode, node=relay.node,
                             message_id=relay.message_id, decision_id="", rssi=relay.rssi,
                             my_battery=relay.battery, direct_neighbours=relay.neighbours,
                             network_size=relay.network_size, ttl=relay.ttl,
                             hops_est=relay.hops, transport=relay.transport, priority=relay.message_priority,
                             copy_count=None, label=int(delivered.timestamp_ms.ge(relay.timestamp_ms).any()),
                             label_kind="eventual_observation_after_relay", candidate_count=None))
    if not candidates.empty:
        candidates["run"] = folder.name
    return messages, pd.DataFrame(batteries), pd.DataFrame(training), candidates


def analyze(root, output, delivery="rescue", synthetic=False, compare=False):
    results = [analyze_run(folder, match, delivery) for folder in sorted(Path(root).iterdir())
               if folder.is_dir() and (match := RUN.fullmatch(folder.name))]
    if not results:
        raise ValueError("No folders matching <layout>_<MODE>_run<N>")
    output = Path(output)
    output.mkdir(parents=True, exist_ok=True)
    messages, batteries, training, candidates = [pd.concat([result[i] for result in results], ignore_index=True) for i in range(4)]
    summaries = []
    for (run, mode), group in messages.groupby(["run", "relay_mode"]):
        summary = summarize(group, "run", mode, run)
        drops = batteries[batteries.run.eq(run)]
        summary["battery_drop_by_node_pp"] = json.dumps({row.node: None if pd.isna(row.battery_drop_pp) else row.battery_drop_pp for row in drops.itertuples()}, sort_keys=True)
        summary["mean_battery_drop_pp"] = drops.battery_drop_pp.mean()
        summaries.append(summary)
    for mode, group in messages.groupby("relay_mode"):
        summary = summarize(group, "mode", mode)
        drops = batteries[batteries.relay_mode.eq(mode)]
        summary["mean_battery_drop_pp"] = drops.battery_drop_pp.mean()
        summary["battery_drop_by_node_pp"] = json.dumps({f"{row.run}/{row.node}": None if pd.isna(row.battery_drop_pp) else row.battery_drop_pp for row in drops.itertuples()}, sort_keys=True)
        summaries.append(summary)
    for name, frame in [("messages", messages), ("summary", pd.DataFrame(summaries)),
                        ("battery_drop", batteries), ("training_candidates", training),
                        ("candidate_features", candidates)]:
        if frame.empty and not len(frame.columns):
            frame = pd.DataFrame(columns=(CANDIDATE_COLUMNS + ["node", "run"]) if name == "candidate_features" else FEATURES + ["label"])
        frame["data_source"] = "synthetic" if synthetic else "local_experiment_unverified"
        frame.to_csv(output / f"{name}.csv", index=False)
    (output / "analysis_notes.txt").write_text(
        f"Source: {'SYNTHETIC DEMO' if synthetic else 'local experiment; completeness unverified'}\n"
        f"Delivery criterion: {delivery}. Denominator: unique SENT packet tags, not fragments reassembled into text.\n"
        "Labels indicate observation after forwarding, never causal candidate success. Zero requires complete capture.\n"
        "Missing metrics remain blank; delivery time requires synchronized clocks. Negative latency is excluded.\n"
        "TX counts queue acceptance, not acknowledged radio sends. Battery drop is percentage points, not energy.\n"
        "Mode aggregates pool messages across runs; different layouts should also be inspected per run.\n"
        "No claim of model improvement or real-device validation is supported by synthetic data.\n", encoding="utf-8")
    summary_frame = pd.DataFrame(summaries)
    if compare:
        comparison = summary_frame[summary_frame.scope.eq("mode")].set_index("relay_mode")
        comparison = comparison.reindex(["FLOODING", "RANDOM", "OPTIMIZED"])
        comparison["available"] = comparison.sent_messages.notna()
        comparison["data_source"] = "synthetic" if synthetic else "local_experiment_unverified"
        comparison["validation_note"] = "Real-device runs required; missing modes are not zero performance"
        comparison.reset_index().to_csv(output / "comparison.csv", index=False)
    return summary_frame


def demo(root):
    """Fixed synthetic three-node fixture; deliberately contains delivery loss and duplicates."""
    root = Path(root)
    for mode in ["FLOODING", "RANDOM"]:
        for run in range(1, 6):
            folder = root / f"line3_{mode}_run{run}"
            for node in ["A", "B", "C"]:
                target = folder / node
                target.mkdir(parents=True, exist_ok=True)
                rows, candidates = [], []
                for number in range(4):
                    tag = f"synthetic-{number}"
                    start = 100000 + number * 1000
                    events = {"A": [("SENT", 0, 7), ("TX", 1, 7)],
                              "B": [("RX", 10, 7), ("RELAY", 11, 6), ("TX", 12, 6), ("RX", 13, 7)],
                              "C": [("RX", 20, 6), ("DELIVERED", 21, 6)]}[node]
                    if mode == "RANDOM" and number % 2:
                        if node == "C":
                            events = []
                        elif node == "B" and number == 1:
                            events = events[:1]
                    for event, offset, ttl in events:
                        rows.append([start + offset, event, tag, -60, 90 - number, 2, 3, ttl,
                                     7 - ttl, offset if event == "DELIVERED" else "",
                                     "RESCUE_DELIVERED" if event == "DELIVERED" else "OBSERVED",
                                     "ble", mode, start, "normal"])
                        if event == "RELAY":
                            for index in range(2):
                                candidates.append([start + offset, tag, f"synthetic-decision-{number}", index,
                                                   mode, -60 - index, 90 - number, 2, 3, ttl, 7 - ttl,
                                                   "ble", "normal", "", "", 1000, ""])
                pd.DataFrame(rows, columns=EVENT_COLUMNS).to_csv(target / "relay_events_v3.csv", index=False)
                if candidates:
                    pd.DataFrame(candidates, columns=CANDIDATE_COLUMNS).to_csv(target / "relay_candidates_v3.csv", index=False)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("runs", type=Path)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--delivery", choices=["rescue", "any"], default="rescue")
    parser.add_argument("--demo", action="store_true")
    parser.add_argument("--compare", action="store_true", help="Compare all three modes; absent modes stay unknown")
    parser.add_argument("--synthetic-input", action="store_true", help="Explicitly mark existing synthetic fixtures")
    args = parser.parse_args()
    if args.demo:
        demo(args.runs)
    analyze(args.runs, args.out, args.delivery, args.demo or args.synthetic_input, args.compare)
    print("Analysis complete; results are local. Read analysis_notes.txt before interpreting them.")


if __name__ == "__main__":
    main()
