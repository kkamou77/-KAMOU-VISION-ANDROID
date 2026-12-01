from dataclasses import replace
from datetime import datetime, timezone

import pytest

from kamou_vision.collection.fetcher import FetchResult
from kamou_vision.collection.provenance import CaptureLedger, make_capture_record
from kamou_vision.collection.sources import Source

SOURCE = Source("official-test", "Source officielle de test", "https://registry.example",
                frozenset({"registry.example"}), "government_registry")


def successful_result():
    return FetchResult(
        requested_url="https://registry.example/company/123",
        final_url="https://registry.example/company/123",
        http_status=200,
        content_type="text/html",
        text="Entreprise de démonstration",
        fetched=True,
        fetched_at=datetime(2026, 11, 26, 12, 0, tzinfo=timezone.utc),
        resolved_ip="93.184.216.34",
        content_sha256="a" * 64,
    )


def test_capture_record_keeps_provenance_without_claim_confirmation():
    record = make_capture_record(SOURCE, successful_result())
    assert record.source_id == "official-test"
    assert record.resolved_ip == "93.184.216.34"
    assert record.content_sha256 == "a" * 64
    assert not hasattr(record, "claim")
    assert not hasattr(record, "grade")


def test_capture_rejects_unapproved_domain():
    result = replace(successful_result(), requested_url="https://evil.example/")
    with pytest.raises(ValueError, match="domaine autorisé"):
        make_capture_record(SOURCE, result)


def test_successful_capture_requires_full_provenance():
    result = replace(successful_result(), content_sha256=None)
    with pytest.raises(ValueError, match="incomplètes"):
        make_capture_record(SOURCE, result)


def test_ledger_appends_and_verifies_hash_chain(tmp_path):
    ledger = CaptureLedger(tmp_path / "audit" / "captures.jsonl")
    first = ledger.append(make_capture_record(SOURCE, successful_result()))
    second = ledger.append(make_capture_record(SOURCE, successful_result()))
    assert first.previous_hash == "0" * 64
    assert second.previous_hash == first.record_hash
    assert ledger.verify()
    assert len(ledger.list_records()) == 2


def test_ledger_detects_tampering(tmp_path):
    path = tmp_path / "captures.jsonl"
    ledger = CaptureLedger(path)
    ledger.append(make_capture_record(SOURCE, successful_result()))
    text = path.read_text(encoding="utf-8").replace("93.184.216.34", "8.8.8.8")
    path.write_text(text, encoding="utf-8")
    assert not ledger.verify()


def test_ledger_detects_deleted_or_reordered_record(tmp_path):
    path = tmp_path / "captures.jsonl"
    ledger = CaptureLedger(path)
    ledger.append(make_capture_record(SOURCE, successful_result()))
    ledger.append(make_capture_record(SOURCE, successful_result()))
    lines = path.read_text(encoding="utf-8").splitlines()
    path.write_text(lines[1] + "\n", encoding="utf-8")
    assert not ledger.verify()
