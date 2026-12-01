"""Priorisation explicable des employeurs pour une candidature depuis le Sénégal.

Le score mesure la complétude des preuves disponibles, pas la probabilité
statistique d'embauche. Les inconnues valent zéro point et ne sont jamais
interprétées comme des refus ou des confirmations.
"""
from __future__ import annotations

from dataclasses import dataclass
from enum import StrEnum

from kamou_vision.domain.evidence import AssessmentStatus


class EmployerDecision(StrEnum):
    CONFIRMED = "CONFIRMEE"
    TO_CONFIRM = "A_CONFIRMER"
    NOT_ADAPTED = "NON_ADAPTEE"


@dataclass(frozen=True, slots=True)
class EmployerPriorityInput:
    dossier_id: str
    company_name: str
    legal_existence: AssessmentStatus = AssessmentStatus.UNKNOWN
    construction_activity: AssessmentStatus = AssessmentStatus.UNKNOWN
    published_offer: AssessmentStatus = AssessmentStatus.UNKNOWN
    employer_contact: AssessmentStatus = AssessmentStatus.UNKNOWN
    non_eu_recruitment: AssessmentStatus = AssessmentStatus.UNKNOWN
    senegal_candidate: AssessmentStatus = AssessmentStatus.UNKNOWN
    work_authorization: AssessmentStatus = AssessmentStatus.UNKNOWN
    employer_permit_support: AssessmentStatus = AssessmentStatus.UNKNOWN
    professional_match_score: int = 0

    def __post_init__(self) -> None:
        if not self.dossier_id.strip() or not self.company_name.strip():
            raise ValueError("dossier_id et company_name sont obligatoires")
        if not 0 <= self.professional_match_score <= 100:
            raise ValueError("professional_match_score doit être compris entre 0 et 100")


@dataclass(frozen=True, slots=True)
class EmployerPriority:
    dossier_id: str
    company_name: str
    decision: EmployerDecision
    evidence_score: int
    professional_match_score: int
    combined_score: int
    confirmed_items: tuple[str, ...]
    missing_items: tuple[str, ...]
    blocking_items: tuple[str, ...]

    def __post_init__(self) -> None:
        if any(not 0 <= value <= 100 for value in
               (self.evidence_score, self.professional_match_score, self.combined_score)):
            raise ValueError("Les scores doivent être compris entre 0 et 100")


# Pondérations des affirmations nécessaires à une démarche réelle depuis le Sénégal.
_WEIGHTS = (
    ("existence légale", "legal_existence", 10),
    ("activité BTP", "construction_activity", 15),
    ("annonce publiée", "published_offer", 10),
    ("contact employeur", "employer_contact", 5),
    ("recrutement hors UE", "non_eu_recruitment", 20),
    ("candidature depuis le Sénégal", "senegal_candidate", 20),
    ("voie d'autorisation de travail", "work_authorization", 10),
    ("accompagnement permis/visa", "employer_permit_support", 10),
)
_CRITICAL = {
    "legal_existence", "construction_activity", "published_offer",
    "non_eu_recruitment", "senegal_candidate", "work_authorization",
    "employer_permit_support", "employer_contact",
}


def assess_employer_priority(item: EmployerPriorityInput) -> EmployerPriority:
    """Classe un employeur; une preuve infirmée sur un critère critique bloque."""
    confirmed: list[str] = []
    missing: list[str] = []
    blocking: list[str] = []
    evidence_score = 0

    for label, attribute, weight in _WEIGHTS:
        status = getattr(item, attribute)
        if status == AssessmentStatus.CONFIRMED:
            evidence_score += weight
            confirmed.append(label)
        elif status == AssessmentStatus.UNSUITABLE:
            blocking.append(label)
        else:
            missing.append(label)

    combined = round(evidence_score * 0.8 + item.professional_match_score * 0.2)
    if blocking and any(
        getattr(item, attribute) == AssessmentStatus.UNSUITABLE
        for _, attribute, _ in _WEIGHTS if attribute in _CRITICAL
    ):
        decision = EmployerDecision.NOT_ADAPTED
    elif (not missing and item.professional_match_score >= 80):
        decision = EmployerDecision.CONFIRMED
    else:
        decision = EmployerDecision.TO_CONFIRM

    return EmployerPriority(
        item.dossier_id, item.company_name, decision, evidence_score,
        item.professional_match_score, combined, tuple(confirmed),
        tuple(missing), tuple(blocking),
    )


def rank_employers(items: list[EmployerPriorityInput] | tuple[EmployerPriorityInput, ...]) -> tuple[EmployerPriority, ...]:
    """Trie les employeurs sans perdre l'ordre initial en cas d'égalité."""
    order = {EmployerDecision.CONFIRMED: 0, EmployerDecision.TO_CONFIRM: 1,
             EmployerDecision.NOT_ADAPTED: 2}
    assessed = [assess_employer_priority(item) for item in items]
    return tuple(result for _, result in sorted(
        enumerate(assessed), key=lambda pair: (order[pair[1].decision], -pair[1].combined_score, pair[0])
    ))
