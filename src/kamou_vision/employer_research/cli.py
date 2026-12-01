"""CLI de génération de la file de recherche employeur."""
from __future__ import annotations
import argparse, json
from pathlib import Path
from kamou_vision.employer_research.queue import build_employer_research_queue


def main() -> int:
    parser = argparse.ArgumentParser(description="Préparer une file de recherche documentaire employeur")
    parser.add_argument("--input", required=True, help="Rapport produit par kamou-qualify-review")
    parser.add_argument("--output", required=True, help="Fichier JSON de sortie")
    args = parser.parse_args()
    try:
        report = build_employer_research_queue(json.loads(Path(args.input).read_text(encoding="utf-8")))
        target = Path(args.output); target.parent.mkdir(parents=True, exist_ok=True)
        temporary = target.with_suffix(target.suffix + ".tmp")
        temporary.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        temporary.replace(target)
    except (OSError, ValueError, json.JSONDecodeError) as exc:
        parser.error(str(exc))
    print(f"Employeurs à rechercher: {report['employer_count']} | annonces prêtes: {report['ready_offer_count']}")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
