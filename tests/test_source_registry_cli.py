import json
from kamou_vision.collection.source_registry_cli import main


def test_cli_exports_complete_multicountry_registry_by_default(tmp_path, monkeypatch):
    target = tmp_path / "registry.json"
    monkeypatch.setattr("sys.argv", ["kamou-sources", "--output", str(target)])
    assert main() == 0
    data = json.loads(target.read_text(encoding="utf-8"))
    assert data["validated_count"] == 15
    assert data["enabled_count"] == 0


def test_cli_can_export_italian_registry(tmp_path, monkeypatch):
    target = tmp_path / "italy.json"
    monkeypatch.setattr("sys.argv", ["kamou-sources", "--scope", "italy", "--output", str(target)])
    assert main() == 0
    data = json.loads(target.read_text(encoding="utf-8"))
    assert data["validated_count"] == 6
