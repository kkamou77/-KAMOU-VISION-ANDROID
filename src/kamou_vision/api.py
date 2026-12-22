"""API de consultation KAMOU VISION.

Les éléments RSS restent non qualifiés : cette API ne confirme ni l'employeur,
ni l'éligibilité hors UE, ni le recrutement depuis le Sénégal, ni le visa.
"""
from __future__ import annotations

import os
import sqlite3
from pathlib import Path
from fastapi import FastAPI, HTTPException, Query

app = FastAPI(title="KAMOU VISION API", version="0.3.0")

SENEGAL_REGIONS = (
    ("DK", "Dakar"),
    ("DB", "Diourbel"),
    ("FK", "Fatick"),
    ("KA", "Kaffrine"),
    ("KL", "Kaolack"),
    ("KE", "Kédougou"),
    ("KD", "Kolda"),
    ("LG", "Louga"),
    ("MT", "Matam"),
    ("SL", "Saint-Louis"),
    ("SE", "Sédhiou"),
    ("TC", "Tambacounda"),
    ("TH", "Thiès"),
    ("ZG", "Ziguinchor"),
)


def database_path() -> Path:
    return Path(os.environ.get("KAMOU_DATABASE", "data/collection.sqlite3"))


def connect():
    path = database_path()
    if not path.exists():
        raise HTTPException(status_code=503, detail="Base de collecte absente; initialiser le moteur de collecte")
    db = sqlite3.connect(f"file:{path}?mode=ro", uri=True, timeout=5)
    db.row_factory = sqlite3.Row
    return db


@app.get("/health")
def health():
    path = database_path()
    return {"status": "ok", "database_available": path.exists(), "service": "kamou-vision-api"}


@app.get("/api/v1/senegal/regions")
def senegal_regions():
    """Référentiel stable des 14 régions administratives du Sénégal."""
    return {
        "country_code": "SN",
        "regions": [{"code": code, "name": name} for code, name in SENEGAL_REGIONS],
        "count": len(SENEGAL_REGIONS),
        "localities_status": "NOT_YET_AVAILABLE",
    }


@app.get("/api/v1/opportunities")
def opportunities(
    limit: int = Query(default=50, ge=1, le=200),
    status: str | None = Query(default=None, min_length=1, max_length=40),
    q: str | None = Query(default=None, min_length=1, max_length=120),
):
    """Retourne les annonces collectées, avec filtres facultatifs sûrs."""
    clauses: list[str] = []
    params: list[object] = []
    if status:
        clauses.append("verification_status = ?")
        params.append(status.strip().upper())
    if q:
        needle = q.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        clauses.append("(title LIKE ? ESCAPE '\\' OR summary LIKE ? ESCAPE '\\')")
        params.extend((f"%{needle}%", f"%{needle}%"))
    where = (" WHERE " + " AND ".join(clauses)) if clauses else ""
    try:
        with connect() as db:
            rows = db.execute(
                """SELECT source_id,item_id,title,url,summary,published_at,
                          verification_status,first_seen_at,last_seen_at
                   FROM feed_items""" + where + " ORDER BY first_seen_at DESC LIMIT ?",
                (*params, limit),
            ).fetchall()
    except sqlite3.Error as exc:
        raise HTTPException(status_code=503, detail="Base de collecte indisponible") from exc
    return {"items": [
        {
            "id": f"{row['source_id']}:{row['item_id']}",
            "title": row["title"],
            "employer": "",
            "country": "",
            "status": row["verification_status"],
            "url": row["url"],
            "summary": row["summary"],
            "published_at": row["published_at"],
            "first_seen_at": row["first_seen_at"],
            "last_seen_at": row["last_seen_at"],
            "source_id": row["source_id"],
        } for row in rows
    ]}
