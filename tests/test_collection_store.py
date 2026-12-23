from datetime import datetime, timezone
import json

from kamou_vision.collection.feed_connector import FeedCollection
from kamou_vision.collection.feeds import FeedItem
from kamou_vision.collection.store import CollectionStore


def item(fingerprint="abc", employer="", country="", location=""):
    return FeedItem("jobs", "Maçon coffreur", "https://jobs.example/1", "Annonce",
                    datetime(2026, 11, 26, tzinfo=timezone.utc), "1", fingerprint,
                    employer=employer, country=country, location=location)


def collection(items=(item(),), fetched=True, error=None):
    return FeedCollection("jobs", "https://jobs.example/feed", fetched,
                          datetime(2026, 11, 26, tzinfo=timezone.utc),
                          200 if fetched else None, "application/rss+xml" if fetched else None,
                          len(items), tuple(items), error)


def test_store_persists_items_and_deduplicates_across_runs(tmp_path):
    store = CollectionStore(tmp_path / "state" / "collection.sqlite3")
    first = store.record(collection())
    second = store.record(collection())
    assert (first.stored_count, first.duplicate_count) == (1, 0)
    assert (second.stored_count, second.duplicate_count) == (0, 1)
    assert store.summary() == {"runs": 2, "successful_runs": 2, "failed_runs": 0,
                               "items": 1, "items_to_verify": 1, "changed_items": 0, "observations": 2}


def test_store_records_failed_attempts_without_creating_items(tmp_path):
    store = CollectionStore(tmp_path / "state.sqlite3")
    store.record(collection((), fetched=False, error="DNS indisponible"))
    assert store.summary() == {"runs": 1, "successful_runs": 0, "failed_runs": 1,
                               "items": 0, "items_to_verify": 0, "changed_items": 0, "observations": 0}


def test_export_is_valid_json_and_keeps_unverified_status(tmp_path):
    store = CollectionStore(tmp_path / "state.sqlite3")
    store.record(collection())
    path = store.export_report(tmp_path / "report.json")
    data = json.loads(path.read_text(encoding="utf-8"))
    assert data["items"][0]["verification_status"] == "A_VERIFIER"
    assert data["summary"]["items"] == 1


def test_store_detects_and_keeps_history_of_changed_announcement(tmp_path):
    store = CollectionStore(tmp_path / "state.sqlite3")
    original = item()
    changed = FeedItem("jobs", "Maçon coffreur - urgent", "https://jobs.example/1",
                       "Contrat CDI", original.published_at, "1", original.fingerprint)
    first = store.record(collection((original,)))
    second = store.record(collection((changed,)))
    assert first.stored_count == 1
    assert second.duplicate_count == 1
    assert second.changed_count == 1
    history = store.item_history("jobs", "abc")
    assert len(history) == 2
    assert history[0]["change_detected"] == 0
    assert history[1]["change_detected"] == 1
    assert history[0]["title"] == "Maçon coffreur"
    assert history[1]["title"] == "Maçon coffreur - urgent"
    assert store.changed_items()[0]["change_count"] == 1
    assert store.summary()["changed_items"] == 1
    assert store.summary()["observations"] == 2


def test_unchanged_duplicate_does_not_create_false_change(tmp_path):
    store = CollectionStore(tmp_path / "state.sqlite3")
    store.record(collection())
    result = store.record(collection())
    assert result.changed_count == 0
    assert store.changed_items() == []
    assert len(store.item_history("jobs", "abc")) == 2


def test_item_history_for_unknown_item_is_empty(tmp_path):
    store = CollectionStore(tmp_path / "state.sqlite3")
    assert store.item_history("jobs", "missing") == []


def test_existing_database_is_migrated_without_losing_items(tmp_path):
    import sqlite3
    db_path = tmp_path / "legacy.sqlite3"
    with sqlite3.connect(db_path) as db:
        db.execute("""CREATE TABLE feed_items (
            id INTEGER PRIMARY KEY AUTOINCREMENT, source_id TEXT NOT NULL,
            item_id TEXT NOT NULL, fingerprint TEXT NOT NULL, title TEXT NOT NULL,
            url TEXT NOT NULL, summary TEXT NOT NULL, published_at TEXT,
            verification_status TEXT NOT NULL DEFAULT 'A_VERIFIER',
            first_seen_at TEXT NOT NULL, last_seen_at TEXT NOT NULL,
            UNIQUE(source_id, fingerprint))""")
        db.execute("""INSERT INTO feed_items(source_id,item_id,fingerprint,title,url,summary,
            published_at,verification_status,first_seen_at,last_seen_at)
            VALUES('jobs','1','legacy','Ancienne annonce','https://jobs.example/old','Résumé',
            NULL,'A_VERIFIER','2026-11-25T00:00:00+00:00','2026-11-25T00:00:00+00:00')""")
    store = CollectionStore(db_path)
    with sqlite3.connect(db_path) as db:
        columns = {row[1] for row in db.execute("PRAGMA table_info(feed_items)")}
        saved = db.execute("SELECT title,change_count FROM feed_items WHERE fingerprint='legacy'").fetchone()
    assert "change_count" in columns
    assert {"employer", "country", "location"}.issubset(columns)
    assert saved == ("Ancienne annonce", 0)
    assert store.item_history("jobs", "legacy") == []


def test_in_memory_database_survives_per_operation_connections():
    with CollectionStore(":memory:") as store:
        result = store.record(collection())
        assert result.stored_count == 1
        assert store.summary()["items"] == 1
        assert len(store.item_history("jobs", "abc")) == 1


def test_in_memory_store_close_is_idempotent():
    store = CollectionStore(":memory:")
    store.close()
    store.close()



def test_store_persists_and_tracks_changes_to_employer_and_location(tmp_path):
    store = CollectionStore(tmp_path / "metadata.sqlite3")
    original = item(employer="Peab Sverige AB", country="Suède", location="Umeå")
    changed = item(employer="Peab Sverige AB", country="Suède", location="Stockholm")
    first = store.record(collection((original,)))
    second = store.record(collection((changed,)))
    assert first.stored_count == 1
    assert second.changed_count == 1
    history = store.item_history("jobs", "abc")
    assert history[0]["employer"] == "Peab Sverige AB"
    assert history[0]["country"] == "Suède"
    assert history[0]["location"] == "Umeå"
    assert history[1]["location"] == "Stockholm"
