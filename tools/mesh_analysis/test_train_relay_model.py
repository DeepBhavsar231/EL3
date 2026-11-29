import copy
import json

import numpy as np
import pandas as pd
import pytest

from tools.mesh_analysis.export_model_kotlin import export, validate
from tools.mesh_analysis.train_relay_model import encode, predict_export, synthetic_training, train, export_tree, FEATURE_ORDER


@pytest.fixture(scope="module")
def trained(tmp_path_factory):
    root = tmp_path_factory.mktemp("synthetic_model")
    dataset = root / "training_candidates.csv"
    synthetic_training(dataset)
    report = train(dataset, root / "model")
    model = json.loads((root / "model/relay_model.json").read_text())
    return root, dataset, report, model


def test_split_is_by_run_and_reports_both_models(trained):
    _, _, report, _ = trained
    assert report["groups_disjoint"]
    assert (report["train_run_count"], report["test_run_count"]) == (18, 6)
    assert report["train_rows"] + report["test_rows"] == 1920
    assert set(report["metrics"]) == {"decision_tree", "random_forest"}
    for metric in report["metrics"].values():
        assert 0 <= metric["accuracy"] <= 1
        assert 0 <= metric["f1"] <= 1
        assert set(metric["feature_importance"]) == set(FEATURE_ORDER)
    assert report["data_source"] == "synthetic"


def test_seeded_training_and_export_are_reproducible(trained):
    root, dataset, _, model = trained
    train(dataset, root / "second")
    assert model == json.loads((root / "second/relay_model.json").read_text())
    export(root / "model/relay_model.json", root / "RelayModel.kt")
    source = (root / "RelayModel.kt").read_text()
    assert "object RelayModel" in source
    assert model["version"] in source
    assert "sklearn" not in source.split("fun score")[0]


def test_golden_vectors_reproduce_export_and_include_missing(trained):
    root, _, _, model = trained
    golden = pd.read_csv(root / "model/relay_model_golden.csv")
    assert list(golden.columns) == FEATURE_ORDER + ["score"]
    values = golden[FEATURE_ORDER].to_numpy()
    assert np.isnan(values).any()
    assert np.allclose(predict_export(model, values), golden.score, atol=1e-12, rtol=0)


@pytest.mark.parametrize("mutation", ["cycle", "probability", "feature_order", "size"])
def test_corrupt_or_incompatible_models_are_rejected(trained, mutation):
    model = copy.deepcopy(trained[3])
    if mutation == "cycle":
        model["trees"][0]["left"][0] = 0
    elif mutation == "probability":
        model["trees"][0]["probability"][0] = float("nan")
    elif mutation == "feature_order":
        model["feature_order"] = list(reversed(model["feature_order"]))
    else:
        model["trees"] *= 25
    with pytest.raises(ValueError):
        validate(model)


def test_single_run_and_single_class_fail_explicitly(trained, tmp_path):
    frame = pd.read_csv(trained[1])
    for column, value, message in [("run", "synthetic", "three"), ("label", 0, "classes")]:
        invalid = frame.copy()
        invalid[column] = value
        path = tmp_path / "invalid.csv"
        invalid.to_csv(path, index=False)
        with pytest.raises(ValueError, match=message):
            train(path, tmp_path / "out")


def test_unknown_categories_and_infinite_features_are_rejected(trained):
    frame = pd.read_csv(trained[1]).iloc[:1].copy()
    frame["transport"] = "unsupported"
    with pytest.raises(ValueError):
        encode(frame)
    frame["transport"] = "ble"
    frame["rssi"] = np.inf
    with pytest.raises(ValueError):
        encode(frame)


def test_plain_forest_scores_match_sklearn(trained):
    from sklearn.ensemble import RandomForestClassifier
    frame = pd.read_csv(trained[1])
    x, y = encode(frame), frame.label.to_numpy()
    forest = RandomForestClassifier(n_estimators=3, max_depth=3, random_state=73).fit(x, y)
    model = dict(feature_order=FEATURE_ORDER, missing_value=-999.0,
                 trees=[export_tree(tree) for tree in forest.estimators_])
    validate(model)
    assert np.allclose(predict_export(model, x[:50]), forest.predict_proba(x[:50])[:, 1], atol=1e-12, rtol=0)
