"""Modèles de suivi, déduplication et classement prudent des offres."""
from .records import Opportunity, OfferStatus, canonicalize_url, find_duplicates
from .ranking import RankingInput, RankedOpportunity, Recommendation, rank_one, rank_opportunities
from .employer_priority import (
    EmployerDecision, EmployerPriorityInput, EmployerPriority,
    assess_employer_priority, rank_employers,
)

__all__ = [
    "Opportunity", "OfferStatus", "canonicalize_url", "find_duplicates",
    "RankingInput", "RankedOpportunity", "Recommendation", "rank_one", "rank_opportunities",
    "EmployerDecision", "EmployerPriorityInput", "EmployerPriority",
    "assess_employer_priority", "rank_employers",
]
