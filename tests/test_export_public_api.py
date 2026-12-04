from datetime import date
import json
from pathlib import Path
import sys

import pytest


REPO_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO_ROOT / "scripts"))
from export_public_api import export_items, load_curated_opportunities


def test_iefp_curated_offers_are_included_and_not_marked_confirmed():
    offers = load_curated_opportunities(
        REPO_ROOT / "data/curated_opportunities.json",
        today=date(2026, 12, 3),
    )
    assert len(offers) == 7
    assert {offer["id"] for offer in offers} == {
        "pt-iefp-1329538", "pt-iefp-1329017", "pt-iefp-1329635",
        "pt-iefp-1330120", "pt-iefp-1330915", "pt-iefp-1331419",
        "pt-iefp-1330445"
    }
    assert all(offer["status"] == "A_VERIFIER" for offer in offers)
    assert all(offer["source_id"] == "pt_iefp_nonresident" for offer in offers)


def test_curated_offer_expires_into_revalidation_queue(tmp_path: Path):
    data = {
        "schema_version": 1,
        "items": [{
            "id": "pt-test-1",
            "title": "Pedreiro",
            "country": "Portugal",
            "location": "Porto",
            "url": "https://iefponline.iefp.pt/job/1",
            "summary": "Test",
            "source_id": "pt_iefp_nonresident",
            "last_verified_at": "2026-12-01",
            "review_due_at": "2026-12-02"
        }]
    }
    path = tmp_path / "curated.json"
    path.write_text(json.dumps(data), encoding="utf-8")
    result = load_curated_opportunities(path, today=date(2026, 12, 3))
    assert result[0]["status"] == "A_REVÉRIFIER"


def test_curated_offer_rejects_external_host(tmp_path: Path):
    data = {
        "schema_version": 1,
        "items": [{
            "id": "pt-test-1",
            "title": "Pedreiro",
            "country": "Portugal",
            "location": "Porto",
            "url": "https://example.org/job/1",
            "summary": "Test",
            "source_id": "pt_iefp_nonresident",
            "last_verified_at": "2026-12-01",
            "review_due_at": "2026-12-02"
        }]
    }
    path = tmp_path / "curated.json"
    path.write_text(json.dumps(data), encoding="utf-8")
    with pytest.raises(ValueError, match="URL d'offre"):
        load_curated_opportunities(path, today=date(2026, 12, 3))


def test_public_export_merges_curated_offers(tmp_path: Path):
    items = export_items(
        tmp_path / "collection.sqlite3",
        REPO_ROOT / "data/curated_opportunities.json",
        today=date(2026, 12, 3),
    )
    assert len(items) == 7
    assert items[0]["country"] == "Portugal"
    assert items[0]["last_verified_at"] == "2026-12-03"
    assert items[0]["review_due_at"] == "2026-12-04"



def test_curated_jobs_receive_publication_category_and_source_metadata():
    offers = load_curated_opportunities(
        REPO_ROOT / "data/curated_opportunities.json",
        today=date(2026, 12, 3),
    )
    assert all(item["publication_type"] == "EMPLOI" for item in offers)
    assert all(item["category"] == "Offres d'emploi" for item in offers)
    assert all(item["source_name"].startswith("IEFP Online") for item in offers)
    assert all(item["source_reference_url"].startswith("https://") for item in offers)


def test_government_news_source_is_classified_as_information_not_job():
    from export_public_api import _publication_metadata
    metadata = _publication_metadata("eu_eures_news")
    assert metadata["publication_type"] == "ACTUALITE_OFFICIELLE"
    assert metadata["category"] == "Actualités officielles"
    assert "EURES" in metadata["source_name"]


def test_eu_immigration_and_public_services_sources_have_distinct_categories():
    from export_public_api import _publication_metadata

    immigration = _publication_metadata("eu_immigration_portal_routes")
    assert immigration["publication_type"] == "IMMIGRATION"
    assert immigration["category"] == "Immigration et visas"

    employment = _publication_metadata("eu_public_employment_services_directory")
    assert employment["publication_type"] == "SERVICE_PUBLIC"
    assert employment["category"] == "Services publics de l'emploi"

    eures_jobs = _publication_metadata("eu_eures_jobs")
    assert eures_jobs["publication_type"] == "EMPLOI"
    assert eures_jobs["category"] == "Offres d'emploi"
