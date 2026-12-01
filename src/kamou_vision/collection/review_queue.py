"""File de tri manuel des annonces issues des collectes RSS/Atom.

Les champs que le flux ne fournit pas (employeur, lieu, domaine employeur)
restent vides. Aucun nom d'employeur n'est déduit du titre ou de l'URL.
"""
from __future__ import annotations

import json
from pathlib import Path
from datetime import datetime, timezone

from kamou_vision.collection.store import CollectionStore


def build_review_queue(store: CollectionStore, *, limit: int = 1000) -> dict:
    if not 1 <= limit <= 10000:
        raise ValueError("limit doit être compris entre 1 et 10000")
    with store._connect() as db:
        rows = [dict(row) for row in db.execute(
            """SELECT source_id,item_id,fingerprint,title,url,summary,published_at,
                      first_seen_at,last_seen_at,change_count,verification_status
               FROM feed_items ORDER BY last_seen_at DESC LIMIT ?""", (limit,))]
    offers = []
    for row in rows:
        offers.append({
            **row,
            "employer_name": "",
            "location": "",
            "employer_domain_candidate": "",
            "review_status": "A_COMPLETER",
            "review_notes": "",
        })
    return {
        "schema_version": 1,
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "count": len(offers),
        "qualification": "A_VERIFIER",
        "instructions": [
            "Compléter manuellement employeur et lieu à partir de l'annonce source.",
            "Ne pas déduire l'employeur du nom de domaine du portail.",
            "Un domaine employeur reste candidat jusqu'à validation humaine documentée.",
            "Cette file ne confirme ni l'activité actuelle de l'offre, ni le recrutement hors UE, ni le visa.",
        ],
        "offers": offers,
    }


def export_review_queue(store: CollectionStore, path: str | Path, *, limit: int = 1000) -> Path:
    target = Path(path)
    target.parent.mkdir(parents=True, exist_ok=True)
    payload = json.dumps(build_review_queue(store, limit=limit), ensure_ascii=False, indent=2) + "\n"
    temporary = target.with_suffix(target.suffix + ".tmp")
    temporary.write_text(payload, encoding="utf-8")
    temporary.replace(target)
    return target
