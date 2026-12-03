"""Contrôle d'intégrité de la base SQLite avant publication."""
from __future__ import annotations

import argparse
import json
import sqlite3
from pathlib import Path

REQUIRED_TABLES = {
    "collection_runs",
    "feed_items",
    "item_observations",
    "scheduler_state",
}


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--db", default="data/collection.sqlite3")
    args = parser.parse_args()
    path = Path(args.db)
    if not path.is_file():
        raise SystemExit(f"ERREUR: base absente: {path}")

    with sqlite3.connect(f"file:{path.resolve()}?mode=ro", uri=True) as db:
        integrity = db.execute("PRAGMA integrity_check").fetchone()[0]
        tables = {
            row[0] for row in db.execute(
                "SELECT name FROM sqlite_master WHERE type='table'"
            )
        }
        missing = sorted(REQUIRED_TABLES - tables)
        if integrity != "ok":
            raise SystemExit(f"ERREUR: intégrité SQLite: {integrity}")
        if missing:
            raise SystemExit("ERREUR: tables manquantes: " + ", ".join(missing))

        report = {
            "database": str(path),
            "integrity": integrity,
            "tables": sorted(REQUIRED_TABLES),
            "collection_runs": db.execute(
                "SELECT COUNT(*) FROM collection_runs"
            ).fetchone()[0],
            "opportunities": db.execute(
                "SELECT COUNT(*) FROM feed_items"
            ).fetchone()[0],
            "observations": db.execute(
                "SELECT COUNT(*) FROM item_observations"
            ).fetchone()[0],
            "scheduler_sources": db.execute(
                "SELECT COUNT(*) FROM scheduler_state"
            ).fetchone()[0],
        }
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
