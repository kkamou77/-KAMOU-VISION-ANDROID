"""Fiches de travail employeur versionnées, sans confirmation implicite."""
from __future__ import annotations

from datetime import datetime, timezone
import json
from pathlib import Path
from typing import Any

SCHEMA_VERSION = "1.0"
CLAIMS = (
    "legal_existence", "btp_activity", "active_offer", "official_employer_contact",
    "official_domain", "non_eu_recruitment", "senegal_candidate",
    "work_authorization", "employer_permit_support",
)
RESPONSE_FIELDS = ("non_eu_recruitment", "senegal_candidate", "employer_permit_support")


class CompanyCardError(ValueError):
    """Une fiche employeur est mal formée ou contradictoire."""


def _text(value: Any, field: str, *, required: bool = False) -> str | None:
    if value is None and not required:
        return None
    if not isinstance(value, str) or (required and not value.strip()):
        raise CompanyCardError(f"{field}: chaîne{' non vide' if required else ''} attendue")
    return value.strip() or None


def build_company_cards(research_report: dict, *, generated_at: datetime | None = None) -> dict:
    if not isinstance(research_report, dict) or research_report.get("schema_version") != 1:
        raise CompanyCardError("Rapport de recherche invalide (schema_version=1 requis)")
    employers = research_report.get("employers")
    if not isinstance(employers, list):
        raise CompanyCardError("employers doit être un tableau")
    now = generated_at or datetime.now(timezone.utc)
    if now.tzinfo is None:
        raise CompanyCardError("generated_at doit inclure un fuseau horaire")
    cards = []
    seen_ids: set[str] = set()
    for index, employer in enumerate(employers, 1):
        if not isinstance(employer, dict):
            raise CompanyCardError(f"employers[{index - 1}] doit être un objet")
        rid = _text(employer.get("research_id"), f"employers[{index - 1}].research_id", required=True)
        if rid in seen_ids:
            raise CompanyCardError(f"research_id dupliqué: {rid}")
        seen_ids.add(rid)
        name = _text(employer.get("employer_name"), "employer_name", required=True)
        country = _text(employer.get("country_code"), "country_code", required=True)
        if len(country) != 2 or country != country.upper() or not country.isalpha():
            raise CompanyCardError("country_code doit être un code alpha-2 en majuscules")
        claims = employer.get("claims")
        if not isinstance(claims, dict) or set(claims) != set(CLAIMS):
            raise CompanyCardError("La fiche doit contenir exactement les neuf affirmations attendues")
        if any(value not in {"UNKNOWN", "CONFIRMED", "REFUTED"} for value in claims.values()):
            raise CompanyCardError("Statut d'affirmation invalide")
        candidate_domains = employer.get("candidate_domains", [])
        offers = employer.get("offers", [])
        plan = employer.get("research_plan", [])
        if not isinstance(candidate_domains, list) or not all(isinstance(x, str) for x in candidate_domains):
            raise CompanyCardError("candidate_domains doit être un tableau de chaînes")
        if not isinstance(offers, list) or not all(isinstance(x, dict) for x in offers):
            raise CompanyCardError("offers doit être un tableau d'objets")
        if not isinstance(plan, list) or not all(isinstance(x, dict) for x in plan):
            raise CompanyCardError("research_plan doit être un tableau d'objets")
        if employer.get("official_domain") is not None and claims["official_domain"] != "CONFIRMED":
            raise CompanyCardError("Un domaine officiel renseigné exige une affirmation official_domain CONFIRMED")
        tasks = list(employer.get("next_research_tasks", []))
        if not all(isinstance(x, str) for x in tasks):
            raise CompanyCardError("next_research_tasks doit contenir des chaînes")
        gaps = [claim for claim, status in claims.items() if status == "UNKNOWN"]
        cards.append({
            "schema_version": SCHEMA_VERSION,
            "card_id": rid,
            "generated_at": now.astimezone(timezone.utc).isoformat(),
            "company": {
                "name": name, "country_code": country,
                "legal_name": None, "tax_or_registration_id": None,
                "rea_number": None, "chamber_of_commerce": None,
                "registered_address": None, "registration_status": "UNKNOWN",
                "registration_checked_at": None,
                "candidate_domains": sorted(set(candidate_domains)),
                "official_domain": employer.get("official_domain"),
            },
            "offers": offers,
            "claims": {key: {"status": claims[key], "evidence": []} for key in CLAIMS},
            "contacts": [],
            "employer_response": {key: {"status": "UNKNOWN", "response_text": None, "source": None, "received_at": None} for key in RESPONSE_FIELDS},
            "gaps": gaps,
            "priority_actions": tasks,
            "research_plan": plan,
            "integrity_rules": [
                "Aucune identité légale, coordonnée ou preuve n'est inventée.",
                "Un domaine candidat n'est jamais un domaine officiel sans preuve distincte.",
                "Recrutement hors UE, acceptation depuis le Sénégal et soutien permis/visa sont trois réponses indépendantes.",
                "Une fiche de travail n'est ni une vérification réseau ni une confirmation de recrutement.",
            ],
        })
    return {
        "schema_version": SCHEMA_VERSION,
        "generated_at": now.astimezone(timezone.utc).isoformat(),
        "card_count": len(cards), "cards": cards,
        "scope": "FICHES_DE_TRAVAIL_SANS_VERIFICATION_RESEAU",
    }


def export_company_cards(payload: dict, output: str | Path) -> None:
    if not isinstance(payload, dict) or payload.get("schema_version") != SCHEMA_VERSION or not isinstance(payload.get("cards"), list):
        raise CompanyCardError("Export de fiches invalide")
    target = Path(output)
    target.parent.mkdir(parents=True, exist_ok=True)
    temporary = target.with_suffix(target.suffix + ".tmp")
    temporary.write_text(json.dumps(payload, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    temporary.replace(target)
