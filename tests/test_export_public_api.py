from datetime import date
import json
from pathlib import Path
import sys

import pytest


REPO_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO_ROOT / "scripts"))
from export_public_api import export_items, load_curated_opportunities, load_curated_announcements


def test_iefp_curated_offers_are_included_and_not_marked_confirmed():
    offers = load_curated_opportunities(
        REPO_ROOT / "data/curated_opportunities.json",
        today=date(2026, 12, 23),
    )
    assert len(offers) == 6
    assert {offer["id"] for offer in offers} == {
        "pt-iefp-1332142", "pt-iefp-1331419", "pt-iefp-1331748",
        "pt-iefp-1330915", "pt-iefp-1331199", "pt-iefp-1331843"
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
        today=date(2026, 12, 23),
    )
    assert len(items) == 7
    offer = next(item for item in items if item["id"] == "pt-iefp-1331843")
    assert offer["country"] == "Portugal"
    assert offer["last_verified_at"] == "2026-12-23"
    assert offer["review_due_at"] == "2026-12-24"
    assert offer.get("collected_at") is None
    assert offer.get("first_seen_at") is None
    program = next(item for item in items if item["id"] == "it-decreto-flussi-2027")
    assert program["publication_type"] == "PROGRAMME_GOUVERNEMENTAL"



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



def test_official_government_program_announcement_is_exported_as_non_job():
    announcements = load_curated_announcements(
        REPO_ROOT / "data/curated_announcements.json",
        today=date(2026, 12, 4),
    )
    assert len(announcements) == 1
    item = announcements[0]
    assert item["id"] == "it-decreto-flussi-2027"
    assert item["publication_type"] == "PROGRAMME_GOUVERNEMENTAL"
    assert item["category"] == "Programmes gouvernementaux"
    assert item["status"] == "OUVERT_AUX_EMPLOYEURS"
    assert item["deadline"] == "2026-12-07"
    assert "pas directement par les travailleurs" in item["summary"]


def test_public_export_includes_government_program_announcements(tmp_path: Path):
    items = export_items(
        tmp_path / "collection.sqlite3",
        REPO_ROOT / "data/curated_opportunities.json",
        today=date(2026, 12, 4),
        announcements_path=REPO_ROOT / "data/curated_announcements.json",
    )
    announcement = next(item for item in items if item["id"] == "it-decreto-flussi-2027")
    assert announcement["publication_type"] == "PROGRAMME_GOUVERNEMENTAL"
    assert announcement["source_reference_url"].startswith("https://www.interno.gov.it/")
    assert len(items) == 7


def test_official_announcement_rejects_untrusted_domain(tmp_path: Path):
    payload = json.loads(
        (REPO_ROOT / "data/curated_announcements.json").read_text(encoding="utf-8")
    )
    payload["items"][0]["url"] = "https://example.org/fake"
    path = tmp_path / "announcements.json"
    path.write_text(json.dumps(payload), encoding="utf-8")
    with pytest.raises(ValueError, match="URL d'annonce officielle"):
        load_curated_announcements(path)


def test_ircc_news_feed_excludes_unrelated_stale_and_duplicate_announcements():
    from datetime import date
    from export_public_api import _filter_public_feed_items

    items = [
        {
            "id": "new",
            "source_id": "ca_ircc_news_rss_fr",
            "title": "Le Canada renforce son système d’immigration",
            "published_at": "2026-11-20T10:00:00+00:00",
        },
        {
            "id": "old-duplicate",
            "source_id": "ca_ircc_news_rss_fr",
            "title": "Le Canada renforce son systeme d immigration",
            "published_at": "2026-10-20T10:00:00+00:00",
        },
        {
            "id": "irrelevant",
            "source_id": "ca_ircc_news_rss_fr",
            "title": "La ministre fera une annonce à Dieppe",
            "published_at": "2026-11-25T10:00:00+00:00",
        },
        {
            "id": "stale",
            "source_id": "ca_ircc_news_rss_fr",
            "title": "Le Canada annonce une nouvelle politique d’immigration",
            "published_at": "2026-06-01T10:00:00+00:00",
        },
        {
            "id": "other-source",
            "source_id": "it_min_lavoro_flussi",
            "title": "Decreto Flussi",
            "published_at": None,
        },
    ]
    result = _filter_public_feed_items(items, date(2026, 12, 4))
    assert {item["id"] for item in result} == {"new", "other-source"}


def test_public_export_includes_fodem_municipal_programme_and_dakar_locality(tmp_path: Path):
    from datetime import datetime, timezone
    from kamou_vision.collection.feed_connector import FeedCollection
    from kamou_vision.collection.feeds import FeedItem
    from kamou_vision.collection.store import CollectionStore

    db_path = tmp_path / "collection.sqlite3"
    items = (
        FeedItem(
            "sn_fodem_dakar",
            "DAK’PROMESS : Lancement du programme pour 500 coopératives",
            "https://fodem.sn/dakpromess-lancement/",
            "Programme municipal de Dakar pour les coopératives.",
            datetime(2026, 12, 20, 10, 0, tzinfo=timezone.utc),
            "dakpromess-1",
            "fodem-dakpromess-1",
        ),
        FeedItem(
            "sn_fodem_dakar",
            "Appel à candidatures clos : 589 dossiers reçus",
            "https://fodem.sn/incubasport/actualites/cloture-appel-candidatures-2026/",
            "Candidatures closes le 15 septembre 2026.",
            datetime(2026, 12, 18, 10, 0, tzinfo=timezone.utc),
            "incubasport-closed-1",
            "fodem-incubasport-closed-1",
        ),
    )
    collection = FeedCollection(
        "sn_fodem_dakar",
        "https://fodem.sn/feed/",
        True,
        datetime(2026, 12, 20, tzinfo=timezone.utc),
        200,
        "application/rss+xml",
        2,
        items,
    )
    with CollectionStore(db_path) as store:
        store.record(collection)

    exported = export_items(
        db_path,
        tmp_path / "no-curated-offers.json",
        today=date(2026, 12, 26),
        announcements_path=tmp_path / "no-announcements.json",
    )
    programme = next(item for item in exported if item["id"] == "sn_fodem_dakar:dakpromess-1")
    assert programme["publication_type"] == "PROGRAMME_MUNICIPAL"
    assert programme["country_code"] == "SN"
    assert programme["country"] == "Sénégal"
    assert programme["region"] == "Dakar"
    assert programme["city"] == "Dakar"
    assert programme["location"] == "Dakar, Sénégal"
    assert programme["source_name"].startswith("FODEM")
    assert programme["source_reference_url"] == "https://fodem.sn/"

    closed = next(item for item in exported if item["id"] == "sn_fodem_dakar:incubasport-closed-1")
    assert closed["publication_type"] == "PROGRAMME_MUNICIPAL"
    assert closed["status"] == "CLOTURE"


def test_raw_feed_items_expose_collection_date_not_a_fake_human_verification(tmp_path: Path):
    from kamou_vision.collection.store import CollectionStore

    db_path = tmp_path / "collection.sqlite3"
    with CollectionStore(db_path) as store:
        with store._connect() as db:
            db.execute(
                """INSERT INTO feed_items(
                    source_id,item_id,fingerprint,title,url,summary,published_at,
                    verification_status,first_seen_at,last_seen_at
                ) VALUES(?,?,?,?,?,?,?,?,?,?)""",
                (
                    "ca_ircc_news_rss_fr", "test-item", "test-fingerprint",
                    "Le Canada renforce son système d’immigration",
                    "https://www.canada.ca/fr/immigration-refugies-citoyennete/nouvelles/2026/11/test.html",
                    "Information de test", "2026-11-20T10:00:00+00:00",
                    "A_VERIFIER", "2026-12-04T12:00:00+00:00",
                    "2026-12-04T12:30:00+00:00",
                ),
            )
    result = export_items(
        db_path,
        tmp_path / "no-curated-offers.json",
        today=date(2026, 12, 4),
        announcements_path=tmp_path / "no-announcements.json",
    )
    item = next(row for row in result if row["id"].endswith(":test-item"))
    assert item["collected_at"] == "2026-12-04T12:30:00+00:00"
    assert item["last_verified_at"] is None
    assert item["published_at"] == "2026-11-20T10:00:00+00:00"

def test_ircc_policy_news_uses_immigration_category():
    from export_public_api import _publication_metadata

    metadata = _publication_metadata("ca_ircc_news_rss_fr")
    assert metadata["publication_type"] == "IMMIGRATION"
    assert metadata["category"] == "Immigration et visas"


def test_government_program_is_reflagged_after_published_deadline():
    from datetime import date
    from export_public_api import load_curated_announcements

    items = load_curated_announcements(
        REPO_ROOT / "data/curated_announcements.json",
        today=date(2026, 12, 8),
    )
    assert len(items) == 1
    assert items[0]["deadline"] == "2026-12-07"
    assert items[0]["status"] == "A_REVÉRIFIER"

def test_official_news_from_any_source_deduplicates_normalized_titles():
    from datetime import date
    from export_public_api import _filter_public_feed_items

    items = [
        {
            "id": "eures-copy-older",
            "source_id": "eu_eures_news",
            "title": "Support for cross-border job mobility",
            "published_at": "2026-11-01T10:00:00+00:00",
        },
        {
            "id": "eures-copy-newer",
            "source_id": "eu_eures_news",
            "title": "SUPPORT for cross-border job mobility!",
            "published_at": "2026-11-27T15:29:19+00:00",
        },
        {
            "id": "different-source",
            "source_id": "another_official_source",
            "title": "Support for cross-border job mobility",
            "published_at": "2026-11-27T15:29:19+00:00",
        },
    ]
    result = _filter_public_feed_items(items, date(2026, 12, 4))
    assert {item["id"] for item in result} == {"eures-copy-newer", "different-source"}


def test_eures_official_news_feed_keeps_only_recent_dated_items():
    from datetime import date
    from export_public_api import _filter_public_feed_items

    items = [
        {
            "id": "recent",
            "source_id": "eu_eures_news",
            "title": "EURES publishes new mobility information",
            "published_at": "2026-11-28T10:00:00+00:00",
        },
        {
            "id": "old",
            "source_id": "eu_eures_news",
            "title": "Old EURES announcement",
            "published_at": "2026-07-01T10:00:00+00:00",
        },
        {
            "id": "undated",
            "source_id": "eu_eures_news",
            "title": "EURES announcement without date",
            "published_at": None,
        },
        {
            "id": "future",
            "source_id": "eu_eures_news",
            "title": "Future EURES announcement",
            "published_at": "2026-12-20T10:00:00+00:00",
        },
        {
            "id": "unfiltered-source",
            "source_id": "pt_iefp_nonresident",
            "title": "IEFP offer",
            "published_at": None,
        },
    ]
    result = _filter_public_feed_items(items, date(2026, 12, 5))
    assert {item["id"] for item in result} == {"recent", "unfiltered-source"}



def test_public_api_exports_collected_employer_country_and_location(tmp_path: Path):
    from datetime import datetime, timezone
    from kamou_vision.collection.feed_connector import FeedCollection
    from kamou_vision.collection.feeds import FeedItem
    from kamou_vision.collection.store import CollectionStore

    db_path = tmp_path / "collection.sqlite3"
    feed_item = FeedItem(
        "se_arbetsformedlingen_jobsearch",
        "Murare",
        "https://arbetsformedlingen.se/platsbanken/annonser/31897162",
        "Employeur : Peab Sverige AB",
        datetime(2026, 12, 23, 11, 22, tzinfo=timezone.utc),
        "31897162",
        "sweden-31897162",
        employer="Peab Sverige AB",
        country="Suède",
        location="Umeå",
    )
    collection = FeedCollection(
        "se_arbetsformedlingen_jobsearch",
        "https://jobsearch.api.jobtechdev.se/search",
        True,
        datetime(2026, 12, 23, tzinfo=timezone.utc),
        200,
        "application/json",
        1,
        (feed_item,),
    )
    with CollectionStore(db_path) as store:
        store.record(collection)
    items = export_items(
        db_path,
        tmp_path / "no-curated-offers.json",
        today=date(2026, 12, 23),
        announcements_path=tmp_path / "no-announcements.json",
    )
    result = next(item for item in items if item["source_id"] == "se_arbetsformedlingen_jobsearch")
    assert result["publication_type"] == "EMPLOI"
    assert result["employer"] == "Peab Sverige AB"
    assert result["country"] == "Suède"
    assert result["location"] == "Umeå"
    assert result["status"] == "A_VERIFIER"
