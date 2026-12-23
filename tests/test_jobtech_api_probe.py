from datetime import datetime, timezone
import json

from kamou_vision.collection.fetcher import FetchResult
from kamou_vision.collection.sources import Source

from pathlib import Path
import sys
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
from probe_jobtech_api import probe_term, source_config


class FakeFetcher:
    def __init__(self, result):
        self.result = result
        self.calls = []

    def fetch(self, url, source):
        self.calls.append((url, source.source_id))
        return self.result


def test_sweden_jobtech_source_is_documented_but_not_enabled():
    source = source_config()
    assert source.source_id == "se_arbetsformedlingen_jobsearch"
    assert source.permits("https://jobsearch.api.jobtechdev.se/search?q=murare")


def test_jobtech_probe_parses_public_search_results_without_importing_them():
    payload = {
        "total": {"value": 1},
        "hits": [{
            "id": "12345",
            "headline": "Murare till byggprojekt",
            "publication_date": "2026-12-23T09:00:00",
            "webpage_url": "https://arbetsformedlingen.se/platsbanken/annonser/12345",
            "application_details": {"url": "https://arbetsformedlingen.se/apply/12345"},
            "employer": {"name": "Bygg AB"},
            "workplace_address": {"city": "Stockholm"}
        }]
    }
    result = FetchResult(
        "https://jobsearch.api.jobtechdev.se/search?q=murare",
        "https://jobsearch.api.jobtechdev.se/search?q=murare",
        200, "application/json", json.dumps(payload), True, None,
        datetime(2026, 12, 23, tzinfo=timezone.utc), "203.0.113.10", "abc"
    )
    fetcher = FakeFetcher(result)
    source = Source("se_arbetsformedlingen_jobsearch", "JobTech",
                    "https://jobsearch.api.jobtechdev.se/",
                    frozenset({"jobsearch.api.jobtechdev.se"}), "job_board")
    report = probe_term("murare", fetcher, source, "2026-11-23T00:00:00")
    assert report["fetched"] is True
    assert report["total"] == 1
    assert report["parseable_items"] == 1
    assert report["samples"][0]["employer"] == "Bygg AB"
    assert report["samples"][0]["city"] == "Stockholm"
    assert report["samples"][0]["webpage_url"].startswith("https://arbetsformedlingen.se/")
    assert report["webpage_url_hosts"] == ["arbetsformedlingen.se"]
    assert fetcher.calls[0][1] == "se_arbetsformedlingen_jobsearch"


def test_jobtech_probe_keeps_network_failure_explicit():
    result = FetchResult(
        "https://jobsearch.api.jobtechdev.se/search?q=murare",
        "https://jobsearch.api.jobtechdev.se/search?q=murare",
        None, None, "", False, "timeout"
    )
    source = Source("se_arbetsformedlingen_jobsearch", "JobTech",
                    "https://jobsearch.api.jobtechdev.se/",
                    frozenset({"jobsearch.api.jobtechdev.se"}), "job_board")
    report = probe_term("murare", FakeFetcher(result), source, "2026-11-23T00:00:00")
    assert report["fetched"] is False
    assert report["parseable_items"] == 0
    assert report["error"] == "timeout"


def test_jobtech_probe_rejects_non_json_response():
    result = FetchResult(
        "https://jobsearch.api.jobtechdev.se/search?q=murare",
        "https://jobsearch.api.jobtechdev.se/search?q=murare",
        200, "text/html", "<html/>", True, None
    )
    source = Source("se_arbetsformedlingen_jobsearch", "JobTech",
                    "https://jobsearch.api.jobtechdev.se/",
                    frozenset({"jobsearch.api.jobtechdev.se"}), "job_board")
    report = probe_term("murare", FakeFetcher(result), source, "2026-11-23T00:00:00")
    assert report["error"] == "Type MIME JSON inattendu"
