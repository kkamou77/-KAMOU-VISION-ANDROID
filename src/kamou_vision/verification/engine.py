"""Moteur prudent d'évaluation des preuves, sans accès réseau."""
from __future__ import annotations
from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Iterable

from kamou_vision.domain.evidence import (
    AssessmentStatus, Claim, ClaimAssessment, Evidence, EvidenceGrade,
)
from kamou_vision.verification.domains import host_is_within_domain

# Une affirmation n'est confirmable que par le type de source explicitement admis.
_REQUIRED_GRADES: dict[Claim, frozenset[EvidenceGrade]] = {
    Claim.LEGAL_EXISTENCE: frozenset({EvidenceGrade.OFFICIAL_GOVERNMENT}),
    Claim.OFFICIAL_DOMAIN: frozenset({EvidenceGrade.OFFICIAL_EMPLOYER}),
    Claim.PUBLISHED_OFFER: frozenset({EvidenceGrade.OFFICIAL_EMPLOYER, EvidenceGrade.JOB_AD}),
    Claim.EMPLOYER_CONTACT: frozenset({EvidenceGrade.OFFICIAL_EMPLOYER}),
    Claim.CONSTRUCTION_ACTIVITY: frozenset({EvidenceGrade.OFFICIAL_EMPLOYER}),
    Claim.NON_EU_RECRUITMENT: frozenset({EvidenceGrade.OFFICIAL_EMPLOYER}),
    Claim.SENEGAL_CANDIDATE: frozenset({EvidenceGrade.OFFICIAL_EMPLOYER}),
    Claim.WORK_AUTHORIZATION: frozenset({EvidenceGrade.OFFICIAL_GOVERNMENT}),
    Claim.EMPLOYER_PERMIT_SUPPORT: frozenset({EvidenceGrade.OFFICIAL_EMPLOYER}),
}

# Durées maximales de fraîcheur par affirmation. Les règles administratives
# restent plus longues que les offres et déclarations de recrutement.
_DEFAULT_MAX_AGE_DAYS: dict[Claim, int] = {
    Claim.LEGAL_EXISTENCE: 730,
    Claim.OFFICIAL_DOMAIN: 365,
    Claim.PUBLISHED_OFFER: 30,
    Claim.EMPLOYER_CONTACT: 365,
    Claim.CONSTRUCTION_ACTIVITY: 730,
    Claim.NON_EU_RECRUITMENT: 365,
    Claim.SENEGAL_CANDIDATE: 365,
    Claim.WORK_AUTHORIZATION: 1095,
    Claim.EMPLOYER_PERMIT_SUPPORT: 365,
}

# Affirmations dont la preuve doit provenir du domaine officiel déclaré.
_EMPLOYER_DOMAIN_CLAIMS = frozenset({
    Claim.OFFICIAL_DOMAIN, Claim.PUBLISHED_OFFER, Claim.EMPLOYER_CONTACT,
    Claim.CONSTRUCTION_ACTIVITY, Claim.NON_EU_RECRUITMENT,
    Claim.SENEGAL_CANDIDATE, Claim.EMPLOYER_PERMIT_SUPPORT,
})

@dataclass(frozen=True, slots=True)
class VerificationPolicy:
    """Politique configurable de fraîcheur et d'origine des preuves."""
    max_age_days: dict[Claim, int] | None = None
    require_official_domain_for_employer_claims: bool = True
    require_https: bool = True

    def age_limit(self, claim: Claim) -> int:
        limits = self.max_age_days or _DEFAULT_MAX_AGE_DAYS
        value = limits.get(claim, _DEFAULT_MAX_AGE_DAYS[claim])
        if value < 0:
            raise ValueError("La fraîcheur maximale ne peut pas être négative")
        return value

@dataclass(frozen=True, slots=True)
class VerificationReport:
    assessments: tuple[ClaimAssessment, ...]
    generated_at: datetime

    def for_claim(self, claim: Claim) -> ClaimAssessment:
        return next(item for item in self.assessments if item.claim == claim)

    @property
    def overall_status(self) -> AssessmentStatus:
        statuses = {item.status for item in self.assessments}
        if AssessmentStatus.UNSUITABLE in statuses:
            return AssessmentStatus.UNSUITABLE
        if all(status == AssessmentStatus.CONFIRMED for status in statuses):
            return AssessmentStatus.CONFIRMED
        if all(status == AssessmentStatus.UNKNOWN for status in statuses):
            return AssessmentStatus.UNKNOWN
        return AssessmentStatus.TO_CONFIRM

class VerificationEngine:
    """Évalue chaque affirmation séparément; aucune preuve n'est transférable."""
    def __init__(self, policy: VerificationPolicy | None = None):
        self.policy = policy or VerificationPolicy()

    def assess_claim(
        self,
        claim: Claim,
        evidence: Iterable[Evidence],
        *,
        official_domain: str | None = None,
        now: datetime | None = None,
    ) -> ClaimAssessment:
        items = tuple(item for item in evidence if item.claim == claim)
        if not items:
            return ClaimAssessment(claim, AssessmentStatus.UNKNOWN, (), "Aucune preuve fournie.")

        current = now or datetime.now(timezone.utc)
        if current.tzinfo is None:
            raise ValueError("now doit inclure un fuseau horaire")

        usable: list[Evidence] = []
        for item in items:
            # Un statut HTTP absent reste toléré pour les preuves saisies manuellement,
            # mais un échec HTTP explicite invalide la preuve.
            if item.http_status is not None and not 200 <= item.http_status < 300:
                continue
            # Les extraits doivent provenir de contenu textuel vérifiable.
            if item.content_type and not any(t in item.content_type.lower() for t in ("text/html", "text/plain", "application/xhtml+xml")):
                continue
            # Les preuves futures indiquent une anomalie d'horodatage.
            if item.collected_at > current:
                continue
            if self.policy.require_https and item.source_url.lower().startswith("http://"):
                continue
            age_days = (current - item.collected_at).total_seconds() / 86400
            if age_days > self.policy.age_limit(claim):
                continue
            usable.append(item)

        if not usable:
            return ClaimAssessment(claim, AssessmentStatus.TO_CONFIRM, items,
                                   "Les preuves fournies sont techniquement invalides ou non vérifiables.")

        required = _REQUIRED_GRADES[claim]
        admissible: list[Evidence] = []
        domain_required = (
            self.policy.require_official_domain_for_employer_claims
            and claim in _EMPLOYER_DOMAIN_CLAIMS
        )
        if domain_required and not official_domain:
            return ClaimAssessment(
                claim, AssessmentStatus.TO_CONFIRM, tuple(usable),
                "Le domaine officiel de référence doit être établi avant de valider une preuve attribuée à l'employeur.",
            )
        for item in usable:
            if item.grade not in required:
                continue
            if domain_required and official_domain and not host_is_within_domain(item.source_url, official_domain):
                continue
            admissible.append(item)

        positive = [item for item in admissible if item.supports_claim]
        negative = [item for item in admissible if not item.supports_claim]
        if positive and negative:
            return ClaimAssessment(claim, AssessmentStatus.TO_CONFIRM, tuple(admissible),
                                   "Des preuves admissibles se contredisent; vérification humaine requise.")
        if negative:
            return ClaimAssessment(claim, AssessmentStatus.UNSUITABLE, tuple(negative),
                                   "Une source admissible contredit explicitement cette affirmation.")
        if positive:
            return ClaimAssessment(claim, AssessmentStatus.CONFIRMED, tuple(positive),
                                   "Au moins une preuve admissible et techniquement exploitable soutient cette affirmation.")
        return ClaimAssessment(claim, AssessmentStatus.TO_CONFIRM, tuple(usable),
                               "Des éléments existent, mais leur niveau de source ne permet pas de confirmer cette affirmation.")

    def build_report(
        self,
        evidence: Iterable[Evidence],
        *,
        official_domain: str | None = None,
        now: datetime | None = None,
    ) -> VerificationReport:
        evidence_tuple = tuple(evidence)
        assessments = tuple(
            self.assess_claim(claim, evidence_tuple, official_domain=official_domain, now=now)
            for claim in Claim
        )
        return VerificationReport(assessments, now or datetime.now(timezone.utc))
