"""Catalogue documentaire des sources institutionnelles italiennes.

Ce catalogue décrit les capacités probatoires possibles. Il n'autorise pas à lui seul
la collecte réseau et ne transforme jamais une page en preuve confirmée.
"""
from __future__ import annotations
from dataclasses import dataclass
from kamou_vision.domain.evidence import Claim
from kamou_vision.collection.sources import Source

@dataclass(frozen=True, slots=True)
class ItalySourceRecord:
    source: Source
    official_url: str
    supported_claims: tuple[Claim, ...]
    cannot_prove: tuple[Claim, ...]
    access_note: str
    operational_note: str


ITALY_SOURCES: tuple[ItalySourceRecord, ...] = (
    ItalySourceRecord(
        source=Source("it_registro_imprese", "Registro Imprese / InfoCamere",
                      "https://www.registroimprese.it/", frozenset({"www.registroimprese.it"}),
                      "government_registry"),
        official_url="https://www.registroimprese.it/it/l-anagrafe-nazionale-delle-imprese",
        supported_claims=(Claim.LEGAL_EXISTENCE,),
        cannot_prove=(Claim.OFFICIAL_DOMAIN, Claim.PUBLISHED_OFFER, Claim.EMPLOYER_CONTACT,
                      Claim.CONSTRUCTION_ACTIVITY, Claim.NON_EU_RECRUITMENT,
                      Claim.SENEGAL_CANDIDATE, Claim.WORK_AUTHORIZATION),
        access_note="Recherche publique disponible; visure, bilans et dossiers détaillés peuvent être payants ou soumis à accès.",
        operational_note="Comparer dénomination, numéro REA/partita IVA, siège, statut et date de mise à jour. Une simple homonymie ne suffit pas.",
    ),
    ItalySourceRecord(
        source=Source("it_unioncamere", "Unioncamere",
                      "https://unioncamere.gov.it/", frozenset({"unioncamere.gov.it"}),
                      "government_registry"),
        official_url="https://unioncamere.gov.it/registro-imprese-e-semplificazione/registro-delle-imprese-e-anagrafi-camerali",
        supported_claims=(Claim.LEGAL_EXISTENCE,),
        cannot_prove=(Claim.OFFICIAL_DOMAIN, Claim.PUBLISHED_OFFER, Claim.EMPLOYER_CONTACT,
                      Claim.CONSTRUCTION_ACTIVITY, Claim.NON_EU_RECRUITMENT,
                      Claim.SENEGAL_CANDIDATE, Claim.WORK_AUTHORIZATION),
        access_note="Page institutionnelle explicative; les données détaillées renvoient au Registro Imprese.",
        operational_note="Source de cadrage institutionnel, pas une source d'offres ni de recrutement.",
    ),
    ItalySourceRecord(
        source=Source("it_min_lavoro_flussi", "Ministero del Lavoro - Decreto Flussi",
                      "https://lavoro.gov.it/", frozenset({"lavoro.gov.it", "www.lavoro.gov.it"}),
                      "government_immigration"),
        official_url="https://lavoro.gov.it/notizie/pagine/decreto-flussi-2027-pubblicata-la-circolare-con-le-indicazioni-operative",
        supported_claims=(Claim.WORK_AUTHORIZATION,),
        cannot_prove=(Claim.LEGAL_EXISTENCE, Claim.OFFICIAL_DOMAIN, Claim.PUBLISHED_OFFER,
                      Claim.EMPLOYER_CONTACT, Claim.CONSTRUCTION_ACTIVITY,
                      Claim.NON_EU_RECRUITMENT, Claim.SENEGAL_CANDIDATE),
        access_note="Pages publiques officielles; les textes et circulaires doivent être datés et contrôlés.",
        operational_note="Prouve le cadre, les quotas et les échéances générales; ne prouve ni une place disponible pour un candidat précis ni l'engagement d'un employeur.",
    ),
    ItalySourceRecord(
        source=Source("it_portale_ali", "Portale ALI - Ministero dell'Interno",
                      "https://portaleservizi.dlci.interno.it/", frozenset({"portaleservizi.dlci.interno.it"}),
                      "government_immigration"),
        official_url="https://portaleservizi.dlci.interno.it/AliSportello/ali/home.htm",
        supported_claims=(Claim.WORK_AUTHORIZATION,),
        cannot_prove=(Claim.LEGAL_EXISTENCE, Claim.OFFICIAL_DOMAIN, Claim.PUBLISHED_OFFER,
                      Claim.EMPLOYER_CONTACT, Claim.CONSTRUCTION_ACTIVITY,
                      Claim.NON_EU_RECRUITMENT, Claim.SENEGAL_CANDIDATE),
        access_note="Portail administratif nécessitant une authentification pour les démarches; aucune automatisation de connexion prévue.",
        operational_note="Utiliser les pages publiques du ministère pour documenter la procédure. Ne pas tenter de contourner l'authentification, les CAPTCHA ou les contrôles d'accès.",
    ),
    ItalySourceRecord(
        source=Source("it_esteri", "Ministero degli Affari Esteri - visas",
                      "https://esteri.it/", frozenset({"esteri.it", "www.esteri.it"}),
                      "government_immigration"),
        official_url="https://www.esteri.it/en/ministero/sportello_info/domandefrequenti/sezione_visti_entrare_in_italia/",
        supported_claims=(Claim.WORK_AUTHORIZATION,),
        cannot_prove=(Claim.LEGAL_EXISTENCE, Claim.OFFICIAL_DOMAIN, Claim.PUBLISHED_OFFER,
                      Claim.EMPLOYER_CONTACT, Claim.CONSTRUCTION_ACTIVITY,
                      Claim.NON_EU_RECRUITMENT, Claim.SENEGAL_CANDIDATE),
        access_note="Informations publiques; le portail Visa for Italy permet de sélectionner nationalité, résidence et motif.",
        operational_note="Les modalités applicables doivent être vérifiées pour la résidence au Sénégal et le motif exact. Une page générale ne confirme pas l'éligibilité individuelle.",
    ),
    ItalySourceRecord(
        source=Source("it_lavoro_per_te", "Lavoro per Te - Emilia-Romagna",
                      "https://lavoroperte.regione.emilia-romagna.it/",
                      frozenset({"lavoroperte.regione.emilia-romagna.it"}), "job_board"),
        official_url="https://lavoroperte.regione.emilia-romagna.it/",
        supported_claims=(Claim.PUBLISHED_OFFER,),
        cannot_prove=(Claim.LEGAL_EXISTENCE, Claim.OFFICIAL_DOMAIN, Claim.EMPLOYER_CONTACT, Claim.NON_EU_RECRUITMENT,
                      Claim.SENEGAL_CANDIDATE, Claim.WORK_AUTHORIZATION),
        access_note="Portail régional officiel; consultation de certaines offres ou services peut demander une inscription.",
        operational_note="Une offre doit être encore active et conserver son identifiant, sa date, l'employeur et les modalités de candidature. La présence sur le portail ne prouve pas le recrutement hors UE.",
    ),
)


def find_italy_source(source_id: str) -> ItalySourceRecord | None:
    return next((record for record in ITALY_SOURCES if record.source.source_id == source_id), None)
