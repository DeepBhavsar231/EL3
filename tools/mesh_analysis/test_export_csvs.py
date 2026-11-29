from types import SimpleNamespace

import pytest

from tools.mesh_analysis.export_csvs import export


def test_binary_safe_export_and_missing_candidate(monkeypatch, tmp_path):
    def run(command, capture_output):
        if command[-1].endswith("relay_candidates_v3.csv"):
            return SimpleNamespace(returncode=1, stdout=b"", stderr=b"")
        return SimpleNamespace(returncode=0, stdout=b"synthetic\r\n", stderr=b"")
    monkeypatch.setattr("tools.mesh_analysis.export_csvs.subprocess.run", run)
    export("synthetic-device", "synthetic.package", tmp_path)
    assert (tmp_path / "relay_events_v3.csv").read_bytes() == b"synthetic\r\n"
    assert not (tmp_path / "relay_candidates_v3.csv").exists()


def test_export_errors_do_not_echo_device_metadata(monkeypatch, tmp_path):
    monkeypatch.setattr("tools.mesh_analysis.export_csvs.subprocess.run", lambda *a, **k:
                        SimpleNamespace(returncode=1, stdout=b"", stderr=b"synthetic-private-detail"))
    with pytest.raises(RuntimeError) as error:
        export("synthetic-device", "synthetic.package", tmp_path)
    assert "synthetic-private-detail" not in str(error.value)


def test_candidate_permission_error_is_not_treated_as_absence(monkeypatch, tmp_path):
    def run(command, capture_output):
        if command[-1].endswith("relay_candidates_v3.csv"):
            return SimpleNamespace(returncode=1, stdout=b"", stderr=b"permission denied")
        return SimpleNamespace(returncode=0, stdout=b"", stderr=b"")
    monkeypatch.setattr("tools.mesh_analysis.export_csvs.subprocess.run", run)
    with pytest.raises(RuntimeError):
        export("synthetic-device", "synthetic.package", tmp_path)
