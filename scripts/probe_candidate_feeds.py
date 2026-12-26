"""Diagnostic réseau des flux candidats; n'active jamais une source."""
from __future__ import annotations

import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
import json
from pathlib import Path
from urllib.parse import urlsplit
import xml.etree.ElementTree as ET

from kamou_vision.collection.fetcher import SafeFetcher
from kamou_vision.collection.feeds import parse_feed
from kamou_vision.collection.source_registry import complete_registry
from kamou_vision.collection.sources import Source

XML_TYPES = {"application/rss+xml", "application/atom+xml", "application/xml", "text/xml"}


def candidate_entries(entries=None):
    """Inclut les flux candidats de tout le registre, pas seulement le catalogue historique."""
    registry = complete_registry() if entries is None else entries
    return [entry for entry in registry if entry.feed_url]


def probe(entry, fetcher: SafeFetcher) -> dict:
    url = entry.feed_url
    if not url:
        return {"source_id": entry.source_id, "status": "NO_FEED_URL"}
    host = urlsplit(url).hostname
    # Les flux Canada publient leurs articles sur www.canada.ca, distinct de canada.ca.
    allowed = frozenset({entry.official_domain, f"www.{entry.official_domain}", host} - {None})
    source = Source(entry.source_id, entry.publisher, f"https://{entry.official_domain}/",
                    allowed, entry.source_kind)
    result = fetcher.fetch(url, source)
    row = {
        "source_id": entry.source_id,
        "publisher": entry.publisher,
        "feed_url": url,
        "http_status": result.http_status,
        "content_type": result.content_type,
        "fetched": result.fetched,
        "error": result.error,
        "item_count": 0,
        "parseable_items": 0,
        "status": "FETCH_FAILED",
    }
    if not result.fetched:
        return row
    if result.content_type not in XML_TYPES:
        row["status"] = "UNEXPECTED_CONTENT_TYPE"
        return row
    raw = result.text.encode("utf-8")
    try:
        root = ET.fromstring(raw)
        if root.tag.rsplit("}", 1)[-1].lower() == "rss":
            channel = root.find("channel")
            nodes = channel.findall("item") if channel is not None else []
        elif root.tag.rsplit("}", 1)[-1].lower() == "feed":
            nodes = [node for node in root if node.tag.rsplit("}", 1)[-1].lower() == "entry"]
        else:
            row["status"] = "XML_NOT_RSS_ATOM"
            return row
        parsed_items = parse_feed(raw, source)
        row["item_count"] = len(nodes)
        row["parseable_items"] = len(parsed_items)
        row["sample_items"] = [
            {"title": item.title, "url": item.url}
            for item in parsed_items[:5]
        ]
        if not nodes:
            row["status"] = "VALID_EMPTY_FEED"
        elif parsed_items:
            row["status"] = "VALID_XML_FEED"
        else:
            row["status"] = "VALID_XML_FEED_NO_USABLE_ITEMS"
    except (ET.ParseError, ValueError) as exc:
        row["status"] = "INVALID_FEED"
        row["error"] = str(exc)
    return row


def probe_dakar_municipal_portal(fetcher: SafeFetcher) -> list[dict]:
    """Teste les pages et points d'entrée courants du portail municipal, sans activer de collecte."""
    base = "https://mairiedakar.sn"
    source = Source(
        "sn_dakar_city_municipality",
        "Ville de Dakar — publications officielles",
        base + "/",
        frozenset({"mairiedakar.sn"}),
        "government_news",
    )
    paths = (
        "/robots.txt",
        "/publications/actualites",
        "/feed/",
        "/rss.xml",
        "/sitemap.xml",
        "/sitemap_index.xml",
        "/wp-json/wp/v2/posts?per_page=5",
    )

    def inspect(path: str) -> dict:
        url = base + path
        result = fetcher.fetch(url, source)
        row = {
            "url": url,
            "http_status": result.http_status,
            "content_type": result.content_type,
            "fetched": result.fetched,
            "error": result.error,
            "status": "FETCH_FAILED",
            "content_chars": len(result.text),
            "preview": result.text[:300],
        }
        if not result.fetched:
            return row
        if path == "/robots.txt" and result.content_type == "text/plain":
            directives = [
                line.strip() for line in result.text.splitlines()
                if line.strip() and line.lstrip().casefold().startswith(
                    ("user-agent:", "allow:", "disallow:", "sitemap:", "content-signal:")
                )
            ]
            row["robots_directives"] = directives
            row["content_signals"] = [
                line for line in directives if line.casefold().startswith("content-signal:")
            ]
            row["status"] = "ROBOTS_POLICY_READABLE"
        elif path == "/robots.txt" and result.content_type in {"text/html", "application/xhtml+xml"}:
            row["status"] = "ROBOTS_NOT_FOUND_HTML_FALLBACK"
        elif result.content_type in {"text/html", "application/xhtml+xml"}:
            lowered = result.text.casefold()
            row["keyword_hits"] = [
                term for term in ("appel à candidatures", "formation", "jeunesse", "programme")
                if term in lowered
            ]
            row["status"] = "HTML_PAGE_READABLE"
        elif result.content_type == "application/json":
            row["status"] = "JSON_ENDPOINT_READABLE"
        elif result.content_type in XML_TYPES:
            row["status"] = "XML_ENDPOINT_READABLE"
        else:
            row["status"] = "UNEXPECTED_CONTENT_TYPE"
        return row

    with ThreadPoolExecutor(max_workers=4) as pool:
        return list(pool.map(inspect, paths))


def probe_fodem_portal(fetcher: SafeFetcher) -> list[dict]:
    """Teste le portail officiel FODEM et ses points d'entrée possibles, sans activer la collecte."""
    base = "https://fodem.sn"
    source = Source(
        "sn_fodem_dakar",
        "FODEM — Fonds de Développement et de Solidarité Municipal",
        base + "/",
        frozenset({"fodem.sn"}),
        "government_news",
    )
    paths = (
        "/robots.txt",
        "/",
        "/incubasport/actualites/cloture-appel-candidatures-2026/",
        "/demande-de-financement/",
        "/feed/",
        "/sitemap.xml",
    )

    def inspect(path: str) -> dict:
        url = base + path
        result = fetcher.fetch(url, source)
        row = {
            "source_id": "sn_fodem_dakar",
            "url": url,
            "http_status": result.http_status,
            "content_type": result.content_type,
            "fetched": result.fetched,
            "error": result.error,
            "status": "FETCH_FAILED",
            "content_chars": len(result.text),
            "preview": result.text[:300],
        }
        if not result.fetched:
            return row
        if path == "/robots.txt":
            directives = [
                line.strip() for line in result.text.splitlines()
                if line.strip() and (
                    line.lstrip().casefold().startswith(("user-agent:", "allow:", "disallow:", "sitemap:", "content-signal:"))
                )
            ]
            row["robots_directives"] = directives
            row["content_signals"] = [
                line for line in directives if line.casefold().startswith("content-signal:")
            ]
            row["status"] = "ROBOTS_POLICY_READABLE"
        elif result.content_type in {"text/html", "application/xhtml+xml"}:
            lowered = result.text.casefold()
            row["keyword_hits"] = [
                term for term in ("candidatures", "formation", "financement", "dakar")
                if term in lowered
            ]
            row["status"] = "HTML_PAGE_READABLE"
        elif result.content_type == "application/json":
            row["status"] = "JSON_ENDPOINT_READABLE"
        elif result.content_type in XML_TYPES:
            try:
                raw = result.text.encode("utf-8")
                parsed = parse_feed(raw, source)
                root = ET.fromstring(raw)
                channel = root.find("channel")
                nodes = channel.findall("item") if channel is not None else []
                row["item_count"] = len(nodes)
                row["parseable_items"] = len(parsed)
                row["sample_items"] = [
                    {
                        "title": item.title,
                        "url": item.url,
                        "published_at": item.published_at.isoformat() if item.published_at else "",
                    }
                    for item in parsed[:10]
                ]
                row["status"] = "VALID_XML_FEED" if parsed else "VALID_XML_FEED_NO_USABLE_ITEMS"
            except (ET.ParseError, ValueError) as exc:
                row["status"] = "INVALID_XML_FEED"
                row["error"] = str(exc)
        else:
            row["status"] = "UNEXPECTED_CONTENT_TYPE"
        return row

    with ThreadPoolExecutor(max_workers=4) as pool:
        return list(pool.map(inspect, paths))


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", default="data/candidate_feed_probe.json")
    args = parser.parse_args()
    fetcher = SafeFetcher(timeout=20, max_bytes=1_000_000)
    candidates = candidate_entries()
    # Plusieurs flux peuvent être indisponibles; les tester en parallèle évite
    # qu'un délai réseau par source bloque toute la publication pendant des minutes.
    with ThreadPoolExecutor(max_workers=4) as pool:
        results = list(pool.map(lambda entry: probe(entry, fetcher), candidates))
    report = {
        "checked_at": datetime.now(timezone.utc).isoformat(),
        "note": "Diagnostic only: aucune source n'est activée automatiquement.",
        "results": results,
        "municipal_portal_probe": probe_dakar_municipal_portal(fetcher),
        "fodem_portal_probe": probe_fodem_portal(fetcher),
    }
    target = Path(args.output)
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
