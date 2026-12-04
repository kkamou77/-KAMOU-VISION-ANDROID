from kamou_vision.collection.europe_catalog import EUROPEAN_CORE_SOURCES, EUROPEAN_REGISTRY
from kamou_vision.collection.source_registry import validate_registry


def test_european_core_sources_are_documented_and_not_automatically_collected():
    assert len(EUROPEAN_CORE_SOURCES) == 4
    assert validate_registry(EUROPEAN_CORE_SOURCES) == ()
    assert all(item.collection_enabled is False for item in EUROPEAN_CORE_SOURCES)
    assert all(item.feed_url is None for item in EUROPEAN_CORE_SOURCES)


def test_eures_policy_explicitly_blocks_unapproved_automated_extraction():
    eures = next(item for item in EUROPEAN_CORE_SOURCES if item.source_id == "eu_eures_jobs")
    policy = eures.access_policy.lower()
    assert "screen scraping" in policy
    assert "api" in policy
    assert eures.collection_enabled is False


def test_immigration_sources_do_not_claim_individual_visa_eligibility():
    immigration = [item for item in EUROPEAN_CORE_SOURCES if item.source_kind == "government_immigration"]
    assert len(immigration) == 2
    assert all(any("eligibilite" in claim or "visa" in claim for claim in item.cannot_support) for item in immigration)


def test_combined_europe_registry_contains_italy_and_european_core():
    assert len(EUROPEAN_REGISTRY) == 12
    assert len({item.source_id for item in EUROPEAN_REGISTRY}) == 12
    assert validate_registry(EUROPEAN_REGISTRY) == ()
