from kamou_vision.collection.italy_catalog import ITALY_SOURCES, find_italy_source
from kamou_vision.domain.evidence import Claim


def test_catalog_has_unique_ids_and_official_https_urls():
    ids = [item.source.source_id for item in ITALY_SOURCES]
    assert len(ids) == len(set(ids))
    for item in ITALY_SOURCES:
        assert item.official_url.startswith("https://")
        assert item.source.permits(item.official_url)


def test_registry_does_not_claim_to_prove_senegal_recruitment():
    item = find_italy_source("it_registro_imprese")
    assert item is not None
    assert Claim.LEGAL_EXISTENCE in item.supported_claims
    assert Claim.SENEGAL_CANDIDATE in item.cannot_prove
    assert Claim.SENEGAL_CANDIDATE not in item.supported_claims


def test_flussi_source_only_supports_immigration_framework_claim():
    item = find_italy_source("it_min_lavoro_flussi")
    assert item is not None
    assert item.supported_claims == (Claim.WORK_AUTHORIZATION,)
    assert Claim.NON_EU_RECRUITMENT in item.cannot_prove
    assert Claim.SENEGAL_CANDIDATE in item.cannot_prove


def test_regional_job_board_does_not_prove_foreign_recruitment():
    item = find_italy_source("it_lavoro_per_te")
    assert item is not None
    assert Claim.PUBLISHED_OFFER in item.supported_claims
    assert Claim.EMPLOYER_CONTACT not in item.supported_claims
    assert Claim.EMPLOYER_CONTACT in item.cannot_prove
    assert Claim.SENEGAL_CANDIDATE in item.cannot_prove


def test_unknown_source_returns_none():
    assert find_italy_source("not-a-source") is None
