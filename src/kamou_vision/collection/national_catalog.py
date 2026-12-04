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
    RegistryEntry(
        source_id="ca_ircc_work_in_canada",
        publisher="Canada - Immigration, Réfugiés et Citoyenneté Canada (IRCC)",
        official_domain="canada.ca",
        reference_url="https://www.canada.ca/en/immigration-refugees-citizenship/services/work-canada.html",
        source_kind="government_immigration",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-04",
        can_support=("types_de_permis_de_travail", "demande_depuis_etranger",
                     "permis_ferme_et_permis_ouvert", "orientation_vers_procedures_officielles"),
        cannot_support=("offre_emploi_active", "eligibilite_individuelle_confirmee",
                        "lmia_obtenue_pour_un_candidat", "visa_ou_permis_garanti"),
        access_policy=(
            "Portail officiel IRCC sur le travail temporaire au Canada. Un permis lié à un "
            "employeur exige généralement une offre et, selon le cas, une EIMT/LMIA ou une "
            "exemption. La page d'information ne prouve pas qu'un employeur recrute depuis le Sénégal."
        ),
        collection_enabled=False,
        feed_url=None,
    ),
    RegistryEntry(
        source_id="au_home_affairs_working_in_australia",
        publisher="Australie - Department of Home Affairs",
        official_domain="immi.homeaffairs.gov.au",
        reference_url="https://immi.homeaffairs.gov.au/working-in-australia",
        source_kind="government_immigration",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-04",
        can_support=("categories_de_visas_de_travail", "voies_temporaires_et_permanentes",
                     "migration_regionale", "conditions_generales_et_protection_des_travailleurs"),
        cannot_support=("offre_emploi_active", "eligibilite_individuelle_confirmee",
                        "visa_garanti", "sponsoring_employeur_pour_un_poste_precis"),
        access_policy=(
            "Page officielle du Department of Home Affairs présentant les visas permettant "
            "de travailler en Australie. Le visa adapté dépend de l'activité et de la voie "
            "d'immigration; cette page n'est ni une offre ni une promesse d'embauche."
        ),
        collection_enabled=False,
        feed_url=None,
    ),
    RegistryEntry(
        source_id="nz_immigration_work_visas",
        publisher="Nouvelle-Zélande - Immigration New Zealand",
        official_domain="immigration.govt.nz",
        reference_url="https://www.immigration.govt.nz/work/visas-for-working-in-new-zealand/",
        source_kind="government_immigration",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-04",
        can_support=("inventaire_des_visas_de_travail", "conditions_generales_par_voie",
                     "voies_avec_offre_d_employeur_accredite", "orientation_vers_demandes_officielles"),
        cannot_support=("offre_emploi_active", "accreditation_d_un_employeur_non_verifiee",
                        "eligibilite_individuelle_confirmee", "visa_garanti"),
        access_policy=(
            "Portail officiel Immigration New Zealand. L'Accredited Employer Work Visa "
            "requiert notamment une offre à temps plein d'un employeur accrédité et un job check "
            "approuvé; les conditions doivent être contrôlées pour chaque poste."
        ),
        collection_enabled=False,
        feed_url=None,
    ),
    RegistryEntry(
        source_id="uk_gov_skilled_worker_visa",
        publisher="Royaume-Uni - Home Office / GOV.UK",
        official_domain="gov.uk",
        reference_url="https://www.gov.uk/skilled-worker-visa",
        source_kind="government_immigration",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-04",
        can_support=("conditions_du_visa_skilled_worker", "emploi_eligible_et_sponsor_agree",
                     "certificate_of_sponsorship", "demande_depuis_hors_du_royaume_uni"),
        cannot_support=("offre_emploi_active", "licence_sponsor_d_un_employeur_non_verifiee",
                        "eligibilite_individuelle_confirmee", "visa_garanti"),
        access_policy=(
            "Page officielle GOV.UK. La voie Skilled Worker exige un emploi admissible, "
            "un employeur approuvé par le Home Office et un Certificate of Sponsorship. "
            "Les métiers et seuils applicables doivent être vérifiés au moment de chaque candidature."
        ),
        collection_enabled=False,
        feed_url=None,
    ),
    RegistryEntry(
        source_id="sg_mom_work_passes",
        publisher="Singapour - Ministry of Manpower (MOM)",
        official_domain="mom.gov.sg",
        reference_url="https://www.mom.gov.sg/passes-and-permits",
        source_kind="government_immigration",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-04",
        can_support=("inventaire_des_work_passes", "conditions_emploi_professionnels_et_travailleurs_qualifies",
                     "work_permit_secteurs_construction_manufacture_et_services",
                     "obligation_de_demande_par_employeur_ou_agent_agree"),
        cannot_support=("eligibilite_d_un_ressortissant_senegalais_non_verifiee",
                        "offre_emploi_active", "permis_garanti", "recrutement_depuis_le_senegal"),
        access_policy=(
            "Portail officiel MOM présentant les catégories de permis. Pour le Work Permit "
            "des travailleurs migrants, les pays ou régions d'origine autorisés varient selon "
            "le secteur : la liste applicable au Sénégal doit être vérifiée avant de présenter "
            "cette voie comme accessible. La demande est déposée par l'employeur ou son agent."
        ),
        collection_enabled=False,
        feed_url=None,
    ),
    RegistryEntry(
        source_id="jp_mofa_work_long_term_stay",
        publisher="Japon - Ministry of Foreign Affairs (MOFA)",
        official_domain="mofa.go.jp",
        reference_url="https://www.mofa.go.jp/j_info/visit/visa/long/",
        source_kind="government_immigration",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-04",
        can_support=("categories_de_visas_de_travail_et_sejour_long",
                     "statut_activites_specifiees", "travailleur_qualifie_specifie",
                     "orientation_vers_demarches_consulaires"),
        cannot_support=("offre_emploi_active", "eligibilite_individuelle_confirmee",
                        "visa_garanti", "autorisation_de_travail_par_visa_touristique"),
        access_policy=(
            "Page officielle du ministère japonais des Affaires étrangères listant les visas "
            "de travail et de long séjour, dont le statut de travailleur qualifié spécifié. "
            "Le statut exact et les procédures consulaires applicables doivent être vérifiés "
            "pour chaque candidat; un séjour de courte durée ne permet en principe pas de travailler."
        ),
        collection_enabled=False,
        feed_url=None,
    ),
)


# Fil d'actualités officiel IRCC : RSS Atom publié par le Gouvernement du Canada.
# Le flux français a été testé le 2026-12-04 : HTTP 200, 50 entrées Atom
# analysables, titres et liens HTTPS vers canada.ca. Il est activé comme
# actualité institutionnelle uniquement, jamais comme offre d'emploi.
NATIONAL_NEWS_SOURCES: tuple[RegistryEntry, ...] = (
    RegistryEntry(
        source_id="ca_ircc_news_rss",
        publisher="Canada - Immigration, Réfugiés et Citoyenneté Canada (IRCC) - Actualités",
        official_domain="canada.ca",
        reference_url="https://www.canada.ca/en/immigration-refugees-citizenship/news/rss.html",
        source_kind="government_news",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-04",
        can_support=("actualites_et_avis_officiels_ircc", "date_publication_et_lien_source"),
        cannot_support=("offre_emploi_active", "recrutement_depuis_le_senegal",
                        "eligibilite_individuelle_confirmee", "permis_ou_visa_garanti"),
        access_policy=(
            "IRCC publie officiellement un flux Atom de sa salle de presse. Il s'agit "
            "d'actualités institutionnelles, pas d'offres d'emploi. Le contenu doit être "
            "filtré et homologué avant toute activation automatique."
        ),
        collection_enabled=False,
        feed_url="https://api.io.canada.ca/io-server/gc/news/en/v2?dept=departmentofcitizenshipandimmigration&sort=publishedDate&orderBy=desc&publishedDate%3E=2021-07-23&pick=50&format=atom&atomtitle=Immigration,%20Refugees%20and%20Citizenship%20Canada",
        publisher_reference_url="https://www.canada.ca/en/immigration-refugees-citizenship/news/rss.html",
    ),
    RegistryEntry(
        source_id="ca_ircc_news_rss_fr",
        publisher="Canada - Immigration, Réfugiés et Citoyenneté Canada (IRCC) - Salle de presse francophone",
        official_domain="canada.ca",
        reference_url="https://www.canada.ca/fr/immigration-refugies-citoyennete/nouvelles/rss.html",
        source_kind="government_news",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-04",
        can_support=("actualites_et_avis_officiels_ircc_en_francais", "date_publication_et_lien_source"),
        cannot_support=("offre_emploi_active", "recrutement_depuis_le_senegal",
                        "eligibilite_individuelle_confirmee", "permis_ou_visa_garanti"),
        access_policy=(
            "Flux Atom francophone officiellement référencé par la page RSS d'IRCC. "
            "Il complète le flux anglais sans constituer une offre d'emploi ni une preuve "
            "d'admissibilité. Les deux langues doivent être dédoublonnées par URL ou identifiant."
        ),
        collection_enabled=True,
        feed_url="https://api.io.canada.ca/io-server/gc/news/fr/v2?dept=departmentofcitizenshipandimmigration&sort=publishedDate&orderBy=desc&publishedDate%3E=2021-07-23&pick=50&format=atom&atomtitle=Immigration,%20R%C3%A9fugi%C3%A9s%20et%20Citoyenneté%20Canada",
        publisher_reference_url="https://www.canada.ca/fr/immigration-refugies-citoyennete/nouvelles/rss.html",
    ),

)
