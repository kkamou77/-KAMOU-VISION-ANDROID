"""Utilitaires stricts pour comparer des noms d'hôte.

Cette fonction ne prouve PAS qu'un domaine appartient réellement à une entreprise.
Elle vérifie uniquement qu'un hôte est identique au domaine de référence ou en est
un sous-domaine DNS strict.
"""

from __future__ import annotations

import ipaddress
import re
from urllib.parse import urlsplit

_LABEL = re.compile(r"^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$", re.IGNORECASE)


def normalize_hostname(value: str) -> str:
    """Accepte un hôte ou une URL HTTP(S), retourne un hostname ASCII minuscule."""
    raw = (value or "").strip()
    if not raw:
        raise ValueError("hôte vide")
    candidate = raw if "://" in raw else f"https://{raw}"
    parsed = urlsplit(candidate)
    if parsed.scheme not in {"http", "https"} or not parsed.hostname:
        raise ValueError("URL ou hôte invalide")
    if parsed.username is not None or parsed.password is not None:
        raise ValueError("identifiants intégrés à l'URL interdits")
    host = parsed.hostname.rstrip(".").encode("idna").decode("ascii").lower()
    try:
        ipaddress.ip_address(host)
        return host
    except ValueError:
        pass
    labels = host.split(".")
    if len(labels) < 2 or any(not _LABEL.fullmatch(label) for label in labels):
        raise ValueError("nom d'hôte invalide")
    return host


def host_is_within_domain(host_or_url: str, official_domain: str) -> bool:
    """Vrai seulement pour le domaine exact ou un sous-domaine DNS délimité."""
    try:
        host = normalize_hostname(host_or_url)
        domain = normalize_hostname(official_domain)
    except (ValueError, UnicodeError):
        return False
    return host == domain or host.endswith("." + domain)
