"""Audit de provenance des annonces rattachées aux dossiers employeurs.

Cet audit compare uniquement les hôtes des URL d'annonces au domaine officiel
explicitement validé dans le dossier. Il ne déduit jamais la propriété d'un site.
"""
from __future__ import annotations

from collections import Counter
from urllib.parse import urlsplit


def _host(url: str) -> str:
    parsed = urlsplit(url)
    if parsed.scheme != "https" or not parsed.hostname or parsed.username or parsed.password:
        raise ValueError("URL d'annonce invalide pour l'audit de provenance")
    return parsed.hostname.lower().rstrip(".")


def _is_same_site(host: str, official_domain: str) -> bool:
    domain = official_domain.lower().strip().rstrip(".")
    return host == domain or host.endswith("." + domain)


def audit_dossier_offer_sources(payload: dict) -> dict:
    """Ajoute un classement explicite de l'hôte de publication à chaque offre.

    Valeurs : MEME_DOMAINE_REFERENCE, DOMAINE_EXTERNE ou ORIGINE_NON_VERIFIEE.
    """
    dossiers = payload.get("dossiers")
    if not isinstance(dossiers, list):
        raise ValueError("Le rapport doit contenir une liste dossiers")

    for dossier in dossiers:
        if not isinstance(dossier, dict) or not isinstance(dossier.get("offers"), list):
            raise ValueError("Dossier ou liste offers invalide")
        company = dossier.get("company")
        if not isinstance(company, dict):
            raise ValueError("Informations entreprise absentes")
        official_domain = company.get("official_domain")
        counts: Counter[str] = Counter()
        hosts: set[str] = set()
        for offer in dossier["offers"]:
            if not isinstance(offer, dict) or not isinstance(offer.get("url"), str):
                raise ValueError("Annonce invalide dans le dossier")
            host = _host(offer["url"])
            hosts.add(host)
            if not official_domain:
                classification = "ORIGINE_NON_VERIFIEE"
            else:
                classification = (
                    "MEME_DOMAINE_REFERENCE" if _is_same_site(host, official_domain)
                    else "DOMAINE_EXTERNE"
                )
            offer["publication_host"] = host
            offer["publication_origin"] = classification
            counts[classification] += 1

        dossier["offer_source_audit"] = {
            "offer_count": len(dossier["offers"]),
            "distinct_publication_hosts": sorted(hosts),
            "same_domain_reference_count": counts["MEME_DOMAINE_REFERENCE"],
            "external_domain_count": counts["DOMAINE_EXTERNE"],
            "unverified_origin_count": counts["ORIGINE_NON_VERIFIEE"],
            "interpretation": (
                "Même hôte ou sous-domaine que le domaine de référence validé; cela ne prouve pas à lui seul la propriété juridique du site."
                if official_domain else
                "Aucun domaine officiel validé : l'origine est conservée comme non vérifiée, même si le portail est connu."
            ),
        }
    payload["offer_source_audit_version"] = "1.0"
    return payload
