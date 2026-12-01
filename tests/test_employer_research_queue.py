from datetime import datetime, timezone
import pytest
from kamou_vision.employer_research.queue import build_employer_research_queue

NOW = datetime(2026, 11, 27, 8, 30, tzinfo=timezone.utc)
BASE = {
    "qualification_decision": "PRETE_RECHERCHE_EMPLOYEUR", "employer_name": "Impresa Edile Étoile SRL",
    "source_id": "it_feed", "item_id": "a1", "title": "Muratore", "location": "Piacenza, Italie",
    "url": "https://jobs.example/1", "employer_source_url": "https://impresa.example/contatti",
    "employer_domain_candidate": "impresa.example", "reviewed_by": "Relecteur",
    "reviewed_at": "2026-11-27T09:00:00+01:00",
}

def test_groups_only_ready_offers_and_keeps_claims_unknown():
    report = build_employer_research_queue({"schema_version": 1, "offers": [BASE, {**BASE, "item_id": "a2", "title": "Carpentiere"}, {**BASE, "item_id": "a3", "qualification_decision": "A_COMPLETER"}]}, generated_at=NOW)
    assert report["employer_count"] == 1 and report["ready_offer_count"] == 2
    employer = report["employers"][0]
    assert employer["official_domain"] is None
    assert employer["claims"]["non_eu_recruitment"] == "UNKNOWN"
    assert employer["offer_count"] == 2

def test_same_normalized_name_groups_without_claiming_legal_identity():
    report = build_employer_research_queue({"schema_version": 1, "offers": [BASE, {**BASE, "employer_name": "IMPRESA EDILE ETOILE s.r.l.", "item_id": "a2"}]}, generated_at=NOW)
    assert report["employer_count"] == 1
    assert "identité juridique" in " ".join(report["warnings"])

def test_invalid_candidate_domain_is_rejected():
    with pytest.raises(ValueError):
        build_employer_research_queue({"schema_version": 1, "offers": [{**BASE, "employer_domain_candidate": "https://evil.example/path"}]}, generated_at=NOW)

def test_bad_employer_source_url_is_rejected():
    with pytest.raises(ValueError):
        build_employer_research_queue({"schema_version": 1, "offers": [{**BASE, "employer_source_url": "http://impresa.example"}]}, generated_at=NOW)

def test_naive_timestamp_is_rejected():
    with pytest.raises(ValueError):
        build_employer_research_queue({"schema_version": 1, "offers": []}, generated_at=datetime(2026, 11, 27))

def test_research_plan_is_claim_specific_and_keeps_all_nine_claims_unknown():
    report = build_employer_research_queue({"schema_version": 1, "offers": [BASE]}, generated_at=NOW)
    employer = report["employers"][0]
    assert len(employer["claims"]) == 9
    assert set(employer["claims"].values()) == {"UNKNOWN"}
    steps = employer["research_plan"]
    assert [step["step"] for step in steps] == list(range(1, 8))
    assert "registroimprese.it" in steps[0]["source_url"]
    assert "code ATECO" in steps[1]["evidence_required"]
    assert steps[5]["claim"] == "non_eu_recruitment / senegal_candidate / employer_permit_support"
    assert steps[5]["source_url"] is None
    assert "quota disponible" in steps[6]["limitations"]


def test_research_plan_does_not_promote_candidate_domain_or_infer_visa():
    report = build_employer_research_queue({"schema_version": 1, "offers": [BASE]}, generated_at=NOW)
    employer = report["employers"][0]
    assert employer["official_domain"] is None
    assert employer["claims"]["official_domain"] == "UNKNOWN"
    assert employer["claims"]["employer_permit_support"] == "UNKNOWN"
    assert employer["identity_fields_to_collect"]
