from datetime import datetime, timezone
import json
import pytest

from kamou_vision.employer_research.cards import CompanyCardError, build_company_cards, export_company_cards
from kamou_vision.employer_research.queue import build_employer_research_queue

NOW = datetime(2026, 11, 27, 10, 0, tzinfo=timezone.utc)
OFFER = {
    "qualification_decision": "PRETE_RECHERCHE_EMPLOYEUR", "employer_name": "Edilizia Prova SRL",
    "source_id": "source", "item_id": "offer-1", "title": "Muratore", "location": "Piacenza, Italie",
    "url": "https://jobs.example/offer-1", "employer_source_url": "https://edilizia.example/contact",
    "employer_domain_candidate": "edilizia.example", "reviewed_by": "reviewer",
    "reviewed_at": "2026-11-27T10:00:00+00:00",
}


def source_report():
    return build_employer_research_queue({"schema_version": 1, "offers": [OFFER]}, generated_at=NOW)


def test_company_card_has_legal_identity_placeholders_and_separate_unknowns():
    payload = build_company_cards(source_report(), generated_at=NOW)
    assert payload["card_count"] == 1
    card = payload["cards"][0]
    assert card["company"]["legal_name"] is None
    assert card["company"]["official_domain"] is None
    assert card["company"]["candidate_domains"] == ["edilizia.example"]
    assert set(card["claims"]) == {
        "legal_existence", "btp_activity", "active_offer", "official_employer_contact", "official_domain",
        "non_eu_recruitment", "senegal_candidate", "work_authorization", "employer_permit_support",
    }
    assert all(v["status"] == "UNKNOWN" and v["evidence"] == [] for v in card["claims"].values())
    assert set(card["employer_response"]) == {"non_eu_recruitment", "senegal_candidate", "employer_permit_support"}
    assert len(card["gaps"]) == 9


def test_card_export_is_valid_json_and_atomic(tmp_path):
    payload = build_company_cards(source_report(), generated_at=NOW)
    target = tmp_path / "cards.json"
    export_company_cards(payload, target)
    assert json.loads(target.read_text(encoding="utf-8")) == payload
    assert not (tmp_path / "cards.json.tmp").exists()


def test_invalid_claim_set_is_rejected():
    report = source_report()
    report["employers"][0]["claims"].pop("senegal_candidate")
    with pytest.raises(CompanyCardError, match="neuf affirmations"):
        build_company_cards(report, generated_at=NOW)


def test_official_domain_cannot_be_set_without_confirmation():
    report = source_report()
    report["employers"][0]["official_domain"] = "edilizia.example"
    with pytest.raises(CompanyCardError, match="official_domain CONFIRMED"):
        build_company_cards(report, generated_at=NOW)


def test_duplicate_research_ids_are_rejected():
    report = source_report()
    report["employers"].append(dict(report["employers"][0]))
    with pytest.raises(CompanyCardError, match="dupliqué"):
        build_company_cards(report, generated_at=NOW)
