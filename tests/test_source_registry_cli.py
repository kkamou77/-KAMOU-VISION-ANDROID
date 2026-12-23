import json
from kamou_vision.collection.source_registry_cli import main


def test_cli_exports_complete_multicountry_registry_by_default(tmp_path, monkeypatch):
    target = tmp_path / "registry.json"
    monkeypatch.setattr("sys.argv", ["kamou-sources", "--output", str(target)])
    assert main() == 0
    data = json.loads(target.read_text(encoding="utf-8"))
    assert data["validated_count"] == 33
    assert data["enabled_count"] == 3
    ids = {item["source_id"] for item in data["sources"]}
    assert "eu_immigration_portal_routes" in ids
    assert "eu_seasonal_workers_rules" in ids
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
    assert "se_arbetsformedlingen_jobsearch" in ids
    assert "se_arbetsformedlingen_jobsearch" in ids
    french_feed = next(item for item in data["sources"] if item["source_id"] == "ca_ircc_news_rss_fr")
    assert french_feed["collection_enabled"] is True


def test_cli_can_export_italian_registry(tmp_path, monkeypatch):
    target = tmp_path / "italy.json"
    monkeypatch.setattr("sys.argv", ["kamou-sources", "--scope", "italy", "--output", str(target)])
    assert main() == 0
    data = json.loads(target.read_text(encoding="utf-8"))
    assert data["validated_count"] == 6
