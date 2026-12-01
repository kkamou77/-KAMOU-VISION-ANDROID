"""CLI hors ligne pour construire un rapport de vérification d'entreprise."""
from __future__ import annotations

import argparse
import json
import os
import tempfile
from datetime import datetime
from pathlib import Path

from kamou_vision.domain.evidence import Claim, Evidence, EvidenceGrade
from kamou_vision.dossiers.company import DossierBuilder


def _load_input(path: Path) -> dict:
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise ValueError(f"Impossible de lire le fichier d'entrée: {exc}") from exc
    if not isinstance(data, dict):
        raise ValueError("Le document racine doit être un objet JSON")
    return data


def build_from_payload(data: dict) -> dict:
    company = data.get("company")
    if not isinstance(company, dict):
        raise ValueError("Le champ company doit être un objet")
    raw_evidence = data.get("evidence", [])
    if not isinstance(raw_evidence, list):
        raise ValueError("Le champ evidence doit être une liste")
    evidence: list[Evidence] = []
    for index, raw in enumerate(raw_evidence):
        if not isinstance(raw, dict):
            raise ValueError(f"La preuve #{index + 1} doit être un objet")
        try:
            evidence.append(Evidence(
                claim=Claim(raw["claim"]),
                source_url=raw["source_url"],
                grade=EvidenceGrade(raw["grade"]),
                collected_at=datetime.fromisoformat(raw["collected_at"]),
                excerpt=raw["excerpt"],
                http_status=raw.get("http_status"),
                content_type=raw.get("content_type"),
                source_publisher=raw.get("source_publisher"),
                supports_claim=raw.get("supports_claim", True),
            ))
        except (KeyError, TypeError, ValueError) as exc:
            raise ValueError(f"Preuve #{index + 1} invalide: {exc}") from exc
    now_raw = data.get("now")
    now = datetime.fromisoformat(now_raw) if now_raw else None
    dossier = DossierBuilder().build(
        dossier_id=data.get("dossier_id", "company-verification"),
        company_name=company.get("name", ""),
        country_code=company.get("country_code", ""),
        official_domain=company.get("official_domain"),
        evidence=evidence,
        created_at=datetime.fromisoformat(data["created_at"]) if data.get("created_at") else None,
        now=now,
    )
    return dossier.to_dict()


def _atomic_write(path: Path, content: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    fd, temporary = tempfile.mkstemp(prefix=f".{path.name}.", suffix=".tmp", dir=path.parent)
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as stream:
            stream.write(content)
            stream.flush()
            os.fsync(stream.fileno())
        os.replace(temporary, path)
    except Exception:
        try:
            os.unlink(temporary)
        except OSError:
            pass
        raise


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Évalue hors ligne les preuves d'un dossier entreprise")
    parser.add_argument("--input", required=True, help="Fichier JSON décrivant l'entreprise et ses preuves")
    parser.add_argument("--output", required=True, help="Chemin du rapport JSON à écrire")
    args = parser.parse_args(argv)
    try:
        report = build_from_payload(_load_input(Path(args.input)))
        _atomic_write(Path(args.output), json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n")
    except (ValueError, OSError) as exc:
        parser.error(str(exc))
    print(f"Rapport créé: {args.output} — statut global: {report['overall_status']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
