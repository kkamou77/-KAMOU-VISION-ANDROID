"""Dossier entreprise : agrégation stricte des neuf affirmations métier.

Le dossier organise les informations. Il ne transforme jamais une URL, une
collecte ou une simple déclaration en preuve. Chaque affirmation reste évaluée
par le VerificationEngine et conserve ses propres pièces justificatives.
"""
from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timezone
import json
import re
from typing import Iterable
from urllib.parse import urlsplit

from kamou_vision.domain.evidence import Claim, Evidence
from kamou_vision.verification.engine import VerificationEngine, VerificationReport

_ID_RE = re.compile(r"^[a-zA-Z0-9][a-zA-Z0-9._-]{2,79}$")


class DossierValidationError(ValueError):
    """Données de dossier insuffisantes ou incohérentes."""


@dataclass(frozen=True, slots=True)
class CompanyDossier:
    dossier_id: str
    company_name: str
    country_code: str
    created_at: datetime
    official_domain: str | None
    evidence: tuple[Evidence, ...]
    report: VerificationReport

    def __post_init__(self) -> None:
        if not _ID_RE.fullmatch(self.dossier_id):
            raise DossierValidationError("dossier_id invalide (3 à 80 caractères alphanumériques, ., _ ou -)")
        if not self.company_name.strip():
            raise DossierValidationError("Le nom de l'entreprise est obligatoire")
        if self.country_code != self.country_code.upper() or not re.fullmatch(r"[A-Z]{2}", self.country_code):
            raise DossierValidationError("country_code doit être un code ISO alpha-2 en majuscules")
        if self.created_at.tzinfo is None:
            raise DossierValidationError("created_at doit inclure un fuseau horaire")
        if self.official_domain:
            parsed = urlsplit(self.official_domain if "://" in self.official_domain else f"https://{self.official_domain}")
            if not parsed.hostname or parsed.username or parsed.password or parsed.path not in ("", "/"):
                raise DossierValidationError("official_domain doit être un nom d'hôte, sans chemin ni identifiants")
        report_evidence = tuple(item for assessment in self.report.assessments for item in assessment.evidence)
        # Le rapport ne doit pas citer des éléments absents du dossier.
        dossier_keys = {(e.claim, e.source_url, e.collected_at, e.excerpt) for e in self.evidence}
        if any((e.claim, e.source_url, e.collected_at, e.excerpt) not in dossier_keys for e in report_evidence):
            raise DossierValidationError("Le rapport contient une preuve absente du dossier")

    def to_dict(self) -> dict:
        """Sérialisation JSON déterministe, sans perte des statuts par affirmation."""
        assessments = []
        for item in self.report.assessments:
            assessments.append({
                "claim": item.claim.value,
                "status": item.status.value,
                "rationale": item.rationale,
                "evidence": [
                    {
                        "claim": ev.claim.value,
                        "source_url": ev.source_url,
                        "grade": ev.grade.value,
                        "collected_at": ev.collected_at.isoformat(),
                        "excerpt": ev.excerpt,
                        "http_status": ev.http_status,
                        "content_type": ev.content_type,
                        "source_publisher": ev.source_publisher,
                        "supports_claim": ev.supports_claim,
                    } for ev in item.evidence
                ],
            })
        return {
            "schema_version": "1.0",
            "dossier_id": self.dossier_id,
            "company": {
                "name": self.company_name,
                "country_code": self.country_code,
                "official_domain": self.official_domain,
            },
            "created_at": self.created_at.isoformat(),
            "generated_at": self.report.generated_at.isoformat(),
            "overall_status": self.report.overall_status.value,
            "assessments": assessments,
            "warning": "Un statut confirmé porte uniquement sur l'affirmation concernée; il ne confirme pas les autres affirmations. Le domaine de référence ne prouve pas à lui seul la propriété juridique du site.",
        }

    def to_json(self) -> str:
        return json.dumps(self.to_dict(), ensure_ascii=False, sort_keys=True, indent=2)


class DossierBuilder:
    def __init__(self, engine: VerificationEngine | None = None):
        self.engine = engine or VerificationEngine()

    def build(
        self,
        *,
        dossier_id: str,
        company_name: str,
        country_code: str,
        evidence: Iterable[Evidence] = (),
        official_domain: str | None = None,
        created_at: datetime | None = None,
        now: datetime | None = None,
    ) -> CompanyDossier:
        evidence_tuple = tuple(evidence)
        timestamp = created_at or datetime.now(timezone.utc)
        if timestamp.tzinfo is None:
            raise DossierValidationError("created_at doit inclure un fuseau horaire")
        report = self.engine.build_report(evidence_tuple, official_domain=official_domain, now=now)
        return CompanyDossier(
            dossier_id=dossier_id,
            company_name=company_name,
            country_code=country_code,
            created_at=timestamp,
            official_domain=official_domain,
            evidence=evidence_tuple,
            report=report,
        )
