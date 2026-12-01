from datetime import datetime, timezone
import json

from kamou_vision.opportunities.intake import import_records, read_input, export_report

NOW = datetime(2026, 11, 26, tzinfo=timezone.utc)
BASE = {
    "source_id": "it_lavoro_per_te",
    "employer_name": "Impresa Test S.r.l.",
    "title": "Muratore / Manovale edile",
    "location": "Piacenza",
    "url": "https://lavoroperte.regione.emilia-romagna.it/offerte/123",
    "posted_at": "2026-11-20T09:00:00+01:00",
    "description": "Lavori di muratura e cantiere",
}


def test_import_authorized_listing_keeps_unverified_status():
    report = import_records([BASE], observed_at=NOW)
    assert len(report.imported) == 1
    assert report.imported[0].status.value == "UNKNOWN"
    assert report.to_dict()["qualification"] == "A_VERIFIER"


def test_rejects_url_outside_official_job_board_domain():
    bad = {**BASE, "url": "https://example.com/jobs/123"}
    report = import_records([bad], observed_at=NOW)
    assert not report.imported
    assert "domaine autorisé" in report.issues[0].message


def test_rejects_unknown_source_and_naive_dates():
    unknown = {**BASE, "source_id": "not_in_catalog"}
    naive = {**BASE, "posted_at": "2026-11-20T09:00:00"}
    report = import_records([unknown, naive], observed_at=NOW)
    assert len(report.issues) == 2


def test_detects_duplicate_business_identity():
    second = {**BASE, "url": "https://lavoroperte.regione.emilia-romagna.it/offerte/456"}
    report = import_records([BASE, second], observed_at=NOW)
    assert report.duplicate_pairs == ((0, 1),)


def test_export_is_atomic_json(tmp_path):
    report = import_records([BASE], observed_at=NOW)
    path = export_report(report, tmp_path / "offers.json")
    data = json.loads(path.read_text())
    assert data["imported_count"] == 1
    assert not (tmp_path / "offers.json.tmp").exists()


def test_read_jsonl_marks_invalid_json_for_rejection(tmp_path):
    path = tmp_path / "offers.jsonl"
    path.write_text('{"a":1}\n{broken}\n')
    rows = read_input(path)
    report = import_records(rows, observed_at=NOW)
    assert len(report.issues) == 2
