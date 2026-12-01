"""Qualification humaine et traçable des annonces de la file de collecte.

Cette étape prépare une recherche sur l'employeur; elle ne vérifie ni l'identité
juridique, ni le recrutement international, ni l'éligibilité au permis/visa.
"""
from __future__ import annotations
from datetime import datetime, timezone
from urllib.parse import urlsplit

_READY = "PRETE_RECHERCHE_EMPLOYEUR"
_PENDING = "A_COMPLETER"
_REJECTED = "REJETEE_PAR_REVISION"


def _https_url(value: object) -> bool:
    if not isinstance(value, str) or not value.strip():
        return False
    try:
        parsed = urlsplit(value.strip())
        return parsed.scheme == "https" and bool(parsed.hostname) and not parsed.username and not parsed.password
    except ValueError:
        return False


def _aware_datetime(value: object) -> bool:
    if not isinstance(value, str) or not value.strip():
        return False
    try:
        parsed = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError:
        return False
    return parsed.tzinfo is not None


def qualify_review_queue(payload: dict, *, processed_at: datetime | None = None) -> dict:
    """Ajoute une décision de préparation à chaque annonce après revue humaine."""
    if not isinstance(payload, dict) or payload.get("schema_version") != 1:
        raise ValueError("File de revue invalide : schema_version=1 attendu")
    offers = payload.get("offers")
    if not isinstance(offers, list):
        raise ValueError("File de revue invalide : offers doit être une liste")
    now = processed_at or datetime.now(timezone.utc)
    if now.tzinfo is None:
        raise ValueError("processed_at doit inclure un fuseau horaire")
    output = []
    counts = {_READY: 0, _PENDING: 0, _REJECTED: 0}
    for index, offer in enumerate(offers, start=1):
        if not isinstance(offer, dict):
            raise ValueError(f"Annonce {index}: objet attendu")
        item = dict(offer)
        requested = str(item.get("review_status", "")).strip().upper()
        notes = str(item.get("review_notes", "")).strip()
        if requested == "REJETE":
            decision = _REJECTED if notes else _PENDING
            reason = "Motif de rejet documenté" if notes else "Motif de rejet manquant"
        else:
            required = {
                "employer_name": bool(str(item.get("employer_name", "")).strip()),
                "location": bool(str(item.get("location", "")).strip()),
                "reviewed_by": bool(str(item.get("reviewed_by", "")).strip()),
                "reviewed_at": _aware_datetime(item.get("reviewed_at")),
                "employer_source_url": _https_url(item.get("employer_source_url")),
            }
            missing = [key for key, valid in required.items() if not valid]
            if not _https_url(item.get("url")):
                missing.append("url_source_annonce_https")
            decision = _READY if not missing else _PENDING
            reason = "Informations de base et trace de revue présentes" if not missing else "À compléter : " + ", ".join(missing)
        item["qualification_decision"] = decision
        item["qualification_reason"] = reason
        item["qualification_processed_at"] = now.astimezone(timezone.utc).isoformat()
        item["employer_domain_candidate"] = str(item.get("employer_domain_candidate", "")).strip()
        item["official_domain"] = None
        item["claims"] = {key: "UNKNOWN" for key in (
            "legal_existence", "non_eu_recruitment", "senegal_candidate",
            "work_authorization", "employer_permit_support")}
        counts[decision] += 1
        output.append(item)
    return {
        "schema_version": 1,
        "generated_at": now.astimezone(timezone.utc).isoformat(),
        "input_count": len(offers), "counts": counts,
        "qualification_scope": "PREPARATION_RECHERCHE_EMPLOYEUR_SEULEMENT",
        "warnings": [
            "PRETE_RECHERCHE_EMPLOYEUR ne signifie pas que l'entreprise est authentifiée.",
            "Aucune annonce n'établit le recrutement hors UE, l'acceptation d'un candidat sénégalais ou l'aide au visa.",
            "Le domaine candidat reste non officiel; official_domain est toujours nul à cette étape.",
        ],
        "offers": output,
    }
