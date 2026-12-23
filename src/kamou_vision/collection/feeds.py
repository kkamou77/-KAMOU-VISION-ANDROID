"""Analyseur RSS 2.0 et Atom 1.0 sans accès réseau ni qualification automatique.

Les liens d'articles sont conservés uniquement s'ils sont HTTPS et appartiennent
aux hôtes explicitement autorisés pour la source. Un élément analysé reste une
piste à vérifier, jamais une preuve de recrutement international.
"""
from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
from hashlib import sha256
import re
import xml.etree.ElementTree as ET
from urllib.parse import urlsplit

from kamou_vision.collection.sources import Source

_MAX_FEED_BYTES = 2_000_000
_DANGEROUS_XML = re.compile(br"<!\s*(?:DOCTYPE|ENTITY)\b", re.IGNORECASE)


@dataclass(frozen=True, slots=True)
class FeedItem:
    source_id: str
    title: str
    url: str
    summary: str
    published_at: datetime | None
    item_id: str
    fingerprint: str
    verification_status: str = "A_VERIFIER"
    employer: str = ""
    country: str = ""
    location: str = ""


def _text(parent: ET.Element, paths: tuple[str, ...]) -> str:
    for path in paths:
        node = parent.find(path)
        if node is not None:
            value = " ".join("".join(node.itertext()).split())
            if value:
                return value[:5000]
    return ""


def _date(value: str) -> datetime | None:
    if not value:
        return None
    try:
        parsed = datetime.fromisoformat(value.strip().replace("Z", "+00:00"))
    except ValueError:
        try:
            parsed = parsedate_to_datetime(value.strip())
        except (TypeError, ValueError, OverflowError):
            return None
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=timezone.utc)
    return parsed.astimezone(timezone.utc)


def _usable_title(title: str) -> bool:
    """Écarte les entrées de gabarit/boilerplate injectées par certains flux CMS."""
    normalized = " ".join(title.casefold().split()).strip("!.,:; ")
    if len(normalized) < 4:
        return False
    if normalized in {
        "footer", "header", "navigation", "menu", "home", "powered by",
        "read more", "learn more", "click here", "subscribe", "contact us"
    }:
        return False
    if normalized.startswith("lorem ipsum"):
        return False
    return True


def _safe_link(link: str, source: Source) -> bool:
    try:
        parts = urlsplit(link.strip())
        return (parts.scheme == "https" and bool(parts.hostname)
                and not parts.username and not parts.password
                and parts.port in (None, 443) and source.permits(link))
    except ValueError:
        return False


def parse_feed(payload: bytes | str, source: Source) -> list[FeedItem]:
    """Parse un flux RSS/Atom provenant d'une source déjà autorisée."""
    raw = payload.encode("utf-8") if isinstance(payload, str) else payload
    if not isinstance(raw, bytes) or not raw or len(raw) > _MAX_FEED_BYTES:
        raise ValueError("Flux vide ou supérieur à 2 Mo")
    if _DANGEROUS_XML.search(raw):
        raise ValueError("DOCTYPE et ENTITY sont interdits")
    try:
        root = ET.fromstring(raw)
    except ET.ParseError as exc:
        raise ValueError("XML de flux invalide") from exc

    entries: list[tuple[str, str, str, str, str]] = []
    # RSS 2.0
    if root.tag.rsplit("}", 1)[-1].lower() == "rss":
        channel = root.find("channel")
        nodes = channel.findall("item") if channel is not None else []
        for node in nodes:
            entries.append((_text(node, ("title",)), _text(node, ("link",)),
                            _text(node, ("description",)),
                            _text(node, ("pubDate", "published")), _text(node, ("guid",))))
    else:
        # Atom 1.0 : namespace XML ignoré pour rester compatible avec les URI usuelles.
        local = lambda tag: tag.rsplit("}", 1)[-1].lower()
        if local(root.tag) != "feed":
            raise ValueError("Format non pris en charge : RSS 2.0 ou Atom 1.0 requis")
        nodes = [node for node in root if local(node.tag) == "entry"]
        for node in nodes:
            title = summary = published = item_id = ""
            link = ""
            for child in node:
                name = local(child.tag)
                value = " ".join("".join(child.itertext()).split())
                if name == "title": title = value
                elif name in {"summary", "content"} and not summary: summary = value
                elif name in {"published", "updated"} and not published: published = value
                elif name == "id": item_id = value
                elif name == "link" and (child.attrib.get("rel", "alternate") == "alternate"):
                    link = child.attrib.get("href", "")
            entries.append((title, link, summary, published, item_id))

    result: list[FeedItem] = []
    seen: set[str] = set()
    for title, link, summary, published, item_id in entries:
        title = " ".join(title.split())[:500]
        if not _usable_title(title) or not _safe_link(link, source):
            continue
        canonical_id = item_id.strip() or link.strip()
        fingerprint = sha256((source.source_id + "\n" + canonical_id).encode("utf-8")).hexdigest()
        if fingerprint in seen:
            continue
        seen.add(fingerprint)
        result.append(FeedItem(source.source_id, title, link.strip(),
                               " ".join(summary.split())[:5000], _date(published),
                               canonical_id[:1000], fingerprint))
    return result
