"""CLI de génération des dossiers entreprise à partir d'un import d'annonces."""
from __future__ import annotations
import argparse
import json
from datetime import datetime
from pathlib import Path

from kamou_vision.dossiers.batch import attach_company_evidence, build_employer_dossiers, export_dossiers
from kamou_vision.dossiers.offer_audit import audit_dossier_offer_sources
from kamou_vision.opportunities.intake import import_records, read_input


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Génère des dossiers employeurs hors ligne depuis un export d'annonces")
    parser.add_argument("--input", required=True, help="Export .json, .jsonl ou .csv accepté par kamou-import-offers")
    parser.add_argument("--output", required=True, help="Rapport JSON des dossiers entreprise")
    parser.add_argument("--evidence", help="JSON facultatif de preuves qualifiées, ciblées par dossier_id")
    parser.add_argument("--now", help="Horodatage ISO 8601 avec fuseau horaire (tests reproductibles)")
    args = parser.parse_args(argv)
    try:
        now = datetime.fromisoformat(args.now) if args.now else None
        if now is not None and now.tzinfo is None:
            raise ValueError("--now doit inclure un fuseau horaire")
        imported = import_records(read_input(args.input), observed_at=now)
        payload = build_employer_dossiers(imported, now=now)
        if args.evidence:
            evidence_data = json.loads(Path(args.evidence).read_text(encoding="utf-8"))
            records = evidence_data.get("records") if isinstance(evidence_data, dict) else None
            if not isinstance(records, list):
                raise ValueError("Le fichier --evidence doit contenir un tableau records")
            payload = attach_company_evidence(payload, records, now=now)
        payload = audit_dossier_offer_sources(payload)
        export_dossiers(payload, args.output)
    except (OSError, ValueError) as exc:
        parser.error(str(exc))
    print(f"Dossiers: {payload['employer_count']} | offres regroupées: {payload['offers_grouped_count']} | lignes rejetées: {payload['input_issue_count']}")
    return 0 if not imported.issues else 2


if __name__ == "__main__":
    raise SystemExit(main())
