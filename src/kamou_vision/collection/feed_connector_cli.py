"""Test manuel d'un flux RSS/Atom public autorisé; pas de collecte planifiée."""
from __future__ import annotations
import argparse
import json
from dataclasses import asdict
from datetime import datetime

from kamou_vision.collection.feed_connector import FeedConnector
from kamou_vision.collection.italy_catalog import find_italy_source
from kamou_vision.collection.store import CollectionStore


def _json_default(value):
    if isinstance(value, datetime):
        return value.isoformat()
    raise TypeError(f"Type non sérialisable: {type(value).__name__}")


def main() -> int:
    parser = argparse.ArgumentParser(description="Tester un flux public RSS/Atom autorisé")
    parser.add_argument("--source", required=True, help="Identifiant d'une source du catalogue italien")
    parser.add_argument("--feed-url", required=True, help="URL HTTPS du flux à tester")
    parser.add_argument("--output", help="Fichier JSON de sortie (sinon stdout)")
    parser.add_argument("--db", default="data/collection.sqlite3", help="Base SQLite de suivi des collectes")
    args = parser.parse_args()
    record = find_italy_source(args.source)
    if record is None:
        parser.error("Source inconnue dans le catalogue italien")
    result = FeedConnector().collect(args.feed_url, record.source)
    # Persistance systématique : les annonces restent A_VERIFIER et les doublons
    # sont dédupliqués entre plusieurs exécutions. Les échecs sont aussi journalisés.
    stored = CollectionStore(args.db).record(result)
    report = {
        "schema_version": 1,
        "source_id": result.source_id,
        "feed_url": result.feed_url,
        "fetched": result.fetched,
        "fetched_at": result.fetched_at.isoformat(),
        "http_status": result.http_status,
        "content_type": result.content_type,
        "item_count": result.item_count,
        "storage": {
            "database": args.db,
            "run_id": stored.run_id,
            "new_items": stored.stored_count,
            "duplicates": stored.duplicate_count,
            "changed_items": stored.changed_count,
        },
        "error": result.error,
        "items": [asdict(item) for item in result.items],
        "qualification": "A_VERIFIER — aucune preuve de recrutement hors UE ou de visa n'est inférée",
    }
    rendered = json.dumps(report, ensure_ascii=False, indent=2, default=_json_default) + "\n"
    if args.output:
        from pathlib import Path
        target = Path(args.output)
        target.parent.mkdir(parents=True, exist_ok=True)
        temporary = target.with_suffix(target.suffix + ".tmp")
        temporary.write_text(rendered, encoding="utf-8")
        temporary.replace(target)
        print(f"Rapport exporté: {target}")
        print(f"Collecte enregistrée en base (run #{stored.run_id}) : {stored.stored_count} nouvelle(s), {stored.duplicate_count} doublon(s), {stored.changed_count} modifiée(s)")
    else:
        print(rendered, end="")
    return 0 if result.fetched else 2


if __name__ == "__main__":
    raise SystemExit(main())
