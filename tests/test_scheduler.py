from datetime import datetime, timezone, timedelta

from kamou_vision.collection.feed_connector import FeedCollection
from kamou_vision.collection.scheduler import CollectionScheduler, ScheduledSource, SchedulePolicy
from kamou_vision.collection.source_registry import RegistryEntry
from kamou_vision.collection.sources import Source
from kamou_vision.collection.store import CollectionStore


class FakeConnector:
    def __init__(self, success=True):
        self.calls = []
        self.success = success

    def collect(self, url, source):
        self.calls.append(source.source_id)
        return FeedCollection(source.source_id, url, self.success, NOW, 200,
                              "application/rss+xml", 0, (), None if self.success else "offline")


NOW = datetime(2026, 11, 26, 12, 0, tzinfo=timezone.utc)


def scheduled(source_id="source-a", enabled=True, priority=10, failures=4):
    entry = RegistryEntry(source_id, "Publisher", "example.com", "https://example.com/jobs",
                          "job_board", "DOMAINE_ET_REFERENCE_VERIFIES", "2026-11-26",
                          (), (), "Test", enabled, "https://example.com/feed.xml")
    source = Source(source_id, "Publisher", "https://example.com/",
                    frozenset({"example.com"}), "job_board")
    return ScheduledSource(entry, source, SchedulePolicy(interval_minutes=60,
        retry_base_minutes=5, retry_max_minutes=20, max_consecutive_failures=failures,
        priority=priority))


def test_disabled_sources_are_never_called(tmp_path):
    connector = FakeConnector()
    scheduler = CollectionScheduler(CollectionStore(tmp_path / "db.sqlite"), connector, lambda: NOW)
    report = scheduler.run_cycle([scheduled(enabled=False)])
    assert connector.calls == []
    assert report["executed"] == 0
    assert report["skipped_disabled"] == 1


def test_first_cycle_runs_and_persists_success(tmp_path):
    store = CollectionStore(tmp_path / "db.sqlite")
    connector = FakeConnector()
    scheduler = CollectionScheduler(store, connector, lambda: NOW)
    report = scheduler.run_cycle([scheduled()])
    assert connector.calls == ["source-a"]
    assert report["results"][0]["fetched"] is True
    state = store.scheduler_state("source-a")
    assert state["consecutive_failures"] == 0
    assert state["total_attempts"] == 1
    assert state["last_success_at"] == NOW.isoformat()


def test_retry_backoff_and_failure_limit(tmp_path):
    store = CollectionStore(tmp_path / "db.sqlite")
    connector = FakeConnector(success=False)
    scheduler = CollectionScheduler(store, connector, lambda: NOW)
    item = scheduled(failures=2)
    first = scheduler.run_cycle([item])
    assert first["executed"] == 1
    assert store.scheduler_state("source-a")["consecutive_failures"] == 1

    # Retry pas avant cinq minutes.
    later = CollectionScheduler(store, connector, lambda: NOW + timedelta(minutes=4))
    assert later.run_cycle([item])["executed"] == 0
    # À cinq minutes, la deuxième tentative est autorisée.
    later = CollectionScheduler(store, connector, lambda: NOW + timedelta(minutes=5))
    assert later.run_cycle([item])["executed"] == 1
    assert store.scheduler_state("source-a")["consecutive_failures"] == 2
    # Le plafond de deux échecs bloque les cycles suivants.
    later = CollectionScheduler(store, connector, lambda: NOW + timedelta(days=2))
    assert later.run_cycle([item])["executed"] == 0


def test_priority_and_cycle_limit(tmp_path):
    connector = FakeConnector()
    scheduler = CollectionScheduler(CollectionStore(tmp_path / "db.sqlite"), connector, lambda: NOW)
    items = [scheduled("low", priority=50), scheduled("high", priority=1),
             scheduled("mid", priority=10)]
    report = scheduler.run_cycle(items, limit=2)
    assert connector.calls == ["high", "mid"]
    assert report["considered"] == 3
    assert report["executed"] == 2


def test_rejects_feed_outside_allowlist():
    try:
        RegistryEntry("x", "Publisher", "example.com", "https://example.com/jobs",
                      "job_board", "DOMAINE_ET_REFERENCE_VERIFIES", "2026-11-26",
                      (), (), "Test", True, "https://evil.example/feed")
    except ValueError as exc:
        assert "domaine officiel" in str(exc)
    else:
        raise AssertionError("Un flux hors domaine officiel a été accepté")


def test_force_cycle_bypasses_interval_without_ignoring_disabled_sources(tmp_path):
    store = CollectionStore(tmp_path / "db.sqlite")
    connector = FakeConnector()
    scheduler = CollectionScheduler(store, connector, lambda: NOW)
    item = scheduled()
    assert scheduler.run_cycle([item])["executed"] == 1

    # Le délai normal empêche une deuxième collecte immédiate.
    assert scheduler.run_cycle([item])["executed"] == 0
    # Le mode force permet une vérification après une correction de configuration.
    assert scheduler.run_cycle([item], force=True)["executed"] == 1
    # Même en mode force, les sources désactivées ne sont jamais appelées.
    report = scheduler.run_cycle([scheduled("disabled", enabled=False)], force=True)
    assert report["executed"] == 0
    assert report["skipped_disabled"] == 1
