"""Draw local experiment charts; matplotlib is optional and never used on-device."""
import argparse
from pathlib import Path

import pandas as pd


def render(summary, output):
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    frame = pd.read_csv(summary)
    frame = frame[frame.scope.eq("mode")]
    if frame.empty:
        raise ValueError("No mode summaries")
    output = Path(output)
    output.mkdir(parents=True, exist_ok=True)
    source = "SYNTHETIC DEMO" if frame.data_source.eq("synthetic").all() else "Local experiment - device validation required"
    metrics = {"delivery_rate": "Delivery fraction", "mean_delivery_time_ms": "Mean delivery time (ms)",
               "mean_hops": "Mean intermediate hops (estimate)", "total_transmissions": "TX queue acceptances",
               "mean_battery_drop_pp": "Mean battery drop (percentage points)"}
    for metric, label in metrics.items():
        figure, axis = plt.subplots(figsize=(7, 4.8))
        values = pd.to_numeric(frame[metric], errors="coerce")
        bars = axis.bar(frame.relay_mode, values.fillna(0), color="#31688e")
        for bar, value in zip(bars, values):
            axis.annotate("unavailable" if pd.isna(value) else f"{value:.3g}",
                          (bar.get_x() + bar.get_width() / 2, bar.get_height()),
                          ha="center", va="bottom", fontsize=9)
        axis.set_ylabel(label)
        axis.set_title(source, fontsize=11)
        axis.spines[["top", "right"]].set_visible(False)
        figure.tight_layout()
        figure.savefig(output / f"{metric}.png", dpi=150)
        plt.close(figure)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("summary", type=Path)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    render(args.summary, args.out)
