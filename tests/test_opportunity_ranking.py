from datetime import datetime, timezone, timedelta

from kamou_vision.domain.evidence import AssessmentStatus
from kamou_vision.matching import CandidateProfile, EvidenceState, OpportunityCriteria, match_profile
from kamou_vision.opportunities import Opportunity, RankingInput, Recommendation, rank_opportunities, rank_one

NOW = datetime(2026, 11, 26, 12, tzinfo=timezone.utc)


def candidate():
    return CandidateProfile("bakary-camara", ("maçon", "coffreur-ferrailleur"),
        ("coffrage", "ferraillage", "béton armé", "maçonnerie"), 17, "SN", ("français",))


def record(expires_at=None, suffix="1"):
    return Opportunity("source", "Entreprise BTP", "Maçon coffreur-ferrailleur", "Milan, Italie",
        f"https://jobs.example.it/{suffix}", NOW, expires_at=expires_at)


def matching(overseas=EvidenceState.UNKNOWN, permit=EvidenceState.UNKNOWN, title="Maçon coffreur-ferrailleur"):
    criteria = OpportunityCriteria("offer-" + title, title,
        ("coffrage", "ferraillage", "béton armé"), 5, ("français",), overseas, permit)
    return match_profile(candidate(), criteria)


def test_unknown_employer_offer_and_admin_stay_to_confirm():
    result = rank_one(RankingInput(record(), matching()))
    assert result.recommendation == Recommendation.TO_CONFIRM
    assert any("employeur" in reason for reason in result.reasons)
    assert any("permis/visa" in reason for reason in result.reasons)


def test_priority_requires_every_critical_confirmation():
    item = RankingInput(record(NOW + timedelta(days=3)),
        matching(EvidenceState.CONFIRMED, EvidenceState.CONFIRMED),
        AssessmentStatus.CONFIRMED, AssessmentStatus.CONFIRMED)
    assert rank_one(item).recommendation == Recommendation.PRIORITY


def test_explicit_no_overseas_is_not_adapted():
    result = rank_one(RankingInput(record(), matching(EvidenceState.REFUTED, EvidenceState.UNKNOWN)))
    assert result.recommendation == Recommendation.NOT_ADAPTED


def test_explicit_no_permit_support_is_not_adapted():
    result = rank_one(RankingInput(record(), matching(EvidenceState.CONFIRMED, EvidenceState.REFUTED)))
    assert result.recommendation == Recommendation.NOT_ADAPTED


def test_expired_offer_is_always_excluded_from_priority():
    item = RankingInput(record(NOW - timedelta(seconds=1)),
        matching(EvidenceState.CONFIRMED, EvidenceState.CONFIRMED),
        AssessmentStatus.CONFIRMED, AssessmentStatus.CONFIRMED)
    assert rank_one(item).recommendation == Recommendation.EXPIRED


def test_weak_professional_match_is_not_promoted_by_admin_flags():
    item = RankingInput(record(NOW + timedelta(days=1)), matching(
        EvidenceState.CONFIRMED, EvidenceState.CONFIRMED, "Ingénieur informatique"),
        AssessmentStatus.CONFIRMED, AssessmentStatus.CONFIRMED)
    assert rank_one(item).recommendation == Recommendation.PARTIAL_MATCH


def test_ranking_order_is_deterministic_and_preserves_equal_input_order():
    unknown = RankingInput(record(), matching())
    priority = RankingInput(record(NOW + timedelta(days=2), "2"),
        matching(EvidenceState.CONFIRMED, EvidenceState.CONFIRMED),
        AssessmentStatus.CONFIRMED, AssessmentStatus.CONFIRMED)
    results = rank_opportunities([unknown, priority])
    assert [x.recommendation for x in results] == [Recommendation.PRIORITY, Recommendation.TO_CONFIRM]
