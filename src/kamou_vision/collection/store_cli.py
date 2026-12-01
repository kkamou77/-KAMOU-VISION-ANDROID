"""CLI de consultation/export du journal de collecte."""
from __future__ import annotations
import argparse
import json
from kamou_vision.collection.store import CollectionStore


def main() -> int:
    parser = argparse.ArgumentParser(description="Rapport de collecte KAMOU VISION")
    parser.add_argument("--db", default="data/collection.sqlite3", help="Base SQLite")
    parser.add_argument("--export", help="Chemin du rapport JSON")
    args = parser.parse_args()
    store = CollectionStore(args.db)
    if args.export:
        print(store.export_report(args.export))
    print(json.dumps(store.summary(), ensure_ascii=False, indent=2))
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
