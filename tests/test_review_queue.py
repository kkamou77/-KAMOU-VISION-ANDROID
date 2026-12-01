import json
from datetime import datetime, timezone

import pytest

from kamou_vision.collection.feed_connector import FeedCollection
from kamou_vision.collection.feeds import FeedItem
from kamou_vision.collection.review_queue import build_review_queue, export_review_queue
from kamou_vision.collection.store import CollectionStore


def _store(tmp_path):
    store = CollectionStore(tmp_path / "collection.sqlite3")
    item = FeedItem("it_source", "Muratore - cantiere", "https://portal.example/jobs/12",
                    "Impresa cerca muratore", datetime(2026, 11, 26, tzinfo=timezone.utc),
                    "job-12", "fingerprint-12")
    result = FeedCollection("it_source", "https://portal.example/feed", True,
                            datetime(2026, 11, 27, tzinfo=timezone.utc), 200,
                            "application/rss+xml", 1, (item,), None)
    store.record(result)
    return store


def test_review_queue_keeps_unknown_employer_and_location_blank(tmp_path):
    payload = build_review_queue(_store(tmp_path))
    offer = payload["offers"][0]
    assert payload["qualification"] == "A_VERIFIER"
    assert offer["employer_name"] == ""
    assert offer["location"] == ""
    assert offer["employer_domain_candidate"] == ""
    assert offer["review_status"] == "A_COMPLETER"
    assert offer["url"] == "https://portal.example/jobs/12"


def test_review_queue_export_is_valid_atomic_json(tmp_path):
    output = export_review_queue(_store(tmp_path), tmp_path / "out" / "review.json")
    data = json.loads(output.read_text(encoding="utf-8"))
    assert data["count"] == 1
    assert "ne confirme ni" in " ".join(data["instructions"])
    assert not output.with_suffix(".json.tmp").exists()


def test_review_queue_rejects_unbounded_limits(tmp_path):
    with pytest.raises(ValueError):
        build_review_queue(_store(tmp_path), limit=10001)
