"""Binary-safe local export of only the approved debug experiment CSV files."""
import argparse
from pathlib import Path
import subprocess


def export(serial, package, output):
    output = Path(output)
    output.mkdir(parents=True, exist_ok=True)
    for name in ["relay_events_v3.csv", "relay_candidates_v3.csv", "relay_decisions_v3.csv"]:
        command = ["adb", "-s", serial, "exec-out", "run-as", package]
        exists = subprocess.run(command + ["test", "-f", f"files/{name}"], capture_output=True)
        if exists.returncode and name != "relay_events_v3.csv" and not exists.stderr:
            # test -f uses exit 1 for absence, but also verify run-as itself works.
            probe = subprocess.run(command + ["true"], capture_output=True)
            if probe.returncode == 0:
                continue
        if exists.returncode:
            raise RuntimeError("Experiment export failed; check local adb connection and debug package")
        result = subprocess.run(command + ["cat", f"files/{name}"], capture_output=True)
        if result.returncode:
            raise RuntimeError("Experiment file read failed")
        (output / name).write_bytes(result.stdout)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--package", required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    export(args.serial, args.package, args.out)
    print("Approved experiment CSVs exported locally.")
