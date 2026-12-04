"""Catalogue documentaire des sources européennes officielles.

Les entrées décrivent les capacités probatoires et les règles d'accès connues.
Elles ne déclarent aucune offre active et n'activent aucun connecteur réseau.
"""
from __future__ import annotations

from kamou_vision.collection.source_registry import ITALY_REGISTRY, EURES_NEWS_REGISTRY, RegistryEntry

EUROPEAN_CORE_SOURCES: tuple[RegistryEntry, ...] = (
    RegistryEntry(
        source_id="eu_eures_jobs",
        publisher="EURES - portail européen de l'emploi",
        official_domain="eures.europa.eu",
        reference_url="https://eures.europa.eu/",
        source_kind="international_job_board",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-01",
        can_support=("existence_du_portail_emploi", "publication_d_une_offre_sur_eures", "informations_de_candidature_si_affichees"),
        cannot_support=("recrutement_depuis_le_senegal", "visa_ou_permis_pour_un_candidat_precis", "authenticite_independante_de_tout_employeur"),
        access_policy=(
            "Consultation publique. Les conditions EURES interdisent le screen scraping et l'extraction automatisée/réutilisation des offres; "
            "l'accès API est réservé aux organisations partenaires reconnues. Aucune collecte automatisée n'est activée."
        ),
        collection_enabled=False,
        feed_url=None,
    ),
    RegistryEntry(
        source_id="eu_public_employment_services_directory",
        publisher="Commission européenne - annuaire des services publics de l'emploi",
        official_domain="employment-social-affairs.ec.europa.eu",
        reference_url="https://employment-social-affairs.ec.europa.eu/policies-and-activities/coordination-employment-and-social-policies/european-network-public-employment-services-pes-network/public-employment-services_en",
        source_kind="government_directory",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-01",
        can_support=("identification_du_service_public_national_de_l_emploi", "orientation_vers_un_portail_national"),
        cannot_support=("offre_active", "recrutement_depuis_le_senegal", "visa_ou_permis_individuel"),
        access_policy="Page institutionnelle consultable publiquement; les conditions d'accès des portails nationaux doivent être auditées séparément.",
        collection_enabled=False,
        feed_url=None,
    ),
    RegistryEntry(
        source_id="eu_immigration_portal_routes",
        publisher="Commission européenne - EU Immigration Portal",
        official_domain="home-affairs.ec.europa.eu",
        reference_url="https://home-affairs.ec.europa.eu/policies/migration-and-asylum/eu-immigration-portal/what-category-do-i-fit_en",
        source_kind="government_immigration",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-01",
        can_support=("existence_de_categories_de_migration_legale", "orientation_vers_regles_nationales", "conditions_generales_des_voies_de_sejour"),
        cannot_support=("eligibilite_individuelle_confirmee", "decision_de_visa", "offre_d_emploi", "engagement_d_un_employeur"),
        access_policy="Informations publiques. Les règles sont nationales et les demandes sont décidées par les autorités du pays de destination.",
        collection_enabled=False,
        feed_url=None,
    ),
    RegistryEntry(
        source_id="eu_seasonal_workers_rules",
        publisher="Commission européenne - Your Europe, emploi saisonnier de ressortissants hors UE",
        official_domain="europa.eu",
        reference_url="https://europa.eu/youreurope/business/hiring-managing-staff/employment-arrangements-types/seasonal-workers-non-eu-countries/index_en.htm",
        source_kind="government_immigration",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-01",
        can_support=("cadre_europeen_du_travail_saisonnier_hors_ue", "exigence_generale_d_une_offre_ou_d_un_contrat", "orientation_vers_procedures_nationales"),
        cannot_support=("offre_disponible", "visa_automatique", "eligibilite_individuelle", "recrutement_depuis_le_senegal_par_un_employeur"),
        access_policy="Page publique d'information. Vérifier les modalités propres au pays concerné avant toute conclusion.",
        collection_enabled=False,
        feed_url=None,
    ),
)


EUROPEAN_REGISTRY: tuple[RegistryEntry, ...] = ITALY_REGISTRY + EUROPEAN_CORE_SOURCES + EURES_NEWS_REGISTRY
