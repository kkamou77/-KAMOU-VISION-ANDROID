"""CLI d'import hors ligne des annonces structurées."""
from __future__ import annotations
import argparse
from kamou_vision.opportunities.intake import export_report, import_records, read_input


def main() -> int:
    parser = argparse.ArgumentParser(description="Importer un export d'annonces sans accès réseau")
    parser.add_argument("--input", required=True, help="Fichier .json, .jsonl ou .csv")
    parser.add_argument("--output", required=True, help="Rapport JSON de sortie")
    args = parser.parse_args()
    try:
        report = import_records(read_input(args.input))
        export_report(report, args.output)
    except (OSError, ValueError) as exc:
        parser.error(str(exc))
    print(f"Importées: {len(report.imported)} | rejetées: {len(report.issues)} | doublons: {len(report.duplicate_pairs)}")
    return 0 if not report.issues else 2


if __name__ == "__main__":
    raise SystemExit(main())
