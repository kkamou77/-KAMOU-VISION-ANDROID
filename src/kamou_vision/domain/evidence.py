"""Objets métier représentant des preuves traçables."""
from __future__ import annotations
from dataclasses import dataclass
from datetime import datetime
from enum import StrEnum
from typing import Optional
from urllib.parse import urlsplit

class Claim(StrEnum):
    LEGAL_EXISTENCE = "legal_existence"
    OFFICIAL_DOMAIN = "official_domain"
    PUBLISHED_OFFER = "published_offer"
    EMPLOYER_CONTACT = "employer_contact"
    CONSTRUCTION_ACTIVITY = "construction_activity"
    NON_EU_RECRUITMENT = "non_eu_recruitment"
    SENEGAL_CANDIDATE = "senegal_candidate"
    WORK_AUTHORIZATION = "work_authorization"
    EMPLOYER_PERMIT_SUPPORT = "employer_permit_support"

class AssessmentStatus(StrEnum):
    CONFIRMED = "CONFIRMEE"
    TO_CONFIRM = "A_CONFIRMER"
    UNSUITABLE = "NON_ADAPTEE"
    UNKNOWN = "INCONNU"

class EvidenceGrade(StrEnum):
    OFFICIAL_GOVERNMENT = "officiel_gouvernement"
    OFFICIAL_EMPLOYER = "officiel_entreprise"
    JOB_AD = "offre"
    THIRD_PARTY = "tiers"
    UNCONFIRMED = "non_confirme"

@dataclass(frozen=True, slots=True)
class Evidence:
    claim: Claim
    source_url: str
    grade: EvidenceGrade
    collected_at: datetime
    excerpt: str
    http_status: Optional[int] = None
    content_type: Optional[str] = None
    source_publisher: Optional[str] = None
    supports_claim: bool = True

    def __post_init__(self) -> None:
        parsed = urlsplit(self.source_url)
        if parsed.scheme not in {"http", "https"} or not parsed.hostname:
            raise ValueError("source_url doit être une URL HTTP(S) absolue avec un hôte")
        if parsed.username is not None or parsed.password is not None:
            raise ValueError("Les identifiants intégrés à l'URL sont interdits")
        if not self.excerpt.strip():
            raise ValueError("Une preuve doit contenir un extrait non vide")
        if self.http_status is not None and not 100 <= self.http_status <= 599:
            raise ValueError("http_status invalide")
        if self.collected_at.tzinfo is None:
            raise ValueError("collected_at doit inclure un fuseau horaire")

@dataclass(frozen=True, slots=True)
class ClaimAssessment:
    claim: Claim
    status: AssessmentStatus
    evidence: tuple[Evidence, ...] = ()
    rationale: str = ""

    def __post_init__(self) -> None:
        if any(item.claim != self.claim for item in self.evidence):
            raise ValueError("Une évaluation ne peut contenir que des preuves de la même affirmation")
        if self.status == AssessmentStatus.CONFIRMED and not self.evidence:
            raise ValueError("Une affirmation confirmée doit avoir au moins une preuve liée")
