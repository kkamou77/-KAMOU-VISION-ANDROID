"""Commande de génération du tableau de bord local."""
from __future__ import annotations
import argparse
from pathlib import Path
from kamou_vision.applications import ApplicationTracker
from kamou_vision.dashboard import write_dashboard


def main() -> int:
    parser = argparse.ArgumentParser(description="Génère le tableau de bord local KAMOU VISION")
    parser.add_argument("--applications", default="data/applications.json", help="Chemin du registre JSON")
    parser.add_argument("--output", default="dashboard.html", help="Fichier HTML à générer")
    args = parser.parse_args()
    try:
        output = write_dashboard(ApplicationTracker(Path(args.applications)), args.output)
    except (OSError, ValueError) as exc:
        parser.error(str(exc))
    print(f"Tableau de bord généré : {output.resolve()}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
