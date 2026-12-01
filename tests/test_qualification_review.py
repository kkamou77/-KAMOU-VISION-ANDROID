from datetime import datetime, timezone
import pytest
from kamou_vision.qualification.review import qualify_review_queue

NOW = datetime(2026, 11, 27, 10, 0, tzinfo=timezone.utc)
BASE = {
    "source_id": "it_feed", "item_id": "offer-1", "title": "Muratore",
    "url": "https://jobboard.example/offers/1", "employer_name": "Impresa Edile Test SRL",
    "location": "Piacenza, Italie", "review_status": "PRET", "reviewed_by": "Analyste",
    "reviewed_at": "2026-11-27T09:00:00+01:00",
    "employer_source_url": "https://impresa.example/contatti",
    "employer_domain_candidate": "impresa.example",
}


def test_complete_manual_review_is_only_ready_for_next_research_stage():
    offer = qualify_review_queue({"schema_version": 1, "offers": [BASE]}, processed_at=NOW)["offers"][0]
    assert offer["qualification_decision"] == "PRETE_RECHERCHE_EMPLOYEUR"
    assert offer["official_domain"] is None
    assert offer["claims"]["non_eu_recruitment"] == "UNKNOWN"


def test_missing_audit_metadata_keeps_offer_pending():
    incomplete = {**BASE, "reviewed_by": "", "employer_source_url": "http://not-secure.example"}
    offer = qualify_review_queue({"schema_version": 1, "offers": [incomplete]}, processed_at=NOW)["offers"][0]
    assert offer["qualification_decision"] == "A_COMPLETER"
    assert "reviewed_by" in offer["qualification_reason"]


def test_rejection_requires_documented_reason():
    rows = [{**BASE, "review_status": "REJETE", "review_notes": ""},
            {**BASE, "review_status": "REJETE", "review_notes": "Annonce hors secteur"}]
    report = qualify_review_queue({"schema_version": 1, "offers": rows}, processed_at=NOW)
    assert [x["qualification_decision"] for x in report["offers"]] == ["A_COMPLETER", "REJETEE_PAR_REVISION"]


def test_invalid_queue_shape_is_refused():
    with pytest.raises(ValueError):
        qualify_review_queue({"schema_version": 2, "offers": []}, processed_at=NOW)


def test_naive_processing_datetime_is_refused():
    with pytest.raises(ValueError):
        qualify_review_queue({"schema_version": 1, "offers": []}, processed_at=datetime(2026, 11, 27))
