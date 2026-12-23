"""Diagnostic prudent de l'API publique JobSearch suédoise; aucune activation ni import."""
from __future__ import annotations

import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone
import json
from pathlib import Path
from urllib.parse import urlencode

from kamou_vision.collection.fetcher import SafeFetcher
from kamou_vision.collection.source_registry import complete_registry
from kamou_vision.collection.sources import Source

API_BASE = "https://jobsearch.api.jobtechdev.se/search"
SEARCH_TERMS = (
    "murare",
    "betongarbetare",
    "armerare",
    "byggnadsarbetare",
    "anläggningsarbetare",
    "lagerarbetare",
    "städare",
    "jordbruksarbetare",
    "restaurangbiträde",
)


def source_config() -> Source:
    entry = next(
        item for item in complete_registry()
        if item.source_id == "se_arbetsformedlingen_jobsearch"
    )
    return Source(
        entry.source_id,
        entry.publisher,
        f"https://{entry.official_domain}/",
        frozenset({entry.official_domain}),
        entry.source_kind,
    )


def probe_term(term: str, fetcher: SafeFetcher, source: Source, published_after: str) -> dict:
    query = urlencode({
        "q": term,
        "published-after": published_after,
        "limit": "20",
        "sort": "pubdate-desc",
        "resdet": "full",
    })
    url = f"{API_BASE}?{query}"
    fetched = fetcher.fetch(url, source)
    result = {
        "term": term,
        "fetched": fetched.fetched,
        "http_status": fetched.http_status,
        "content_type": fetched.content_type,
        "total": 0,
        "items": 0,
        "parseable_items": 0,
        "samples": [],
        "error": fetched.error,
    }
    if not fetched.fetched:
        return result
    result["response_length"] = len(fetched.text)
    if (fetched.content_type or "").split(";")[0].strip().lower() != "application/json":
        result["error"] = "Type MIME JSON inattendu"
        return result
    try:
        payload = json.loads(fetched.text)
    except (TypeError, ValueError) as exc:
        result["error"] = f"Réponse JSON invalide: {type(exc).__name__}"
        result["response_preview"] = fetched.text[:500]
        return result
    hits = payload.get("hits")
    if not isinstance(hits, list):
        result["error"] = "Champ hits absent ou invalide"
        return result
    total = payload.get("total")
    result["total"] = total.get("value", 0) if isinstance(total, dict) else 0
    result["items"] = len(hits)
    usable = [
        item for item in hits
        if isinstance(item, dict) and item.get("id") and item.get("headline")
    ]
    result["parseable_items"] = len(usable)
    from urllib.parse import urlsplit
    result["webpage_url_hosts"] = sorted({
        urlsplit(str(item.get("webpage_url") or "")).hostname or ""
        for item in usable if item.get("webpage_url")
    })
    result["samples"] = [
        {
            "id": item.get("id"),
            "headline": item.get("headline"),
            "publication_date": item.get("publication_date"),
            "webpage_url": item.get("webpage_url"),
            "application_url": (item.get("application_details") or {}).get("url"),
            "employer": (item.get("employer") or {}).get("name"),
            "city": (item.get("workplace_address") or {}).get("city"),
        }
        for item in usable[:3]
    ]
    return result


def run_probe(fetcher: SafeFetcher | None = None, terms=SEARCH_TERMS) -> dict:
    source = source_config()
    client = fetcher or SafeFetcher(timeout=20, max_bytes=2_000_000)
    published_after = (datetime.now(timezone.utc) - timedelta(days=30)).strftime("%Y-%m-%dT%H:%M:%S")
    with ThreadPoolExecutor(max_workers=4) as pool:
        results = list(pool.map(
            lambda term: probe_term(term, client, source, published_after),
            terms,
        ))
    return {
        "checked_at": datetime.now(timezone.utc).isoformat(),
        "source_id": source.source_id,
        "api": API_BASE,
        "note": (
            "Diagnostic only: aucune annonce importée ou activée. L'API confirme des "
            "annonces publiées en Suède, pas l'acceptation d'un candidat hors UE ni un visa."
        ),
        "results": results,
    }


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", default="data/jobtech_api_probe.json")
    args = parser.parse_args()
    report = run_probe()
    target = Path(args.output)
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
