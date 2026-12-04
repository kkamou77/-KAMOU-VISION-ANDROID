"""Orchestration prudente des collectes RSS/Atom, sans daemon ni activation implicite."""
from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from typing import Callable, Iterable

from kamou_vision.collection.feed_connector import FeedConnector
from kamou_vision.collection.source_registry import RegistryEntry
from kamou_vision.collection.sources import Source
from kamou_vision.collection.store import CollectionStore


@dataclass(frozen=True, slots=True)
class SchedulePolicy:
    interval_minutes: int = 360
    retry_base_minutes: int = 15
    retry_max_minutes: int = 240
    max_consecutive_failures: int = 4
    priority: int = 100

    def __post_init__(self) -> None:
        if self.interval_minutes < 1 or self.retry_base_minutes < 1:
            raise ValueError("Les intervalles doivent être positifs")
        if self.retry_max_minutes < self.retry_base_minutes:
            raise ValueError("retry_max_minutes doit être >= retry_base_minutes")
        if self.max_consecutive_failures < 1 or self.priority < 0:
            raise ValueError("Limite d'échecs et priorité invalides")


@dataclass(frozen=True, slots=True)
class ScheduledSource:
    registry: RegistryEntry
    source: Source
    policy: SchedulePolicy = SchedulePolicy()

    def __post_init__(self) -> None:
        if self.registry.source_id != self.source.source_id:
            raise ValueError("Les identifiants de source ne correspondent pas")
        if self.registry.feed_url and not self.source.permits(self.registry.feed_url):
            raise ValueError("Le flux n'est pas autorisé par la liste d'hôtes de la source")


class CollectionScheduler:
    """Exécute un cycle déterministe; l'appelant choisit quand le déclencher (cron, etc.)."""

    def __init__(self, store: CollectionStore, connector: FeedConnector,
                 clock: Callable[[], datetime] | None = None) -> None:
        self.store = store
        self.connector = connector
        self.clock = clock or (lambda: datetime.now(timezone.utc))
        self.store.initialize_scheduler()

    def _now(self) -> datetime:
        value = self.clock()
        if value.tzinfo is None:
            raise ValueError("L'horloge doit fournir une date avec fuseau horaire")
        return value.astimezone(timezone.utc)

    def run_cycle(self, sources: Iterable[ScheduledSource], limit: int = 10, force: bool = False) -> dict:
        if limit < 1:
            raise ValueError("limit doit être positif")
        now = self._now()
        candidates = []
        skipped_disabled = 0
        for item in sources:
            entry = item.registry
            if not entry.collection_enabled or not entry.feed_url:
                skipped_disabled += 1
                continue
            if not item.source.permits(entry.feed_url):
                skipped_disabled += 1
                continue
            state = self.store.scheduler_state(entry.source_id)
            failures = int(state["consecutive_failures"]) if state else 0
            if failures >= item.policy.max_consecutive_failures:
                continue
            due = self._due_at(state, item.policy)
            if not force and (due is None or due > now):
                continue
            candidates.append((item.policy.priority, due, entry.source_id, item))

        candidates.sort(key=lambda row: (row[0], row[1], row[2]))
        results = []
        for _, _, _, item in candidates[:limit]:
            entry = item.registry
            try:
                collection = self.connector.collect(entry.feed_url, item.source)
            except Exception as exc:  # chaque erreur est persistée et ne bloque pas les autres sources
                from kamou_vision.collection.feed_connector import FeedCollection
                collection = FeedCollection(entry.source_id, entry.feed_url, False, now,
                                            None, None, 0, (), f"Erreur connecteur: {type(exc).__name__}: {exc}")
            stored = self.store.record(collection)
            self.store.record_scheduler_attempt(entry.source_id, collection.fetched,
                                                now.isoformat(), item.policy)
            results.append({"source_id": entry.source_id, "fetched": collection.fetched,
                            "item_count": collection.item_count, "stored_count": stored.stored_count,
                            "duplicate_count": stored.duplicate_count, "error": collection.error})
        return {"scheduled_at": now.isoformat(), "considered": len(candidates),
                "executed": len(results), "skipped_disabled": skipped_disabled,
                "results": results, "health": self.store.scheduler_health()}

    @staticmethod
    def _due_at(state: dict | None, policy: SchedulePolicy) -> datetime | None:
        if not state:
            return datetime.min.replace(tzinfo=timezone.utc)
        last = datetime.fromisoformat(state["last_attempt_at"])
        failures = int(state["consecutive_failures"])
        if failures:
            delay = min(policy.retry_base_minutes * (2 ** (failures - 1)),
                        policy.retry_max_minutes)
        else:
            delay = policy.interval_minutes
        return last + timedelta(minutes=delay)
