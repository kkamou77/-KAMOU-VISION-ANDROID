from datetime import datetime, timezone
import pytest

from kamou_vision.collection.feed_connector import FeedConnector
from kamou_vision.collection.fetcher import FetchResult
from kamou_vision.collection.sources import Source

SOURCE = Source("jobs", "Flux de test", "https://jobs.example/",
                frozenset({"jobs.example"}), "job_board")
XML = '''<?xml version="1.0"?><rss version="2.0"><channel><item>
<title>Muratore - Parma</title><link>https://jobs.example/jobs/42</link>
<description>Esperienza in edilizia</description><guid>42</guid>
</item></channel></rss>'''


class FakeFetcher:
    def __init__(self, result):
        self.result = result
        self.calls = []

    def fetch(self, url, source):
        self.calls.append((url, source.source_id))
        return self.result


def fetched_result(content_type="application/rss+xml", text=XML):
    now = datetime(2026, 11, 26, tzinfo=timezone.utc)
    return FetchResult("https://jobs.example/feed", "https://jobs.example/feed",
                       200, content_type, text, True, None, now,
                       "93.184.216.34", "abc123")


def test_connector_downloads_and_parses_allowed_rss_without_qualifying_items():
    fetcher = FakeFetcher(fetched_result())
    result = FeedConnector(fetcher).collect("https://jobs.example/feed", SOURCE)
    assert result.fetched and result.item_count == 1
    assert result.items[0].title == "Muratore - Parma"
    assert result.items[0].verification_status == "A_VERIFIER"
    assert fetcher.calls == [("https://jobs.example/feed", "jobs")]


def test_connector_rejects_unapproved_host_before_fetch():
    fetcher = FakeFetcher(fetched_result())
    with pytest.raises(ValueError, match="pas autorisé"):
        FeedConnector(fetcher).collect("https://evil.example/feed", SOURCE)
    assert fetcher.calls == []


def test_connector_rejects_non_https_and_nonstandard_port():
    connector = FeedConnector(FakeFetcher(fetched_result()))
    with pytest.raises(ValueError, match="HTTPS"):
        connector.collect("http://jobs.example/feed", SOURCE)
    with pytest.raises(ValueError, match="443"):
        connector.collect("https://jobs.example:8443/feed", SOURCE)


def test_connector_keeps_network_failure_explicit():
    failed = FetchResult("https://jobs.example/feed", "https://jobs.example/feed",
                         None, None, "", False, "DNS indisponible")
    result = FeedConnector(FakeFetcher(failed)).collect("https://jobs.example/feed", SOURCE)
    assert not result.fetched and result.item_count == 0
    assert result.error == "DNS indisponible"


def test_connector_rejects_html_even_if_fetcher_succeeded():
    result = FeedConnector(FakeFetcher(fetched_result("text/html", "<html/>"))).collect(
        "https://jobs.example/feed", SOURCE)
    assert not result.fetched and "MIME RSS/Atom/XML" in result.error


def test_connector_rejects_invalid_feed_without_promoting_it():
    result = FeedConnector(FakeFetcher(fetched_result(text="<html/>"))).collect(
        "https://jobs.example/feed", SOURCE)
    assert not result.fetched and result.error.startswith("Flux rejeté:")


def test_connector_discards_generic_cms_boilerplate_titles():
    payload = """<?xml version="1.0"?><rss version="2.0"><channel>
      <item><title>Powered by:</title><link>https://jobs.example/footer</link><guid>footer</guid></item>
      <item><title>Support for cross-border job mobility</title><link>https://jobs.example/news/1</link><guid>news-1</guid></item>
    </channel></rss>"""
    result = FeedConnector(FakeFetcher(fetched_result(text=payload))).collect(
        "https://jobs.example/feed", SOURCE
    )
    assert result.fetched
    assert result.item_count == 1
    assert result.items[0].title == "Support for cross-border job mobility"
