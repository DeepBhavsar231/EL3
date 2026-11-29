"""Export a validated JSON tree/forest into pure Kotlin arrays (no ML runtime)."""
import argparse
import json
import math
from pathlib import Path


def validate(model):
    expected = ["rssi", "my_battery", "direct_neighbours", "network_size", "ttl", "hops_est",
                "transport", "priority", "copy_count", "candidate_battery", "connection_duration_ms", "previous_send_success"]
    if model["feature_order"] != expected or model["missing_value"] != -999.0:
        raise ValueError("Unsupported feature contract")
    if not model["trees"] or len(model["trees"]) > 24:
        raise ValueError("Unsupported model size")
    for tree in model["trees"]:
        count = len(tree["left"])
        if not 0 < count <= 31 or any(len(tree[key]) != count for key in ["right", "feature", "threshold", "probability"]):
            raise ValueError("Invalid tree arrays")
        seen = set()
        def visit(node):
            if not 0 <= node < count or node in seen:
                raise ValueError("Invalid or cyclic tree")
            seen.add(node)
            if not math.isfinite(tree["probability"][node]) or not 0 <= tree["probability"][node] <= 1:
                raise ValueError("Invalid probability")
            if tree["left"][node] == -1:
                if tree["right"][node] != -1:
                    raise ValueError("Invalid leaf")
                return
            if not 0 <= tree["feature"][node] < 12 or not math.isfinite(tree["threshold"][node]):
                raise ValueError("Invalid split")
            visit(tree["left"][node])
            visit(tree["right"][node])
        visit(0)
        if len(seen) != count:
            raise ValueError("Unreachable tree nodes")


def export(model_path, target):
    model = json.loads(Path(model_path).read_text(encoding="utf-8"))
    validate(model)
    # Quote metadata; never interpolate untrusted text as Kotlin code/comments.
    quote = lambda value: json.dumps(value).replace("$", "${'$'}")
    parts = ["package com.bitchat.android.mesh\n\n",
             "/** Generated local model. Feature order is a versioned contract; demo scores are synthetic. */\n",
             "object RelayModel {\n",
             f"    const val VERSION = {quote(model['version'])}\n",
             f"    const val DATA_SOURCE = {quote(model['data_source'])}\n",
             "    val featureOrder: List<String> = listOf(" + ", ".join(quote(f) for f in model["feature_order"]) + ")\n",
             "    private data class Tree(val left: IntArray, val right: IntArray, val feature: IntArray, val threshold: DoubleArray, val probability: DoubleArray)\n",
             "    private val trees = arrayOf(\n"]
    for tree in model["trees"]:
        arrays = []
        for key in ["left", "right", "feature", "threshold", "probability"]:
            kind = "intArrayOf" if key in ["left", "right", "feature"] else "doubleArrayOf"
            arrays.append(kind + "(" + ", ".join(str(n) for n in tree[key]) + ")")
        parts.append("        Tree(" + ", ".join(arrays) + "),\n")
    parts.append("""    )

    fun score(features: DoubleArray): Double? {
        if (features.size != featureOrder.size || features.any { it.isInfinite() }) return null
        // sklearn tree inputs are float32, including values near a split threshold.
        val values = features.map { if (it.isNaN()) -999.0 else it.toFloat().toDouble() }
        if (values.any { !it.isFinite() }) return null
        var score = 0.0
        for (tree in trees) {
            var node = 0
            while (tree.left[node] != -1) {
                node = if (values[tree.feature[node]] <= tree.threshold[node]) tree.left[node] else tree.right[node]
            }
            score += tree.probability[node]
        }
        return score / trees.size
    }
}
""")
    target = Path(target)
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text("".join(parts), encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("model", type=Path)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    export(args.model, args.out)
