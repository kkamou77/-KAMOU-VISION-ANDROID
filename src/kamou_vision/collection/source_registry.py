"""Registre documentaire auditable des sources européennes.

La validation documentaire d'un domaine n'active jamais automatiquement la collecte.
Les connecteurs restent désactivés jusqu'à un test réseau et un contrôle des conditions d'accès.
"""
from __future__ import annotations

from dataclasses import asdict, dataclass
from datetime import date
import json
from pathlib import Path
from urllib.parse import urlsplit

from kamou_vision.collection.italy_catalog import ITALY_SOURCES
from kamou_vision.verification.domains import normalize_hostname, host_is_within_domain


@dataclass(frozen=True, slots=True)
class RegistryEntry:
    source_id: str
    publisher: str
    official_domain: str
    reference_url: str
    source_kind: str
    documentary_status: str
    checked_on: str
    can_support: tuple[str, ...]
    cannot_support: tuple[str, ...]
    access_policy: str
    collection_enabled: bool = False
    feed_url: str | None = None
    publisher_reference_url: str | None = None

    def __post_init__(self) -> None:
        if not self.source_id or not self.publisher:
            raise ValueError("source_id et publisher sont obligatoires")
        parsed = urlsplit(self.reference_url)
        if parsed.scheme != "https" or not parsed.hostname:
            raise ValueError("La référence officielle doit être une URL HTTPS")
        if not host_is_within_domain(self.reference_url, self.official_domain):
            raise ValueError("La référence doit appartenir au domaine officiel déclaré")
        date.fromisoformat(self.checked_on)
        if self.documentary_status not in {"DOMAINE_ET_REFERENCE_VERIFIES", "A_REVERIFIER"}:
            raise ValueError("Statut documentaire inconnu")
        if self.collection_enabled and not self.feed_url:
            raise ValueError("Une source activée doit fournir un flux explicitement validé")
        if self.publisher_reference_url:
            publisher_ref = urlsplit(self.publisher_reference_url)
            if publisher_ref.scheme != "https" or not publisher_ref.hostname:
                raise ValueError("La référence du portail éditeur doit être une URL HTTPS")
        if self.feed_url:
            feed = urlsplit(self.feed_url)
            if feed.scheme != "https" or not feed.hostname:
                raise ValueError("Le flux doit être une URL HTTPS")
            if not host_is_within_domain(self.feed_url, self.official_domain):
                raise ValueError("Le flux doit rester sur le domaine officiel")


# Contrôle documentaire effectué le 26-11-2026 à partir des références officielles
# indiquées dans les sources citées dans docs/SOURCE_AUDIT_V014.md.
# Aucun flux RSS/Atom public n'a été suffisamment confirmé pour activation.
ITALY_REGISTRY: tuple[RegistryEntry, ...] = tuple(
    RegistryEntry(
        source_id=record.source.source_id,
        publisher=record.source.label,
        official_domain=normalize_hostname(record.source.base_url),
        reference_url=record.official_url,
        source_kind=record.source.source_kind,
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-11-26",
        can_support=tuple(claim.value for claim in record.supported_claims),
        cannot_support=tuple(claim.value for claim in record.cannot_prove),
        access_policy=record.access_note + " " + record.operational_note,
        collection_enabled=False,
        # Le RSS ministériel a été écarté comme source d'offres : les 50 éléments
        # testés sont des actualités institutionnelles, pas des annonces d'emploi.
        feed_url=None,
    )
    for record in ITALY_SOURCES
)



# Flux RSS officiellement répertoriés par le SEPE espagnol.
# Le SEPE les présente comme des canaux d'abonnement aux offres du portail public
# de l'emploi. Les liens sont des candidats documentés, non homologués techniquement.
_SEPE_RSS_BASE = "https://bnde.sistemanacionalempleo.es/es/portaltrabaja/resources/rss/"
_SEPE_REFERENCE = "https://bnde.sistemanacionalempleo.es/es/portaltrabaja/resources/rss/Construccion.xml"

SPAIN_REGISTRY: tuple[RegistryEntry, ...] = tuple(
    RegistryEntry(
        source_id=source_id,
        publisher="SEPE / Sistema Nacional de Empleo - Espagne",
        official_domain="bnde.sistemanacionalempleo.es",
        reference_url=_SEPE_REFERENCE,
        source_kind="job_board_api",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-03",
        can_support=("published_offer",),
        cannot_support=("legal_existence", "employer_contact", "non_eu_recruitment",
                        "senegal_candidate", "work_authorization"),
        access_policy=(
            "Le SEPE publie une page officielle décrivant ces flux RSS comme des canaux "
            "d'abonnement aux offres du portail public. Le flux doit encore être testé "
            "depuis le runner, inspecté et contrôlé avant activation. Une offre publiée "
            "ne prouve pas l'acceptation d'une candidature depuis le Sénégal ni le visa."
        ),
        collection_enabled=False,
        feed_url=_SEPE_RSS_BASE + feed_name,
        publisher_reference_url="https://sede.sepe.gob.es/portalSede/en/informacion/canales-RSS",
    )
    for source_id, feed_name in (
        ("es_sepe_construction", "Construccion.xml"),
        ("es_sepe_agriculture", "Agricultura_Jardineria_Alimentacion.xml"),
        ("es_sepe_warehouses", "Almacenes_Reponedores.xml"),
        ("es_sepe_industry", "Fabricas_Industria.xml"),
        ("es_sepe_hospitality", "Hosteleria_Turismo.xml"),
        ("es_sepe_cleaning_care", "Limpieza_CuidadoDePersonas.xml"),
        ("es_sepe_metal_mechanics", "Metal_Mecanica.xml"),
        ("es_sepe_transport", "Conductores_Transporte.xml"),
    )
)

# Portail public portugais : rubrique dédiée aux candidats de pays tiers
# qui ne résident pas au Portugal. Le portail confirme la candidature depuis
# l'étranger et la possibilité de demander le visa de travail après sélection.
# Aucun flux automatisé public n'est déclaré ici : consultation manuelle uniquement.
PORTUGAL_REGISTRY: tuple[RegistryEntry, ...] = (
    RegistryEntry(
        source_id="pt_iefp_nonresident",
        publisher="IEFP Online - Vagas para não residentes / Países Terceiros",
        official_domain="iefponline.iefp.pt",
        reference_url="https://iefponline.iefp.pt/IEFP/ofertas/emprego/recrutamento-internacional/estados-terceiros.jsp",
        source_kind="job_board",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-03",
        can_support=("published_offer", "senegal_candidate", "work_authorization"),
        cannot_support=("legal_existence", "official_domain", "employer_contact",
                        "non_eu_recruitment_by_employer", "employer_permit_support"),
        access_policy=(
            "Le portail IEFP publie une rubrique destinée aux citoyens de pays tiers non "
            "résidents au Portugal et leur permet de consulter les offres et de transmettre "
            "leur CV aux employeurs. La consultation et la candidature sont manuelles; "
            "aucune API ou autorisation de collecte automatisée n'a été confirmée."
        ),
        collection_enabled=False,
        feed_url=None,
        publisher_reference_url="https://www.iefp.pt/recrutar-no-estrangeiro",
    ),
)

# Flux d'information officiels EURES (actualité et événements, pas des offres d'emploi).
# Le flux Actualités (item_type_id=1445) a passé le test réseau/XML du runner le
# 2026-12-04 : HTTP 200 et 7 entrées analysables; il est activé pour les actualités.
# Le flux Événements (item_type_id=1446) reste désactivé : aucune entrée exploitable.
EURES_NEWS_REGISTRY: tuple[RegistryEntry, ...] = (
    RegistryEntry(
        source_id="eu_eures_news",
        publisher="EURES / Autorité européenne du travail - Actualités",
        official_domain="ec.europa.eu",
        reference_url="https://ec.europa.eu/newsroom/eures/items",
        source_kind="government_news",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-04",
        can_support=("publication_d_information_institutionnelle",),
        cannot_support=("offre_d_emploi_active", "recrutement_depuis_le_senegal",
                        "engagement_d_un_employeur", "visa_ou_permis_individuel"),
        access_policy=(
            "Flux RSS officiel de la rubrique Actualités EURES. À afficher comme information "
            "institutionnelle, jamais comme offre d'emploi. Les articles peuvent informer sur "
            "la mobilité et les services, mais ne prouvent aucun recrutement individuel."
        ),
        collection_enabled=True,
        feed_url="https://ec.europa.eu/newsroom/eures/feed?item_type_id=1445&lang=en&orderby=item_date",
        publisher_reference_url="https://ec.europa.eu/newsroom/eures/items",
    ),
    RegistryEntry(
        source_id="eu_eures_events",
        publisher="EURES / Autorité européenne du travail - Événements",
        official_domain="ec.europa.eu",
        reference_url="https://ec.europa.eu/newsroom/eures/items",
        source_kind="government_events",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-04",
        can_support=("publication_d_evenement_institutionnel",),
        cannot_support=("offre_d_emploi_active", "recrutement_depuis_le_senegal",
                        "engagement_d_un_employeur", "visa_ou_permis_individuel"),
        access_policy=(
            "Flux RSS officiel des événements EURES. À afficher comme événement ou information "
            "de mobilité, jamais comme offre d'emploi. Les conditions d'inscription et "
            "d'éligibilité doivent être vérifiées sur la page de chaque événement."
        ),
        collection_enabled=False,
        feed_url="https://ec.europa.eu/newsroom/eures/feed?item_type_id=1446&lang=en&orderby=item_date",
        publisher_reference_url="https://ec.europa.eu/newsroom/eures/items",
    ),
)

# JobSearch officiel suédois : API publique sans clé ni inscription, licence CC0.
# La disponibilité d'une annonce ne prouve pas que l'employeur accepte un candidat
# résidant au Sénégal ni qu'un permis de travail sera accordé.
SWEDEN_JOBTECH_REGISTRY: tuple[RegistryEntry, ...] = (
    RegistryEntry(
        source_id="se_arbetsformedlingen_jobsearch",
        publisher="Suède - Arbetsförmedlingen / JobTech JobSearch",
        official_domain="jobsearch.api.jobtechdev.se",
        reference_url="https://jobsearch.api.jobtechdev.se/",
        source_kind="job_board_api",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-23",
        can_support=("published_offer", "publication_date", "employer_and_workplace_if_present"),
        cannot_support=("recrutement_depuis_le_senegal", "visa_ou_permis_individuel",
                        "engagement_d_un_employeur", "acceptation_des_candidats_hors_ue"),
        access_policy=(
            "API publique officielle JobSearch de l'Agence suédoise pour l'emploi. La fiche "
            "Open Data indique une licence CC0, un accès public et aucune clé ni inscription. "
            "Test réseau réussi le 2026-12-23 sur huit recherches métiers; réponses JSON valides "
            "et annonces récentes reçues. Les annonces restent A_VERIFIER : cela ne prouve pas "
            "le recrutement hors UE ni l'obtention d'un permis de travail."
        ),
        collection_enabled=True,
        feed_url="https://jobsearch.api.jobtechdev.se/search",
        publisher_reference_url="https://data.jobtechdev.se/dataservice/jobsearch/",
    ),
)


# Portail officiel de la Ville de Dakar : actualités, programmes et appels à candidatures.
# Le site publie des pages municipales datées et des programmes locaux (ex. CPS, CEPEM,
# IncubaSport), mais aucun flux RSS/API public n'a encore été validé. Source candidate
# documentée; ne pas activer la collecte tant que le mode d'accès et les règles du site
# ne sont pas vérifiés par un test réseau et une revue technique.
DAKAR_MUNICIPAL_REGISTRY: tuple[RegistryEntry, ...] = (
    RegistryEntry(
        source_id="sn_dakar_city_municipality",
        publisher="Ville de Dakar — publications officielles",
        official_domain="mairiedakar.sn",
        reference_url="https://mairiedakar.sn/publications/actualites",
        source_kind="government_news",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-26",
        can_support=("annonce_municipale", "programme_local", "formation", "appel_a_candidatures", "evenement_local"),
        cannot_support=("offre_d_emploi_active_sans_avis_explicite", "recrutement_depuis_le_senegal_hors_source",
                        "visa_ou_permis_de_travail", "eligibilite_individuelle_non_precisee"),
        access_policy=(
            "Portail municipal officiel présentant les publications de la Ville de Dakar. "
            "La page Actualités est consultable et indexée publiquement. Les pages de programmes "
            "peuvent indiquer des conditions locales, dates de dépôt et formulaires. Aucun flux "
            "RSS, endpoint API ou droit de collecte automatisée n'a encore été confirmé. "
            "Conserver la source et la date; vérifier l'échéance et l'éligibilité sur la page "
            "municipale originale. Collecte désactivée jusqu'à validation technique et des règles d'accès."
        ),
        collection_enabled=False,
        feed_url=None,
        publisher_reference_url="https://mairiedakar.sn/",
    ),
    RegistryEntry(
        source_id="sn_fodem_dakar",
        publisher="FODEM — Fonds de Développement et de Solidarité Municipal de la Ville de Dakar",
        official_domain="fodem.sn",
        reference_url="https://fodem.sn/",
        source_kind="government_news",
        documentary_status="DOMAINE_ET_REFERENCE_VERIFIES",
        checked_on="2026-12-26",
        can_support=("programme_municipal", "formation", "accompagnement_entrepreneurial",
                     "financement_local", "appel_a_candidatures"),
        cannot_support=("offre_d_emploi_active_sans_avis_explicite", "financement_garanti",
                        "visa_ou_permis_de_travail", "eligibilite_individuelle_non_verifiee"),
        access_policy=(
            "Site officiel du FODEM, fonds municipal de la Ville de Dakar. Le flux RSS /feed/ "
            "est valide (10 éléments parseables). robots.txt autorise la recherche (search=yes), "
            "interdit l'entraînement IA (ai-train=no) et limite l'usage à la référence "
            "(use=reference). Collecter uniquement les titres, dates, descriptions et liens pour "
            "recherche/affichage avec source; ne jamais envoyer le contenu dans un prompt LLM, "
            "entraîner un modèle ou produire une paraphrase générative. Le classement dans "
            "KAMOU VISION reste déterministe et lié à la source originale."
        ),
        collection_enabled=True,
        feed_url="https://fodem.sn/feed/",
        publisher_reference_url="https://fodem.sn/",
    ),
)

# Registre historique des sources opérationnelles (Europe + portails nationaux).
# Le catalogue européen central est ajouté par complete_registry() afin d'éviter
# une dépendance circulaire avec europe_catalog.py.
ALL_REGISTRY: tuple[RegistryEntry, ...] = ITALY_REGISTRY + SPAIN_REGISTRY + PORTUGAL_REGISTRY + EURES_NEWS_REGISTRY + SWEDEN_JOBTECH_REGISTRY + DAKAR_MUNICIPAL_REGISTRY


def complete_registry() -> tuple[RegistryEntry, ...]:
    """Retourne toutes les sources documentées, y compris le socle institutionnel UE."""
    from kamou_vision.collection.europe_catalog import EUROPEAN_CORE_SOURCES
    from kamou_vision.collection.national_catalog import NATIONAL_IMMIGRATION_SOURCES, NATIONAL_NEWS_SOURCES

    entries = ALL_REGISTRY + EUROPEAN_CORE_SOURCES + NATIONAL_IMMIGRATION_SOURCES + NATIONAL_NEWS_SOURCES
    ids = [entry.source_id for entry in entries]
    if len(ids) != len(set(ids)):
        raise ValueError("Le registre complet contient des identifiants dupliqués")
    return entries

def validate_registry(entries: tuple[RegistryEntry, ...] = ITALY_REGISTRY) -> tuple[str, ...]:
    """Retourne les erreurs de cohérence; tuple vide signifie registre cohérent."""
    errors: list[str] = []
    ids: set[str] = set()
    for entry in entries:
        if entry.source_id in ids:
            errors.append(f"Identifiant dupliqué: {entry.source_id}")
        ids.add(entry.source_id)
        if entry.collection_enabled:
            if entry.documentary_status != "DOMAINE_ET_REFERENCE_VERIFIES":
                errors.append(f"Source activée sans référence documentaire vérifiée: {entry.source_id}")
            if not entry.feed_url:
                errors.append(f"Source activée sans flux déclaré: {entry.source_id}")
            elif not host_is_within_domain(entry.feed_url, entry.official_domain):
                errors.append(f"Flux activé hors domaine officiel: {entry.source_id}")
    return tuple(errors)


def registry_report(entries: tuple[RegistryEntry, ...] = ITALY_REGISTRY) -> dict:
    errors = validate_registry(entries)
    return {
        "schema_version": 1,
        "generated_on": date.today().isoformat(),
        "collection_globally_enabled": any(item.collection_enabled for item in entries),
        "validated_count": len(entries),
        "enabled_count": sum(item.collection_enabled for item in entries),
        "registry_errors": list(errors),
        "sources": [asdict(item) for item in entries],
    }


def export_registry(path: str | Path, entries: tuple[RegistryEntry, ...] = ITALY_REGISTRY) -> Path:
    report = registry_report(entries)
    if report["registry_errors"]:
        raise ValueError("Registre invalide: " + "; ".join(report["registry_errors"]))
    target = Path(path)
    target.parent.mkdir(parents=True, exist_ok=True)
    temporary = target.with_suffix(target.suffix + ".tmp")
    temporary.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    temporary.replace(target)
    return target

