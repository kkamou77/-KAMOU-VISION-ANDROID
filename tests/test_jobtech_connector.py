from datetime import datetime, timezone
import json

from kamou_vision.collection.feed_connector import FeedConnector
from kamou_vision.collection.fetcher import FetchResult
from kamou_vision.collection.jobtech_connector import JobTechConnector
from kamou_vision.collection.sources import Source

ENDPOINT = "https://jobsearch.api.jobtechdev.se/search"
SOURCE = Source(
    "se_arbetsformedlingen_jobsearch",
    "Suède - Arbetsförmedlingen / JobTech JobSearch",
    "https://jobsearch.api.jobtechdev.se/",
    frozenset({
        "jobsearch.api.jobtechdev.se",
        "arbetsformedlingen.se",
        "www.arbetsformedlingen.se",
    }),
    "job_board_api",
)


class FakeFetcher:
    def __init__(self, result):
        self.result = result
        self.calls = []

    def fetch(self, url, source):
        self.calls.append((url, source.source_id))
        return self.result


def api_result(payload, content_type="application/json"):
    return FetchResult(
        ENDPOINT,
        ENDPOINT,
        200,
        content_type,
        json.dumps(payload, ensure_ascii=False),
        True,
        None,
        datetime(2026, 12, 23, 12, tzinfo=timezone.utc),
        "203.0.113.10",
        "abc123",
    )


def job_ad(url="https://arbetsformedlingen.se/platsbanken/annonser/31897162"):
    return {
        "id": "31897162",
        "headline": "Murare",
        "webpage_url": url,
        "publication_date": "2026-12-23T11:22:40",
        "employer": {"name": "Peab Sverige AB"},
        "workplace_address": {
            "city": "Umeå",
            "region": "Västerbotten",
            "country": "Sverige",
        },
        "description": {"text": "Murare till byggprojekt."},
        "application_details": {"url": "https://apply.example/jobs/31897162"},
    }


def test_jobtech_connector_collects_and_deduplicates_current_ads():
    payload = {"total": {"value": 1}, "hits": [job_ad()]}
    fetcher = FakeFetcher(api_result(payload))
    connector = JobTechConnector(fetcher, terms=("murare", "betongarbetare"))
    result = connector.collect(ENDPOINT, SOURCE)

    assert result.fetched is True
    assert result.http_status == 200
    assert result.item_count == 1
    assert len(fetcher.calls) == 2
    item = result.items[0]
    assert item.item_id == "31897162"
    assert item.title == "Murare"
    assert item.employer == "Peab Sverige AB"
    assert item.country == "Suède"
    assert item.location == "Umeå, Västerbotten"
    assert item.verification_status == "A_VERIFIER"
    assert "Murare till byggprojekt." in item.summary
    assert "https://apply.example/jobs/31897162" in item.summary
    assert "permis de travail : non confirmés" in item.summary
    assert item.published_at.tzinfo is not None


def test_jobtech_connector_rejects_non_official_job_detail_links():
    fetcher = FakeFetcher(api_result({"hits": [job_ad("https://evil.example/fake")]}))
    result = JobTechConnector(fetcher, terms=("murare",)).collect(ENDPOINT, SOURCE)
    assert result.fetched is True
    assert result.item_count == 0


def test_jobtech_connector_keeps_all_query_failures_explicit():
    failed = FetchResult(ENDPOINT, ENDPOINT, None, None, "", False, "timeout")
    fetcher = FakeFetcher(failed)
    result = JobTechConnector(fetcher, terms=("murare",)).collect(ENDPOINT, SOURCE)
    assert result.fetched is False
    assert result.item_count == 0
    assert "timeout" in result.error


def test_feed_connector_dispatches_api_job_board_sources():
    fetcher = FakeFetcher(api_result({"hits": [job_ad()]}))
    result = FeedConnector(fetcher).collect(ENDPOINT, SOURCE)
    assert result.fetched is True
    assert result.items[0].employer == "Peab Sverige AB"
    assert len(fetcher.calls) == 8



def test_jobtech_connector_filters_semantically_unrelated_results():
    unrelated = job_ad()
    unrelated["headline"] = "Verkstadsarbetare/montör"
    unrelated["description"] = {"text": "Arbete i verkstad med montering."}
    unrelated["occupation"] = {"label": "Montör"}
    fetcher = FakeFetcher(api_result({"hits": [unrelated]}))
    result = JobTechConnector(fetcher, terms=("murare",)).collect(ENDPOINT, SOURCE)
    assert result.fetched is True
    assert result.item_count == 0
