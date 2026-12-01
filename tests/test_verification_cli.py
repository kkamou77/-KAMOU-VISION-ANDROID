import json
from datetime import datetime, timezone

import pytest

from kamou_vision.verification.cli import build_from_payload, main

NOW = datetime(2026, 11, 26, 14, 0, tzinfo=timezone.utc).isoformat()


def payload():
    return {
        "dossier_id": "it-employer-001",
        "company": {"name": "Impresa Test Srl", "country_code": "IT", "official_domain": "company.example"},
        "now": NOW,
        "evidence": [{
            "claim": "legal_existence", "source_url": "https://registry.gov.example/company/1",
            "grade": "officiel_gouvernement", "collected_at": NOW,
            "excerpt": "Entreprise inscrite au registre officiel", "http_status": 200,
            "content_type": "text/html"
        }]
    }


def test_cli_builder_outputs_nine_independent_claims():
    report = build_from_payload(payload())
    assert len(report["assessments"]) == 9
    assert report["overall_status"] == "A_CONFIRMER"
    assert report["assessments"][0]["status"] == "CONFIRMEE"


def test_cli_rejects_invalid_claim():
    data = payload()
    data["evidence"][0]["claim"] = "visa_magic"
    with pytest.raises(ValueError, match="Preuve #1 invalide"):
        build_from_payload(data)


def test_cli_writes_json_report(tmp_path):
    input_path = tmp_path / "input.json"
    output_path = tmp_path / "reports" / "company.json"
    input_path.write_text(json.dumps(payload()), encoding="utf-8")
    assert main(["--input", str(input_path), "--output", str(output_path)]) == 0
    result = json.loads(output_path.read_text(encoding="utf-8"))
    assert result["company"]["name"] == "Impresa Test Srl"
    assert len(result["assessments"]) == 9
