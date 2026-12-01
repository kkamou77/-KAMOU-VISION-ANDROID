"""Export d'une file de qualification humaine depuis la base de collectes."""
from __future__ import annotations
import argparse
from kamou_vision.collection.store import CollectionStore
from kamou_vision.collection.review_queue import export_review_queue


def main() -> int:
    parser = argparse.ArgumentParser(description="Exporter les annonces à examiner manuellement")
    parser.add_argument("--db", default="data/collection.sqlite3", help="Base SQLite des collectes")
    parser.add_argument("--output", required=True, help="Fichier JSON de la file de revue")
    parser.add_argument("--limit", type=int, default=1000, help="Nombre maximal d'annonces (1-10000)")
    args = parser.parse_args()
    try:
        path = export_review_queue(CollectionStore(args.db), args.output, limit=args.limit)
    except (OSError, ValueError) as exc:
        parser.error(str(exc))
    print(path)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
