"""CLI de qualification contrôlée d'une file d'annonces."""
from __future__ import annotations
import argparse
import json
from pathlib import Path
from kamou_vision.qualification.review import qualify_review_queue


def main() -> int:
    parser = argparse.ArgumentParser(description="Qualifier une file d'annonces après revue humaine")
    parser.add_argument("--input", required=True, help="JSON exporté par kamou-feed-review et complété")
    parser.add_argument("--output", required=True, help="Rapport JSON de qualification")
    args = parser.parse_args()
    try:
        payload = json.loads(Path(args.input).read_text(encoding="utf-8"))
        report = qualify_review_queue(payload)
        target = Path(args.output)
        target.parent.mkdir(parents=True, exist_ok=True)
        temporary = target.with_suffix(target.suffix + ".tmp")
        temporary.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        temporary.replace(target)
    except (OSError, ValueError, json.JSONDecodeError) as exc:
        parser.error(str(exc))
    counts = report["counts"]
    print(f"Prêtes pour recherche employeur: {counts['PRETE_RECHERCHE_EMPLOYEUR']} | à compléter: {counts['A_COMPLETER']} | rejetées: {counts['REJETEE_PAR_REVISION']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
