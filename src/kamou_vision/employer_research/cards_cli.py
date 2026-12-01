"""Génération d'une fiche de travail par employeur depuis la file documentaire."""
from __future__ import annotations
import argparse
import json
from datetime import datetime
from pathlib import Path
from kamou_vision.employer_research.cards import build_company_cards, export_company_cards


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Créer des fiches structurées de recherche employeur")
    parser.add_argument("--input", required=True, help="JSON produit par kamou-employer-research")
    parser.add_argument("--output", required=True, help="Fichier JSON des fiches entreprise")
    parser.add_argument("--now", help="Horodatage ISO 8601 avec fuseau horaire")
    args = parser.parse_args(argv)
    try:
        now = datetime.fromisoformat(args.now) if args.now else None
        if now is not None and now.tzinfo is None:
            raise ValueError("--now doit inclure un fuseau horaire")
        payload = build_company_cards(json.loads(Path(args.input).read_text(encoding="utf-8")), generated_at=now)
        export_company_cards(payload, args.output)
    except (OSError, ValueError, json.JSONDecodeError) as exc:
        parser.error(str(exc))
    print(f"Fiches créées: {payload['card_count']} | format: {payload['schema_version']}")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
