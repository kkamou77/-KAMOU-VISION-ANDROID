import json
from dataclasses import replace
from pathlib import Path
import pytest
from kamou_vision.collection.source_registry import (
    ALL_REGISTRY, ITALY_REGISTRY, PORTUGAL_REGISTRY, SPAIN_REGISTRY, RegistryEntry, complete_registry, export_registry, registry_report, validate_registry,
)


def test_italy_registry_contains_six_documented_sources_and_keeps_collection_off():
    assert len(ITALY_REGISTRY) == 6
    assert validate_registry() == ()
    report = registry_report()
    assert report["collection_globally_enabled"] is False
    assert report["enabled_count"] == 0
    assert all(not source["collection_enabled"] for source in report["sources"])


def test_duplicate_source_ids_are_rejected():
    entries = (ITALY_REGISTRY[0], ITALY_REGISTRY[0])
    assert "Identifiant dupliqué: it_registro_imprese" in validate_registry(entries)


def test_enabled_source_is_rejected_without_documentary_validation():
    enabled = replace(ITALY_REGISTRY[0], collection_enabled=True, documentary_status="A_REVERIFIER", feed_url="https://www.registroimprese.it/feed.xml")
    assert any("sans référence documentaire vérifiée" in error for error in validate_registry((enabled,)))


def test_reference_must_match_official_domain():
    with pytest.raises(ValueError, match="domaine officiel"):
        replace(ITALY_REGISTRY[0], reference_url="https://example.org/fake")


def test_export_is_valid_json_and_atomic(tmp_path: Path):
    target = export_registry(tmp_path / "sources.json")
    data = json.loads(target.read_text(encoding="utf-8"))
    assert data["validated_count"] == 6
    assert data["enabled_count"] == 0
    assert not (tmp_path / "sources.json.tmp").exists()


def test_feed_must_be_https_and_on_official_domain():
    with pytest.raises(ValueError, match="HTTPS"):
        replace(ITALY_REGISTRY[0], feed_url="http://www.registroimprese.it/feed")
    with pytest.raises(ValueError, match="domaine officiel"):
        replace(ITALY_REGISTRY[0], feed_url="https://evil.example/feed")


def test_ministry_rss_endpoint_is_registered_as_candidate_but_not_enabled():
    ministry = next(item for item in ITALY_REGISTRY if item.source_id == "it_min_lavoro_flussi")
    assert ministry.feed_url is None
    assert ministry.collection_enabled is False
    report = registry_report()
    assert report["enabled_count"] == 0
    assert validate_registry() == ()



def test_spain_sepe_rss_categories_are_registered_but_disabled():
    assert len(SPAIN_REGISTRY) == 8
    assert all(item.collection_enabled is False for item in SPAIN_REGISTRY)
    assert all(item.publisher_reference_url == "https://sede.sepe.gob.es/portalSede/en/informacion/canales-RSS" for item in SPAIN_REGISTRY)
    assert all(item.feed_url.startswith(
        "https://bnde.sistemanacionalempleo.es/es/portaltrabaja/resources/rss/"
    ) for item in SPAIN_REGISTRY)
    assert len({item.source_id for item in ALL_REGISTRY}) == len(ALL_REGISTRY)


def test_portugal_iefp_portal_is_for_nonresident_third_country_candidates():
    assert len(PORTUGAL_REGISTRY) == 1
    source = PORTUGAL_REGISTRY[0]
    assert source.source_id == "pt_iefp_nonresident"
    assert source.reference_url == "https://iefponline.iefp.pt/IEFP/ofertas/emprego/recrutamento-internacional/estados-terceiros.jsp"
    assert "senegal_candidate" in source.can_support
    assert source.collection_enabled is False
    assert source.feed_url is None


def test_multicountry_registry_enables_only_live_validated_sources():
    enabled = {item.source_id for item in ALL_REGISTRY if item.collection_enabled}
    assert enabled == {"eu_eures_news", "se_arbetsformedlingen_jobsearch", "sn_fodem_dakar"}
    assert len(ALL_REGISTRY) == 20
    assert validate_registry(ALL_REGISTRY) == ()



def test_eures_news_is_enabled_and_events_remain_disabled_information_feeds():
    from kamou_vision.collection.source_registry import EURES_NEWS_REGISTRY
    assert len(EURES_NEWS_REGISTRY) == 2
    news, events = EURES_NEWS_REGISTRY
    assert news.source_id == "eu_eures_news"
    assert "item_type_id=1445" in news.feed_url
    assert events.source_id == "eu_eures_events"
    assert "item_type_id=1446" in events.feed_url
    assert news.collection_enabled is True
    assert events.collection_enabled is False
    assert all(item.source_kind in {"government_news", "government_events"}
               for item in EURES_NEWS_REGISTRY)



def test_complete_registry_includes_eu_institutional_sources_without_duplicates():
    entries = complete_registry()
    ids = {item.source_id for item in entries}
    assert len(entries) == 35
    assert "eu_immigration_portal_routes" in ids
    assert "eu_seasonal_workers_rules" in ids
    assert "eu_eures_news" in ids
    assert "se_arbetsformedlingen_jobsearch" in ids
    assert "sn_dakar_city_municipality" in ids
    assert "sn_fodem_dakar" in ids
    assert "fr_service_public_work_authorisation" in ids
    assert "de_make_it_in_germany_work_visa" in ids
    assert "ie_dete_employment_permits" in ids
    assert "ca_ircc_work_in_canada" in ids
    assert "au_home_affairs_working_in_australia" in ids
    assert "nz_immigration_work_visas" in ids
    assert "uk_gov_skilled_worker_visa" in ids
    assert "sg_mom_work_passes" in ids
    assert "jp_mofa_work_long_term_stay" in ids
    assert "ca_ircc_news_rss" in ids
    assert "ca_ircc_news_rss_fr" in ids
    canada_news_fr = next(item for item in entries if item.source_id == "ca_ircc_news_rss_fr")
    assert canada_news_fr.feed_url.startswith("https://api.io.canada.ca/io-server/gc/news/fr/")
    assert canada_news_fr.collection_enabled is True
    canada_news = next(item for item in entries if item.source_id == "ca_ircc_news_rss")
    assert canada_news.source_kind == "government_news"
    assert canada_news.feed_url.startswith("https://api.io.canada.ca/")
    assert canada_news.collection_enabled is False
    assert len(ids) == len(entries)
    dakar = next(item for item in entries if item.source_id == "sn_dakar_city_municipality")
    assert dakar.collection_enabled is False
    assert dakar.feed_url is None
    assert "appel_a_candidatures" in dakar.can_support
    fodem = next(item for item in entries if item.source_id == "sn_fodem_dakar")
    assert fodem.collection_enabled is True
    assert fodem.feed_url == "https://fodem.sn/feed/"
    assert "financement_local" in fodem.can_support
    assert "search=yes" in fodem.access_policy
    assert "ai-train=no" in fodem.access_policy
    assert "use=reference" in fodem.access_policy
    assert {item.source_id for item in entries if item.collection_enabled} == {
        "eu_eures_news", "ca_ircc_news_rss_fr", "se_arbetsformedlingen_jobsearch", "sn_fodem_dakar"
    }
    sweden = next(item for item in entries if item.source_id == "se_arbetsformedlingen_jobsearch")
    assert sweden.collection_enabled is True
    assert sweden.feed_url == "https://jobsearch.api.jobtechdev.se/search"
    assert validate_registry(entries) == ()


def test_complete_registry_report_counts_only_the_four_validated_live_sources():
    report = registry_report(complete_registry())
    assert report["collection_globally_enabled"] is True
    assert report["enabled_count"] == 4
    assert report["registry_errors"] == []


def test_eures_news_is_activated_only_after_successful_live_feed_probe():
    from kamou_vision.collection.source_registry import EURES_NEWS_REGISTRY

    news, events = EURES_NEWS_REGISTRY
    assert news.collection_enabled is True
    assert news.feed_url == "https://ec.europa.eu/newsroom/eures/feed?item_type_id=1445&lang=en&orderby=item_date"
    assert news.source_kind == "government_news"
    assert events.collection_enabled is False
    assert validate_registry(EURES_NEWS_REGISTRY) == ()



def test_sweden_jobtech_api_is_enabled_only_after_live_probe_validation():
    source = next(item for item in complete_registry()
                  if item.source_id == "se_arbetsformedlingen_jobsearch")
    assert source.source_kind == "job_board_api"
    assert source.collection_enabled is True
    assert source.feed_url == "https://jobsearch.api.jobtechdev.se/search"
    assert "acceptation_des_candidats_hors_ue" in source.cannot_support
    assert validate_registry((source,)) == ()
