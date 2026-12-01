"""Classement prudent des offres pour un candidat hors UE.

Le score professionnel reste distinct des preuves d'authenticité, d'ouverture
aux candidatures internationales et d'accompagnement administratif.
"""
from __future__ import annotations

from dataclasses import dataclass
from enum import StrEnum

from kamou_vision.domain.evidence import AssessmentStatus
from kamou_vision.matching.profile import EvidenceState, MatchBand, MatchResult
from kamou_vision.opportunities.records import Opportunity, OfferStatus


class Recommendation(StrEnum):
    PRIORITY = "PRIORITAIRE_A_ETUDIER"
    TO_CONFIRM = "A_CONFIRMER_AVANT_CANDIDATURE"
    NOT_ADAPTED = "NON_ADAPTEE"
    EXPIRED = "EXPIREE"
    PARTIAL_MATCH = "CORRESPONDANCE_PARTIELLE"
    WEAK_MATCH = "FAIBLE_CORRESPONDANCE"


@dataclass(frozen=True, slots=True)
class RankingInput:
    opportunity: Opportunity
    match: MatchResult
    employer_verification: AssessmentStatus = AssessmentStatus.UNKNOWN
    offer_verification: AssessmentStatus = AssessmentStatus.UNKNOWN

    def __post_init__(self) -> None:
        if self.match.opportunity_id == "":
            raise ValueError("Le résultat de matching doit référencer une offre")


@dataclass(frozen=True, slots=True)
class RankedOpportunity:
    opportunity: Opportunity
    match: MatchResult
    recommendation: Recommendation
    reasons: tuple[str, ...]
    rank_score: int

    def __post_init__(self) -> None:
        if not 0 <= self.rank_score <= 100:
            raise ValueError("rank_score doit être compris entre 0 et 100")


def rank_one(item: RankingInput) -> RankedOpportunity:
    """Classe une offre sans jamais assimiler une inconnue à une confirmation."""
    offer, match = item.opportunity, item.match
    reasons: list[str] = []

    if offer.status == OfferStatus.EXPIRED:
        return RankedOpportunity(offer, match, Recommendation.EXPIRED,
                                 ("La date d'expiration enregistrée est dépassée",), 0)

    if match.overseas_applicants == EvidenceState.REFUTED:
        return RankedOpportunity(offer, match, Recommendation.NOT_ADAPTED,
                                 ("L'employeur n'accepte pas les candidatures depuis l'étranger",), 0)
    if match.work_permit_support == EvidenceState.REFUTED:
        return RankedOpportunity(offer, match, Recommendation.NOT_ADAPTED,
                                 ("L'aide au permis/visa est explicitement indiquée comme indisponible",), 0)

    if match.band == MatchBand.WEAK:
        reasons.append("Correspondance professionnelle faible")
        return RankedOpportunity(offer, match, Recommendation.WEAK_MATCH, tuple(reasons), match.score)
    if match.band == MatchBand.PARTIAL:
        reasons.append("Correspondance professionnelle partielle : vérifier les écarts avant candidature")
        return RankedOpportunity(offer, match, Recommendation.PARTIAL_MATCH, tuple(reasons), match.score)

    missing: list[str] = []
    if item.employer_verification != AssessmentStatus.CONFIRMED:
        missing.append("identité/légalité de l'employeur non confirmée")
    if item.offer_verification != AssessmentStatus.CONFIRMED:
        missing.append("authenticité de l'offre non confirmée")
    if offer.status == OfferStatus.UNKNOWN:
        missing.append("validité actuelle de l'annonce inconnue (expiration non renseignée)")
    if match.overseas_applicants != EvidenceState.CONFIRMED:
        missing.append("recrutement depuis l'étranger non confirmé")
    if match.work_permit_support != EvidenceState.CONFIRMED:
        missing.append("accompagnement permis/visa non confirmé")

    if missing:
        reasons.extend(missing)
        return RankedOpportunity(offer, match, Recommendation.TO_CONFIRM, tuple(reasons), match.score)

    reasons.append("Employeur, offre et conditions internationales confirmés séparément")
    return RankedOpportunity(offer, match, Recommendation.PRIORITY, tuple(reasons), match.score)


def rank_opportunities(items: tuple[RankingInput, ...] | list[RankingInput]) -> tuple[RankedOpportunity, ...]:
    """Trie les offres : prioritaires, à confirmer, faibles, non adaptées, expirées.

    À score et statut égaux, l'ordre d'entrée est conservé pour la reproductibilité.
    """
    priority = {
        Recommendation.PRIORITY: 0,
        Recommendation.TO_CONFIRM: 1,
        Recommendation.PARTIAL_MATCH: 2,
        Recommendation.WEAK_MATCH: 3,
        Recommendation.NOT_ADAPTED: 4,
        Recommendation.EXPIRED: 5,
    }
    ranked = [rank_one(item) for item in items]
    ordered = sorted(enumerate(ranked), key=lambda pair: (
        priority[pair[1].recommendation], -pair[1].rank_score, pair[0]
    ))
    return tuple(result for _, result in ordered)
