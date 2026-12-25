"""Exporte le flux public statique consommé par l'application Android."""
from __future__ import annotations

import argparse
import json
from datetime import date, datetime, timedelta, timezone
import re
import unicodedata
from pathlib import Path
from urllib.parse import urlsplit

from kamou_vision.collection.store import CollectionStore
from kamou_vision.collection.source_registry import complete_registry


def _publication_metadata(source_id: str) -> dict:
    """Classe une publication selon le registre de sa source, sans inférer sa fiabilité."""
    entry = next((item for item in complete_registry() if item.source_id == source_id), None)
    source_kind = entry.source_kind if entry else "general_information"
    mapping = {
        "job_board": ("EMPLOI", "Offres d'emploi"),
        "job_board_api": ("EMPLOI", "Offres d'emploi"),
        "international_job_board": ("EMPLOI", "Offres d'emploi"),
        "government_directory": ("SERVICE_PUBLIC", "Services publics de l'emploi"),
        "government_immigration": ("IMMIGRATION", "Immigration et visas"),
        "government_news": ("ACTUALITE_OFFICIELLE", "Actualités officielles"),
        "government_events": ("EVENEMENT_OFFICIEL", "Événements officiels"),
        "government_program": ("PROGRAMME_GOUVERNEMENTAL", "Programmes gouvernementaux"),
        "immigration_authority": ("IMMIGRATION", "Immigration et visas"),
        "scholarship": ("BOURSE_FORMATION", "Bourses et formations"),
        "general_information": ("INFORMATION", "Informations"),
    }
    publication_type, category = mapping.get(source_kind, ("INFORMATION", "Informations"))
    if source_id == "ca_ircc_news_rss_fr":
        publication_type, category = "IMMIGRATION", "Immigration et visas"
    return {
        "publication_type": publication_type,
        "category": category,
        "source_name": entry.publisher if entry else source_id,
        "source_reference_url": entry.reference_url if entry else "",
    }



def _source_country(source_id: str) -> str:
    """Retourne le pays explicitement identifié par une source nationale."""
    # Les flux d'actualités IRCC sont publiés par l'administration fédérale canadienne.
    # Ils n'ont pas de lieu d'emploi : le pays sert à situer l'information, pas à
    # suggérer qu'une offre ou un recrutement est disponible.
    return {
        "ca_ircc_news_rss": "Canada",
        "ca_ircc_news_rss_fr": "Canada",
    }.get(source_id, "")


def _normalized_title(value: str) -> str:
    value = unicodedata.normalize("NFKD", value.casefold())
    value = "".join(char for char in value if not unicodedata.combining(char))
    return re.sub(r"[^a-z0-9]+", " ", value).strip()


def _keep_official_news(item: dict, today: date) -> bool:
    """Écarte les actualités IRCC hors sujet et les nouvelles officielles trop anciennes."""
    source_id = item.get("source_id")
    # Le fil EURES est une actualité institutionnelle (pas une offre). Garder
    # uniquement les publications datées, non futures et récentes permet d'éviter
    # que des anciennes annonces remplissent le fil principal.
    if source_id == "eu_eures_news":
        published = item.get("published_at")
        if not published:
            return False
        try:
            published_day = datetime.fromisoformat(published.replace("Z", "+00:00")).date()
        except (TypeError, ValueError):
            return False
        return today - timedelta(days=120) <= published_day <= today

    if source_id != "ca_ircc_news_rss_fr":
        return True
    title = str(item.get("title", "")).casefold()
    normalized_title = _normalized_title(title)
    published = item.get("published_at")
    if not published:
        return False
    try:
        published_day = datetime.fromisoformat(published.replace("Z", "+00:00")).date()
    except (TypeError, ValueError):
        return False
    if published_day < today - timedelta(days=120) or published_day > today:
        return False
    if re.search(r"fera une annonce|feront une annonce|participera a|tiendra une conference|fera une conference|mettra en avant|soulignera le soutien|presentera les investissements", normalized_title):
        return False
    relevant = (
        "immigration", "migrat", "entree express", "francophone",
        "refug", "asile", "citoyennete", "travailleurs qualifies",
        "travailleurs etrangers", "permis de travail", "consultants en immigration",
        "penuries de main d oeuvre", "main d oeuvre"
    )
    return any(_normalized_title(term) in normalized_title for term in relevant)



def _filter_public_feed_items(items: list[dict], today: date) -> list[dict]:
    """Filtre les actualités IRCC non pertinentes et retire les doublons éditoriaux."""
    kept = [item for item in items if _keep_official_news(item, today)]
    newest_by_title: dict[tuple[str, str], dict] = {}
    for item in kept:
        # Les flux d'actualités peuvent republier le même contenu sous plusieurs
        # identifiants techniques. Dédupliquer par source + titre normalisé évite
        # de remplir le fil avec des copies sans fusionner deux sources distinctes.
        key = (item["source_id"], _normalized_title(item["title"]))
        previous = newest_by_title.get(key)
        if previous is None or (item.get("published_at") or "") > (previous.get("published_at") or ""):
            newest_by_title[key] = item
    return list(newest_by_title.values())



def load_curated_opportunities(path: str | Path, today: date | None = None) -> list[dict]:
    """Charge les offres contrôlées manuellement et les rend périssables."""
    target = Path(path)
    if not target.exists():
        return []
    payload = json.loads(target.read_text(encoding="utf-8"))
    if payload.get("schema_version") != 1 or not isinstance(payload.get("items"), list):
        raise ValueError("Fichier d'offres sélectionnées: schéma invalide")
    current_day = today or date.today()
    items: list[dict] = []
    for item in payload["items"]:
        required = ("id", "title", "country", "location", "url", "summary",
                    "source_id", "last_verified_at", "review_due_at")
        if not isinstance(item, dict) or any(not item.get(key) for key in required):
            raise ValueError("Offre sélectionnée incomplète")
        parsed = urlsplit(item["url"])
        if parsed.scheme != "https" or parsed.hostname != "iefponline.iefp.pt":
            raise ValueError("URL d'offre sélectionnée non autorisée")
        if item["source_id"] != "pt_iefp_nonresident":
            raise ValueError("Source d'offre sélectionnée non reconnue")
        last_verified = date.fromisoformat(item["last_verified_at"])
        review_due = date.fromisoformat(item["review_due_at"])
        if review_due < last_verified:
            raise ValueError("Échéance de revalidation antérieure à la vérification")
        status = "A_VERIFIER" if current_day <= review_due else "A_REVÉRIFIER"
        metadata = _publication_metadata(item["source_id"])
        items.append({
            **metadata,
            "id": item["id"],
            "title": item["title"],
            "employer": item.get("employer", ""),
            "country": item["country"],
            "location": item["location"],
            "status": status,
            "url": item["url"],
            "summary": item["summary"],
            "published_at": None,
            "first_seen_at": None,
            "last_seen_at": None,
            "last_verified_at": item["last_verified_at"],
            "review_due_at": item["review_due_at"],
            "source_id": item["source_id"],
        })
    return items


def load_curated_announcements(path: str | Path, today: date | None = None) -> list[dict]:
    """Charge les annonces officielles de programmes sans les confondre avec des emplois."""
    target = Path(path)
    if not target.exists():
        return []
    payload = json.loads(target.read_text(encoding="utf-8"))
    if payload.get("schema_version") != 1 or not isinstance(payload.get("items"), list):
        raise ValueError("Fichier d'annonces officielles: schéma invalide")
    current_day = today or date.today()
    items: list[dict] = []
    for item in payload["items"]:
        required = ("id", "title", "country", "location", "url", "summary",
                    "source_id", "source_name", "source_reference_url",
                    "publication_type", "category", "published_at", "deadline",
                    "status", "last_verified_at")
        if not isinstance(item, dict) or any(not item.get(key) for key in required):
            raise ValueError("Annonce officielle incomplète")
        parsed = urlsplit(item["url"])
        source_ref = urlsplit(item["source_reference_url"])
        if (parsed.scheme != "https" or parsed.hostname != "www.interno.gov.it"
                or source_ref.scheme != "https" or source_ref.hostname != parsed.hostname):
            raise ValueError("URL d'annonce officielle non autorisée")
        if item["source_id"] != "it_min_lavoro_flussi":
            raise ValueError("Source d'annonce officielle non reconnue")
        if item["publication_type"] != "PROGRAMME_GOUVERNEMENTAL":
            raise ValueError("Type de publication officiel invalide")
        published = date.fromisoformat(item["published_at"])
        verified = date.fromisoformat(item["last_verified_at"])
        deadline = date.fromisoformat(item["deadline"])
        if verified < published or deadline < published:
            raise ValueError("Chronologie d'annonce officielle invalide")
        for optional_date in ("opening_date", "next_milestone"):
            if item.get(optional_date):
                date.fromisoformat(item[optional_date])
        items.append({
            "publication_type": item["publication_type"],
            "category": item["category"],
            "source_name": item["source_name"],
            "source_reference_url": item["source_reference_url"],
            "id": item["id"],
            "title": item["title"],
            "employer": "",
            "country": item["country"],
            "location": item["location"],
            "status": item["status"] if current_day <= deadline else "A_REVÉRIFIER",
            "url": item["url"],
            "summary": item["summary"],
            "published_at": item["published_at"],
            "first_seen_at": None,
            "last_seen_at": None,
            "last_verified_at": item["last_verified_at"],
            "deadline": item["deadline"],
            "opening_date": item.get("opening_date"),
            "next_milestone": item.get("next_milestone"),
            "audience": item.get("audience", ""),
            "source_id": item["source_id"],
        })
    return items


def export_items(db_path: str | Path, curated_path: str | Path,
                 today: date | None = None,
                 announcements_path: str | Path = "data/curated_announcements.json") -> list[dict]:
    db_path = Path(db_path)
    if not db_path.exists():
        CollectionStore(db_path).close()
    with CollectionStore(db_path) as store:
        with store._connect() as db:
            rows = db.execute("""SELECT source_id,item_id,title,url,summary,published_at,
                employer,country,location,verification_status,first_seen_at,last_seen_at
                FROM feed_items ORDER BY first_seen_at DESC LIMIT 500""").fetchall()
            items = [{
                **_publication_metadata(row["source_id"]),
                "id": f"{row['source_id']}:{row['item_id']}",
                "title": row["title"], "employer": row["employer"],
                "country": row["country"] or _source_country(row["source_id"]),
                "location": row["location"],
                "status": row["verification_status"], "url": row["url"],
                "summary": row["summary"], "published_at": row["published_at"],
                "first_seen_at": row["first_seen_at"], "last_seen_at": row["last_seen_at"],
                "collected_at": row["last_seen_at"], "last_verified_at": None,
                "source_id": row["source_id"]
            } for row in rows]
    items = _filter_public_feed_items(items, today or date.today())
    by_id = {item["id"]: item for item in items}
    for item in load_curated_opportunities(curated_path, today=today):
        by_id[item["id"]] = item
    for item in load_curated_announcements(announcements_path, today=today):
        by_id[item["id"]] = item
    return sorted(
        by_id.values(),
        key=lambda item: item.get("last_seen_at") or item.get("last_verified_at") or item.get("published_at") or "",
        reverse=True,
    )


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--db", default="data/collection.sqlite3")
    parser.add_argument("--curated", default="data/curated_opportunities.json")
    parser.add_argument("--announcements", default="data/curated_announcements.json")
    parser.add_argument("--output", default="docs/api/v1/opportunities.json")
    args = parser.parse_args()
    items = export_items(args.db, args.curated, announcements_path=args.announcements)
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
