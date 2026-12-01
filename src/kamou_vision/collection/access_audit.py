"""Profil d'accès documenté des sources italiennes.

Les profils décrivent les parcours publics et les prérequis publiés. Ils ne sont
pas des tests de disponibilité réseau et ne valent pas autorisation de scraping.
"""
from __future__ import annotations
from dataclasses import dataclass
from enum import StrEnum


class AccessMode(StrEnum):
    PUBLIC_INFORMATION = "PUBLIC_INFORMATION"
    PUBLIC_SEARCH_AUTHENTICATED_APPLICATION = "PUBLIC_SEARCH_AUTHENTICATED_APPLICATION"
    AUTHENTICATED_ADMINISTRATION = "AUTHENTICATED_ADMINISTRATION"
    PAID_OR_ACCOUNT_DEPENDENT_RECORDS = "PAID_OR_ACCOUNT_DEPENDENT_RECORDS"
    NOT_A_JOB_SOURCE = "NOT_A_JOB_SOURCE"


@dataclass(frozen=True, slots=True)
class AccessProfile:
    source_id: str
    mode: AccessMode
    public_reading: bool
    account_required_for_application: bool
    known_application_requirements: tuple[str, ...]
    automation_allowed: bool
    limitations: tuple[str, ...]
    reference_urls: tuple[str, ...]

    def __post_init__(self) -> None:
        if not self.source_id or not self.reference_urls:
            raise ValueError("source_id et au moins une URL de référence sont obligatoires")
        if any(not url.startswith("https://") for url in self.reference_urls):
            raise ValueError("Les références doivent être des URL HTTPS")
        if self.automation_allowed:
            raise ValueError("Aucune source n'est autorisée à l'automatisation par ce catalogue")


ITALY_ACCESS_PROFILES: tuple[AccessProfile, ...] = (
    AccessProfile(
        "it_registro_imprese", AccessMode.PAID_OR_ACCOUNT_DEPENDENT_RECORDS,
        True, True, ("Compte/accès Telemaco selon le service", "Visure et documents détaillés potentiellement payants"),
        False,
        ("Ne pas confondre consultation publique descriptive et extraction complète de données.",
         "Contrôler les conditions d'utilisation avant toute collecte répétée."),
        ("https://www.registroimprese.it/it/l-anagrafe-nazionale-delle-imprese",),
    ),
    AccessProfile(
        "it_unioncamere", AccessMode.PUBLIC_INFORMATION, True, False, (), False,
        ("Source institutionnelle explicative; ne fournit pas à elle seule la fiche juridique détaillée d'une société.",),
        ("https://unioncamere.gov.it/registro-imprese-e-semplificazione/registro-delle-imprese-e-anagrafi-camerali",),
    ),
    AccessProfile(
        "it_min_lavoro_flussi", AccessMode.PUBLIC_INFORMATION, True, False, (), False,
        ("Les pages publiques documentent les règles nationales, pas l'éligibilité d'un poste individuel.",),
        ("https://www.lavoro.gov.it/notizie/pagine/decreto-flussi-2027-pubblicata-la-circolare-con-le-indicazioni-operative",),
    ),
    AccessProfile(
        "it_portale_ali", AccessMode.AUTHENTICATED_ADMINISTRATION, False, True,
        ("Identité numérique et habilitation adaptées à la démarche employeur"), False,
        ("Ne pas automatiser de connexion, ne pas contourner CAPTCHA ou contrôle d'accès.",
         "Le portail est un outil de démarche administrative, pas un annuaire d'offres."),
        ("https://portaleservizi.dlci.interno.it/AliSportello/ali/home.htm",),
    ),
    AccessProfile(
        "it_esteri", AccessMode.PUBLIC_INFORMATION, True, False, (), False,
        ("Les consignes varient selon nationalité, résidence, motif et consulat compétent.",),
        ("https://www.esteri.it/en/ministero/sportello_info/domandefrequenti/sezione_visti_entrare_in_italia/",),
    ),
    AccessProfile(
        "it_lavoro_per_te", AccessMode.PUBLIC_SEARCH_AUTHENTICATED_APPLICATION,
        True, True, ("Nom et prénom", "Adresse e-mail", "Code fiscal italien (codice fiscale)", "CV"), False,
        ("Les annonces sont consultables publiquement selon les pages.",
         "La procédure officielle de candidature mentionne un codice fiscale : obstacle pratique à vérifier pour un candidat résidant au Sénégal.",
         "Ne pas présumer qu'un candidat sans codice fiscale peut déposer sa candidature."),
        ("https://www.agenzialavoro.emr.it/lavoro-per-te/servizi/per-le-persone/consulta-le-offerte-di-lavoro",),
    ),
)


def get_access_profile(source_id: str) -> AccessProfile | None:
    return next((p for p in ITALY_ACCESS_PROFILES if p.source_id == source_id), None)
