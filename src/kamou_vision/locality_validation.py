#!/usr/bin/env python3
"""Validate a normalized Senegal locality CSV before it is imported.

This tool deliberately validates a documented interchange format; it does not
claim that a source file is complete, official, or licensed for redistribution.
"""
from __future__ import annotations

import argparse
import csv
import json
import re
import sys
from collections import Counter
from pathlib import Path

REGIONS = {
    "DK": "Dakar", "DB": "Diourbel", "FK": "Fatick", "KA": "Kaffrine",
    "KL": "Kaolack", "KE": "Kédougou", "KD": "Kolda", "LG": "Louga",
    "MT": "Matam", "SL": "Saint-Louis", "SE": "Sédhiou",
    "TC": "Tambacounda", "TH": "Thiès", "ZG": "Ziguinchor",
}
ENTITY_TYPES = {
    "REGION", "DEPARTMENT", "ARRONDISSEMENT", "COMMUNE", "CITY",
    "VILLAGE", "NEIGHBORHOOD", "LOCALITY",
}
REQUIRED = {
    "source_name", "source_year", "locality_id", "locality_name",
    "entity_type", "region_code", "region_name",
}
OPTIONAL = {"department_name", "arrondissement_name", "commune_name", "latitude", "longitude"}


def validate(path: Path) -> dict:
    errors: list[dict] = []
    warnings: list[dict] = []
    counts: Counter[str] = Counter()
    ids: dict[str, int] = {}
    rows_seen = 0
    missing_coordinates = 0
    coordinate_pairs = 0

    def issue(target: list[dict], row: int, field: str, code: str, message: str) -> None:
        target.append({"row": row, "field": field, "code": code, "message": message})

    try:
        with path.open("r", encoding="utf-8-sig", newline="") as handle:
            sample = handle.read(8192)
            handle.seek(0)
            try:
                dialect = csv.Sniffer().sniff(sample, delimiters=",;\\t")
            except csv.Error:
                dialect = csv.excel
            reader = csv.DictReader(handle, dialect=dialect)
            headers = set(reader.fieldnames or [])
            for field in sorted(REQUIRED - headers):
                issue(errors, 1, field, "MISSING_COLUMN", "Colonne obligatoire absente.")
            for field in sorted(headers - REQUIRED - OPTIONAL):
                issue(warnings, 1, field, "UNKNOWN_COLUMN", "Colonne non reconnue; elle sera ignorée par l'importeur.")
            if REQUIRED - headers:
                return _report(path, rows_seen, counts, errors, warnings, missing_coordinates, coordinate_pairs)

            for row_number, raw in enumerate(reader, start=2):
                rows_seen += 1
                row = {key: (value or "").strip() for key, value in raw.items() if key is not None}
                locality_id = row.get("locality_id", "")
                name = row.get("locality_name", "")
                kind = row.get("entity_type", "").upper()
                region_code = row.get("region_code", "").upper()
                source_name = row.get("source_name", "")
                source_year = row.get("source_year", "")

                if not locality_id:
                    issue(errors, row_number, "locality_id", "EMPTY_ID", "Identifiant source obligatoire.")
                elif locality_id in ids:
                    issue(errors, row_number, "locality_id", "DUPLICATE_ID",
                          f"Identifiant déjà utilisé à la ligne {ids[locality_id]}.")
                else:
                    ids[locality_id] = row_number
                if not name:
                    issue(errors, row_number, "locality_name", "EMPTY_NAME", "Nom original obligatoire.")
                if not source_name:
                    issue(errors, row_number, "source_name", "EMPTY_SOURCE", "Provenance obligatoire.")
                if not re.fullmatch(r"\\d{4}", source_year):
                    issue(errors, row_number, "source_year", "INVALID_YEAR", "Année source attendue sur 4 chiffres.")
                if kind not in ENTITY_TYPES:
                    issue(errors, row_number, "entity_type", "INVALID_ENTITY_TYPE",
                          "Type inconnu; utiliser une valeur du schéma documenté.")
                else:
                    counts[kind] += 1
                if region_code not in REGIONS:
                    issue(errors, row_number, "region_code", "INVALID_REGION", "Code région absent ou inconnu.")
                elif row.get("region_name") and row["region_name"].casefold() != REGIONS[region_code].casefold():
                    issue(warnings, row_number, "region_name", "REGION_NAME_MISMATCH",
                          "Le libellé ne correspond pas au nom de référence du code; conserver la valeur source et vérifier.")
                if not row.get("region_name"):
                    issue(errors, row_number, "region_name", "EMPTY_REGION_NAME", "Nom de région obligatoire.")

                lat_text, lon_text = row.get("latitude", ""), row.get("longitude", "")
                if bool(lat_text) != bool(lon_text):
                    issue(errors, row_number, "latitude/longitude", "INCOMPLETE_COORDINATES",
                          "Latitude et longitude doivent être renseignées ensemble.")
                elif not lat_text:
                    missing_coordinates += 1
                else:
                    try:
                        lat, lon = float(lat_text), float(lon_text)
                        if not (12.0 <= lat <= 17.5 and -18.0 <= lon <= -11.0):
                            issue(errors, row_number, "latitude/longitude", "OUTSIDE_SENEGAL_BOUNDS",
                                  "Coordonnées hors de l'enveloppe de contrôle du Sénégal.")
                        else:
                            coordinate_pairs += 1
                    except ValueError:
                        issue(errors, row_number, "latitude/longitude", "INVALID_COORDINATES",
                              "Coordonnées non numériques.")
    except (OSError, UnicodeError, csv.Error) as exc:
        issue(errors, 0, "file", "READ_ERROR", str(exc))

    return _report(path, rows_seen, counts, errors, warnings, missing_coordinates, coordinate_pairs)


def _report(path, rows_seen, counts, errors, warnings, missing_coordinates, coordinate_pairs):
    return {
        "file": path.name,
        "rows": rows_seen,
        "counts_by_entity_type": dict(sorted(counts.items())),
        "coordinates": {"complete_pairs": coordinate_pairs, "missing_pairs": missing_coordinates},
        "errors_count": len(errors),
        "warnings_count": len(warnings),
        "errors": errors,
        "warnings": warnings,
        "valid_for_schema": not errors,
        "completeness_verified": False,
        "official_status_verified": False,
        "redistribution_rights_verified": False,
        "note": "La validation du schéma ne prouve ni l'exhaustivité, ni le caractère officiel, ni les droits de redistribution.",
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv_file", type=Path)
    parser.add_argument("--json-out", type=Path, help="Écrire le rapport JSON à cet emplacement.")
    args = parser.parse_args(argv)
    report = validate(args.csv_file)
    rendered = json.dumps(report, ensure_ascii=False, indent=2)
    if args.json_out:
        args.json_out.write_text(rendered + "\\n", encoding="utf-8")
    print(rendered)
    return 0 if report["valid_for_schema"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
