from kamou_vision.collection.access_audit import (
    AccessMode, ITALY_ACCESS_PROFILES, get_access_profile,
)


def test_every_catalogued_source_has_one_access_profile():
    ids = [p.source_id for p in ITALY_ACCESS_PROFILES]
    assert len(ids) == len(set(ids)) == 6
    assert all(p.reference_urls and not p.automation_allowed for p in ITALY_ACCESS_PROFILES)


def test_lavoro_per_te_documents_codice_fiscale_requirement():
    profile = get_access_profile("it_lavoro_per_te")
    assert profile is not None
    assert profile.mode == AccessMode.PUBLIC_SEARCH_AUTHENTICATED_APPLICATION
    assert "Code fiscal italien (codice fiscale)" in profile.known_application_requirements
    assert any("Sénégal" in note for note in profile.limitations)


def test_ali_is_not_treated_as_public_job_board():
    profile = get_access_profile("it_portale_ali")
    assert profile is not None
    assert profile.mode == AccessMode.AUTHENTICATED_ADMINISTRATION
    assert not profile.public_reading
    assert not profile.automation_allowed


def test_unknown_source_has_no_access_profile():
    assert get_access_profile("unknown") is None
