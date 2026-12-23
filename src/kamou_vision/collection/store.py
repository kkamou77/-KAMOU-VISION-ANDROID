"""Persistance SQLite des collectes et déduplication durable des éléments RSS/Atom."""
from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
import json
from hashlib import sha256
from pathlib import Path
import sqlite3
from uuid import uuid4

from kamou_vision.collection.feed_connector import FeedCollection


@dataclass(frozen=True, slots=True)
class StoreResult:
    run_id: int
    stored_count: int
    duplicate_count: int
    changed_count: int = 0


class CollectionStore:
    """Journalise chaque tentative et conserve les éléments sans les qualifier."""

    def __init__(self, database: str | Path) -> None:
        self.database = str(database)
        self._use_uri = self.database == ":memory:"
        self._connect_target = (
            f"file:kamou_vision_{uuid4().hex}?mode=memory&cache=shared"
            if self._use_uri else self.database
        )
        # Une base SQLite :memory: est propre à une connexion. La connexion
        # d'ancrage maintient la base partagée vivante entre nos opérations.
        self._anchor_connection: sqlite3.Connection | None = None
        if self._use_uri:
            self._anchor_connection = sqlite3.connect(self._connect_target, uri=True, timeout=10)
        else:
            Path(self.database).parent.mkdir(parents=True, exist_ok=True)
        with self._connect() as db:
            db.executescript("""
                PRAGMA foreign_keys=ON;
                CREATE TABLE IF NOT EXISTS collection_runs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    source_id TEXT NOT NULL,
                    feed_url TEXT NOT NULL,
                    fetched_at TEXT NOT NULL,
                    fetched INTEGER NOT NULL CHECK (fetched IN (0,1)),
                    http_status INTEGER,
                    content_type TEXT,
                    item_count INTEGER NOT NULL,
                    error TEXT
                );
                CREATE TABLE IF NOT EXISTS feed_items (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    source_id TEXT NOT NULL,
                    item_id TEXT NOT NULL,
                    fingerprint TEXT NOT NULL,
                    title TEXT NOT NULL,
                    url TEXT NOT NULL,
                    summary TEXT NOT NULL,
                    published_at TEXT,
                    employer TEXT NOT NULL DEFAULT '',
                    country TEXT NOT NULL DEFAULT '',
                    location TEXT NOT NULL DEFAULT '',
                    verification_status TEXT NOT NULL DEFAULT 'A_VERIFIER',
                    first_seen_at TEXT NOT NULL,
                    last_seen_at TEXT NOT NULL,
                    change_count INTEGER NOT NULL DEFAULT 0,
                    UNIQUE(source_id, fingerprint)
                );
                CREATE INDEX IF NOT EXISTS idx_feed_items_seen
                    ON feed_items(first_seen_at DESC);
                CREATE TABLE IF NOT EXISTS item_observations (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    feed_item_id INTEGER NOT NULL REFERENCES feed_items(id) ON DELETE CASCADE,
                    observed_at TEXT NOT NULL,
                    content_hash TEXT NOT NULL,
                    title TEXT NOT NULL,
                    url TEXT NOT NULL,
                    summary TEXT NOT NULL,
                    published_at TEXT,
                    employer TEXT NOT NULL DEFAULT '',
                    country TEXT NOT NULL DEFAULT '',
                    location TEXT NOT NULL DEFAULT '',
                    change_detected INTEGER NOT NULL CHECK (change_detected IN (0,1))
                );
                CREATE INDEX IF NOT EXISTS idx_observations_item
                    ON item_observations(feed_item_id, observed_at DESC);
                CREATE INDEX IF NOT EXISTS idx_runs_source
                    ON collection_runs(source_id, fetched_at DESC);
                CREATE TABLE IF NOT EXISTS scheduler_state (
                    source_id TEXT PRIMARY KEY,
                    last_attempt_at TEXT NOT NULL,
                    last_success_at TEXT,
                    consecutive_failures INTEGER NOT NULL DEFAULT 0,
                    total_attempts INTEGER NOT NULL DEFAULT 0,
                    total_failures INTEGER NOT NULL DEFAULT 0,
                    next_due_at TEXT,
                    last_error TEXT
                );
            """)
            columns = {row[1] for row in db.execute("PRAGMA table_info(feed_items)")}
            if "change_count" not in columns:
                db.execute("ALTER TABLE feed_items ADD COLUMN change_count INTEGER NOT NULL DEFAULT 0")
            for column in ("employer", "country", "location"):
                if column not in columns:
                    db.execute(f"ALTER TABLE feed_items ADD COLUMN {column} TEXT NOT NULL DEFAULT ''")
            observation_columns = {
                row[1] for row in db.execute("PRAGMA table_info(item_observations)")
            }
            for column in ("employer", "country", "location"):
                if column not in observation_columns:
                    db.execute(f"ALTER TABLE item_observations ADD COLUMN {column} TEXT NOT NULL DEFAULT ''")

    def _connect(self) -> sqlite3.Connection:
        db = sqlite3.connect(self._connect_target, timeout=10, uri=self._use_uri)
        db.row_factory = sqlite3.Row
        db.execute("PRAGMA foreign_keys=ON")
        db.execute("PRAGMA busy_timeout=10000")
        return db

    def close(self) -> None:
        """Libère la connexion d'ancrage d'une base mémoire, si nécessaire."""
        if self._anchor_connection is not None:
            self._anchor_connection.close()
            self._anchor_connection = None

    def __enter__(self) -> "CollectionStore":
        return self

    def __exit__(self, exc_type, exc, traceback) -> None:
        self.close()

    @staticmethod
    def _item_content(item) -> tuple[str, str, str, str | None, str, str, str]:
        published = item.published_at.isoformat() if item.published_at else None
        return (
            item.title, item.url, item.summary, published,
            getattr(item, "employer", ""), getattr(item, "country", ""),
            getattr(item, "location", ""),
        )

    @staticmethod
    def _content_hash(content: tuple[str, str, str, str | None, str, str, str]) -> str:
        raw = json.dumps(content, ensure_ascii=False, separators=(",", ":"))
        return sha256(raw.encode("utf-8")).hexdigest()

    def record(self, collection: FeedCollection) -> StoreResult:
        """Enregistre une collecte et chaque observation; les changements sont historisés."""
        now = collection.fetched_at.astimezone(timezone.utc).isoformat()
        with self._connect() as db:
            cursor = db.execute(
                "INSERT INTO collection_runs(source_id,feed_url,fetched_at,fetched,http_status,content_type,item_count,error) VALUES(?,?,?,?,?,?,?,?)",
                (collection.source_id, collection.feed_url, collection.fetched_at.isoformat(),
                 int(collection.fetched), collection.http_status, collection.content_type,
                 collection.item_count, collection.error),
            )
            run_id = int(cursor.lastrowid)
            stored = duplicates = changed = 0
            for item in collection.items:
                content = self._item_content(item)
                digest = self._content_hash(content)
                cur = db.execute("""
                    INSERT INTO feed_items(source_id,item_id,fingerprint,title,url,summary,published_at,
                                           employer,country,location,verification_status,
                                           first_seen_at,last_seen_at,change_count)
                    VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,0)
                    ON CONFLICT(source_id,fingerprint) DO NOTHING
                """, (item.source_id, item.item_id, item.fingerprint, *content,
                      "A_VERIFIER", now, now))
                is_new = cur.rowcount == 1
                if is_new:
                    stored += 1
                else:
                    duplicates += 1
                row = db.execute("SELECT * FROM feed_items WHERE source_id=? AND fingerprint=?",
                                 (item.source_id, item.fingerprint)).fetchone()
                previous_content = (
                    row["title"], row["url"], row["summary"], row["published_at"],
                    row["employer"], row["country"], row["location"],
                )
                has_changed = not is_new and previous_content != content
                if has_changed:
                    changed += 1
                    db.execute("""UPDATE feed_items SET title=?,url=?,summary=?,published_at=?,
                        employer=?,country=?,location=?,last_seen_at=?,change_count=change_count+1
                        WHERE id=?""", (*content, now, row["id"]))
                elif not is_new:
                    db.execute("UPDATE feed_items SET last_seen_at=? WHERE id=?", (now, row["id"]))
                db.execute("""INSERT INTO item_observations(feed_item_id,observed_at,content_hash,
                    title,url,summary,published_at,employer,country,location,change_detected)
                    VALUES(?,?,?,?,?,?,?,?,?,?,?)""",
                    (row["id"], now, digest, *content, int(has_changed)))
            return StoreResult(run_id, stored, duplicates, changed)

    def item_history(self, source_id: str, fingerprint: str) -> list[dict]:
        """Retourne les instantanés chronologiques d'une annonce donnée."""
        with self._connect() as db:
            row = db.execute("SELECT id FROM feed_items WHERE source_id=? AND fingerprint=?",
                             (source_id, fingerprint)).fetchone()
            if row is None:
                return []
            return [dict(item) for item in db.execute("""SELECT observed_at,content_hash,title,url,
                summary,published_at,employer,country,location,change_detected FROM item_observations
                WHERE feed_item_id=? ORDER BY id""", (row["id"],))]

    def changed_items(self, limit: int = 100) -> list[dict]:
        if limit < 1 or limit > 10000:
            raise ValueError("limit doit être compris entre 1 et 10000")
        with self._connect() as db:
            return [dict(row) for row in db.execute("""SELECT source_id,item_id,title,url,summary,
                published_at,employer,country,location,first_seen_at,last_seen_at,change_count,verification_status
                FROM feed_items WHERE change_count>0 ORDER BY last_seen_at DESC LIMIT ?""", (limit,))]


    def initialize_scheduler(self) -> None:
        """Assure la présence du schéma de planification (migration idempotente)."""
        with self._connect() as db:
            db.execute("""CREATE TABLE IF NOT EXISTS scheduler_state (
                source_id TEXT PRIMARY KEY, last_attempt_at TEXT NOT NULL,
                last_success_at TEXT, consecutive_failures INTEGER NOT NULL DEFAULT 0,
                total_attempts INTEGER NOT NULL DEFAULT 0, total_failures INTEGER NOT NULL DEFAULT 0,
                next_due_at TEXT, last_error TEXT)""")

    def scheduler_state(self, source_id: str) -> dict | None:
        with self._connect() as db:
            row = db.execute("SELECT * FROM scheduler_state WHERE source_id=?", (source_id,)).fetchone()
            return dict(row) if row else None

    def record_scheduler_attempt(self, source_id: str, success: bool, attempted_at: str, policy) -> None:
        with self._connect() as db:
            previous = db.execute("SELECT * FROM scheduler_state WHERE source_id=?", (source_id,)).fetchone()
            failures = 0 if success else (int(previous["consecutive_failures"]) + 1 if previous else 1)
            attempts = int(previous["total_attempts"]) + 1 if previous else 1
            total_failures = int(previous["total_failures"]) + (0 if success else 1) if previous else (0 if success else 1)
            delay = policy.interval_minutes if success else min(
                policy.retry_base_minutes * (2 ** (failures - 1)), policy.retry_max_minutes)
            next_due = (datetime.fromisoformat(attempted_at) + timedelta(minutes=delay)).isoformat()
            last_success = attempted_at if success else (previous["last_success_at"] if previous else None)
            db.execute("""INSERT INTO scheduler_state(source_id,last_attempt_at,last_success_at,
                consecutive_failures,total_attempts,total_failures,next_due_at,last_error)
                VALUES(?,?,?,?,?,?,?,?) ON CONFLICT(source_id) DO UPDATE SET
                last_attempt_at=excluded.last_attempt_at,last_success_at=excluded.last_success_at,
                consecutive_failures=excluded.consecutive_failures,total_attempts=excluded.total_attempts,
                total_failures=excluded.total_failures,next_due_at=excluded.next_due_at,
                last_error=excluded.last_error""",
                (source_id, attempted_at, last_success, failures, attempts, total_failures,
                 next_due, None if success else "Collecte échouée; consulter collection_runs"))

    def scheduler_health(self) -> list[dict]:
        with self._connect() as db:
            return [dict(row) for row in db.execute(
                "SELECT * FROM scheduler_state ORDER BY consecutive_failures DESC, source_id")]

    def summary(self) -> dict[str, int]:
        with self._connect() as db:
            return {
                "runs": db.execute("SELECT COUNT(*) FROM collection_runs").fetchone()[0],
                "successful_runs": db.execute("SELECT COUNT(*) FROM collection_runs WHERE fetched=1").fetchone()[0],
                "failed_runs": db.execute("SELECT COUNT(*) FROM collection_runs WHERE fetched=0").fetchone()[0],
                "items": db.execute("SELECT COUNT(*) FROM feed_items").fetchone()[0],
                "items_to_verify": db.execute("SELECT COUNT(*) FROM feed_items WHERE verification_status='A_VERIFIER'").fetchone()[0],
                "changed_items": db.execute("SELECT COUNT(*) FROM feed_items WHERE change_count>0").fetchone()[0],
                "observations": db.execute("SELECT COUNT(*) FROM item_observations").fetchone()[0],
            }

    def export_report(self, path: str | Path) -> Path:
        target = Path(path)
        target.parent.mkdir(parents=True, exist_ok=True)
        with self._connect() as db:
            runs = [dict(row) for row in db.execute("SELECT * FROM collection_runs ORDER BY id DESC")]
            items = [dict(row) for row in db.execute("SELECT * FROM feed_items ORDER BY first_seen_at DESC")]
            observations = [dict(row) for row in db.execute("""SELECT o.* FROM item_observations o
                ORDER BY o.observed_at DESC""")]
        report = {"schema_version": 2, "generated_at": datetime.now(timezone.utc).isoformat(),
                  "summary": self.summary(), "runs": runs, "items": items,
                  "observations": observations, "changed_items": self.changed_items()}
        tmp = target.with_suffix(target.suffix + ".tmp")
        tmp.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        tmp.replace(target)
        return target
