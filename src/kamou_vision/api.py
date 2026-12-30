"""API de consultation KAMOU VISION.

Les éléments RSS restent non qualifiés : cette API ne confirme ni l'employeur,
ni l'éligibilité hors UE, ni le recrutement depuis le Sénégal, ni le visa.
"""
from __future__ import annotations

import os
import re
import sqlite3
import base64
import hashlib
import hmac
import json
import math
import secrets
import time
from datetime import datetime, timezone
import urllib.parse
import urllib.request
import urllib.error
from pathlib import Path
from fastapi import FastAPI, HTTPException, Query, Depends, Header
from pydantic import BaseModel, Field
from kamou_vision.collection.source_registry import publication_metadata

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
        "localities_status": "SEARCHABLE_VIA_ANSD_RGPH5",
        "localities_endpoint": "/api/v1/senegal/localities",
        "localities_source": "ANSD, RGPH-5 2023, via 221",
        "localities_license": "CC-BY-4.0",
    }


_LOCALITY_CACHE: dict[str, tuple[float, dict]] = {}
_LOCALITY_CACHE_TTL = 6 * 60 * 60


@app.get("/api/v1/senegal/localities")
def senegal_localities(
    q: str = Query(min_length=2, max_length=100),
    level: str = Query(default="commune,ville", max_length=40),
    limit: int = Query(default=50, ge=1, le=100),
):
    """Recherche les villes et communes dans le référentiel ANSD RGPH-5 2023 via 221."""
    allowed_levels = {"commune", "ville"}
    requested_levels = {part.strip() for part in level.split(",") if part.strip()}
    if not requested_levels or not requested_levels.issubset(allowed_levels):
        raise HTTPException(status_code=422, detail="Niveaux géographiques non autorisés")
    cache_key = q.strip().casefold() + "|" + ",".join(sorted(requested_levels)) + "|" + str(limit)
    cached = _LOCALITY_CACHE.get(cache_key)
    now = time.time()
    if cached and now - cached[0] < _LOCALITY_CACHE_TTL:
        return cached[1]
    items_by_id: dict[str, dict] = {}
    request = None
    try:
        for requested_level in sorted(requested_levels):
            params = urllib.parse.urlencode({
                "q": q.strip(),
                "level": requested_level,
                "per_page": limit,
            })
            url = "https://apps.orvlabs.com/v1/geographie?" + params
            request = urllib.request.Request(
                url,
                headers={"Accept": "application/json", "User-Agent": "KAMOU-VISION/1.0 (ANSD-RGPH5-locality-search)"},
            )
            with urllib.request.urlopen(request, timeout=8) as response:
                payload = json.loads(response.read(2 * 1024 * 1024).decode("utf-8"))
            if not isinstance(payload, dict) or not isinstance(payload.get("data"), list):
                raise ValueError("Schéma de réponse géographique inattendu")
            for item in payload["data"]:
                if isinstance(item, dict) and item.get("level") == requested_level:
                    key = str(item.get("id") or (requested_level + ":" + str(item.get("search_key") or item.get("name_source"))))
                    items_by_id[key] = item
        items = list(items_by_id.values())[:limit]
        result = {
            "country_code": "SN",
            "source": "ANSD, RGPH-5 2023, via 221",
            "license": "CC-BY-4.0",
            "items": items,
            "count": len(items),
        }
        _LOCALITY_CACHE[cache_key] = (now, result)
        return result
    except (urllib.error.URLError, TimeoutError, OSError, ValueError, json.JSONDecodeError) as exc:
        if cached:
            return cached[1]
        raise HTTPException(
            status_code=503,
            detail="Répertoire géographique temporairement indisponible. Réessayez ou saisissez la ville manuellement.",
        ) from exc

@app.get("/api/v1/opportunities")
def opportunities(
    limit: int = Query(default=200, ge=1, le=200),
    offset: int = Query(default=0, ge=0, le=100000),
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
            total = db.execute(
                "SELECT COUNT(*) FROM feed_items" + where,
                params,
            ).fetchone()[0]
            rows = db.execute(
                "SELECT * FROM feed_items" + where + " ORDER BY first_seen_at DESC LIMIT ? OFFSET ?",
                (*params, limit, offset),
            ).fetchall()
    except sqlite3.Error as exc:
        raise HTTPException(status_code=503, detail="Base de collecte indisponible") from exc
    return {
        "schema_version": 1,
        "status": "ok",
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "total": total,
        "limit": limit,
        "offset": offset,
        "items": [
            {
                **publication_metadata(str(row["source_id"])),
                "id": f"{row['source_id']}:{row['item_id']}",
                "title": row["title"],
                "employer": row["employer"] if "employer" in row.keys() else "",
                "country": row["country"] if "country" in row.keys() else "",
                "location": row["location"] if "location" in row.keys() else "",
                "status": row["verification_status"],
                "url": row["url"],
                "summary": row["summary"],
                "published_at": row["published_at"],
                "first_seen_at": row["first_seen_at"],
                "last_seen_at": row["last_seen_at"],
                "collected_at": row["last_seen_at"],
                "last_verified_at": None,
                "review_due_at": None,
                "source_id": row["source_id"],
            } for row in rows
        ],
    }


# Annonces d'employeurs : stockage séparé du registre de collecte en lecture seule.
# Les annonces restent en attente de modération avant toute visibilité publique.
def employer_database_path() -> Path:
    return Path(os.environ.get("KAMOU_EMPLOYER_DATABASE", "data/employers.sqlite3"))


def employer_connect():
    path = employer_database_path()
    path.parent.mkdir(parents=True, exist_ok=True)
    db = sqlite3.connect(path, timeout=10)
    db.row_factory = sqlite3.Row
    db.execute("PRAGMA foreign_keys = ON")
    db.execute("PRAGMA journal_mode = WAL")
    db.executescript("""
        CREATE TABLE IF NOT EXISTS employers (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            email TEXT NOT NULL UNIQUE,
            company_name TEXT NOT NULL,
            password_hash TEXT NOT NULL,
            created_at INTEGER NOT NULL
        );
        CREATE TABLE IF NOT EXISTS employer_jobs (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            employer_id INTEGER NOT NULL REFERENCES employers(id),
            title TEXT NOT NULL,
            region_code TEXT NOT NULL,
            city TEXT NOT NULL,
            description TEXT NOT NULL,
            created_at INTEGER NOT NULL,
            status TEXT NOT NULL DEFAULT 'PENDING_REVIEW'
                CHECK(status IN ('PENDING_REVIEW','PUBLISHED','REJECTED')),
            reviewed_at INTEGER,
            latitude REAL,
            longitude REAL
        );
    """)
    db.executescript("""
        CREATE TABLE IF NOT EXISTS employer_job_reports (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            job_id INTEGER NOT NULL REFERENCES employer_jobs(id),
            reason TEXT NOT NULL,
            details TEXT NOT NULL DEFAULT '',
            created_at INTEGER NOT NULL,
            status TEXT NOT NULL DEFAULT 'OPEN'
                CHECK(status IN ('OPEN','RESOLVED')),
            resolved_at INTEGER
        );
        CREATE INDEX IF NOT EXISTS idx_employer_job_reports_open
        ON employer_job_reports(status, created_at);
    """)
    columns = {row["name"] for row in db.execute("PRAGMA table_info(employer_jobs)").fetchall()}
    if "latitude" not in columns:
        db.execute("ALTER TABLE employer_jobs ADD COLUMN latitude REAL")
    if "longitude" not in columns:
        db.execute("ALTER TABLE employer_jobs ADD COLUMN longitude REAL")
    db.execute("""
        CREATE INDEX IF NOT EXISTS idx_employer_jobs_public
        ON employer_jobs(status, region_code, city, created_at)
    """)
    return db


class EmployerRegistration(BaseModel):
    email: str = Field(min_length=6, max_length=254)
    company_name: str = Field(min_length=2, max_length=120)
    password: str = Field(min_length=12, max_length=128)


class EmployerLogin(BaseModel):
    email: str = Field(min_length=6, max_length=254)
    password: str = Field(min_length=1, max_length=128)


class EmployerJobDraft(BaseModel):
    title: str = Field(min_length=3, max_length=120)
    region_code: str = Field(pattern=r"^[A-Z]{2}$")
    city: str = Field(min_length=2, max_length=100)
    description: str = Field(min_length=20, max_length=5000)
    latitude: float | None = Field(default=None, ge=-90, le=90)
    longitude: float | None = Field(default=None, ge=-180, le=180)


def _email(value: str) -> str:
    value = value.strip().lower()
    if not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", value):
        raise HTTPException(status_code=422, detail="Adresse e-mail invalide")
    return value


def _password_hash(password: str, salt: bytes | None = None) -> str:
    salt = salt or secrets.token_bytes(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, 310_000)
    return base64.urlsafe_b64encode(salt).decode() + "$" + base64.urlsafe_b64encode(digest).decode()


def _password_matches(password: str, stored: str) -> bool:
    try:
        salt_text, digest_text = stored.split("$", 1)
        salt = base64.urlsafe_b64decode(salt_text.encode())
        expected = base64.urlsafe_b64decode(digest_text.encode())
        actual = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, 310_000)
        return hmac.compare_digest(actual, expected)
    except (ValueError, TypeError):
        return False


def _token_secret() -> bytes:
    secret = os.environ.get("KAMOU_EMPLOYER_TOKEN_SECRET", "")
    if len(secret) < 32:
        raise HTTPException(status_code=503, detail="Authentification non configurée sur le serveur")
    return secret.encode()


def _issue_token(employer_id: int) -> str:
    payload = base64.urlsafe_b64encode(json.dumps(
        {"sub": employer_id, "exp": int(time.time()) + 12 * 3600},
        separators=(",", ":"),
    ).encode()).rstrip(b"=")
    signature = hmac.new(_token_secret(), payload, hashlib.sha256).digest()
    return payload.decode() + "." + base64.urlsafe_b64encode(signature).rstrip(b"=").decode()


def _current_employer(authorization: str | None = Header(default=None)) -> int:
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="Authentification requise")
    try:
        payload_text, signature_text = authorization[7:].split(".", 1)
        payload = payload_text.encode()
        signature = base64.urlsafe_b64decode(signature_text + "=" * (-len(signature_text) % 4))
        expected = hmac.new(_token_secret(), payload, hashlib.sha256).digest()
        if not hmac.compare_digest(signature, expected):
            raise ValueError("signature")
        decoded = json.loads(base64.urlsafe_b64decode(payload_text + "=" * (-len(payload_text) % 4)))
        if int(decoded["exp"]) <= int(time.time()):
            raise ValueError("expired")
        return int(decoded["sub"])
    except HTTPException:
        raise
    except Exception as exc:
        raise HTTPException(status_code=401, detail="Jeton invalide ou expiré") from exc


@app.post("/api/v1/employers/register", status_code=201)
def register_employer(data: EmployerRegistration):
    email = _email(data.email)
    company = data.company_name.strip()
    if len(company) < 2:
        raise HTTPException(status_code=422, detail="Nom d'entreprise invalide")
    password_hash = _password_hash(data.password)
    try:
        with employer_connect() as db:
            cursor = db.execute(
                "INSERT INTO employers(email,company_name,password_hash,created_at) VALUES(?,?,?,?)",
                (email, company, password_hash, int(time.time())),
            )
            employer_id = cursor.lastrowid
    except sqlite3.IntegrityError as exc:
        raise HTTPException(status_code=409, detail="Cette adresse e-mail est déjà utilisée") from exc
    return {"employer_id": employer_id, "status": "CREATED", "message": "Compte créé. Vérification de l'entreprise requise avant publication."}


@app.post("/api/v1/employers/login")
def login_employer(data: EmployerLogin):
    email = _email(data.email)
    with employer_connect() as db:
        row = db.execute("SELECT id,password_hash,company_name FROM employers WHERE email=?", (email,)).fetchone()
    if row is None or not _password_matches(data.password, row["password_hash"]):
        raise HTTPException(status_code=401, detail="Identifiants incorrects")
    return {
        "access_token": _issue_token(int(row["id"])),
        "token_type": "bearer",
        "expires_in": 43200,
        "company_name": row["company_name"],
    }


@app.post("/api/v1/employers/jobs", status_code=201)
def create_employer_job(data: EmployerJobDraft, employer_id: int = Depends(_current_employer)):
    if data.region_code not in {code for code, _ in SENEGAL_REGIONS}:
        raise HTTPException(status_code=422, detail="Code de région inconnu")
    if (data.latitude is None) != (data.longitude is None):
        raise HTTPException(status_code=422, detail="Latitude et longitude doivent être fournies ensemble")
    if data.latitude is not None and not (12.0 <= data.latitude <= 17.5 and -18.0 <= data.longitude <= -11.0):
        raise HTTPException(status_code=422, detail="Les coordonnées doivent correspondre à un lieu situé au Sénégal")
    with employer_connect() as db:
        cursor = db.execute(
            """INSERT INTO employer_jobs
               (employer_id,title,region_code,city,description,created_at,status,latitude,longitude)
               VALUES(?,?,?,?,?,?,'PENDING_REVIEW',?,?)""",
            (employer_id, data.title.strip(), data.region_code, data.city.strip(),
             data.description.strip(), int(time.time()), data.latitude, data.longitude),
        )
        job_id = cursor.lastrowid
    return {"job_id": job_id, "status": "PENDING_REVIEW", "public": False}


@app.get("/api/v1/senegal/jobs")
def search_employer_jobs(
    region_code: str | None = Query(default=None, pattern=r"^[A-Z]{2}$"),
    city: str | None = Query(default=None, min_length=2, max_length=100),
    q: str | None = Query(default=None, min_length=2, max_length=120),
    latitude: float | None = Query(default=None, ge=-90, le=90),
    longitude: float | None = Query(default=None, ge=-180, le=180),
    radius_km: float = Query(default=25, ge=1, le=100),
    limit: int = Query(default=50, ge=1, le=100),
):
    if (latitude is None) != (longitude is None):
        raise HTTPException(status_code=422, detail="Latitude et longitude doivent être fournies ensemble")
    if latitude is not None and not (12.0 <= latitude <= 17.5 and -18.0 <= longitude <= -11.0):
        raise HTTPException(status_code=422, detail="La position doit se trouver au Sénégal")
    clauses = ["j.status='PUBLISHED'"]
    params: list[object] = []
    if region_code:
        if region_code not in {code for code, _ in SENEGAL_REGIONS}:
            raise HTTPException(status_code=422, detail="Code de région inconnu")
        clauses.append("j.region_code=?")
        params.append(region_code)
    if city:
        clauses.append("lower(j.city)=lower(?)")
        params.append(city.strip())
    if q:
        # Les caractères %, _ et \ sont du texte saisi par l'utilisateur,
        # pas des jokers SQL. On conserve une recherche littérale prévisible.
        needle = q.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        clauses.append("(j.title LIKE ? ESCAPE '\\' OR j.description LIKE ? ESCAPE '\\')")
        params.extend((f"%{needle}%", f"%{needle}%"))
    if latitude is not None and longitude is not None:
        lat_delta = radius_km / 110.574
        lon_delta = radius_km / max(1.0, 111.320 * math.cos(math.radians(latitude)))
        clauses.extend(("j.latitude IS NOT NULL", "j.longitude IS NOT NULL",
                        "j.latitude BETWEEN ? AND ?", "j.longitude BETWEEN ? AND ?"))
        params.extend((latitude - lat_delta, latitude + lat_delta,
                       longitude - lon_delta, longitude + lon_delta))
    nearby_search = latitude is not None and longitude is not None
    # In nearby mode, fetch a wider candidate set before exact radius filtering.
    # Applying the public result limit first could hide closer matches behind
    # newer jobs that are inside the bounding box but outside the true radius.
    candidate_limit = 1000 if nearby_search else limit
    with employer_connect() as db:
        rows = db.execute(
            """SELECT j.id,j.title,j.region_code,j.city,j.description,j.created_at,
                      j.latitude,j.longitude,e.company_name
               FROM employer_jobs j JOIN employers e ON e.id=j.employer_id
               WHERE """ + " AND ".join(clauses) + " ORDER BY j.created_at DESC LIMIT ?",
            (*params, candidate_limit),
        ).fetchall()
    items = [dict(row) for row in rows]
    if nearby_search:
        def distance_km(item):
            lat1, lon1 = math.radians(latitude), math.radians(longitude)
            lat2, lon2 = math.radians(item["latitude"]), math.radians(item["longitude"])
            dlat, dlon = lat2 - lat1, lon2 - lon1
            a = math.sin(dlat / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin(dlon / 2) ** 2
            return 6371.0088 * 2 * math.asin(math.sqrt(a))
        for item in items:
            item["distance_km"] = distance_km(item)
        items = [item for item in items if item["distance_km"] <= radius_km]
        items.sort(key=lambda item: (item["distance_km"], -item["created_at"]))
        for item in items:
            item["distance_km"] = round(item["distance_km"], 1)
    items = items[:limit]
    return {"items": items, "count": len(items)}


@app.post("/api/v1/admin/jobs/{job_id}/publish")
def publish_employer_job(job_id: int, x_admin_token: str | None = Header(default=None)):
    admin_token = os.environ.get("KAMOU_ADMIN_TOKEN", "")
    if len(admin_token) < 32 or not x_admin_token or not hmac.compare_digest(admin_token, x_admin_token):
        raise HTTPException(status_code=403, detail="Action réservée à la modération")
    with employer_connect() as db:
        cursor = db.execute(
            "UPDATE employer_jobs SET status='PUBLISHED', reviewed_at=? WHERE id=? AND status='PENDING_REVIEW'",
            (int(time.time()), job_id),
        )
        if cursor.rowcount != 1:
            raise HTTPException(status_code=404, detail="Annonce introuvable ou déjà traitée")
    return {"job_id": job_id, "status": "PUBLISHED"}


@app.get("/api/v1/employers/jobs")
def list_employer_jobs(employer_id: int = Depends(_current_employer)):
    """Liste uniquement les annonces appartenant à l'employeur connecté."""
    with employer_connect() as db:
        rows = db.execute(
            """SELECT id,title,region_code,city,description,created_at,status,reviewed_at,latitude,longitude
               FROM employer_jobs WHERE employer_id=? ORDER BY created_at DESC,id DESC""",
            (employer_id,),
        ).fetchall()
    return {"items": [dict(row) for row in rows], "count": len(rows)}


def _require_admin_token(x_admin_token: str | None) -> None:
    admin_token = os.environ.get("KAMOU_ADMIN_TOKEN", "")
    if len(admin_token) < 32 or not x_admin_token or not hmac.compare_digest(admin_token, x_admin_token):
        raise HTTPException(status_code=403, detail="Action réservée à la modération")


@app.get("/api/v1/admin/jobs/pending")
def list_pending_employer_jobs(x_admin_token: str | None = Header(default=None)):
    """File de modération; les coordonnées sont celles du chantier, si fournies."""
    _require_admin_token(x_admin_token)
    with employer_connect() as db:
        rows = db.execute(
            """SELECT j.id,j.title,j.region_code,j.city,j.description,j.created_at,
                      j.latitude,j.longitude,e.company_name,e.email
               FROM employer_jobs j JOIN employers e ON e.id=j.employer_id
               WHERE j.status='PENDING_REVIEW' ORDER BY j.created_at ASC,j.id ASC"""
        ).fetchall()
    return {"items": [dict(row) for row in rows], "count": len(rows)}


@app.post("/api/v1/admin/jobs/{job_id}/reject")
def reject_employer_job(job_id: int, x_admin_token: str | None = Header(default=None)):
    """Refuse une annonce en attente sans la rendre visible publiquement."""
    _require_admin_token(x_admin_token)
    with employer_connect() as db:
        cursor = db.execute(
            "UPDATE employer_jobs SET status='REJECTED', reviewed_at=? WHERE id=? AND status='PENDING_REVIEW'",
            (int(time.time()), job_id),
        )
        if cursor.rowcount != 1:
            raise HTTPException(status_code=404, detail="Annonce introuvable ou déjà traitée")
    return {"job_id": job_id, "status": "REJECTED"}


class EmployerJobReport(BaseModel):
    reason: str = Field(min_length=3, max_length=40)
    details: str = Field(default="", max_length=2000)


@app.post("/api/v1/senegal/jobs/{job_id}/reports", status_code=201)
def report_published_job(job_id: int, data: EmployerJobReport):
    """Signale une annonce publiée; aucun retrait automatique n'est effectué."""
    allowed_reasons = {"SCAM", "FALSE_INFORMATION", "DISCRIMINATION", "EXPIRED", "OTHER"}
    reason = data.reason.strip().upper()
    if reason not in allowed_reasons:
        raise HTTPException(status_code=422, detail="Motif de signalement non reconnu")
    with employer_connect() as db:
        exists = db.execute(
            "SELECT id FROM employer_jobs WHERE id=? AND status='PUBLISHED'", (job_id,)
        ).fetchone()
        if exists is None:
            raise HTTPException(status_code=404, detail="Annonce publiée introuvable")
        cursor = db.execute(
            """INSERT INTO employer_job_reports(job_id,reason,details,created_at,status)
               VALUES(?,?,?,?, 'OPEN')""",
            (job_id, reason, data.details.strip(), int(time.time())),
        )
        report_id = cursor.lastrowid
    return {"report_id": report_id, "job_id": job_id, "status": "OPEN"}


@app.get("/api/v1/admin/job-reports")
def list_open_job_reports(x_admin_token: str | None = Header(default=None)):
    """Liste les signalements ouverts, réservée à la modération."""
    _require_admin_token(x_admin_token)
    with employer_connect() as db:
        rows = db.execute(
            """SELECT r.id AS report_id,r.job_id,r.reason,r.details,r.created_at,
                      j.title,j.city,j.region_code,e.company_name
               FROM employer_job_reports r
               JOIN employer_jobs j ON j.id=r.job_id
               JOIN employers e ON e.id=j.employer_id
               WHERE r.status='OPEN'
               ORDER BY r.created_at ASC,r.id ASC"""
        ).fetchall()
    return {"items": [dict(row) for row in rows], "count": len(rows)}


@app.post("/api/v1/admin/job-reports/{report_id}/resolve")
def resolve_job_report(report_id: int, remove_listing: bool = Query(default=False),
                       x_admin_token: str | None = Header(default=None)):
    """Clôture un signalement; retrait uniquement sur décision explicite."""
    _require_admin_token(x_admin_token)
    with employer_connect() as db:
        row = db.execute(
            "SELECT job_id FROM employer_job_reports WHERE id=? AND status='OPEN'",
            (report_id,),
        ).fetchone()
        if row is None:
            raise HTTPException(status_code=404, detail="Signalement introuvable ou déjà traité")
        if remove_listing:
            db.execute(
                "UPDATE employer_jobs SET status='REJECTED', reviewed_at=? WHERE id=? AND status='PUBLISHED'",
                (int(time.time()), int(row["job_id"])),
            )
        db.execute(
            "UPDATE employer_job_reports SET status='RESOLVED', resolved_at=? WHERE id=? AND status='OPEN'",
            (int(time.time()), report_id),
        )
    return {"report_id": report_id, "status": "RESOLVED", "listing_removed": bool(remove_listing)}
