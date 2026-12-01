from dataclasses import FrozenInstanceError
import pytest
from kamou_vision.matching import CandidateProfile, EvidenceState, MatchBand, OpportunityCriteria, match_profile

@pytest.fixture
def bakary():
    return CandidateProfile(
        candidate_id="bakary-camara", target_roles=("maçon coffreur-ferrailleur", "coffreur", "ferrailleur"),
        skills=("maçonnerie", "béton armé", "ferraillage", "coffrage", "gros œuvre"),
        experience_years=17, residence_country="SN", languages=("français",),
    )

def test_strong_professional_match_does_not_confirm_visa(bakary):
    offer = OpportunityCriteria("it-1", "Maçon coffreur-ferrailleur", ("coffrage", "ferraillage", "béton armé"), 5)
    result = match_profile(bakary, offer)
    assert result.score == 100
    assert result.band == MatchBand.STRONG
    assert result.overseas_applicants == EvidenceState.UNKNOWN
    assert result.work_permit_support == EvidenceState.UNKNOWN
    assert any("visa : INCONNU" in warning for warning in result.warnings)

def test_unknown_admin_status_does_not_reduce_professional_score(bakary):
    base = OpportunityCriteria("it-2", "Maçon", ("coffrage",), 3)
    explicit_unknown = OpportunityCriteria("it-2", "Maçon", ("coffrage",), 3,
        overseas_applicants=EvidenceState.UNKNOWN, work_permit_support=EvidenceState.UNKNOWN)
    assert match_profile(bakary, base).score == match_profile(bakary, explicit_unknown).score

def test_missing_skill_is_explained(bakary):
    result = match_profile(bakary, OpportunityCriteria("it-3", "Maçon", ("coffrage", "soudure")))
    assert result.missing_skills == ("soudure",)
    assert any("soudure" in w for w in result.warnings)

def test_insufficient_experience_is_reported(bakary):
    result = match_profile(bakary, OpportunityCriteria("it-4", "Maçon", (), 20))
    assert not result.experience_meets_requirement
    assert "Expérience inférieure au minimum annoncé" in result.warnings

def test_language_requirements_are_separate(bakary):
    result = match_profile(bakary, OpportunityCriteria("it-5", "Maçon", (), 0, ("italien",)))
    assert result.missing_languages == ("italien",)

def test_explicit_no_overseas_and_no_sponsorship_are_warnings(bakary):
    offer = OpportunityCriteria("it-6", "Maçon", (), 0, (), EvidenceState.REFUTED, EvidenceState.REFUTED)
    result = match_profile(bakary, offer)
    assert any("n'accepte pas" in w for w in result.warnings)
    assert any("Aucune aide" in w for w in result.warnings)

def test_accent_and_case_normalization(bakary):
    result = match_profile(bakary, OpportunityCriteria("it-7", "MACON COFFREUR", ("BETON ARME",)))
    assert result.matched_skills == ("beton arme",)

def test_negative_experience_rejected():
    with pytest.raises(ValueError):
        CandidateProfile("x", ("maçon",), ("coffrage",), -1, "SN")

def test_empty_role_rejected():
    with pytest.raises(ValueError):
        CandidateProfile("x", (), ("coffrage",), 2, "SN")

def test_result_is_immutable(bakary):
    result = match_profile(bakary, OpportunityCriteria("it-8", "Maçon"))
    with pytest.raises((FrozenInstanceError, AttributeError)):
        result.score = 1

def test_score_is_bounded(bakary):
    result = match_profile(bakary, OpportunityCriteria("it-9", "Maçon", (), 0, ("français",)))
    assert 0 <= result.score <= 100
