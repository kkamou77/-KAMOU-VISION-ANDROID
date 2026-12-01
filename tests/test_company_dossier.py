from datetime import datetime, timezone
import json
import pytest

from kamou_vision.domain.evidence import Claim, Evidence, EvidenceGrade, AssessmentStatus
from kamou_vision.dossiers.company import DossierBuilder, DossierValidationError

NOW = datetime(2026, 11, 26, 12, 0, tzinfo=timezone.utc)


def ev(claim=Claim.LEGAL_EXISTENCE, grade=EvidenceGrade.OFFICIAL_GOVERNMENT, **kwargs):
    return Evidence(
        claim=claim,
        source_url=kwargs.get("source_url", "https://registro.example.it/company/123"),
        grade=grade,
        collected_at=NOW,
        excerpt=kwargs.get("excerpt", "Extrait vérifiable du registre.") ,
        http_status=200,
        content_type="text/html",
        source_publisher="Registre officiel",
    )


def test_builder_creates_all_nine_separate_claim_assessments():
    dossier = DossierBuilder().build(
        dossier_id="it-company-001", company_name="Impresa Test Srl", country_code="IT",
        evidence=[ev()], official_domain="impresa.example.it", now=NOW,
    )
    assert len(dossier.report.assessments) == 9
    assert dossier.report.for_claim(Claim.LEGAL_EXISTENCE).status == AssessmentStatus.CONFIRMED
    assert dossier.report.for_claim(Claim.SENEGAL_CANDIDATE).status == AssessmentStatus.UNKNOWN


def test_serialization_preserves_claim_status_and_warning():
    dossier = DossierBuilder().build(
        dossier_id="it-company-002", company_name="Impresa Test Srl", country_code="IT",
        evidence=[ev()], now=NOW,
    )
    payload = json.loads(dossier.to_json())
    assert payload["assessments"][0]["status"] == "CONFIRMEE"
    assert "ne confirme pas les autres" in payload["warning"]


@pytest.mark.parametrize("kwargs", [
    {"dossier_id": "x"},
    {"company_name": "   "},
    {"country_code": "it"},
    {"country_code": "ITA"},
])
def test_invalid_dossier_fields_are_rejected(kwargs):
    values = dict(dossier_id="it-company-003", company_name="Test Srl", country_code="IT")
    values.update(kwargs)
    with pytest.raises(DossierValidationError):
        DossierBuilder().build(**values, now=NOW)


def test_official_domain_rejects_path_and_credentials():
    with pytest.raises(DossierValidationError):
        DossierBuilder().build(
            dossier_id="it-company-004", company_name="Test Srl", country_code="IT",
            official_domain="https://user:pass@example.it/path", now=NOW,
        )
