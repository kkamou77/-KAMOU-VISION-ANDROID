"""Import contrôlé d'annonces structurées depuis des exports de portails autorisés.

L'import ne fait aucun accès réseau et ne transforme jamais une annonce en preuve
que l'employeur recrute hors UE ou finance un permis/visa.
"""
from __future__ import annotations

import csv
from dataclasses import asdict, dataclass
from datetime import datetime, timezone
import json
from pathlib import Path
from typing import Iterable

from kamou_vision.collection.italy_catalog import find_italy_source
from kamou_vision.opportunities.records import Opportunity, find_duplicates

_REQUIRED = {"source_id", "employer_name", "title", "location", "url"}
_ALLOWED = _REQUIRED | {"posted_at", "expires_at", "description"}


@dataclass(frozen=True, slots=True)
class IntakeIssue:
    row: int
    code: str
    message: str


@dataclass(frozen=True, slots=True)
class IntakeReport:
    imported: tuple[Opportunity, ...]
    issues: tuple[IntakeIssue, ...]
    duplicate_pairs: tuple[tuple[int, int], ...]

    def to_dict(self) -> dict:
        return {
            "schema_version": 1,
            "imported_count": len(self.imported),
            "issue_count": len(self.issues),
            "duplicate_pairs": [list(pair) for pair in self.duplicate_pairs],
            "qualification": "A_VERIFIER",
            "warnings": [
                "Import hors ligne : la disponibilité actuelle de l'offre n'est pas vérifiée.",
                "Aucune déduction sur le recrutement hors UE ou l'aide au permis/visa.",
            ],
            "offers": [
                {**asdict(item), "observed_at": item.observed_at.isoformat(),
                 "posted_at": item.posted_at.isoformat() if item.posted_at else None,
                 "expires_at": item.expires_at.isoformat() if item.expires_at else None,
                 "status": item.status.value, "fingerprint": item.fingerprint}
                for item in self.imported
            ],
            "issues": [asdict(issue) for issue in self.issues],
        }


def _parse_date(value: object, field: str) -> datetime | None:
    if value in (None, ""):
        return None
    if not isinstance(value, str):
        raise ValueError(f"{field}: date ISO 8601 attendue")
    try:
        parsed = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError as exc:
        raise ValueError(f"{field}: date ISO 8601 invalide") from exc
    if parsed.tzinfo is None:
        raise ValueError(f"{field}: fuseau horaire obligatoire")
    return parsed.astimezone(timezone.utc)


def import_records(records: Iterable[dict], *, observed_at: datetime | None = None) -> IntakeReport:
    observed = observed_at or datetime.now(timezone.utc)
    if observed.tzinfo is None:
        raise ValueError("observed_at doit inclure un fuseau horaire")
    accepted: list[Opportunity] = []
    issues: list[IntakeIssue] = []
    for row_number, record in enumerate(records, start=1):
        if not isinstance(record, dict):
            issues.append(IntakeIssue(row_number, "INVALID_RECORD", "Une ligne doit être un objet"))
            continue
        unknown = set(record) - _ALLOWED
        missing = _REQUIRED - set(record)
        if unknown or missing:
            issues.append(IntakeIssue(row_number, "INVALID_SCHEMA",
                                      f"Champs manquants={sorted(missing)}; inconnus={sorted(unknown)}"))
            continue
        try:
            source_id = str(record["source_id"]).strip()
            source_record = find_italy_source(source_id)
            if source_record is None:
                raise ValueError("source_id absent du catalogue italien")
            url = str(record["url"]).strip()
            if not source_record.source.permits(url):
                raise ValueError("URL hors du domaine autorisé pour cette source")
            opportunity = Opportunity(
                source_id=source_id,
                employer_name=str(record["employer_name"]).strip(),
                title=str(record["title"]).strip(),
                location=str(record["location"]).strip(),
                url=url,
                observed_at=observed,
                posted_at=_parse_date(record.get("posted_at"), "posted_at"),
                expires_at=_parse_date(record.get("expires_at"), "expires_at"),
                description=str(record.get("description", "")).strip(),
            )
            accepted.append(opportunity)
        except (TypeError, ValueError) as exc:
            issues.append(IntakeIssue(row_number, "REJECTED", str(exc)))
    return IntakeReport(tuple(accepted), tuple(issues), find_duplicates(accepted))


def read_input(path: str | Path) -> list[dict]:
    target = Path(path)
    suffix = target.suffix.lower()
    if suffix == ".jsonl":
        rows = []
        for line_number, line in enumerate(target.read_text(encoding="utf-8").splitlines(), 1):
            if not line.strip():
                continue
            try:
                rows.append(json.loads(line))
            except json.JSONDecodeError:
                rows.append({"_invalid_line": line_number})
        return rows
    if suffix == ".json":
        value = json.loads(target.read_text(encoding="utf-8"))
        if not isinstance(value, list):
            raise ValueError("Le fichier JSON doit contenir une liste d'annonces")
        return value
    if suffix == ".csv":
        with target.open(encoding="utf-8-sig", newline="") as handle:
            return list(csv.DictReader(handle))
    raise ValueError("Format accepté : .json, .jsonl ou .csv")


def export_report(report: IntakeReport, path: str | Path) -> Path:
    target = Path(path)
    target.parent.mkdir(parents=True, exist_ok=True)
    temporary = target.with_suffix(target.suffix + ".tmp")
    temporary.write_text(json.dumps(report.to_dict(), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    temporary.replace(target)
    return target
