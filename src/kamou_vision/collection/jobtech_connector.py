"""Connecteur contrôlé pour l'API publique JobSearch d'Arbetsförmedlingen."""
from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone
from hashlib import sha256
import json
from urllib.parse import urlencode, urlsplit
from zoneinfo import ZoneInfo

from kamou_vision.collection.feed_connector import FeedCollection, Fetcher
from kamou_vision.collection.feeds import FeedItem
from kamou_vision.collection.sources import Source

SEARCH_TERMS = (
    "murare", "betongarbetare", "armerare", "byggnadsarbetare",
    "anläggningsarbetare", "lagerarbetare", "städare", "restaurangbiträde",
)
_SWEDISH_TZ = ZoneInfo("Europe/Stockholm")
_TERM_KEYWORDS = {
    "murare": ("murare", "murar", "murverk"),
    "betongarbetare": ("betong", "betongarbetare", "betonggjut"),
    "armerare": ("armer", "armerare", "armering", "betong"),
    "byggnadsarbetare": ("byggarbetare", "byggnadsarbetare", "byggprojekt",
                         "byggbransch", "murare", "betong"),
    "anläggningsarbetare": ("anläggning", "anläggningsarbetare", "asfalt", "markarbetare"),
    "lagerarbetare": ("lager", "lagerarbetare", "terminalarbetare", "terminal"),
    "städare": ("städ", "städare", "lokalvård"),
    "restaurangbiträde": ("restaurang", "restaurangbiträde", "köksbiträde",
                          "kök", "servering"),
}


def _is_relevant(term: str, title: str, description: str, occupation: str) -> bool:
    keywords = _TERM_KEYWORDS.get(term, (term,))
    haystack = " ".join((title, description, occupation)).casefold()
    return any(keyword in haystack for keyword in keywords)


def _published_at(value: str | None) -> datetime | None:
    if not value:
        return None
    try:
        parsed = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except (TypeError, ValueError):
        return None
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=_SWEDISH_TZ)
    return parsed.astimezone(timezone.utc)


def _safe_https_url(value: object) -> str:
    if not isinstance(value, str):
        return ""
    try:
        parts = urlsplit(value.strip())
        if (parts.scheme.lower() != "https" or not parts.hostname
                or parts.username or parts.password or parts.port not in (None, 443)):
            return ""
    except ValueError:
        return ""
    return value.strip()


class JobTechConnector:
    """Interroge plusieurs métiers, déduplique par identifiant et conserve les pistes non vérifiées."""

    def __init__(self, fetcher: Fetcher, *, terms=SEARCH_TERMS, limit: int = 20,
                 lookback_days: int = 30, max_workers: int = 4) -> None:
        if not 1 <= limit <= 20:
            raise ValueError("limit doit être compris entre 1 et 20")
        if not 1 <= lookback_days <= 90:
            raise ValueError("lookback_days doit être compris entre 1 et 90")
        self.fetcher = fetcher
        self.terms = tuple(terms)
        self.limit = limit
        self.lookback_days = lookback_days
        self.max_workers = max_workers

    def _fetch_term(self, endpoint: str, term: str, source: Source, published_after: str):
        query = urlencode({
            "q": term,
            "published-after": published_after,
            "limit": str(self.limit),
            "sort": "pubdate-desc",
            "resdet": "full",
        })
        return term, self.fetcher.fetch(f"{endpoint}?{query}", source)

    def collect(self, endpoint: str, source: Source) -> FeedCollection:
        parts = urlsplit(endpoint)
        if (parts.scheme != "https" or not parts.hostname or parts.username
                or parts.password or parts.port not in (None, 443)):
            raise ValueError("L'API JobSearch doit être une URL HTTPS sur le port 443")
        if not source.permits(endpoint):
            raise ValueError("Le domaine de l'API JobSearch n'est pas autorisé")

        fetched_at = datetime.now(timezone.utc)
        after = (fetched_at - timedelta(days=self.lookback_days)).strftime("%Y-%m-%dT%H:%M:%S")
        with ThreadPoolExecutor(max_workers=self.max_workers) as pool:
            responses = list(pool.map(
                lambda term: self._fetch_term(endpoint, term, source, after),
                self.terms,
            ))

        items_by_id: dict[str, FeedItem] = {}
        errors: list[str] = []
        successful_queries = 0
        for term, result in responses:
            if not result.fetched:
                errors.append(f"{term}: {result.error or 'échec réseau'}")
                continue
            mime = (result.content_type or "").split(";")[0].strip().lower()
            if mime != "application/json":
                errors.append(f"{term}: type MIME JSON inattendu ({mime or 'absent'})")
                continue
            try:
                payload = json.loads(result.text)
            except (TypeError, ValueError):
                errors.append(f"{term}: réponse JSON invalide ou tronquée")
                continue
            hits = payload.get("hits") if isinstance(payload, dict) else None
            if not isinstance(hits, list):
                errors.append(f"{term}: champ hits absent ou invalide")
                continue
            successful_queries += 1
            for hit in hits:
                if not isinstance(hit, dict):
                    continue
                item_id = str(hit.get("id") or "").strip()
                title = str(hit.get("headline") or "").strip()
                url = _safe_https_url(hit.get("webpage_url"))
                description = hit.get("description") or {}
                description_text = str(
                    description.get("text") or description.get("needs")
                    or description.get("requirements") or ""
                ).strip()
                occupation_data = hit.get("occupation") or {}
                occupation = str(occupation_data.get("label") or "").strip()
                if (not item_id or not title or not url or not source.permits(url)
                        or not _is_relevant(term, title, description_text, occupation)):
                    continue
                employer_data = hit.get("employer") or {}
                workplace = hit.get("workplace_address") or {}
                employer = str(employer_data.get("name") or "").strip()
                city = str(workplace.get("city") or workplace.get("municipality") or "").strip()
                region = str(workplace.get("region") or "").strip()
                raw_country = str(workplace.get("country") or "").strip()
                country = "Suède" if raw_country.casefold() in {"sverige", "sweden"} else (raw_country or "Suède")
                location = ", ".join(value for value in (city, region) if value)
                application_url = _safe_https_url(
                    (hit.get("application_details") or {}).get("url")
                )
                summary_parts = []
                if employer:
                    summary_parts.append(f"Employeur : {employer}")
                if location:
                    summary_parts.append(f"Lieu : {location}, {country}")
                if description_text:
                    summary_parts.append(description_text[:2500])
                if application_url:
                    summary_parts.append(f"Lien de candidature indiqué par l'annonce : {application_url}")
                summary_parts.append(
                    "Candidature depuis le Sénégal et permis de travail : non confirmés. "
                    "Contacter l'employeur avant toute démarche."
                )
                fingerprint = sha256(
                    f"{source.source_id}:{item_id}".encode("utf-8")
                ).hexdigest()
                items_by_id[item_id] = FeedItem(
                    source_id=source.source_id,
                    title=title,
                    url=url,
                    summary="\n\n".join(summary_parts)[:4000],
                    published_at=_published_at(hit.get("publication_date")),
                    item_id=item_id,
                    fingerprint=fingerprint,
                    verification_status="A_VERIFIER",
                    employer=employer,
                    country=country,
                    location=location,
                )

        successful = successful_queries > 0
        error = "; ".join(errors) if errors else None
        return FeedCollection(
            source_id=source.source_id,
            feed_url=endpoint,
            fetched=successful,
            fetched_at=fetched_at,
            http_status=200 if successful else next(
                (result.http_status for _, result in responses if result.http_status is not None), None
            ),
            content_type="application/json" if successful else None,
            item_count=len(items_by_id),
            items=tuple(items_by_id.values()),
            error=error,
        )
