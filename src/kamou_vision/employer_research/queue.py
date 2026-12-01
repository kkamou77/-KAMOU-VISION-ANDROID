"""Constitue une file de recherche employeur à partir d'annonces qualifiées.

Aucune recherche réseau n'est exécutée. Les domaines candidats ne sont jamais
promus en domaines officiels et aucune affirmation d'immigration n'est inférée.
"""
from __future__ import annotations
from collections import defaultdict
from datetime import datetime, timezone
from hashlib import sha256
import re
import unicodedata
from urllib.parse import urlsplit

_READY = "PRETE_RECHERCHE_EMPLOYEUR"


def _name_key(value: object) -> str:
    if not isinstance(value, str) or not value.strip():
        raise ValueError("employer_name doit être renseigné")
    text = unicodedata.normalize("NFKD", value.casefold())
    text = "".join(c for c in text if not unicodedata.combining(c))
    tokens = re.sub(r"[^a-z0-9]+", " ", text).split()
    while tokens and tokens[-1] in {"srl", "srls", "spa", "snc", "sas", "sapa"}:
        tokens.pop()
    if len(tokens) >= 3 and tokens[-3:] in (["s", "r", "l"], ["s", "p", "a"]):
        del tokens[-3:]
    return " ".join(tokens)


def _https_host(value: object) -> str | None:
    if not isinstance(value, str) or not value.strip():
        return None
    try:
        p = urlsplit(value.strip())
        if p.scheme != "https" or not p.hostname or p.username or p.password:
            return None
        return p.hostname.lower().rstrip(".")
    except ValueError:
        return None


def _candidate_domain(value: object) -> str | None:
    if value in (None, ""):
        return None
    if not isinstance(value, str):
        raise ValueError("employer_domain_candidate doit être une chaîne")
    host = value.strip().lower().rstrip(".")
    if (not host or ":" in host or "/" in host or "@" in host or
        len(host) > 253 or "." not in host or
        any(not re.fullmatch(r"[a-z0-9](?:[a-z0-9-]*[a-z0-9])?", part) or len(part) > 63
            for part in host.split("."))):
        raise ValueError("employer_domain_candidate invalide")
    return host


def build_employer_research_queue(payload: dict, *, generated_at: datetime | None = None) -> dict:
    if not isinstance(payload, dict) or payload.get("schema_version") != 1 or not isinstance(payload.get("offers"), list):
        raise ValueError("Rapport de qualification invalide (schema_version=1 et offers requis)")
    now = generated_at or datetime.now(timezone.utc)
    if now.tzinfo is None:
        raise ValueError("generated_at doit inclure un fuseau horaire")
    groups: dict[str, list[dict]] = defaultdict(list)
    names: dict[str, str] = {}
    for index, offer in enumerate(payload["offers"], 1):
        if not isinstance(offer, dict):
            raise ValueError(f"Annonce {index}: objet attendu")
        if offer.get("qualification_decision") != _READY:
            continue
        key = _name_key(offer.get("employer_name"))
        names.setdefault(key, offer["employer_name"].strip())
        url = offer.get("employer_source_url")
        host = _https_host(url)
        if not host:
            raise ValueError(f"Annonce {index}: employer_source_url HTTPS invalide")
        candidate = _candidate_domain(offer.get("employer_domain_candidate"))
        groups[key].append({
            "source_id": offer.get("source_id"), "item_id": offer.get("item_id"),
            "title": offer.get("title"), "location": offer.get("location"),
            "offer_url": offer.get("url"), "employer_source_url": url,
            "employer_source_host": host, "employer_domain_candidate": candidate,
            "reviewed_by": offer.get("reviewed_by"), "reviewed_at": offer.get("reviewed_at"),
        })
    employers = []
    for key in sorted(groups):
        rows = sorted(groups[key], key=lambda x: (str(x.get("title") or "").casefold(), str(x.get("offer_url") or "")))
        domains = sorted({x["employer_domain_candidate"] for x in rows if x["employer_domain_candidate"]})
        employers.append({
            "research_id": "er-" + sha256(key.encode("utf-8")).hexdigest()[:12],
            "employer_name": names[key], "country_code": "IT",
            "offer_count": len(rows), "offers": rows,
            "candidate_domains": domains, "official_domain": None,
            "domain_validation_required": True,
            "claims": {claim: "UNKNOWN" for claim in (
                "legal_existence", "btp_activity", "active_offer", "official_employer_contact",
                "official_domain", "non_eu_recruitment", "senegal_candidate",
                "work_authorization", "employer_permit_support")},
            "identity_fields_to_collect": [
                "Dénomination sociale exacte", "Codice fiscale / Partita IVA",
                "Numero REA et Camera di Commercio compétente", "Siège légal",
                "Statut de l'entreprise et date de la dernière mise à jour",
            ],
            "research_plan": [
                {
                    "step": 1, "claim": "legal_existence",
                    "source_name": "Registro Imprese / InfoCamere",
                    "source_url": "https://www.registroimprese.it/it/l-anagrafe-nazionale-delle-imprese",
                    "evidence_required": "Fiche ou visura correspondant aux identifiants et au siège; conserver la date de consultation.",
                    "limitations": "Une homonymie ou une fiche ancienne ne suffit pas; les documents détaillés peuvent être payants.",
                },
                {
                    "step": 2, "claim": "btp_activity",
                    "source_name": "Registro Imprese / documentation camerale",
                    "source_url": "https://www.registroimprese.it/",
                    "evidence_required": "Activité déclarée et code ATECO pertinents dans une fiche à jour; comparer avec le métier annoncé.",
                    "limitations": "Une activité déclarée ne prouve pas à elle seule des chantiers en cours ni une capacité à recruter.",
                },
                {
                    "step": 3, "claim": "active_offer",
                    "source_name": "Page originale de l'annonce ou portail public émetteur",
                    "source_url": None,
                    "evidence_required": "Identifiant, URL, date de publication/mise à jour et statut actif visibles au moment du contrôle.",
                    "limitations": "Une annonce archivée, expirée ou sans date vérifiable reste à confirmer.",
                },
                {
                    "step": 4, "claim": "official_domain",
                    "source_name": "Registre / site institutionnel de l'entreprise / mentions légales",
                    "source_url": None,
                    "evidence_required": "Lien réciproque ou document officiel reliant explicitement le domaine à la raison sociale et aux identifiants.",
                    "limitations": "Le domaine indiqué dans une annonce ou une adresse e-mail ne suffit pas.",
                },
                {
                    "step": 5, "claim": "official_employer_contact",
                    "source_name": "Coordonnées publiées sur le domaine établi",
                    "source_url": None,
                    "evidence_required": "Page contact ou mentions légales sur le domaine validé, avec cohérence de l'entité.",
                    "limitations": "Un formulaire tiers ou un profil social non relié ne confirme pas le contact officiel.",
                },
                {
                    "step": 6, "claim": "non_eu_recruitment / senegal_candidate / employer_permit_support",
                    "source_name": "Réponse écrite directe de l'employeur",
                    "source_url": None,
                    "evidence_required": "Réponse explicite sur recrutement hors UE, candidature depuis le Sénégal et prise en charge/accompagnement du nulla osta et du visa.",
                    "limitations": "Ces trois affirmations sont distinctes; une réponse positive à l'une ne confirme pas les autres.",
                },
                {
                    "step": 7, "claim": "work_authorization",
                    "source_name": "Ministero del Lavoro / Ministero dell'Interno / MAECI",
                    "source_url": "https://www.lavoro.gov.it/",
                    "evidence_required": "Texte officiel en vigueur, catégorie de travail, secteur, échéance et conditions applicables.",
                    "limitations": "Le cadre légal général ne garantit ni quota disponible ni autorisation individuelle.",
                },
            ],
            "next_research_tasks": [
                "Obtenir les identifiants légaux avant de conclure sur l'identité de l'entreprise.",
                "Contrôler l'activité déclarée et le code ATECO sur une fiche camerale à jour.",
                "Revalider l'annonce originale et son statut à la date de la recherche.",
                "Établir le lien juridique entre l'entreprise et son domaine avant d'utiliser ses coordonnées.",
                "Obtenir une réponse écrite distincte sur hors UE, Sénégal et soutien permis/visa.",
            ],
        })
    return {
        "schema_version": 1, "generated_at": now.astimezone(timezone.utc).isoformat(),
        "input_offer_count": len(payload["offers"]),
        "ready_offer_count": sum(len(x) for x in groups.values()),
        "employer_count": len(employers), "employers": employers,
        "scope": "FILE_DE_RECHERCHE_DOCUMENTAIRE_HORS_LIGNE",
        "warnings": [
            "Cette file n'effectue aucune recherche réseau et ne constitue pas une vérification d'entreprise.",
            "Un domaine candidat ou une page de contact ne devient jamais automatiquement un domaine officiel.",
            "Toutes les affirmations de recrutement hors UE, candidature depuis le Sénégal et visa restent UNKNOWN.",
            "Les noms normalisés servent uniquement au regroupement de travail; aucune identité juridique ni fusion n'est confirmée.",
        ],
    }
