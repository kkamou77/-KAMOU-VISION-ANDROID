import csv

from kamou_vision.locality_validation import validate


def write_csv(path, rows, fieldnames=None):
    fields = fieldnames or [
        "source_name", "source_year", "locality_id", "locality_name",
        "entity_type", "region_code", "region_name", "department_name",
        "arrondissement_name", "commune_name", "latitude", "longitude",
    ]
    with path.open("w", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=fields)
        writer.writeheader()
        writer.writerows(rows)


def base_row(**updates):
    row = {
        "source_name": "ANSD RGPH-5",
        "source_year": "2023",
        "locality_id": "SN-DK-001",
        "locality_name": "Dakar",
        "entity_type": "LOCALITY",
        "region_code": "DK",
        "region_name": "Dakar",
        "department_name": "Dakar",
        "arrondissement_name": "",
        "commune_name": "",
        "latitude": "14.6928",
        "longitude": "-17.4467",
    }
    row.update(updates)
    return row


def test_valid_normalized_locality_csv(tmp_path):
    path = tmp_path / "localities.csv"
    write_csv(path, [base_row()])
    report = validate(path)
    assert report["valid_for_schema"] is True
    assert report["rows"] == 1
    assert report["counts_by_entity_type"] == {"LOCALITY": 1}
    assert report["coordinates"]["complete_pairs"] == 1
    assert report["completeness_verified"] is False
    assert report["official_status_verified"] is False


def test_duplicate_source_ids_are_rejected(tmp_path):
    path = tmp_path / "localities.csv"
    write_csv(path, [base_row(), base_row(locality_name="Autre nom")])
    report = validate(path)
    assert report["valid_for_schema"] is False
    assert any(item["code"] == "DUPLICATE_ID" for item in report["errors"])


def test_unknown_region_and_partial_coordinates_are_rejected(tmp_path):
    path = tmp_path / "localities.csv"
    write_csv(path, [base_row(region_code="XX", latitude="14.7", longitude="")])
    report = validate(path)
    codes = {item["code"] for item in report["errors"]}
    assert {"INVALID_REGION", "INCOMPLETE_COORDINATES"} <= codes


def test_coordinates_outside_senegal_are_rejected(tmp_path):
    path = tmp_path / "localities.csv"
    write_csv(path, [base_row(latitude="48.8566", longitude="2.3522")])
    report = validate(path)
    assert any(item["code"] == "OUTSIDE_SENEGAL_BOUNDS" for item in report["errors"])


def test_unknown_columns_are_reported_as_warnings(tmp_path):
    path = tmp_path / "localities.csv"
    fields = [
        "source_name", "source_year", "locality_id", "locality_name",
        "entity_type", "region_code", "region_name", "department_name",
        "arrondissement_name", "commune_name", "latitude", "longitude",
        "extra_source_field",
    ]
    row = base_row()
    row["extra_source_field"] = "preserve in source archive"
    write_csv(path, [row], fields)
    report = validate(path)
    assert report["valid_for_schema"] is True
    assert any(item["code"] == "UNKNOWN_COLUMN" for item in report["warnings"])
