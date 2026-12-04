"""Collecteur HTTPS borné avec connexion épinglée sur l'IP résolue.

La résolution DNS est effectuée une seule fois. La socket se connecte directement
à l'une des IP publiques validées, tandis que TLS vérifie toujours le hostname
original (SNI + certificat). Les redirections ne sont jamais suivies.
"""
from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timezone
from hashlib import sha256
from html.parser import HTMLParser
import http.client
import ipaddress
import socket
import ssl
from urllib.parse import quote, urlsplit

from kamou_vision.collection.sources import Source
from kamou_vision.verification.domains import normalize_hostname

_TEXT_TYPES = {
    "text/html", "text/plain", "application/xhtml+xml", "application/json",
    "application/xml", "text/xml", "application/rss+xml", "application/atom+xml",
}


@dataclass(frozen=True, slots=True)
class FetchResult:
    requested_url: str
    final_url: str
    http_status: int | None
    content_type: str | None
    text: str
    fetched: bool
    error: str | None = None
    fetched_at: datetime | None = None
    resolved_ip: str | None = None
    content_sha256: str | None = None


class _TextExtractor(HTMLParser):
    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.parts: list[str] = []
        self._skip = 0

    def handle_starttag(self, tag, attrs):
        if tag.lower() in {"script", "style", "noscript", "svg"}:
            self._skip += 1

    def handle_endtag(self, tag):
        if tag.lower() in {"script", "style", "noscript", "svg"} and self._skip:
            self._skip -= 1

    def handle_data(self, data):
        if not self._skip and data.strip():
            self.parts.append(data.strip())


def extract_text(body: bytes, content_type: str) -> str:
    charset = "utf-8"
    for part in content_type.split(";")[1:]:
        if "charset=" in part.lower():
            charset = part.split("=", 1)[1].strip().strip('"')
    try:
        decoded = body.decode(charset, errors="replace")
    except LookupError:
        decoded = body.decode("utf-8", errors="replace")
    if "html" in content_type.lower() or "xhtml" in content_type.lower():
        parser = _TextExtractor()
        parser.feed(decoded)
        return " ".join(parser.parts)[:100_000]
    return decoded.strip()[:100_000]


class _PinnedHTTPSConnection(http.client.HTTPSConnection):
    """HTTPSConnection qui utilise une IP validée sans refaire de DNS."""
    def __init__(self, hostname: str, ip: str, port: int, *, timeout: float, context: ssl.SSLContext):
        super().__init__(hostname, port=port, timeout=timeout, context=context)
        self._pinned_ip = ip

    def connect(self) -> None:
        raw = socket.create_connection((self._pinned_ip, self.port), self.timeout)
        try:
            self.sock = self._context.wrap_socket(raw, server_hostname=self.host)
        except Exception:
            raw.close()
            raise


class SafeFetcher:
    def __init__(self, *, timeout: float = 8.0, max_bytes: int = 1_000_000,
                 user_agent: str = "KamouVisionResearch/0.2 (contact: configure-before-use)",
                 resolver=None, connection_factory=None, ssl_context=None) -> None:
        if timeout <= 0 or max_bytes < 1:
            raise ValueError("timeout et max_bytes doivent être positifs")
        self.timeout = timeout
        self.max_bytes = max_bytes
        self.user_agent = user_agent
        self._resolver = resolver or socket.getaddrinfo
        self._connection_factory = connection_factory or _PinnedHTTPSConnection
        self._ssl_context = ssl_context or ssl.create_default_context()

    def _public_addresses(self, hostname: str, port: int) -> list[str]:
        try:
            literal = ipaddress.ip_address(hostname)
            return [str(literal)] if literal.is_global else []
        except ValueError:
            pass
        try:
            records = self._resolver(hostname, port, type=socket.SOCK_STREAM)
        except OSError:
            return []
        addresses: list[str] = []
        for record in records or []:
            try:
                ip = ipaddress.ip_address(record[4][0])
            except (ValueError, IndexError, TypeError):
                return []
            # Rejette toute réponse DNS mixte public/privée, pas seulement la première.
            if not ip.is_global:
                return []
            value = str(ip)
            if value not in addresses:
                addresses.append(value)
        return addresses

    def fetch(self, url: str, source: Source) -> FetchResult:
        try:
            parts = urlsplit(url)
            if parts.scheme != "https" or not parts.hostname or parts.username or parts.password:
                raise ValueError("Seules les URL HTTPS sans identifiants sont acceptées")
            if parts.port not in (None, 443):
                raise ValueError("Seul le port HTTPS standard 443 est autorisé")
            host = normalize_hostname(url)
            if not source.permits(url):
                raise ValueError("Domaine absent de la liste autorisée pour cette source")
            port = 443
            addresses = self._public_addresses(host, port)
            if not addresses:
                raise ValueError("Hôte privé, local ou non résolu : requête bloquée")

            # Une IP issue de cette résolution est réutilisée telle quelle pour la socket.
            conn = self._connection_factory(
                host, addresses[0], port, timeout=self.timeout, context=self._ssl_context
            )
            # http.client exige une cible ASCII. Les URL de flux peuvent contenir
            # des accents dans les paramètres (ex. libellé Atom francophone).
            path = quote(parts.path or "/", safe="/%:@!            path = parts.path or "/"
            if parts.query:
                path += "?" + parts.query
'()*+,;=-._~")
            if parts.query:
                query = quote(parts.query, safe="=&;%:@!            try:
                conn.request("GET", path, headers={
                    "Host": host,
                    "User-Agent": self.user_agent,
                    "Accept": "application/rss+xml,application/atom+xml,application/xml,text/xml,text/html,text/plain,application/xhtml+xml,application/json",
                    "Connection": "close",
                })
                response = conn.getresponse()
                status = response.status
                content_type = response.getheader("Content-Type", "").split(";")[0].strip().lower()
                if not 200 <= status < 300:
                    return FetchResult(url, url, status, content_type, "", False, f"HTTP {status}; redirection ou erreur non suivie")
                if content_type not in _TEXT_TYPES:
                    return FetchResult(url, url, status, content_type, "", False, "Type de contenu non textuel ou non autorisé")
                body = response.read(self.max_bytes + 1)
                if len(body) > self.max_bytes:
                    return FetchResult(url, url, status, content_type, "", False, "Réponse supérieure à la limite autorisée")
                text = extract_text(body, content_type)
                if not text:
                    return FetchResult(url, url, status, content_type, "", False, "Réponse textuelle vide")
                return FetchResult(url, url, status, content_type, text, True, None, datetime.now(timezone.utc), addresses[0], sha256(body).hexdigest())
            finally:
                conn.close()
        except (ValueError, OSError, http.client.HTTPException, ssl.SSLError) as exc:
            return FetchResult(url, url, None, None, "", False, str(exc))
()*+,/?-._~")
                path += "?" + query
            try:
                conn.request("GET", path, headers={
                    "Host": host,
                    "User-Agent": self.user_agent,
                    "Accept": "application/rss+xml,application/atom+xml,application/xml,text/xml,text/html,text/plain,application/xhtml+xml,application/json",
                    "Connection": "close",
                })
                response = conn.getresponse()
                status = response.status
                content_type = response.getheader("Content-Type", "").split(";")[0].strip().lower()
                if not 200 <= status < 300:
                    return FetchResult(url, url, status, content_type, "", False, f"HTTP {status}; redirection ou erreur non suivie")
                if content_type not in _TEXT_TYPES:
                    return FetchResult(url, url, status, content_type, "", False, "Type de contenu non textuel ou non autorisé")
                body = response.read(self.max_bytes + 1)
                if len(body) > self.max_bytes:
                    return FetchResult(url, url, status, content_type, "", False, "Réponse supérieure à la limite autorisée")
                text = extract_text(body, content_type)
                if not text:
                    return FetchResult(url, url, status, content_type, "", False, "Réponse textuelle vide")
                return FetchResult(url, url, status, content_type, text, True, None, datetime.now(timezone.utc), addresses[0], sha256(body).hexdigest())
            finally:
                conn.close()
        except (ValueError, OSError, http.client.HTTPException, ssl.SSLError) as exc:
            return FetchResult(url, url, None, None, "", False, str(exc))
