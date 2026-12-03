"""Exporte le flux public statique consommé par l'application Android."""
from __future__ import annotations
import argparse, json
from datetime import datetime, timezone
from pathlib import Path
from kamou_vision.collection.store import CollectionStore

def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--db", default="data/collection.sqlite3")
    parser.add_argument("--output", default="docs/api/v1/opportunities.json")
    args = parser.parse_args()
    db_path = Path(args.db)
    if not db_path.exists():
        CollectionStore(db_path).close()
    with CollectionStore(db_path) as store:
        with store._connect() as db:
            rows = db.execute("""SELECT source_id,item_id,title,url,summary,published_at,
                verification_status,first_seen_at,last_seen_at
                FROM feed_items ORDER BY first_seen_at DESC LIMIT 500""").fetchall()
            items = [{
                "id": f"{row['source_id']}:{row['item_id']}",
                "title": row["title"], "employer": "", "country": "",
                "status": row["verification_status"], "url": row["url"],
                "summary": row["summary"], "published_at": row["published_at"],
                "first_seen_at": row["first_seen_at"], "last_seen_at": row["last_seen_at"],
                "source_id": row["source_id"]
            } for row in rows]
    payload = {
        "schema_version": 1,
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "status": "DONNEES_A_VERIFIER" if items else "AUCUNE_OFFRE_COLLECTEE",
        "items": items
    }
    target = Path(args.output)
    target.parent.mkdir(parents=True, exist_ok=True)
    tmp = target.with_suffix(target.suffix + ".tmp")
    tmp.write_text(json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    tmp.replace(target)
    print(json.dumps({"output": str(target), "items": len(items), "status": payload["status"]}))
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
