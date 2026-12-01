import json
from datetime import datetime, timezone
from pathlib import Path

from kamou_vision.collection.feed_connector import FeedCollection
from kamou_vision.collection.feeds import FeedItem
from kamou_vision.collection import feed_connector_cli
from kamou_vision.collection.store import CollectionStore


def test_cli_persists_collected_items_and_exports_storage_counts(tmp_path, monkeypatch, capsys):
    now = datetime(2026, 11, 27, tzinfo=timezone.utc)
    item = FeedItem(
        source_id="it_min_lavoro_flussi", item_id="job-1", fingerprint="fp-1",
        title="Muratore esperto", url="https://www.lavoro.gov.it/offerta/1",
        summary="Cantiere edile", published_at=None, verification_status="A_VERIFICARE",
    )
    result = FeedCollection(
        source_id="it_min_lavoro_flussi",
        feed_url="https://www.lavoro.gov.it/_layouts/15/Lavoro.Web/AppPages/RSS",
        fetched=True, fetched_at=now, http_status=200,
        content_type="application/rss+xml", item_count=1, items=(item,), error=None,
    )

    class FakeConnector:
        def collect(self, feed_url, source):
            assert source.source_id == "it_min_lavoro_flussi"
            return result

    monkeypatch.setattr(feed_connector_cli, "FeedConnector", FakeConnector)
    db = tmp_path / "collection.sqlite3"
    output = tmp_path / "result.json"
    monkeypatch.setattr("sys.argv", [
        "kamou-feed-check", "--source", "it_min_lavoro_flussi",
        "--feed-url", result.feed_url, "--db", str(db), "--output", str(output),
    ])

    assert feed_connector_cli.main() == 0
    report = json.loads(output.read_text(encoding="utf-8"))
    assert report["storage"]["new_items"] == 1
    assert report["storage"]["duplicates"] == 0
    assert CollectionStore(db).summary()["items"] == 1
    assert "run #1" in capsys.readouterr().out


def test_cli_second_collection_deduplicates_existing_item(tmp_path, monkeypatch):
    now = datetime(2026, 11, 27, tzinfo=timezone.utc)
    item = FeedItem("it_min_lavoro_flussi", "Muratore",
                    "https://www.lavoro.gov.it/offerta/1", "", None, "job-1", "fp-1", "A_VERIFIER")
    result = FeedCollection("it_min_lavoro_flussi", "https://www.lavoro.gov.it/feed",
                            True, now, 200, "application/rss+xml", 1, (item,), None)

    class FakeConnector:
        def collect(self, feed_url, source):
            return result

    monkeypatch.setattr(feed_connector_cli, "FeedConnector", FakeConnector)
    db = tmp_path / "collection.sqlite3"
    base = ["kamou-feed-check", "--source", "it_min_lavoro_flussi",
            "--feed-url", result.feed_url, "--db", str(db)]
    monkeypatch.setattr("sys.argv", base)
    assert feed_connector_cli.main() == 0
    monkeypatch.setattr("sys.argv", base)
    assert feed_connector_cli.main() == 0
    summary = CollectionStore(db).summary()
    assert summary["runs"] == 2
    assert summary["items"] == 1
    assert summary["observations"] == 2
