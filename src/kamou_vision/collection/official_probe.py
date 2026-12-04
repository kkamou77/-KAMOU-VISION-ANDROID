"""Sonde contrôlée des pages institutionnelles officielles.

Une sonde mesure uniquement l'accessibilité technique d'une référence HTTPS.
Elle ne crée aucune Evidence et ne confirme aucune affirmation métier.
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import Protocol

from kamou_vision.collection.fetcher import FetchResult, SafeFetcher
from kamou_vision.collection.provenance import CaptureLedger, CaptureRecord, make_capture_record
from kamou_vision.collection.source_registry import RegistryEntry, complete_registry
from kamou_vision.collection.sources import Source


class ProbeFetcher(Protocol):
    def fetch(self, url: str, source: Source) -> FetchResult: ...


@dataclass(frozen=True, slots=True)
class ProbeOutcome:
    source_id: str
    publisher: str
    reference_url: str
    technical_status: str
    http_status: int | None
    content_type: str | None
    content_sha256: str | None
    error: str | None
    record_hash: str
    warning: str = "Une capture technique ne confirme aucune affirmation métier."


def source_from_registry(entry: RegistryEntry) -> Source:
    """Construit une allowlist limitée au domaine officiel du registre."""
    return Source(
        source_id=entry.source_id,
        label=entry.publisher,
        base_url=f"https://{entry.official_domain}/",
        allowed_hosts=frozenset({entry.official_domain}),
        source_kind=entry.source_kind,
    )


def probe_official_source(
    source_id: str,
    *,
    fetcher: ProbeFetcher | None = None,
    ledger: CaptureLedger,
    entries: tuple[RegistryEntry, ...] | None = None,
) -> ProbeOutcome:
    """Interroge une seule référence enregistrée et journalise la provenance."""
    registry = complete_registry() if entries is None else entries
    entry = next((item for item in registry if item.source_id == source_id), None)
    if entry is None:
        raise ValueError(f"Source inconnue : {source_id}")
    if entry.documentary_status != "DOMAINE_ET_REFERENCE_VERIFIES":
        raise ValueError("Référence non homologuée; sonde interdite")
    source = source_from_registry(entry)
    result = (fetcher or SafeFetcher()).fetch(entry.reference_url, source)
    record: CaptureRecord = ledger.append(make_capture_record(source, result))
    return ProbeOutcome(
        source_id=entry.source_id,
        publisher=entry.publisher,
        reference_url=entry.reference_url,
        technical_status="ACCESSIBLE" if result.fetched else "ECHEC_TECHNIQUE",
        http_status=result.http_status,
        content_type=result.content_type,
        content_sha256=result.content_sha256,
        error=result.error,
        record_hash=record.record_hash,
    )
