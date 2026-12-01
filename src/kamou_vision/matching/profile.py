"""Matching explicable entre un profil candidat et une offre.

Le score mesure l'adéquation professionnelle déclarée. Il ne confirme jamais
l'authenticité de l'offre, l'acceptation d'un candidat étranger, ni l'obtention
d'un permis ou d'un visa. Ces sujets restent des affirmations distinctes.
"""
from __future__ import annotations

from dataclasses import dataclass
from enum import StrEnum
import re
import unicodedata


class EvidenceState(StrEnum):
    CONFIRMED = "CONFIRMEE"
    REFUTED = "INFIRMEE"
    UNKNOWN = "INCONNU"


class MatchBand(StrEnum):
    STRONG = "BONNE_CORRESPONDANCE"
    PARTIAL = "CORRESPONDANCE_PARTIELLE"
    WEAK = "FAIBLE_CORRESPONDANCE"


def _normalise(value: str) -> str:
    value = unicodedata.normalize("NFKD", value.casefold())
    value = "".join(ch for ch in value if not unicodedata.combining(ch))
    return re.sub(r"[^a-z0-9]+", " ", value).strip()


def _clean_set(values: tuple[str, ...], field: str) -> tuple[str, ...]:
    cleaned = tuple(sorted({_normalise(v) for v in values if isinstance(v, str) and _normalise(v)}))
    if len(cleaned) != len(values):
        # Duplicates are harmless, but blank/non-string values are rejected.
        if any(not isinstance(v, str) or not _normalise(v) for v in values):
            raise ValueError(f"{field} contient une valeur vide ou invalide")
    return cleaned


@dataclass(frozen=True, slots=True)
class CandidateProfile:
    candidate_id: str
    target_roles: tuple[str, ...]
    skills: tuple[str, ...]
    experience_years: int
    residence_country: str
    languages: tuple[str, ...] = ()

    def __post_init__(self) -> None:
        if not self.candidate_id.strip() or not self.residence_country.strip():
            raise ValueError("candidate_id et residence_country sont obligatoires")
        if self.experience_years < 0:
            raise ValueError("experience_years ne peut pas être négatif")
        if not self.target_roles or not self.skills:
            raise ValueError("Au moins un métier cible et une compétence sont requis")
        _clean_set(self.target_roles, "target_roles")
        _clean_set(self.skills, "skills")
        _clean_set(self.languages, "languages")


@dataclass(frozen=True, slots=True)
class OpportunityCriteria:
    opportunity_id: str
    title: str
    required_skills: tuple[str, ...] = ()
    minimum_experience_years: int = 0
    required_languages: tuple[str, ...] = ()
    overseas_applicants: EvidenceState = EvidenceState.UNKNOWN
    work_permit_support: EvidenceState = EvidenceState.UNKNOWN

    def __post_init__(self) -> None:
        if not self.opportunity_id.strip() or not self.title.strip():
            raise ValueError("opportunity_id et title sont obligatoires")
        if self.minimum_experience_years < 0:
            raise ValueError("minimum_experience_years ne peut pas être négatif")
        _clean_set(self.required_skills, "required_skills")
        _clean_set(self.required_languages, "required_languages")


@dataclass(frozen=True, slots=True)
class MatchResult:
    candidate_id: str
    opportunity_id: str
    score: int
    band: MatchBand
    matched_skills: tuple[str, ...]
    missing_skills: tuple[str, ...]
    matched_languages: tuple[str, ...]
    missing_languages: tuple[str, ...]
    experience_meets_requirement: bool
    overseas_applicants: EvidenceState
    work_permit_support: EvidenceState
    warnings: tuple[str, ...]

    def __post_init__(self) -> None:
        if not 0 <= self.score <= 100:
            raise ValueError("score doit être compris entre 0 et 100")


def match_profile(candidate: CandidateProfile, opportunity: OpportunityCriteria) -> MatchResult:
    """Produit un score reproductible; les inconnues administratives ne le gonflent pas."""
    candidate_roles = set(_clean_set(candidate.target_roles, "target_roles"))
    title = _normalise(opportunity.title)
    role_match = any(role in title or title in role for role in candidate_roles)

    candidate_skills = set(_clean_set(candidate.skills, "skills"))
    required_skills = set(_clean_set(opportunity.required_skills, "required_skills"))
    if required_skills:
        matched_skills = tuple(sorted(candidate_skills & required_skills))
        missing_skills = tuple(sorted(required_skills - candidate_skills))
        skill_ratio = len(matched_skills) / len(required_skills)
    else:
        matched_skills, missing_skills, skill_ratio = (), (), 1.0

    candidate_languages = set(_clean_set(candidate.languages, "languages"))
    required_languages = set(_clean_set(opportunity.required_languages, "required_languages"))
    if required_languages:
        matched_languages = tuple(sorted(candidate_languages & required_languages))
        missing_languages = tuple(sorted(required_languages - candidate_languages))
        language_ratio = len(matched_languages) / len(required_languages)
    else:
        matched_languages, missing_languages, language_ratio = (), (), 1.0

    experience_ok = candidate.experience_years >= opportunity.minimum_experience_years
    experience_ratio = 1.0 if experience_ok else (
        candidate.experience_years / opportunity.minimum_experience_years
        if opportunity.minimum_experience_years else 1.0
    )

    # Pondérations explicites : métier 35, compétences 35, expérience 20, langues 10.
    score = round((35 if role_match else 0) + 35 * skill_ratio + 20 * experience_ratio + 10 * language_ratio)
    band = MatchBand.STRONG if score >= 80 else MatchBand.PARTIAL if score >= 50 else MatchBand.WEAK

    warnings: list[str] = []
    if opportunity.overseas_applicants == EvidenceState.UNKNOWN:
        warnings.append("Acceptation des candidatures depuis l'étranger : INCONNU")
    elif opportunity.overseas_applicants == EvidenceState.REFUTED:
        warnings.append("L'employeur n'accepte pas les candidatures depuis l'étranger selon la preuve enregistrée")
    if opportunity.work_permit_support == EvidenceState.UNKNOWN:
        warnings.append("Aide au permis de travail/visa : INCONNU")
    elif opportunity.work_permit_support == EvidenceState.REFUTED:
        warnings.append("Aucune aide au permis de travail/visa selon la preuve enregistrée")
    if missing_skills:
        warnings.append("Compétences requises manquantes : " + ", ".join(missing_skills))
    if missing_languages:
        warnings.append("Langues requises manquantes : " + ", ".join(missing_languages))
    if not experience_ok:
        warnings.append("Expérience inférieure au minimum annoncé")

    return MatchResult(
        candidate.candidate_id, opportunity.opportunity_id, score, band,
        matched_skills, missing_skills, matched_languages, missing_languages,
        experience_ok, opportunity.overseas_applicants, opportunity.work_permit_support,
        tuple(warnings),
    )
