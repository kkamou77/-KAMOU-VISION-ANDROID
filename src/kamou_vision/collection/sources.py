"""Registre explicite des sources autorisées à être interrogées."""
from __future__ import annotations
from dataclasses import dataclass
from kamou_vision.verification.domains import normalize_hostname

@dataclass(frozen=True, slots=True)
class Source:
    source_id: str
    label: str
    base_url: str
    allowed_hosts: frozenset[str]
    source_kind: str  # government_registry, employer, job_board, government_immigration

    def __post_init__(self) -> None:
        if not self.source_id or not self.label:
            raise ValueError("Identifiant et libellé obligatoires")
        host = normalize_hostname(self.base_url)
        normalized = frozenset(normalize_hostname(h) for h in self.allowed_hosts)
        if host not in normalized:
            raise ValueError("L'hôte de base doit figurer dans allowed_hosts")
        object.__setattr__(self, "allowed_hosts", normalized)

    def permits(self, url: str) -> bool:
        try:
            host = normalize_hostname(url)
        except (ValueError, UnicodeError):
            return False
        return host in self.allowed_hosts


# Catalogue volontairement vide : aucune source réelle n'est présumée validée.
# Les sources seront ajoutées après vérification de leur domaine officiel et de leurs règles d'accès.
DEFAULT_SOURCES: tuple[Source, ...] = ()
