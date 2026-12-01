"""Journal append-only des collectes et chaîne d'intégrité.

Une CaptureRecord décrit une collecte technique. Elle n'est jamais une Evidence
et ne peut donc pas, à elle seule, confirmer une affirmation métier.
"""
from __future__ import annotations

from dataclasses import asdict, dataclass
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
from typing import Iterable
from urllib.parse import urlsplit

from kamou_vision.collection.fetcher import FetchResult
from kamou_vision.collection.sources import Source

_GENESIS = "0" * 64


@dataclass(frozen=True, slots=True)
class CaptureRecord:
    source_id: str
    source_label: str
    requested_url: str
    final_url: str
    fetched_at: str
    fetched: bool
    http_status: int | None
    content_type: str | None
    resolved_ip: str | None
    content_sha256: str | None
    error: str | None
    previous_hash: str
    record_hash: str


def _canonical(payload: dict) -> bytes:
    return json.dumps(payload, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")


def make_capture_record(source: Source, result: FetchResult) -> CaptureRecord:
    """Crée une trace de collecte; aucune qualification probatoire n'est ajoutée."""
    if not source.permits(result.requested_url):
        raise ValueError("La collecte ne correspond pas au domaine autorisé de la source")
    if result.fetched and (result.http_status is None or not 200 <= result.http_status < 300):
        raise ValueError("Une collecte réussie doit avoir un statut HTTP 2xx")
    if result.fetched and (not result.content_sha256 or not result.resolved_ip or not result.fetched_at):
        raise ValueError("Métadonnées de provenance incomplètes pour une collecte réussie")
    timestamp = result.fetched_at or datetime.now(timezone.utc)
    if timestamp.tzinfo is None:
        raise ValueError("L'horodatage doit inclure un fuseau horaire")
    return CaptureRecord(
        source_id=source.source_id,
        source_label=source.label,
        requested_url=result.requested_url,
        final_url=result.final_url,
        fetched_at=timestamp.astimezone(timezone.utc).isoformat(),
        fetched=result.fetched,
        http_status=result.http_status,
        content_type=result.content_type,
        resolved_ip=result.resolved_ip,
        content_sha256=result.content_sha256,
        error=result.error,
        previous_hash=_GENESIS,
        record_hash="",
    )


class CaptureLedger:
    """Journal JSONL chaîné des captures; détecte les altérations accidentelles."""
    def __init__(self, path: str | Path):
        self.path = Path(path)

    def _records(self) -> list[dict]:
        if not self.path.exists():
            return []
        records = []
        for line_number, line in enumerate(self.path.read_text(encoding="utf-8").splitlines(), 1):
            if not line.strip():
                continue
            try:
                item = json.loads(line)
            except json.JSONDecodeError as exc:
                raise ValueError(f"Ligne JSON invalide : {line_number}") from exc
            records.append(item)
        return records

    def append(self, record: CaptureRecord) -> CaptureRecord:
        records = self._records()
        previous = records[-1]["record_hash"] if records else _GENESIS
        payload = {key: value for key, value in asdict(record).items() if key != "record_hash"}
        payload["previous_hash"] = previous
        digest = hashlib.sha256(_canonical(payload)).hexdigest()
        complete = CaptureRecord(**payload, record_hash=digest)
        self.path.parent.mkdir(parents=True, exist_ok=True)
        with self.path.open("a", encoding="utf-8") as stream:
            stream.write(json.dumps(asdict(complete), ensure_ascii=False, sort_keys=True) + "\n")
            stream.flush()
        return complete

    def verify(self) -> bool:
        previous = _GENESIS
        for item in self._records():
            if item.get("previous_hash") != previous:
                return False
            claimed = item.get("record_hash")
            payload = {key: value for key, value in item.items() if key != "record_hash"}
            actual = hashlib.sha256(_canonical(payload)).hexdigest()
            if claimed != actual:
                return False
            previous = claimed
        return True

    def list_records(self) -> tuple[dict, ...]:
        return tuple(self._records())
