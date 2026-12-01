import pytest

from kamou_vision.domain.evidence import AssessmentStatus as S
from kamou_vision.opportunities.employer_priority import (
    EmployerDecision, EmployerPriorityInput, assess_employer_priority, rank_employers,
)


def fully_confirmed(**overrides):
    values = {name: S.CONFIRMED for name in (
        "legal_existence", "construction_activity", "published_offer", "employer_contact",
        "non_eu_recruitment", "senegal_candidate", "work_authorization", "employer_permit_support",
    )}
    values.update(overrides)
    return EmployerPriorityInput("company-001", "Entreprise BTP", **({"professional_match_score": 90} | values))


def test_all_critical_proofs_and_strong_match_are_confirmed():
    result = assess_employer_priority(fully_confirmed())
    assert result.decision == EmployerDecision.CONFIRMED
    assert result.evidence_score == 100
    assert result.combined_score == 98
    assert not result.missing_items


def test_unknown_senegal_or_visa_support_stays_to_confirm():
    result = assess_employer_priority(EmployerPriorityInput(
        "company-001", "Entreprise BTP", legal_existence=S.CONFIRMED,
        construction_activity=S.CONFIRMED, non_eu_recruitment=S.CONFIRMED,
        professional_match_score=95,
    ))
    assert result.decision == EmployerDecision.TO_CONFIRM
    assert "candidature depuis le Sénégal" in result.missing_items
    assert "accompagnement permis/visa" in result.missing_items


@pytest.mark.parametrize("field", ["legal_existence", "construction_activity", "published_offer",
                                   "non_eu_recruitment", "senegal_candidate", "work_authorization",
                                   "employer_permit_support"])
def test_refuted_critical_claim_makes_employer_not_adapted(field):
    result = assess_employer_priority(fully_confirmed(**{field: S.UNSUITABLE}))
    assert result.decision == EmployerDecision.NOT_ADAPTED
    assert result.blocking_items


def test_weak_professional_match_prevents_confirmed_even_with_all_proofs():
    result = assess_employer_priority(fully_confirmed(professional_match_score=79))
    assert result.decision == EmployerDecision.TO_CONFIRM


def test_ranking_is_deterministic_and_prioritizes_confirmed():
    unknown = EmployerPriorityInput("company-002", "Autre entreprise")
    results = rank_employers([unknown, fully_confirmed()])
    assert [item.decision for item in results] == [EmployerDecision.CONFIRMED, EmployerDecision.TO_CONFIRM]


def test_score_validation():
    with pytest.raises(ValueError):
        EmployerPriorityInput("company-001", "Entreprise", professional_match_score=101)
