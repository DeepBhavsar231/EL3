"""Phase 3 offline training; no serialized executable pickle or on-phone ML library."""
import argparse
import hashlib
import json
from pathlib import Path

import numpy as np
import pandas as pd
from sklearn.ensemble import RandomForestClassifier
from sklearn.metrics import accuracy_score, f1_score
from sklearn.model_selection import GroupShuffleSplit
from sklearn.tree import DecisionTreeClassifier

FEATURE_ORDER = ["rssi", "my_battery", "direct_neighbours", "network_size", "ttl",
                 "hops_est", "transport", "priority", "copy_count", "candidate_battery",
                 "connection_duration_ms", "previous_send_success"]
MISSING = -999.0
SEED = 73


def encode(frame):
    encoded = frame.reindex(columns=FEATURE_ORDER).copy()
    for name, mapping in [("transport", {"ble": 0, "wifi_aware": 1}),
                          ("priority", {"normal": 0, "high": 1, "emergency": 2})]:
        if encoded[name].dropna().isin(mapping).all():
            encoded[name] = encoded[name].map(mapping)
        else:
            raise ValueError("Unsupported categorical feature")
    for name in FEATURE_ORDER:
        original = encoded[name].replace("", np.nan)
        values = pd.to_numeric(original, errors="coerce")
        if (original.notna() & values.isna()).any() or np.isinf(values).any():
            raise ValueError("Invalid numeric model feature")
        encoded[name] = values.fillna(MISSING)
    return encoded.to_numpy(dtype=np.float32)


def synthetic_training(path):
    """Invented link-quality rule with noise; not a physical-network simulation."""
    random = np.random.default_rng(SEED)
    rows = []
    for run in range(24):
        for index in range(80):
            rssi, battery = int(random.integers(-98, -35)), int(random.integers(5, 101))
            ttl, neighbours = int(random.integers(1, 8)), int(random.integers(1, 9))
            label = int(rssi > -76 and battery > 20 and ttl > 1 and neighbours > 1)
            if random.random() < .06:
                label = 1 - label
            rows.append(dict(run=f"synthetic{run}", rssi=rssi, my_battery=battery,
                             direct_neighbours=neighbours, network_size=int(random.integers(4, 31)),
                             ttl=ttl, hops_est=7-ttl, transport="ble", priority="normal",
                             copy_count=np.nan, candidate_battery=np.nan,
                             connection_duration_ms=int(random.integers(1000, 300000)),
                             previous_send_success=np.nan, label=label, data_source="synthetic"))
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    pd.DataFrame(rows).to_csv(path, index=False)


def export_tree(estimator):
    tree = estimator.tree_
    counts = tree.value[:, 0, :]
    positive = list(estimator.classes_).index(1)
    probabilities = counts[:, positive] / counts.sum(axis=1)
    return {"left": tree.children_left.tolist(), "right": tree.children_right.tolist(),
            "feature": tree.feature.tolist(), "threshold": tree.threshold.tolist(),
            "probability": probabilities.tolist()}


def predict_export(model, vectors):
    output = []
    for row in np.asarray(vectors, dtype=np.float32):
        row = np.where(np.isnan(row), MISSING, row)
        scores = []
        for tree in model["trees"]:
            node = 0
            while tree["left"][node] != -1:
                node = tree["left"][node] if float(row[tree["feature"][node]]) <= tree["threshold"][node] else tree["right"][node]
            scores.append(tree["probability"][node])
        output.append(sum(scores) / len(scores))
    return np.asarray(output)


def train(input_path, output, candidate_path=None):
    frame = pd.read_csv(input_path)
    if not {"run", "label", "data_source"}.issubset(frame.columns):
        raise ValueError("Dataset requires run, label and explicit data_source provenance")
    if not frame.data_source.isin(["synthetic", "local_experiment_unverified", "local_observational_unvalidated"]).all():
        raise ValueError("Unknown or missing dataset provenance")
    if frame.run.isna().any() or frame.run.nunique() < 3:
        raise ValueError("At least three distinct captured runs are required")
    if not frame.label.isin([0, 1]).all() or frame.label.nunique() != 2:
        raise ValueError("Both binary label classes are required")
    source = "synthetic" if frame.data_source.eq("synthetic").all() else "local_observational_unvalidated"
    if candidate_path:
        candidates = pd.read_csv(candidate_path)
        keys = ["run", "node", "decision_id"]
        if frame.duplicated(keys).any() or frame[keys].isna().any().any():
            raise ValueError("Candidate enrichment needs unique decision keys")
        # All candidates inherit the same weak outcome; this is not a causal label.
        fields = ["rssi", "candidate_battery", "connection_duration_ms", "previous_send_success"]
        selected = candidates[candidates.candidate_index.notna()]
        frame = frame.drop(columns=fields, errors="ignore").merge(
            selected[keys + fields], on=keys, how="inner", validate="one_to_many")
        if frame.empty:
            raise ValueError("No matched candidate observations")
    x, y = encode(frame), frame.label.to_numpy(dtype=int)
    train_indices, test_indices = next(GroupShuffleSplit(n_splits=1, test_size=.25, random_state=SEED).split(x, y, frame.run))
    if set(y[train_indices]) != {0, 1} or set(y[test_indices]) != {0, 1}:
        raise ValueError("Run-group holdout needs both classes; collect more runs")
    train_groups, test_groups = set(frame.run.iloc[train_indices]), set(frame.run.iloc[test_indices])
    assert train_groups.isdisjoint(test_groups)
    models = {
        "decision_tree": DecisionTreeClassifier(max_depth=4, min_samples_leaf=8, random_state=SEED),
        "random_forest": RandomForestClassifier(n_estimators=24, max_depth=4, min_samples_leaf=8,
                                                random_state=SEED, n_jobs=1),
    }
    metrics = {}
    for name, estimator in models.items():
        estimator.fit(x[train_indices], y[train_indices])
        predictions = estimator.predict(x[test_indices])
        metrics[name] = {"accuracy": accuracy_score(y[test_indices], predictions),
                         "f1": f1_score(y[test_indices], predictions, zero_division=0),
                         "feature_importance": dict(zip(FEATURE_ORDER, estimator.feature_importances_.tolist()))}
    # Prefer the compact tree unless forest gains exceed a declared complexity margin.
    chosen = "random_forest" if metrics["random_forest"]["f1"] > metrics["decision_tree"]["f1"] + .03 else "decision_tree"
    estimator = models[chosen]
    trees = estimator.estimators_ if chosen == "random_forest" else [estimator]
    payload = dict(feature_order=FEATURE_ORDER, missing_value=MISSING,
                   encoding={"transport": {"ble": 0, "wifi_aware": 1},
                             "priority": {"normal": 0, "high": 1, "emergency": 2}},
                   data_source=source, chosen=chosen, trees=[export_tree(tree) for tree in trees])
    digest = hashlib.sha256(json.dumps(payload, sort_keys=True, allow_nan=False).encode()).hexdigest()[:12]
    payload["version"] = f"phase3-{source}-{digest}"
    expected = estimator.predict_proba(x[test_indices])[:, 1]
    if not np.allclose(predict_export(payload, x[test_indices]), expected, atol=1e-12, rtol=0):
        raise ValueError("Plain-array export differs from trained model")
    output = Path(output)
    output.mkdir(parents=True, exist_ok=True)
    (output / "relay_model.json").write_text(json.dumps(payload, indent=2, allow_nan=False), encoding="utf-8")
    report = dict(data_source=source, seed=SEED, chosen=chosen, metrics=metrics,
                  split="GroupShuffleSplit by run; 25 percent holdout", rows=len(frame),
                  train_rows=len(train_indices), test_rows=len(test_indices),
                  train_run_count=len(train_groups), test_run_count=len(test_groups),
                  groups_disjoint=train_groups.isdisjoint(test_groups),
                  selection="Forest only if holdout F1 exceeds tree by more than .03; selection set is not final validation",
                  limitations="Synthetic or weak observational labels; not causal candidate success. Real-device evaluation required.")
    (output / "training_report.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    # Include ordinary, missing and split-boundary vectors for JVM parity testing.
    vectors = list(x[test_indices[:24]]) + [np.full(len(FEATURE_ORDER), np.nan, dtype=np.float32)]
    for tree in payload["trees"][:1]:
        for feature, threshold in zip(tree["feature"], tree["threshold"]):
            if feature < 0:
                continue
            for value in [np.float32(threshold), np.nextafter(np.float32(threshold), np.float32(np.inf))]:
                row = x[test_indices[0]].copy()
                row[feature] = value
                vectors.append(row)
    vectors = np.asarray(vectors)
    golden = pd.DataFrame(vectors, columns=FEATURE_ORDER)
    golden["score"] = predict_export(payload, vectors)
    golden.to_csv(output / "relay_model_golden.csv", index=False, na_rep="NaN")
    return report


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dataset", type=Path)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--candidate-features", type=Path)
    parser.add_argument("--demo", action="store_true", help="Generate synthetic training rows at dataset path")
    args = parser.parse_args()
    if args.demo:
        synthetic_training(args.dataset)
    result = train(args.dataset, args.out, args.candidate_features)
    print(json.dumps({key: result[key] for key in ["data_source", "chosen", "train_run_count", "test_run_count"]}))
