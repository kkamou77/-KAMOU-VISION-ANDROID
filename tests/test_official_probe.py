from dataclasses import replace
from datetime import datetime, timezone

import pytest

from kamou_vision.collection.fetcher import FetchResult
from kamou_vision.collection.official_probe import probe_official_source
from kamou_vision.collection.provenance import CaptureLedger
from kamou_vision.collection.source_registry import ITALY_REGISTRY, complete_registry


class FakeFetcher:
    def __init__(self, result):
        self.result = result
        self.calls = []

    def fetch(self, url, source):
        self.calls.append((url, source.source_id))
        assert source.permits(url)
        return self.result


def test_probe_records_accessible_page_without_creating_business_claim(tmp_path):
    entry = ITALY_REGISTRY[0]
    result = FetchResult(
        requested_url=entry.reference_url,
        final_url=entry.reference_url,
        http_status=200,
        content_type="text/html",
        text="Registro ufficiale",
        fetched=True,
        fetched_at=datetime(2026, 11, 26, 12, tzinfo=timezone.utc),
        resolved_ip="93.184.216.34",
        content_sha256="a" * 64,
    )
    fetcher = FakeFetcher(result)
    ledger = CaptureLedger(tmp_path / "captures.jsonl")
    outcome = probe_official_source(entry.source_id, fetcher=fetcher, ledger=ledger)
    assert outcome.technical_status == "ACCESSIBLE"
    assert outcome.http_status == 200
    assert "ne confirme aucune affirmation" in outcome.warning
    assert len(fetcher.calls) == 1
    assert ledger.verify()
    stored = ledger.list_records()[0]
    assert stored["source_id"] == entry.source_id
    assert "claim" not in stored and "grade" not in stored


def test_probe_logs_network_failure_without_marking_accessible(tmp_path):
    entry = ITALY_REGISTRY[0]
    result = FetchResult(entry.reference_url, entry.reference_url, None, None, "", False,
                         "DNS indisponible")
    outcome = probe_official_source(entry.source_id, fetcher=FakeFetcher(result),
                                    ledger=CaptureLedger(tmp_path / "captures.jsonl"))
    assert outcome.technical_status == "ECHEC_TECHNIQUE"
    assert outcome.error == "DNS indisponible"


def test_probe_rejects_unknown_source(tmp_path):
    with pytest.raises(ValueError, match="Source inconnue"):
        probe_official_source("invented", fetcher=FakeFetcher(None),
                              ledger=CaptureLedger(tmp_path / "captures.jsonl"))


def test_probe_rejects_unverified_documentary_reference(tmp_path):
    entry = replace(ITALY_REGISTRY[0], documentary_status="A_REVERIFIER")
    with pytest.raises(ValueError, match="non homologuée"):
        probe_official_source(entry.source_id, fetcher=FakeFetcher(None),
                              ledger=CaptureLedger(tmp_path / "captures.jsonl"), entries=(entry,))



def test_probe_can_find_eu_institutional_source_in_complete_registry(tmp_path):
    entry = next(item for item in complete_registry() if item.source_id == "eu_immigration_portal_routes")
    result = FetchResult(
        requested_url=entry.reference_url,
        final_url=entry.reference_url,
        http_status=200,
        content_type="text/html",
        text="EU Immigration Portal",
        fetched=True,
        fetched_at=datetime(2026, 12, 4, 12, tzinfo=timezone.utc),
        resolved_ip="93.184.216.34",
        content_sha256="b" * 64,
    )
    fetcher = FakeFetcher(result)
    outcome = probe_official_source(
        entry.source_id, fetcher=fetcher,
        ledger=CaptureLedger(tmp_path / "eu-captures.jsonl"),
    )
    assert outcome.technical_status == "ACCESSIBLE"
    assert fetcher.calls == [(entry.reference_url, entry.source_id)]
