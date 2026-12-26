"""Métadonnées déterministes et partagées des publications RSS institutionnelles."""
from __future__ import annotations

from kamou_vision.collection.source_registry import complete_registry


_SOURCE_TYPES = {
    "job_board": ("EMPLOI", "Offres d'emploi"),
    "job_board_api": ("EMPLOI", "Offres d'emploi"),
    "international_job_board": ("EMPLOI", "Offres d'emploi"),
    "government_directory": ("SERVICE_PUBLIC", "Services publics de l'emploi"),
    "government_immigration": ("IMMIGRATION", "Immigration et visas"),
    "government_news": ("ACTUALITE_OFFICIELLE", "Actualités officielles"),
    "government_events": ("EVENEMENT_OFFICIEL", "Événements officiels"),
    "government_program": ("PROGRAMME_GOUVERNEMENTAL", "Programmes gouvernementaux"),
    "immigration_authority": ("IMMIGRATION", "Immigration et visas"),
    "scholarship": ("BOURSE_FORMATION", "Bourses et formations"),
    "general_information": ("INFORMATION", "Informations"),
}


def publication_metadata(source_id: str, title: str = "", summary: str = "") -> dict:
    """Returns source-attributed metadata; FODEM locality/type rules are deterministic."""
    entry = next((item for item in complete_registry() if item.source_id == source_id), None)
    source_kind = entry.source_kind if entry else "general_information"
    publication_type, category = _SOURCE_TYPES.get(source_kind, ("INFORMATION", "Informations"))
    metadata = {
        "country": "",
        "country_code": "",
        "region": "",
        "city": "",
        "commune": "",
        "location": "",
        "publication_type": publication_type,
        "status": "",
        "category": category,
        "source_name": entry.publisher if entry else source_id,
        "source_reference_url": (
            (entry.publisher_reference_url or entry.reference_url) if entry else ""
        ),
    }

    if source_id == "ca_ircc_news_rss_fr":
        metadata["publication_type"] = "IMMIGRATION"
        metadata["category"] = "Immigration et visas"

    if source_id == "sn_fodem_dakar":
        searchable = f"{title} {summary}".casefold()
        programme_terms = (
            "incubasport", "dak’promess", "dak'promess", "dakpromess",
            "appel à candidatures", "demande de financement", "financement",
            "formation", "cepep", "coopérative", "cooperative", "programme",
        )
        is_programme = any(term in searchable for term in programme_terms)
        is_closed = any(term in searchable for term in (
            "appel à candidatures clos", "candidatures closes", "inscriptions closes",
            "campagne de candidatures terminée", "appel clos",
        ))
        if any(term in searchable for term in ("incubasport", "formation", "appel à candidatures")):
            fodem_category = "Formation et appels à candidatures"
        elif any(term in searchable for term in (
            "financement", "dak’promess", "dak'promess", "dakpromess",
            "coopérative", "cooperative",
        )):
            fodem_category = "Financement et économie sociale"
        else:
            fodem_category = "Actualités municipales"

        metadata.update({
            "country": "Sénégal",
            "country_code": "SN",
            "region": "Dakar",
            "city": "Dakar",
            "location": "Dakar, Sénégal",
            "publication_type": "PROGRAMME_MUNICIPAL" if is_programme else "INFORMATION",
            "status": "CLOTURE" if is_closed else "",
            "category": fodem_category,
            "source_name": "FODEM — Fonds de Développement et de Solidarité Municipal",
            "source_reference_url": "https://fodem.sn/",
        })

    return metadata
