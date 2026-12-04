"""Références nationales officielles pour les démarches de mobilité et de travail.

Ces entrées sont documentaires : elles ne constituent ni des offres, ni des flux
automatisables, et n'activent aucun accès réseau.
"""
from __future__ import annotations

from kamou_vision.collection.source_registry import RegistryEntry


NATIONAL_IMMIGRATION_SOURCES: tuple[RegistryEntry, ...] = (
    RegistryEntry(
        source_id="fr_service_public_work_authorisation",
        publisher="France - Service-Public.fr / Direction de l'information légale et administrative",
        official_domain="service-public.fr",
        reference_url="https://www.service-public.fr/particuliers/vosdroits/F2728",
        source_kind="government_immigration",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-04",
        can_support=("conditions_generales_autorisation_travail_salarie_etranger",
                     "procedure_employeur_pour_salarie_residant_hors_de_france",
                     "orientation_vers_demande_de_visa_long_sejour"),
        cannot_support=("offre_emploi_active", "eligibilite_individuelle_confirmee",
                        "visa_automatique", "engagement_d_un_employeur"),
        access_policy=(
            "Fiche officielle d'information juridique française. Elle indique notamment "
            "les démarches de l'employeur pour embaucher un salarié étranger résidant hors "
            "de France. Elle ne constitue pas une offre d'emploi ni une autorisation individuelle."
        ),
        collection_enabled=False,
        feed_url=None,
    ),
    RegistryEntry(
        source_id="de_make_it_in_germany_work_visa",
        publisher="Allemagne - Make it in Germany / portail officiel du gouvernement fédéral",
        official_domain="make-it-in-germany.com",
        reference_url="https://www.make-it-in-germany.com/en/looking-for-foreign-professionals/entering/german-work-visa",
        source_kind="government_immigration",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-04",
        can_support=("voies_generales_visa_travail_ressortissants_pays_tiers",
                     "demande_visa_depuis_pays_de_residence",
                     "documents_etapes_generales"),
        cannot_support=("offre_emploi_active", "visa_automatique",
                        "eligibilite_individuelle_confirmee", "sponsoring_employeur_formel"),
        access_policy=(
            "Portail officiel fédéral d'information sur l'immigration professionnelle. "
            "Les conditions dépendent de la qualification, du poste et du titre demandé; "
            "la page ne prouve pas qu'un employeur recrute un candidat donné."
        ),
        collection_enabled=False,
        feed_url=None,
    ),
    RegistryEntry(
        source_id="ie_dete_employment_permits",
        publisher="Irlande - Department of Enterprise, Tourism and Employment",
        official_domain="enterprise.gov.ie",
        reference_url="https://enterprise.gov.ie/en/what-we-do/workplace-and-skills/employment-permits/employment-permits-.html",
        source_kind="government_immigration",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-04",
        can_support=("regles_generales_permis_emploi_ressortissants_non_eee",
                     "types_permis_et_conditions", "orientation_vers_portail_de_demande"),
        cannot_support=("offre_emploi_active", "eligibilite_individuelle_confirmee",
                        "visa_automatique", "garantie_approbation_permis"),
        access_policy=(
            "Page officielle du ministère irlandais compétent sur les permis d'emploi. "
            "Le permis de travail ne vaut pas à lui seul autorisation de résidence; "
            "les conditions d'entrée et de visa doivent être vérifiées séparément."
        ),
        collection_enabled=False,
        feed_url=None,
    ),
)
