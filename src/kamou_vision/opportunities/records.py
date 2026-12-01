"""Enregistrement prudent des offres et détection des doublons."""
from __future__ import annotations
from dataclasses import dataclass
from datetime import datetime
from enum import StrEnum
from hashlib import sha256
from urllib.parse import parse_qsl, urlencode, urlsplit, urlunsplit


class OfferStatus(StrEnum):
    ACTIVE = "ACTIVE"
    EXPIRED = "EXPIRED"
    UNKNOWN = "UNKNOWN"


def canonicalize_url(url: str) -> str:
    p = urlsplit(url)
    if p.scheme != "https" or not p.hostname or p.username or p.password:
        raise ValueError("Une offre doit avoir une URL HTTPS valide sans identifiants")
    host = p.hostname.lower().rstrip(".")
    port = f":{p.port}" if p.port and p.port != 443 else ""
    ignored = {"utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "gclid", "fbclid"}
    query = urlencode(sorted((k, v) for k, v in parse_qsl(p.query, keep_blank_values=True) if k.lower() not in ignored))
    path = p.path.rstrip("/") or "/"
    return urlunsplit(("https", host + port, path, query, ""))


@dataclass(frozen=True, slots=True)
class Opportunity:
    source_id: str
    employer_name: str
    title: str
    location: str
    url: str
    observed_at: datetime
    posted_at: datetime | None = None
    expires_at: datetime | None = None
    description: str = ""

    def __post_init__(self) -> None:
        if not all(x.strip() for x in (self.source_id, self.employer_name, self.title, self.location)):
            raise ValueError("source_id, employeur, intitulé et lieu sont obligatoires")
        canonicalize_url(self.url)
        if self.observed_at.tzinfo is None:
            raise ValueError("observed_at doit être timezone-aware")
        for dt in (self.posted_at, self.expires_at):
            if dt is not None and dt.tzinfo is None:
                raise ValueError("Les dates d'offre doivent inclure un fuseau horaire")
        if self.posted_at and self.expires_at and self.expires_at < self.posted_at:
            raise ValueError("expires_at ne peut pas précéder posted_at")

    @property
    def status(self) -> OfferStatus:
        if self.expires_at is None:
            return OfferStatus.UNKNOWN
        return OfferStatus.EXPIRED if self.expires_at < self.observed_at else OfferStatus.ACTIVE

    @property
    def url_key(self) -> str:
        return canonicalize_url(self.url)

    @property
    def fingerprint(self) -> str:
        material = "|".join((self.employer_name.casefold().strip(), self.title.casefold().strip(),
                             self.location.casefold().strip()))
        return sha256(material.encode("utf-8")).hexdigest()


def find_duplicates(items: tuple[Opportunity, ...] | list[Opportunity]) -> tuple[tuple[int, int], ...]:
    """Retourne les paires doublons par URL canonique ou empreinte métier."""
    pairs: list[tuple[int, int]] = []
    for i, left in enumerate(items):
        for j in range(i + 1, len(items)):
            right = items[j]
            if left.url_key == right.url_key or left.fingerprint == right.fingerprint:
                pairs.append((i, j))
    return tuple(pairs)
