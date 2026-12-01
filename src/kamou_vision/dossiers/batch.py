"""Construction hors ligne de dossiers entreprise depuis un import d'annonces.

Les domaines des portails d'emploi ne sont jamais promus en domaines officiels
employeur. Sans pièces justificatives, les neuf affirmations restent inconnues.
"""
from __future__ import annotations

from collections import defaultdict
from datetime import datetime, timezone
from hashlib import sha256
import json
import re
from pathlib import Path
from urllib.parse import urlsplit

from kamou_vision.dossiers.company import DossierBuilder
from kamou_vision.dossiers.identity import find_company_identity_candidates, find_company_profile_reviews
from kamou_vision.opportunities.intake import IntakeReport
from kamou_vision.opportunities.records import Opportunity


def _company_key(name: str) -> str:
    return " ".join(name.casefold().split())


def _normalize_domain(value: str) -> str:
    """Normalise un nom d'hôte; refuse URL, chemin, port et syntaxe ambiguë."""
    if not isinstance(value, str):
        raise ValueError("official_domain doit être une chaîne")
    domain = value.strip().lower().rstrip(".")
    if not domain or "://" in domain or "/" in domain or "@" in domain or ":" in domain:
        raise ValueError("official_domain doit être un nom d'hôte seul, sans URL ni chemin")
    if len(domain) > 253 or any(not part or len(part) > 63 for part in domain.split(".")):
        raise ValueError("official_domain invalide")
    if any(not re.fullmatch(r"[a-z0-9](?:[a-z0-9-]*[a-z0-9])?", part) for part in domain.split(".")):
        raise ValueError("official_domain invalide")
    if "." not in domain:
        raise ValueError("official_domain doit être un nom d'hôte complet")
    return domain


def _validated_domain(company: dict, index: int) -> tuple[str | None, dict | None]:
    candidate = company.get("official_domain")
    if candidate in (None, ""):
        return None, None
    normalized = _normalize_domain(candidate)
    review = company.get("domain_validation")
    if not isinstance(review, dict) or review.get("status") != "human_validated":
        return None, {"candidate": normalized, "status": "candidate_not_validated"}
    source_url = review.get("source_url")
    reviewer = review.get("reviewer")
    rationale = review.get("rationale")
    reviewed_at = review.get("reviewed_at")
    if not all(isinstance(value, str) and value.strip() for value in (source_url, reviewer, rationale, reviewed_at)):
        raise ValueError(f"Preuve #{index}: validation du domaine incomplète")
    parsed = urlsplit(source_url)
    if parsed.scheme != "https" or not parsed.hostname or parsed.username or parsed.password:
        raise ValueError(f"Preuve #{index}: source_url de validation doit être une URL HTTPS valide")
    try:
        reviewed = datetime.fromisoformat(reviewed_at)
    except ValueError as exc:
        raise ValueError(f"Preuve #{index}: reviewed_at invalide") from exc
    if reviewed.tzinfo is None:
        raise ValueError(f"Preuve #{index}: reviewed_at doit inclure un fuseau horaire")
    return normalized, {
        "candidate": normalized, "status": "human_validated", "source_url": source_url,
        "reviewer": reviewer.strip(), "rationale": rationale.strip(), "reviewed_at": reviewed.isoformat(),
    }


def _dossier_id(key: str) -> str:
    slug = re.sub(r"[^a-z0-9]+", "-", key.encode("ascii", "ignore").decode().lower()).strip("-")
    slug = (slug or "employer")[:40].strip("-")
    return f"it-{slug}-{sha256(key.encode('utf-8')).hexdigest()[:10]}"


def build_employer_dossiers(
    report: IntakeReport, *, now: datetime | None = None
) -> dict:
    """Regroupe les annonces acceptées et génère un dossier prudent par employeur."""
    timestamp = now or datetime.now(timezone.utc)
    if timestamp.tzinfo is None:
        raise ValueError("now doit inclure un fuseau horaire")
    grouped: dict[str, list[Opportunity]] = defaultdict(list)
    names: dict[str, str] = {}
    for offer in report.imported:
        key = _company_key(offer.employer_name)
        grouped[key].append(offer)
        names.setdefault(key, offer.employer_name.strip())

    dossiers = []
    builder = DossierBuilder()
    for key in sorted(grouped):
        offers = sorted(grouped[key], key=lambda item: (item.title.casefold(), item.url_key))
        # Le domaine du site d'annonces est une source de publication, pas le domaine de l'employeur.
        dossier = builder.build(
            dossier_id=_dossier_id(key),
            company_name=names[key],
            country_code="IT",
            official_domain=None,
            evidence=(),
            created_at=timestamp,
            now=timestamp,
        )
        dossier_payload = dossier.to_dict()
        dossier_payload["offers"] = [
            {
                "source_id": item.source_id,
                "title": item.title,
                "location": item.location,
                "url": item.url_key,
                "observed_at": item.observed_at.isoformat(),
                "posted_at": item.posted_at.isoformat() if item.posted_at else None,
                "expires_at": item.expires_at.isoformat() if item.expires_at else None,
                "offer_status": item.status.value,
                "fingerprint": item.fingerprint,
            }
            for item in offers
        ]
        dossier_payload["dossier_notes"] = [
            "Dossier créé à partir d'annonces importées; aucune preuve entreprise n'a été ajoutée.",
            "Le domaine du portail d'emploi n'est pas assimilé au domaine officiel de l'employeur.",
            "Les neuf affirmations restent à vérifier indépendamment.",
        ]
        dossiers.append(dossier_payload)

    return {
        "schema_version": "1.0",
        "generated_at": timestamp.isoformat(),
        "input_imported_count": len(report.imported),
        "input_issue_count": len(report.issues),
        "duplicate_pairs": [list(pair) for pair in report.duplicate_pairs],
        "employer_count": len(dossiers),
        "offers_grouped_count": sum(len(item["offers"]) for item in dossiers),
        "dossiers": dossiers,
        "identity_match_review": find_company_identity_candidates(dossiers),
        "identity_profile_review": find_company_profile_reviews(dossiers),
        "identity_profile_policy": "Les identifiants légaux, adresses et domaines sont des indices de rapprochement; aucun profil n’est fusionné automatiquement et les identifiants doivent être recoupés auprès d’un registre officiel.",
        "identity_match_policy": "Les rapprochements sont des suggestions de revue uniquement; aucune fusion automatique de dossiers.",
        "warning": "Génération hors ligne. Aucun employeur, domaine officiel, recrutement hors UE ou soutien au permis/visa n'est confirmé par la présence d'une annonce.",
    }


def export_dossiers(payload: dict, path: str | Path) -> Path:
    target = Path(path)
    target.parent.mkdir(parents=True, exist_ok=True)
    temporary = target.with_suffix(target.suffix + ".tmp")
    temporary.write_text(json.dumps(payload, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    temporary.replace(target)
    return target


def attach_company_evidence(payload: dict, records: list[dict], *, now: datetime | None = None) -> dict:
    """Rattache des preuves qualifiées à un dossier précis, sans inférence inter-employeurs.

    Chaque ligne doit cibler un dossier_id existant et répéter exactement le nom
    normalisé de l'entreprise. Un domaine ne devient officiel qu'avec une attestation
    explicite de validation humaine et sa trace d'audit. Cette fonction est hors ligne.
    """
    from kamou_vision.domain.evidence import Claim, Evidence, EvidenceGrade
    from kamou_vision.dossiers.company import DossierBuilder

    if not isinstance(records, list):
        raise ValueError("evidence_records doit être une liste")
    timestamp = now or datetime.now(timezone.utc)
    if timestamp.tzinfo is None:
        raise ValueError("now doit inclure un fuseau horaire")
    by_id = {item["dossier_id"]: item for item in payload.get("dossiers", [])}
    seen: set[str] = set()
    for index, record in enumerate(records, 1):
        if not isinstance(record, dict):
            raise ValueError(f"Enregistrement de preuve #{index} invalide")
        dossier_id = record.get("dossier_id")
        if dossier_id not in by_id:
            raise ValueError(f"Preuve #{index}: dossier_id inconnu")
        if dossier_id in seen:
            raise ValueError(f"Preuve #{index}: un seul lot par dossier est autorisé")
        seen.add(dossier_id)
        dossier = by_id[dossier_id]
        company = record.get("company")
        if not isinstance(company, dict) or _company_key(str(company.get("name", ""))) != _company_key(dossier["company"]["name"]):
            raise ValueError(f"Preuve #{index}: le nom d'entreprise ne correspond pas au dossier ciblé")
        domain, domain_validation = _validated_domain(company, index)
        raw_evidence = record.get("evidence", [])
        if not isinstance(raw_evidence, list):
            raise ValueError(f"Preuve #{index}: evidence doit être une liste")
        evidence = []
        for pos, raw in enumerate(raw_evidence, 1):
            if not isinstance(raw, dict):
                raise ValueError(f"Preuve #{index}.{pos}: objet attendu")
            try:
                evidence.append(Evidence(
                    claim=Claim(raw["claim"]), source_url=raw["source_url"],
                    grade=EvidenceGrade(raw["grade"]),
                    collected_at=datetime.fromisoformat(raw["collected_at"]),
                    excerpt=raw["excerpt"], http_status=raw.get("http_status"),
                    content_type=raw.get("content_type"),
                    source_publisher=raw.get("source_publisher"),
                    supports_claim=raw.get("supports_claim", True),
                ))
            except (KeyError, TypeError, ValueError) as exc:
                raise ValueError(f"Preuve #{index}.{pos} invalide: {exc}") from exc
        dossier_obj = DossierBuilder().build(
            dossier_id=dossier_id, company_name=dossier["company"]["name"],
            country_code=dossier["company"]["country_code"], official_domain=domain,
            evidence=evidence, created_at=datetime.fromisoformat(dossier["created_at"]), now=timestamp,
        )
        verified = dossier_obj.to_dict()
        dossier["company"]["official_domain"] = domain
        dossier["company"]["domain_validation"] = domain_validation
        dossier["assessments"] = verified["assessments"]
        dossier["overall_status"] = verified["overall_status"]
        dossier["evidence_count"] = len(evidence)
        dossier["dossier_notes"] = [
            "Preuves fournies manuellement et évaluées séparément par affirmation.",
            "Un domaine candidat n'est pas utilisé pour confirmer les preuves employeur sans validation humaine tracée.",
            "La validation humaine est une attestation d'audit, pas une authentification automatique du domaine.",
            "Toute affirmation non couverte par une preuve admissible reste INCONNU ou A_CONFIRMER.",
        ]
    payload["evidence_attached_count"] = len(seen)
    payload["evidence_warning"] = "Rattachement hors ligne : les pièces sont évaluées selon leur type déclaré, leur URL, leur date et leur fraîcheur. Un domaine candidat ne devient officiel qu'après validation humaine documentée; cette attestation ne remplace pas le contrôle des sources."
    return payload
