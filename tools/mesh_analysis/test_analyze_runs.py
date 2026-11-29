import pandas as pd
import pytest

from tools.mesh_analysis.analyze_runs import analyze, demo, EVENT_COLUMNS


@pytest.fixture
def dataset(tmp_path):
    runs, output = tmp_path / "runs", tmp_path / "results"
    demo(runs)
    return runs, output


def test_metrics_and_run_isolation(dataset):
    runs, output = dataset
    summary = analyze(runs, output, synthetic=True)
    modes = summary[summary.scope.eq("mode")].set_index("relay_mode")
    assert modes.loc["FLOODING", "sent_messages"] == 20
    assert modes.loc["FLOODING", "delivery_rate"] == 1
    assert modes.loc["RANDOM", "delivery_rate"] == .5
    assert modes.loc["FLOODING", "mean_delivery_time_ms"] == 21
    assert modes.loc["FLOODING", "mean_hops"] == 1
    assert modes.loc["FLOODING", "total_transmissions"] == 40
    assert modes.loc["FLOODING", "duplicate_rx_count"] == 20
    assert modes.loc["RANDOM", "transmissions_per_delivered"] == 3.5
    battery = pd.read_csv(output / "battery_drop.csv")
    assert battery[battery.relay_mode.eq("FLOODING")].battery_drop_pp.eq(3).all()
    training = pd.read_csv(output / "training_candidates.csv")
    candidates = pd.read_csv(output / "candidate_features.csv")
    assert len(training) == 35  # one decision, not two candidate rows
    assert len(candidates) == 70
    assert set(training.label) == {0, 1}
    assert training.rssi.eq(-60.5).all()
    assert training.data_source.eq("synthetic").all()
    assert training.copy_count.isna().all()


def test_lost_delivery_does_not_leak_across_runs(dataset):
    runs, output = dataset
    path = runs / "line3_FLOODING_run1" / "C" / "relay_events_v3.csv"
    frame = pd.read_csv(path)
    frame = frame[~(frame.message_id.eq("synthetic-0") & frame.event.eq("DELIVERED"))]
    frame.to_csv(path, index=False)
    analyze(runs, output, synthetic=True)
    training = pd.read_csv(output / "training_candidates.csv")
    selected = training[training.message_id.eq("synthetic-0") & training.relay_mode.eq("FLOODING")]
    assert selected[selected.run.eq("line3_FLOODING_run1")].label.tolist() == [0]
    assert selected[~selected.run.eq("line3_FLOODING_run1")].label.eq(1).all()


def test_delivery_before_decision_is_not_positive(dataset):
    runs, output = dataset
    path = runs / "line3_FLOODING_run1" / "C" / "relay_events_v3.csv"
    frame = pd.read_csv(path)
    frame.loc[frame.event.eq("DELIVERED"), "timestamp_ms"] -= 100
    frame.to_csv(path, index=False)
    analyze(runs, output)
    training = pd.read_csv(output / "training_candidates.csv")
    assert training[training.run.eq("line3_FLOODING_run1")].label.eq(0).all()


def test_phase1_files_work_without_candidate_companion(dataset):
    runs, output = dataset
    for path in runs.glob("*/*/relay_candidates_v3.csv"):
        path.unlink()
    analyze(runs, output)
    training = pd.read_csv(output / "training_candidates.csv")
    assert len(training) == 35
    assert training.copy_count.isna().all()


def test_rescue_criterion_excludes_public_receiver_delivery(dataset):
    runs, output = dataset
    for path in runs.glob("*/*/relay_events_v3.csv"):
        frame = pd.read_csv(path)
        frame.loc[frame.event.eq("DELIVERED"), "outcome"] = "LOCAL_DELIVERY"
        frame.to_csv(path, index=False)
    summary = analyze(runs, output)
    assert summary.delivery_rate.eq(0).all()
    assert summary.transmissions_per_delivered.isna().all()
    assert analyze(runs, output, delivery="any").delivery_rate.max() == 1


def test_mixed_modes_rejected(dataset):
    runs, output = dataset
    path = runs / "line3_FLOODING_run1" / "A" / "relay_events_v3.csv"
    frame = pd.read_csv(path)
    frame.loc[0, "relay_mode"] = "RANDOM"
    frame.to_csv(path, index=False)
    with pytest.raises(ValueError, match="mode"):
        analyze(runs, output)


def test_schema_rejects_additional_private_fields(dataset):
    runs, output = dataset
    path = runs / "line3_FLOODING_run1" / "A" / "relay_events_v3.csv"
    frame = pd.read_csv(path)
    frame["unapproved_field"] = "synthetic"
    frame.to_csv(path, index=False)
    with pytest.raises(ValueError, match="header"):
        analyze(runs, output)


def test_duplicate_sent_rows_do_not_inflate_denominator(dataset):
    runs, output = dataset
    path = runs / "line3_FLOODING_run1" / "A" / "relay_events_v3.csv"
    frame = pd.read_csv(path)
    pd.concat([frame, frame[frame.event.eq("SENT")]]).to_csv(path, index=False)
    summary = analyze(runs, output)
    assert summary[summary.run.eq("line3_FLOODING_run1")].sent_messages.iloc[0] == 4


def test_empty_run_has_no_invented_delivery_rate(dataset):
    runs, output = dataset
    for path in (runs / "line3_FLOODING_run1").glob("*/relay_events_v3.csv"):
        pd.DataFrame(columns=EVENT_COLUMNS).to_csv(path, index=False)
    for path in (runs / "line3_FLOODING_run1").glob("*/relay_candidates_v3.csv"):
        path.unlink()
    summary = analyze(runs, output)
    # Empty captures are not evidence for a zero delivery rate and need no summary row.
    assert not summary.run.eq("line3_FLOODING_run1").any()


def test_negative_latency_is_unknown(dataset):
    runs, output = dataset
    path = runs / "line3_FLOODING_run1" / "C" / "relay_events_v3.csv"
    frame = pd.read_csv(path)
    frame.loc[frame.event.eq("DELIVERED"), "delivery_time_ms"] = -5
    frame.to_csv(path, index=False)
    summary = analyze(runs, output)
    assert summary[summary.run.eq("line3_FLOODING_run1")].mean_delivery_time_ms.isna().all()


def test_partial_candidate_capture_is_rejected(dataset):
    runs, output = dataset
    path = runs / "line3_FLOODING_run1" / "B" / "relay_events_v3.csv"
    frame = pd.read_csv(path)
    pd.concat([frame, frame[frame.event.eq("RELAY")].iloc[:1]]).to_csv(path, index=False)
    with pytest.raises(ValueError, match="Incomplete"):
        analyze(runs, output)


def test_comparison_preserves_absent_optimized_as_unknown(dataset):
    runs, output = dataset
    analyze(runs, output, synthetic=True, compare=True)
    comparison = pd.read_csv(output / "comparison.csv").set_index("relay_mode")
    assert list(comparison.index) == ["FLOODING", "RANDOM", "OPTIMIZED"]
    assert not comparison.loc["OPTIMIZED", "available"]
    assert pd.isna(comparison.loc["OPTIMIZED", "delivery_rate"])
    assert comparison.data_source.eq("synthetic").all()
