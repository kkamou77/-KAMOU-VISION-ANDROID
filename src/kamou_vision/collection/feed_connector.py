"""Connecteur RSS/Atom contrôlé; aucune entrée n'est qualifiée automatiquement."""
from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Protocol
from urllib.parse import urlsplit

from kamou_vision.collection.feeds import FeedItem, parse_feed
from kamou_vision.collection.fetcher import FetchResult, SafeFetcher
from kamou_vision.collection.sources import Source


class Fetcher(Protocol):
    def fetch(self, url: str, source: Source) -> FetchResult: ...


@dataclass(frozen=True, slots=True)
class FeedCollection:
    source_id: str
    feed_url: str
    fetched: bool
    fetched_at: datetime
    http_status: int | None
    content_type: str | None
    item_count: int
    items: tuple[FeedItem, ...]
    error: str | None = None


class FeedConnector:
    """Télécharge un flux autorisé, l'analyse et garde les éléments à vérifier."""

    def __init__(self, fetcher: Fetcher | None = None) -> None:
        self.fetcher = fetcher or SafeFetcher()

    def collect(self, feed_url: str, source: Source) -> FeedCollection:
        if source.source_kind == "job_board_api":
            from kamou_vision.collection.jobtech_connector import JobTechConnector
            return JobTechConnector(self.fetcher).collect(feed_url, source)

        parts = urlsplit(feed_url)
        if (parts.scheme != "https" or not parts.hostname or parts.username
                or parts.password or parts.port not in (None, 443)):
            raise ValueError("Le flux doit être une URL HTTPS sans identifiants sur le port 443")
        if not source.permits(feed_url):
            raise ValueError("Le domaine du flux n'est pas autorisé pour cette source")

        fetched_at = datetime.now(timezone.utc)
        result = self.fetcher.fetch(feed_url, source)
        if not result.fetched:
            return FeedCollection(source.source_id, feed_url, False, fetched_at,
                                  result.http_status, result.content_type, 0, (), result.error)
        mime = (result.content_type or "").split(";")[0].strip().lower()
        if mime not in {"application/rss+xml", "application/atom+xml", "application/xml", "text/xml"}:
            return FeedCollection(source.source_id, feed_url, False, fetched_at,
                                  result.http_status, mime, 0, (),
                                  "Le serveur n'a pas renvoyé un type MIME RSS/Atom/XML autorisé")
        try:
            items = parse_feed(result.text, source)
        except ValueError as exc:
            return FeedCollection(source.source_id, feed_url, False, fetched_at,
                                  result.http_status, mime, 0, (), f"Flux rejeté: {exc}")
        return FeedCollection(source.source_id, feed_url, True,
                              result.fetched_at or fetched_at, result.http_status,
                              mime, len(items), tuple(items), None)
