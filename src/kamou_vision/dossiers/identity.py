"""Détection prudente de variantes de noms d'employeurs, sans fusion automatique."""
from __future__ import annotations

from difflib import SequenceMatcher
import re
import unicodedata

# Formes juridiques fréquentes en Italie et variantes ponctuées.
_LEGAL_SUFFIXES = {
    "srl", "srls", "spa", "sapa", "snc", "sas", "societa", "cooperativa",
    "societa a responsabilita limitata", "societa per azioni", "soc coop",
}


def normalize_company_name(name: str, *, strip_legal_suffix: bool = False) -> str:
    """Normalise accents, ponctuation et espaces; optionnellement la forme juridique."""
    if not isinstance(name, str) or not name.strip():
        raise ValueError("Le nom d'entreprise doit être une chaîne non vide")
    value = unicodedata.normalize("NFKD", name.casefold())
    value = "".join(char for char in value if not unicodedata.combining(char))
    # Réunit les acronymes juridiques écrits avec des points ou espaces.
    value = re.sub(r"\bs\s*\.?\s*r\s*\.?\s*l\s*\.?\b", "srl", value)
    value = re.sub(r"\bs\s*\.?\s*p\s*\.?\s*a\s*\.?\b", "spa", value)
    value = re.sub(r"[^a-z0-9]+", " ", value).strip()
    tokens = value.split()
    if strip_legal_suffix:
        # Retire les suffixes finaux connus, y compris SRL écrit S.R.L.
        while tokens:
            removed = False
            for suffix in sorted(_LEGAL_SUFFIXES, key=lambda item: len(item.split()), reverse=True):
                parts = suffix.split()
                if len(tokens) >= len(parts) and tokens[-len(parts):] == parts:
                    tokens = tokens[:-len(parts)]
                    removed = True
                    break
            if not removed:
                break
    return " ".join(tokens)


def compare_company_names(left: str, right: str) -> dict:
    """Produit un score explicable. Le score sert à la revue, jamais à fusionner."""
    left_core = normalize_company_name(left, strip_legal_suffix=True)
    right_core = normalize_company_name(right, strip_legal_suffix=True)
    left_tokens, right_tokens = set(left_core.split()), set(right_core.split())
    union = left_tokens | right_tokens
    jaccard = len(left_tokens & right_tokens) / len(union) if union else 0.0
    sequence = SequenceMatcher(None, left_core, right_core).ratio() if left_core and right_core else 0.0
    score = round(0.65 * sequence + 0.35 * jaccard, 4)
    exact_core = bool(left_core) and left_core == right_core
    shared_meaningful_token = bool(left_tokens & right_tokens)
    candidate = exact_core or (score >= 0.88 and shared_meaningful_token)
    return {
        "left_normalized": left_core,
        "right_normalized": right_core,
        "similarity_score": score,
        "exact_after_legal_suffix_normalization": exact_core,
        "review_status": "A_EXAMINER" if candidate else "PAS_DE_CORRESPONDANCE_PROBABLE",
        "reason": (
            "Noms identiques après normalisation de la forme juridique. Vérifier le numéro d'immatriculation et l'adresse avant toute fusion."
            if exact_core else
            "Ressemblance élevée avec au moins un terme commun; vérifier l'identité légale avant toute fusion."
            if candidate else
            "Ressemblance insuffisante pour proposer un rapprochement."
        ),
        "automatic_merge": False,
    }


def find_company_identity_candidates(dossiers: list[dict]) -> list[dict]:
    """Compare les dossiers deux à deux et retourne uniquement les rapprochements à revoir."""
    candidates: list[dict] = []
    ordered = sorted(dossiers, key=lambda item: item.get("dossier_id", ""))
    for index, left in enumerate(ordered):
        left_name = left.get("company", {}).get("name")
        for right in ordered[index + 1:]:
            right_name = right.get("company", {}).get("name")
            comparison = compare_company_names(left_name, right_name)
            if comparison["review_status"] == "A_EXAMINER":
                candidates.append({
                    "left_dossier_id": left["dossier_id"],
                    "left_company_name": left_name,
                    "right_dossier_id": right["dossier_id"],
                    "right_company_name": right_name,
                    **comparison,
                })
    return candidates


def _normalize_identifier(value: object) -> str | None:
    if value in (None, ""):
        return None
    if not isinstance(value, str):
        raise ValueError("Les identifiants légaux doivent être des chaînes")
    normalized = re.sub(r"[^A-Z0-9]", "", value.upper())
    if not normalized:
        return None
    return normalized


def _normalize_address(value: object) -> str | None:
    if value in (None, ""):
        return None
    if not isinstance(value, str):
        raise ValueError("L'adresse doit être une chaîne")
    normalized = unicodedata.normalize("NFKD", value.casefold())
    normalized = "".join(char for char in normalized if not unicodedata.combining(char))
    normalized = re.sub(r"[^a-z0-9]+", " ", normalized).strip()
    return normalized or None


def compare_company_profiles(left: dict, right: dict) -> dict:
    """Compare des profils légaux sans fusionner ni traiter un domaine comme identifiant.

    Champs facultatifs : country_code, registration_number, vat_id, address,
    official_domain. Les numéros identiques sont des indices forts, mais doivent
    encore être contrôlés auprès d'un registre officiel.
    """
    if not isinstance(left, dict) or not isinstance(right, dict):
        raise ValueError("Les profils d'entreprise doivent être des objets")
    left_country = left.get("country_code")
    right_country = right.get("country_code")
    if left_country and right_country and left_country != right_country:
        return {
            "identity_status": "PAYS_DIFFERENTS_A_CONTROLER",
            "registration_match": False,
            "vat_match": False,
            "address_match": False,
            "domain_match": bool(left.get("official_domain") and right.get("official_domain") and left["official_domain"].casefold() == right["official_domain"].casefold()),
            "automatic_merge": False,
            "reason": "Les codes pays diffèrent; vérifier les entités juridiques et leurs éventuelles filiales.",
        }

    left_reg = _normalize_identifier(left.get("registration_number"))
    right_reg = _normalize_identifier(right.get("registration_number"))
    left_vat = _normalize_identifier(left.get("vat_id"))
    right_vat = _normalize_identifier(right.get("vat_id"))
    registration_match = bool(left_reg and right_reg and left_reg == right_reg)
    vat_match = bool(left_vat and right_vat and left_vat == right_vat)
    registration_conflict = bool(left_reg and right_reg and left_reg != right_reg)
    vat_conflict = bool(left_vat and right_vat and left_vat != right_vat)
    address_left = _normalize_address(left.get("address"))
    address_right = _normalize_address(right.get("address"))
    address_match = bool(address_left and address_right and address_left == address_right)
    domain_left = left.get("official_domain")
    domain_right = right.get("official_domain")
    domain_match = bool(domain_left and domain_right and domain_left.casefold().rstrip(".") == domain_right.casefold().rstrip("."))

    if registration_conflict or vat_conflict:
        status = "IDENTIFIANTS_CONTRADICTOIRES"
        reason = "Les identifiants légaux renseignés se contredisent; ne pas fusionner sans vérification au registre compétent."
    elif registration_match or vat_match:
        status = "IDENTIFIANT_IDENTIQUE_A_CONTROLER"
        reason = "Au moins un identifiant légal correspond. Confirmer les deux fiches auprès d'un registre officiel avant toute fusion."
    else:
        names = compare_company_names(str(left.get("name", "Entreprise")), str(right.get("name", "Entreprise")))
        if names["review_status"] == "A_EXAMINER":
            status = "NOM_A_EXAMINER"
            reason = names["reason"]
            if address_match:
                reason += " Les adresses normalisées correspondent, ce qui renforce la piste sans prouver l'identité juridique."
        else:
            status = "IDENTITE_NON_ETABLIE"
            reason = "Aucun identifiant légal commun et aucune correspondance de nom suffisamment forte."
    return {
        "identity_status": status,
        "registration_match": registration_match,
        "vat_match": vat_match,
        "address_match": address_match,
        "domain_match": domain_match,
        "automatic_merge": False,
        "reason": reason,
        "warning": "Une adresse ou un domaine commun ne prouve pas l'identité juridique; vérifier les identifiants auprès d'un registre officiel.",
    }


def find_company_profile_reviews(dossiers: list[dict]) -> list[dict]:
    """Compare les profils enrichis; les données légales absentes restent inconnues."""
    reviews: list[dict] = []
    ordered = sorted(dossiers, key=lambda item: item.get("dossier_id", ""))
    for index, left in enumerate(ordered):
        left_company = left.get("company", {})
        left_profile = {**left_company.get("identity", {}), "name": left_company.get("name"),
                        "country_code": left_company.get("country_code"),
                        "official_domain": left_company.get("official_domain")}
        for right in ordered[index + 1:]:
            right_company = right.get("company", {})
            right_profile = {**right_company.get("identity", {}), "name": right_company.get("name"),
                             "country_code": right_company.get("country_code"),
                             "official_domain": right_company.get("official_domain")}
            comparison = compare_company_profiles(left_profile, right_profile)
            if comparison["identity_status"] != "IDENTITE_NON_ETABLIE":
                reviews.append({"left_dossier_id": left["dossier_id"], "right_dossier_id": right["dossier_id"], **comparison})
    return reviews
