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
import uuid
import urllib.parse
import urllib.request
import urllib.error
from pathlib import Path
from fastapi import FastAPI, HTTPException, Query, Depends, Header, Request
from starlette.responses import FileResponse
from pydantic import BaseModel, Field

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

def _feed_publication_metadata(source_id: str, title: str, summary: str) -> dict:
    """Métadonnées territoriales vérifiées pour les flux institutionnels connus."""
    if source_id != "sn_fodem_dakar":
        return {
            "country": "",
            "country_code": "",
            "region": "",
            "city": "",
            "location": "",
            "publication_type": "INFORMATION",
            "status": "",
            "category": "Informations",
            "source_name": "Source institutionnelle",
            "source_reference_url": "",
        }

    searchable = f"{title} {summary}".casefold()
    programme_terms = (
        "incubasport", "dak’promess", "dak'promess", "dakpromess",
        "appel à candidatures", "demande de financement", "financement",
        "formation", "cepep", "coopérative", "cooperative", "programme",
    )
    is_programme = any(term in searchable for term in programme_terms)
    is_closed = any(term in searchable for term in (
        "appel à candidatures clos", "candidatures closes", "inscriptions closes",
        "campagne de candidatures terminée", "appel clos",
    ))
    if any(term in searchable for term in ("incubasport", "formation", "appel à candidatures")):
        category = "Formation et appels à candidatures"
    elif any(term in searchable for term in ("financement", "dak’promess", "dak'promess",
                                               "dakpromess", "coopérative", "cooperative")):
        category = "Financement et économie sociale"
    else:
        category = "Actualités municipales"

    return {
        "country": "Sénégal",
        "country_code": "SN",
        "region": "Dakar",
        "city": "Dakar",
        "location": "Dakar, Sénégal",
        "publication_type": "PROGRAMME_MUNICIPAL" if is_programme else "INFORMATION",
        "status": "CLOTURE" if is_closed else "",
        "category": category,
        "source_name": "FODEM — Fonds de Développement et de Solidarité Municipal",
        "source_reference_url": "https://fodem.sn/",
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
    items = []
    for row in rows:
        metadata = _feed_publication_metadata(row["source_id"], row["title"], row["summary"])
        items.append({
            "id": f"{row['source_id']}:{row['item_id']}",
            "title": row["title"],
            "employer": "",
            "country": metadata["country"],
            "country_code": metadata["country_code"],
            "region": metadata["region"],
            "city": metadata["city"],
            "location": metadata["location"],
            "status": metadata["status"] or row["verification_status"],
            "url": row["url"],
            "summary": row["summary"],
            "published_at": row["published_at"],
            "first_seen_at": row["first_seen_at"],
            "last_seen_at": row["last_seen_at"],
            "collected_at": row["last_seen_at"],
            "publication_type": metadata["publication_type"],
            "category": metadata["category"],
            "source_name": metadata["source_name"],
            "source_reference_url": metadata["source_reference_url"],
            "author_type": "INSTITUTIONAL",
            "source_id": row["source_id"],
        })
    return {"items": items}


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
        row = db.execute("SELECT id,password_hash FROM employers WHERE email=?", (email,)).fetchone()
    if row is None or not _password_matches(data.password, row["password_hash"]):
        raise HTTPException(status_code=401, detail="Identifiants incorrects")
    return {"access_token": _issue_token(int(row["id"])), "token_type": "bearer", "expires_in": 43200}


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


# Marketplace communautaire : annonces publiées par les membres.
# Toute annonce est modérée avant sa diffusion publique.
def member_database_path() -> Path:
    return Path(os.environ.get("KAMOU_MEMBER_DATABASE", "data/members.sqlite3"))


def member_media_directory() -> Path:
    return Path(os.environ.get("KAMOU_MEDIA_DIRECTORY", "data/marketplace_media"))


def member_connect():
    path = member_database_path()
    path.parent.mkdir(parents=True, exist_ok=True)
    db = sqlite3.connect(path, timeout=10)
    db.row_factory = sqlite3.Row
    db.execute("PRAGMA foreign_keys = ON")
    db.execute("PRAGMA journal_mode = WAL")
    db.executescript("""
        CREATE TABLE IF NOT EXISTS members (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            email TEXT NOT NULL UNIQUE,
            display_name TEXT NOT NULL,
            password_hash TEXT NOT NULL,
            created_at INTEGER NOT NULL
        );
        CREATE TABLE IF NOT EXISTS member_listings (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            member_id INTEGER NOT NULL REFERENCES members(id),
            title TEXT NOT NULL,
            category TEXT NOT NULL,
            description TEXT NOT NULL,
            price REAL,
            currency TEXT NOT NULL DEFAULT 'XOF',
            country_code TEXT NOT NULL,
            country TEXT NOT NULL,
            region TEXT NOT NULL DEFAULT '',
            city TEXT NOT NULL,
            commune TEXT NOT NULL DEFAULT '',
            latitude REAL,
            longitude REAL,
            contact_phone TEXT NOT NULL DEFAULT '',
            image_urls TEXT NOT NULL DEFAULT '[]',
            created_at INTEGER NOT NULL,
            reviewed_at INTEGER,
            removed_at INTEGER,
            status TEXT NOT NULL DEFAULT 'PENDING_REVIEW'
                CHECK(status IN ('PENDING_REVIEW','PUBLISHED','REJECTED'))
        );
        CREATE INDEX IF NOT EXISTS idx_member_listings_public
            ON member_listings(status, country_code, city, created_at);
        CREATE INDEX IF NOT EXISTS idx_member_listings_owner
            ON member_listings(member_id, created_at DESC);
    """)
    # Backward-compatible migration for databases created before member withdrawal.
    columns = {row["name"] for row in db.execute("PRAGMA table_info(member_listings)").fetchall()}
    if "removed_at" not in columns:
        db.execute("ALTER TABLE member_listings ADD COLUMN removed_at INTEGER")
    return db


class MemberRegistration(BaseModel):
    email: str = Field(min_length=6, max_length=254)
    display_name: str = Field(min_length=2, max_length=80)
    password: str = Field(min_length=12, max_length=128)


class MemberLogin(BaseModel):
    email: str = Field(min_length=6, max_length=254)
    password: str = Field(min_length=1, max_length=128)


class MemberListingDraft(BaseModel):
    title: str = Field(min_length=3, max_length=120)
    category: str = Field(min_length=2, max_length=50)
    description: str = Field(min_length=10, max_length=3000)
    price: float | None = Field(default=None, ge=0, le=1_000_000_000)
    currency: str = Field(default="XOF", pattern=r"^[A-Z]{3}$")
    country_code: str = Field(min_length=2, max_length=2, pattern=r"^[A-Z]{2}$")
    country: str = Field(min_length=2, max_length=80)
    region: str = Field(default="", max_length=100)
    city: str = Field(min_length=2, max_length=100)
    commune: str = Field(default="", max_length=100)
    latitude: float | None = Field(default=None, ge=-90, le=90)
    longitude: float | None = Field(default=None, ge=-180, le=180)
    contact_phone: str = Field(default="", max_length=30)
    image_urls: list[str] = Field(default_factory=list, max_length=5)


def _issue_member_token(member_id: int) -> str:
    payload = base64.urlsafe_b64encode(json.dumps(
        {"sub": member_id, "typ": "member", "exp": int(time.time()) + 30 * 24 * 3600},
        separators=(",", ":"),
    ).encode()).rstrip(b"=")
    signature = hmac.new(_token_secret(), payload, hashlib.sha256).digest()
    return payload.decode() + "." + base64.urlsafe_b64encode(signature).rstrip(b"=").decode()


def _current_member(authorization: str | None = Header(default=None)) -> int:
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="Connexion requise pour publier une annonce")
    try:
        payload_text, signature_text = authorization[7:].split(".", 1)
        payload = payload_text.encode()
        signature = base64.urlsafe_b64decode(signature_text + "=" * (-len(signature_text) % 4))
        expected = hmac.new(_token_secret(), payload, hashlib.sha256).digest()
        if not hmac.compare_digest(signature, expected):
            raise ValueError("signature")
        decoded = json.loads(base64.urlsafe_b64decode(payload_text + "=" * (-len(payload_text) % 4)))
        if decoded.get("typ") != "member" or int(decoded["exp"]) <= int(time.time()):
            raise ValueError("type or expiry")
        return int(decoded["sub"])
    except Exception as exc:
        raise HTTPException(status_code=401, detail="Session invalide ou expirée") from exc


def _is_safe_public_https_url(value: str) -> bool:
    try:
        parsed = urllib.parse.urlsplit(value.strip())
        return (
            parsed.scheme.lower() == "https"
            and bool(parsed.hostname)
            and parsed.username is None
            and parsed.password is None
            and parsed.port in (None, 443)
        )
    except ValueError:
        return False


@app.put("/api/v1/marketplace/images", status_code=201)
async def upload_member_marketplace_image(
    request: Request,
    member_id: int = Depends(_current_member),
):
    """Upload one raster image; media files live outside the public web root."""
    content_type = request.headers.get("content-type", "").split(";", 1)[0].strip().lower()
    extensions = {
        "image/jpeg": ("jpg", lambda data: data.startswith(bytes.fromhex("FFD8FF"))),
        "image/png": ("png", lambda data: data.startswith(bytes.fromhex("89504E470D0A1A0A"))),
        "image/webp": ("webp", lambda data: len(data) >= 12 and data[:4] == b"RIFF" and data[8:12] == b"WEBP"),
    }
    if content_type not in extensions:
        raise HTTPException(status_code=415, detail="Format accepté : JPEG, PNG ou WebP")
    extension, signature_check = extensions[content_type]
    content = bytearray()
    async for chunk in request.stream():
        if len(content) + len(chunk) > 5 * 1024 * 1024:
            raise HTTPException(status_code=413, detail="Chaque photo est limitée à 5 Mo")
        content.extend(chunk)
    if not content or not signature_check(bytes(content)):
        raise HTTPException(status_code=422, detail="Le fichier ne correspond pas à une image valide")
    filename = f"{uuid.uuid4().hex}.{extension}"
    directory = member_media_directory()
    try:
        directory.mkdir(parents=True, exist_ok=True)
        (directory / filename).write_bytes(content)
    except OSError as exc:
        raise HTTPException(status_code=503, detail="Stockage des photos indisponible") from exc
    return {
        "image_url": f"/api/v1/marketplace/images/{filename}",
        "size_bytes": len(content),
        "content_type": content_type,
    }


@app.get("/api/v1/marketplace/images/{filename}")
def get_marketplace_image(filename: str):
    match = re.fullmatch(r"([a-f0-9]{32})\.(jpg|png|webp)", filename)
    if not match:
        raise HTTPException(status_code=404, detail="Photo introuvable")
    path = member_media_directory() / filename
    if not path.is_file():
        raise HTTPException(status_code=404, detail="Photo introuvable")
    media_type = {"jpg": "image/jpeg", "png": "image/png", "webp": "image/webp"}[match.group(2)]
    return FileResponse(
        path,
        media_type=media_type,
        headers={"X-Content-Type-Options": "nosniff", "Cache-Control": "public, max-age=86400"},
    )


def _safe_listing_images(urls: list[str]) -> list[str]:
    if len(urls) > 5:
        raise HTTPException(status_code=422, detail="Cinq photos maximum")
    clean: list[str] = []
    for value in urls:
        url = value.strip()
        is_owned_media_path = bool(re.fullmatch(r"/api/v1/marketplace/images/[a-f0-9]{32}\.(jpg|png|webp)", url))
        if not is_owned_media_path and not _is_safe_public_https_url(url):
            raise HTTPException(status_code=422, detail="Chaque photo doit être une image hébergée par KAMOU VISION ou une adresse HTTPS valide")
        if url not in clean:
            clean.append(url)
    return clean


@app.post("/api/v1/members/register", status_code=201)
def register_member(data: MemberRegistration):
    email = _email(data.email)
    name = data.display_name.strip()
    if len(name) < 2:
        raise HTTPException(status_code=422, detail="Nom public invalide")
    try:
        with member_connect() as db:
            cursor = db.execute(
                "INSERT INTO members(email,display_name,password_hash,created_at) VALUES(?,?,?,?)",
                (email, name, _password_hash(data.password), int(time.time())),
            )
            member_id = cursor.lastrowid
    except sqlite3.IntegrityError as exc:
        raise HTTPException(status_code=409, detail="Cette adresse e-mail possède déjà un compte") from exc
    return {"member_id": member_id, "status": "CREATED"}


@app.post("/api/v1/members/login")
def login_member(data: MemberLogin):
    email = _email(data.email)
    with member_connect() as db:
        row = db.execute("SELECT id,password_hash FROM members WHERE email=?", (email,)).fetchone()
    if row is None or not _password_matches(data.password, row["password_hash"]):
        raise HTTPException(status_code=401, detail="Identifiants incorrects")
    return {"access_token": _issue_member_token(int(row["id"])), "token_type": "bearer", "expires_in": 2592000}


@app.post("/api/v1/marketplace/listings", status_code=201)
def create_member_listing(data: MemberListingDraft, member_id: int = Depends(_current_member)):
    if (data.latitude is None) != (data.longitude is None):
        raise HTTPException(status_code=422, detail="Latitude et longitude doivent être fournies ensemble")
    images = _safe_listing_images(data.image_urls)
    if data.country_code == "SN" and data.latitude is not None:
        if not (12.0 <= data.latitude <= 17.5 and -18.0 <= data.longitude <= -11.0):
            raise HTTPException(status_code=422, detail="Les coordonnées ne correspondent pas au Sénégal")
    with member_connect() as db:
        cursor = db.execute(
            """INSERT INTO member_listings
               (member_id,title,category,description,price,currency,country_code,country,
                region,city,commune,latitude,longitude,contact_phone,image_urls,created_at,status)
               VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?, 'PENDING_REVIEW')""",
            (member_id, data.title.strip(), data.category.strip(), data.description.strip(),
             data.price, data.currency, data.country_code, data.country.strip(), data.region.strip(),
             data.city.strip(), data.commune.strip(), data.latitude, data.longitude,
             data.contact_phone.strip(), json.dumps(images, ensure_ascii=False), int(time.time())),
        )
        listing_id = cursor.lastrowid
    return {"listing_id": listing_id, "status": "PENDING_REVIEW", "public": False,
            "message": "Annonce reçue. Elle sera visible après modération."}


@app.get("/api/v1/marketplace/listings")
def search_member_listings(
    country_code: str | None = Query(default=None, min_length=2, max_length=2, pattern=r"^[A-Z]{2}$"),
    region: str | None = Query(default=None, min_length=2, max_length=100),
    city: str | None = Query(default=None, min_length=2, max_length=100),
    commune: str | None = Query(default=None, min_length=2, max_length=100),
    category: str | None = Query(default=None, min_length=2, max_length=50),
    q: str | None = Query(default=None, min_length=2, max_length=120),
    latitude: float | None = Query(default=None, ge=-90, le=90),
    longitude: float | None = Query(default=None, ge=-180, le=180),
    radius_km: float = Query(default=25, ge=1, le=100),
    limit: int = Query(default=50, ge=1, le=100),
):
    if (latitude is None) != (longitude is None):
        raise HTTPException(status_code=422, detail="Latitude et longitude doivent être fournies ensemble")
    clauses = ["l.status='PUBLISHED'", "l.removed_at IS NULL"]
    params: list[object] = []
    for column, value in (("country_code", country_code), ("region", region), ("city", city),
                          ("commune", commune), ("category", category)):
        if value:
            clauses.append(f"lower(l.{column})=lower(?)")
            params.append(value.strip())
    if q:
        needle = q.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        clauses.append("(l.title LIKE ? ESCAPE '\\\\' OR l.description LIKE ? ESCAPE '\\\\')")
        params.extend((f"%{needle}%", f"%{needle}%"))
    nearby = latitude is not None and longitude is not None
    if nearby:
        lat_delta = radius_km / 110.574
        lon_delta = radius_km / max(1.0, 111.320 * math.cos(math.radians(latitude)))
        clauses.extend(("l.latitude IS NOT NULL", "l.longitude IS NOT NULL",
                        "l.latitude BETWEEN ? AND ?", "l.longitude BETWEEN ? AND ?"))
        params.extend((latitude - lat_delta, latitude + lat_delta, longitude - lon_delta, longitude + lon_delta))
    with member_connect() as db:
        rows = db.execute(
            """SELECT l.id,l.title,l.category,l.description,l.price,l.currency,l.country_code,
                      l.country,l.region,l.city,l.commune,l.latitude,l.longitude,l.contact_phone,
                      l.image_urls,l.created_at,m.display_name AS seller_name
               FROM member_listings l JOIN members m ON m.id=l.member_id
               WHERE """ + " AND ".join(clauses) + " ORDER BY l.created_at DESC LIMIT ?",
            (*params, 1000 if nearby else limit),
        ).fetchall()
    items = [dict(row) for row in rows]
    if nearby:
        def distance_km(item):
            lat1, lon1 = math.radians(latitude), math.radians(longitude)
            lat2, lon2 = math.radians(item["latitude"]), math.radians(item["longitude"])
            dlat, dlon = lat2 - lat1, lon2 - lon1
            a = math.sin(dlat / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin(dlon / 2) ** 2
            return 6371.0088 * 2 * math.asin(math.sqrt(a))
        items = [item for item in items if distance_km(item) <= radius_km]
        for item in items:
            item["distance_km"] = round(distance_km(item), 1)
        items.sort(key=lambda item: (item["distance_km"], -item["created_at"]))
    for item in items:
        item["image_urls"] = json.loads(item["image_urls"])
    items = items[:limit]
    return {"items": items, "count": len(items)}


@app.post("/api/v1/members/listings/{listing_id}/remove")
def remove_own_member_listing(listing_id: int, member_id: int = Depends(_current_member)):
    with member_connect() as db:
        cursor = db.execute(
            "UPDATE member_listings SET removed_at=? WHERE id=? AND member_id=? AND removed_at IS NULL",
            (int(time.time()), listing_id, member_id),
        )
        if cursor.rowcount != 1:
            raise HTTPException(status_code=404, detail="Annonce introuvable ou déjà retirée")
    return {"listing_id": listing_id, "status": "REMOVED"}


@app.get("/api/v1/members/listings")
def list_own_member_listings(member_id: int = Depends(_current_member)):
    with member_connect() as db:
        rows = db.execute(
            """SELECT id,title,category,description,price,currency,country_code,country,
                      region,city,commune,latitude,longitude,contact_phone,image_urls,
                      created_at,reviewed_at,status,removed_at
               FROM member_listings WHERE member_id=? ORDER BY created_at DESC,id DESC""",
            (member_id,),
        ).fetchall()
    items = [dict(row) for row in rows]
    for item in items:
        item["image_urls"] = json.loads(item["image_urls"])
    return {"items": items, "count": len(items)}


@app.get("/api/v1/admin/marketplace/pending")
def list_pending_member_listings(x_admin_token: str | None = Header(default=None)):
    _require_admin_token(x_admin_token)
    with member_connect() as db:
        rows = db.execute(
            """SELECT l.id,l.title,l.category,l.description,l.price,l.currency,l.country_code,
                      l.country,l.region,l.city,l.commune,l.latitude,l.longitude,l.contact_phone,
                      l.image_urls,l.created_at,m.display_name AS seller_name,m.email
               FROM member_listings l JOIN members m ON m.id=l.member_id
               WHERE l.status='PENDING_REVIEW' AND l.removed_at IS NULL ORDER BY l.created_at ASC,l.id ASC"""
        ).fetchall()
    items = [dict(row) for row in rows]
    for item in items:
        item["image_urls"] = json.loads(item["image_urls"])
    return {"items": items, "count": len(items)}


@app.post("/api/v1/admin/marketplace/{listing_id}/publish")
def publish_member_listing(listing_id: int, x_admin_token: str | None = Header(default=None)):
    _require_admin_token(x_admin_token)
    with member_connect() as db:
        cursor = db.execute(
            "UPDATE member_listings SET status='PUBLISHED',reviewed_at=? WHERE id=? AND status='PENDING_REVIEW'",
            (int(time.time()), listing_id),
        )
        if cursor.rowcount != 1:
            raise HTTPException(status_code=404, detail="Annonce introuvable ou déjà traitée")
    return {"listing_id": listing_id, "status": "PUBLISHED"}


@app.post("/api/v1/admin/marketplace/{listing_id}/reject")
def reject_member_listing(listing_id: int, x_admin_token: str | None = Header(default=None)):
    _require_admin_token(x_admin_token)
    with member_connect() as db:
        cursor = db.execute(
            "UPDATE member_listings SET status='REJECTED',reviewed_at=? WHERE id=? AND status='PENDING_REVIEW'",
            (int(time.time()), listing_id),
        )
        if cursor.rowcount != 1:
            raise HTTPException(status_code=404, detail="Annonce introuvable ou déjà traitée")
    return {"listing_id": listing_id, "status": "REJECTED"}
