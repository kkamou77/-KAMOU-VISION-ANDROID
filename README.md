# KAMOU VISION

Version du socle historique : **0.37.0** (premier registre documentaire européen). La version Android courante est **0.57.0**.

Nouvelle base logicielle, indépendante des anciennes archives Kamou Intelligence.

## Objectif

Rechercher des offres d'emploi et évaluer séparément les preuves relatives aux entreprises, aux offres, au recrutement de candidats hors UE, à l'acceptation des candidatures depuis le Sénégal et aux démarches de permis/visa.

## Principes non négociables

- Une information inconnue reste `INCONNU` ; l'absence de preuve n'est jamais une preuve positive ou négative.
- Chaque affirmation possède ses propres preuves et son propre statut.
- Une page institutionnelle sur les visas ne prouve pas qu'un employeur recrute depuis le Sénégal.
- Un site ou un profil LinkedIn ne suffit pas à confirmer l'existence juridique, une offre active ou le recrutement international.
- Les résultats doivent conserver l'URL, la date de collecte, le type de source, le statut HTTP et un extrait vérifiable.
- Aucun envoi de candidature, paiement, déploiement ou contact externe n'est exécuté sans autorisation explicite.

## État du projet

Version du noyau Python : **0.37.0** ; application Android : **0.57.0**. Le noyau métier, le suivi local des candidatures, le tableau de bord HTML statique, l’API JSON statique gratuite, le client Android natif, le connecteur RSS/Atom contrôlé et un registre documentaire européen de 15 sources sont présents. La base SQLite est persistée dans le dépôt et l’API est publiée via GitHub Actions. Aucun flux n’est encore homologué comme source d’offres réellement collectées; le serveur permanent et les notifications push ne sont pas déployés. L’APK actuellement construit est un APK debug, pas un APK release signé pour distribution publique.

## Application Android\n\nLa version Android actuelle est **0.57.0**. Elle comprend les guides pays, l'assistant de préparation, la pré-vérification anti-arnaque et les contrôles d'effacement des données locales. Les APK produites par le workflow standard sont des APK debug; une APK release signée nécessite la configuration des secrets de signature.

La version 0.57.0 finalise l'accueil Maquette A (navigation inférieure, six accès rapides, thème navy/or) et renforce le chargement de secours du flux public lorsque l'endpoint personnalisé échoue. Le workflow principal a validé les tests unitaires, la compilation APK debug, l'API publique et le test smoke sur émulateur Android API 35. L'APK debug est disponible comme artefact GitHub Actions; la signature release reste conditionnée à la configuration des quatre secrets de signature.\n\nLa version 0.56.0 ajoute une sauvegarde locale JSON versionnée, accessible depuis le menu principal. L'export comprend les favoris, le suivi des candidatures (statuts et dates), les champs de profil et la destination de projet. La restauration valide intégralement le fichier avant écriture et est limitée à 2 Mio. Les paramètres du serveur, le cache des offres et les préférences d'interface ne sont pas exportés. La sauvegarde est effectuée à la demande de l'utilisateur via le sélecteur de fichiers Android.\n\n## Confidentialité et conditions d'utilisation

- [Guide d'utilisation](docs/USER_GUIDE.md)
- [Politique de confidentialité](docs/PRIVACY_POLICY.md)
- [Conditions d'utilisation et sécurité des candidatures](docs/TERMS_OF_USE.md)
- [Signature de l'APK release](docs/ANDROID_RELEASE_SIGNING.md)

## Offres IEFP du Portugal pour candidats non-résidents

Le portail officiel IEFP possède une rubrique dédiée aux citoyens de pays tiers qui ne résident pas au Portugal. Le 3 décembre 2026, la recherche de cette rubrique affichait 24 offres, dont trois postes de maçon. Sept fiches ont été ajoutées dans `data/curated_opportunities.json`, couvrant la maçonnerie, la menuiserie, l'assemblage, la logistique et l'ingénierie avec leur URL officielle, leur lieu, les conditions publiées et une échéance courte de revalidation. Elles restent `A_VERIFIER`; après l'échéance, l'export les fait automatiquement passer à `A_REVÉRIFIER`. Les annonces ne prouvent pas à elles seules qu'un employeur accordera un visa ni que le poste est toujours vacant au moment de la candidature. Aucun nom d'employeur absent de la fiche publique n'est inventé.

Portail de recherche : https://iefponline.iefp.pt/IEFP/pesquisas/search.do?candEstadosTerceiros=true&cat=ofertaEmprego

## Collecte exploitable et anti-doublons (amélioration du socle 0.34.0)

La commande `kamou-feed-check` enregistre désormais automatiquement chaque tentative dans
la base SQLite, y compris les échecs réseau. Les annonces déjà rencontrées sont dédupliquées
entre les exécutions; les modifications de titre, URL, résumé ou date sont historisées dans
`item_observations`. Le rapport JSON indique le numéro de collecte, le nombre de nouvelles
annonces, les doublons et les annonces modifiées.

La commande ne doit être utilisée qu'avec un flux officiellement publié, techniquement accessible et homologué dans le registre. À la date du 3 décembre 2026, aucun flux RSS d'offres d'emploi n'est activé : le flux RSS du ministère italien a été exclu, car il publie des actualités institutionnelles et non des annonces de recrutement. Les flux SEPE espagnols sont documentés, mais leur accès depuis le runner a expiré lors des tests et ils restent désactivés.

La base reste persistante dans le dépôt pour les collectes futures. Chaque élément importé par un flux homologué reste `A_VERIFIER` jusqu'à qualification séparée de l'offre, de l'employeur, du recrutement hors UE et des démarches de permis/visa.

## Relances de candidatures (amélioration continue du socle 0.34.0)

Le suivi des candidatures permet maintenant de programmer ou déplacer une relance sans
changer le statut du dossier. La commande ajoute une entrée horodatée à l'historique et
refuse les relances sur les candidatures clôturées. Les relances échues sont triées par
échéance, de la plus urgente à la moins urgente.

```bash
kamou-applications --data data/applications.json follow-up \
  --id candidature-001 \
  --at 2026-12-02T09:00:00+00:00 \
  --note "Relancer l'entreprise par e-mail"

kamou-applications --data data/applications.json due
```

Cette fonction ne contacte pas l'employeur et n'envoie aucun message : elle organise
uniquement le travail de suivi.

## Fiches de recherche employeur (v0.34.0)

La commande `kamou-company-cards` transforme la file documentaire en fiches JSON versionnées par entreprise. Chaque fiche sépare identité légale (avec champs à renseigner), domaines candidats/officiel, annonces, neuf affirmations et leurs preuves, coordonnées sourcées, réponses distinctes de l’employeur sur hors UE / Sénégal / permis-visa, lacunes et actions prioritaires. Les champs inconnus restent vides ou `UNKNOWN`. Cette génération est locale et ne consulte aucun registre, site ni employeur.

Exemple : `kamou-company-cards --input recherche.json --output fiches.json`.

## Plan de recherche documentaire employeur (v0.33.0)

La file `kamou-employer-research` produit maintenant un plan de vérification par entreprise :
identité légale via Registro Imprese, activité déclarée et code ATECO, statut de l’annonce,
lien juridique entre domaine et société, coordonnées officielles, réponse écrite de l’employeur
sur les candidats hors UE / Sénégal / permis-visa, puis cadre administratif officiel.
Les neuf affirmations restent `UNKNOWN` jusqu’à preuve propre et datée; aucun domaine candidat
n’est promu automatiquement. Cette étape prépare la recherche mais n’effectue pas elle-même
de consultation de registre ni de contact avec les entreprises.

## Développement local

```bash
python -m venv .venv
. .venv/bin/activate  # Windows : .venv\\Scripts\\activate
pip install -e '.[test]'
pytest
```

## Moteur de vérification (v0.2.0)

Le moteur `VerificationEngine` fonctionne sans réseau : il évalue séparément chaque affirmation à partir de preuves typées. Les preuves issues de tiers ne confirment pas le recrutement depuis le Sénégal; une page de visa ne confirme que l'affirmation à laquelle elle est rattachée; les réponses HTTP en échec, les contenus binaires et les preuves datées dans le futur sont écartés. Les contradictions admissibles imposent une revue humaine.

Ce moteur n'effectue pas encore de collecte web et ne prouve pas, à lui seul, l'authenticité d'une source. La qualification d'une preuve reste une étape distincte qui devra être auditée avant tout usage réel.

## Collecte contrôlée (v0.5.0)

Le module `collection` apporte un catalogue documentaire de sources institutionnelles italiennes, un registre d'audit et un client HTTP borné. La présence d'une source dans le catalogue ne vaut pas autorisation de collecte : chaque URL doit rester sur les hôtes explicitement autorisés, et son accès doit être vérifié séparément.

Garde-fous actuels : HTTPS obligatoire, hôtes explicitement autorisés par source, refus des
identifiants dans les URL, blocage des adresses IP privées/non publiques après résolution DNS,
redirections refusées, délai et taille de réponse limités, types MIME textuels et XML/RSS/Atom autorisés,
extraction du texte visible et rejet des réponses vides. La collecte ne transforme jamais
un contenu en preuve confirmée : les éléments récupérés restent à qualifier et à rattacher
à une affirmation précise.

Protection DNS rebinding renforcée en v0.5.0 : le collecteur résout le domaine une seule fois,
rejette les réponses DNS contenant une adresse non publique, puis ouvre la socket directement
vers l'IP validée. TLS continue de vérifier le nom d'hôte original. Le port est limité à 443
et les redirections restent refusées. Cette protection a des tests unitaires, mais doit encore
être éprouvée en conditions réseau réelles avant toute exposition publique.


## Catalogue institutionnel italien (v0.4.0)

Le catalogue documentaire `docs/SOURCE_CATALOG_IT.md` et le module
`kamou_vision.collection.italy_catalog` décrivent six sources institutionnelles
italiennes, leurs affirmations admissibles et les affirmations qu'elles ne peuvent
pas prouver. Le catalogue est volontairement séparé de `DEFAULT_SOURCES` : aucune
collecte réseau planifiée ou activée par défaut n'est autorisée par sa seule présence. Les accès authentifiés et
les pages protégées ne sont pas automatisés.

Le calendrier du Decreto Flussi est traité comme une preuve du cadre administratif
seulement, jamais comme une promesse d'embauche, de quota individuel ou de visa.


## Transport réseau durci (v0.5.0)

Le transport HTTPS utilise désormais un épinglage de l'IP résolue, avec validation TLS du nom
d'hôte. Les tests vérifient l'IP de socket, le nom TLS, le rejet des réponses DNS mixtes
(public/privé), le port non standard et les redirections. Le catalogue documentaire italien existe,
mais `DEFAULT_SOURCES` reste vide et aucun flux n'est homologué ou activé automatiquement.


## Journal de provenance (v0.6.0)

Le module `kamou_vision.collection.provenance` permet de conserver les traces techniques d’une collecte dans un journal JSONL chaîné. Chaque entrée conserve l’identifiant de source, l’URL demandée, l’horodatage UTC, le statut HTTP, le type MIME, l’adresse IP utilisée et l’empreinte SHA-256 du contenu reçu. `CaptureLedger.verify()` contrôle l’intégrité de la chaîne et détecte les altérations, suppressions ou réordonnancements.

**Limite fondamentale :** une entrée du journal atteste uniquement qu’une opération de collecte a produit un résultat technique donné. Elle ne prouve ni la véracité du contenu, ni l’existence d’une entreprise, ni l’authenticité d’une offre, ni le recrutement depuis le Sénégal. La conversion d’un contenu collecté en `Evidence` reste une étape séparée, avec qualification humaine et règles métier. Le journal local n’est pas un stockage inviolable : une personne pouvant réécrire le fichier entier peut recalculer la chaîne. Il ne fournit pas non plus de verrouillage multi-processus. Une copie externe protégée, une signature ou un stockage immuable seront nécessaires en production.


## Dossiers d'entreprise (v0.7.0)

Le module `kamou_vision.dossiers` crée un dossier structuré par entreprise, avec les huit
affirmations évaluées séparément par le moteur central. Le dossier conserve les pièces
associées à chaque affirmation et peut être exporté en JSON (`CompanyDossier.to_json()`).
Les validations empêchent les identifiants invalides, les codes pays mal formés, les domaines
présentés avec un chemin ou des identifiants, et les rapports qui citeraient des preuves
absentes du dossier. Un statut `CONFIRMEE` pour une affirmation ne se propage jamais aux
sept autres.

### Limites

La version 0.7.0 fournit le contrat de dossier et son export, pas encore une base de données,
une interface utilisateur, ni une collecte automatique sur les sites italiens. L’audit d’accès
est traité dans la version 0.8.0. Aucune source ne sera activée par simple présence dans le
catalogue documentaire.

## Audit d'accès et suivi des offres (v0.8.0)

Le module `kamou_vision.collection.access_audit` documente les parcours d'accès des six
sources italiennes : lecture publique, candidature avec prérequis, administration
authentifiée ou accès dépendant d'un compte/paiement. Aucun profil n'autorise
l'automatisation. Pour Lavoro per Te, les instructions officielles de candidature
mentionnent nom, prénom, e-mail, codice fiscale et CV : le codice fiscale est donc un
point bloquant potentiel à vérifier avant de proposer ce portail à un candidat résidant
au Sénégal.

Le module `kamou_vision.opportunities.records` fournit un enregistrement minimal des
annonces, une normalisation prudente des URL, une détection de doublons par URL ou
empreinte employeur/intitulé/lieu et un statut d'expiration. Une annonce sans date
d'expiration explicite reste `UNKNOWN` : son ancienneté seule ne suffit pas à la déclarer
expirée, et une page visible ne garantit pas que le poste est toujours ouvert.

### Limite de validation réseau

Une tentative de collecte réelle du portail du Ministère du Travail depuis l'environnement
de développement n'a pas abouti : la résolution DNS externe n'était pas disponible dans
cet environnement. Ce résultat ne permet pas de conclure que le site officiel est hors
ligne. La validation v0.8.0 porte donc sur les modèles, règles métier et tests automatisés,
pas sur une collecte réseau réussie. Aucun domaine n'est ajouté à `DEFAULT_SOURCES`.


## Matching du profil candidat (v0.9.0)

Le module `kamou_vision.matching` compare un profil candidat aux critères professionnels
d'une offre avec un score explicable (métier 35 %, compétences 35 %, expérience 20 %,
langues 10 %). Il expose les compétences/langues manquantes et les avertissements.
L'acceptation des candidatures depuis l'étranger et l'aide au permis/visa sont conservées
comme états séparés (`CONFIRMEE`, `INFIRMEE`, `INCONNU`) : elles ne sont jamais déduites
du score professionnel. Le profil de départ est Bakary Camara, 17 ans déclarés,
maçon coffreur-ferrailleur, résident au Sénégal pour les candidatures.

Le matching est un outil de tri, pas une preuve d'embauche, de recrutement international
ou d'obtention d'un visa. Les offres et entreprises doivent toujours passer par le moteur
de vérification et le dossier de preuves.

## Classement des opportunités (v0.10.0)

Le module `kamou_vision.opportunities.ranking` produit un classement explicable
sans transformer les inconnues en confirmations. Une offre ne peut être marquée
`PRIORITAIRE_A_ETUDIER` que si la correspondance professionnelle est forte, que
l'employeur et l'offre sont confirmés, que le recrutement depuis l'étranger et
l'aide au permis/visa sont confirmés séparément, et que la date d'expiration
connue n'est pas dépassée. Sans date d'expiration, la validité reste inconnue.
Le classement ne collecte aucune donnée web et ne soumet aucune candidature.

Exécution des tests : `pytest -q` (81 tests).


## Suivi des candidatures (v0.11.0)

Le module `kamou_vision.applications` conserve localement les candidatures, leurs statuts, événements, dates d'envoi et échéances de relance. Le registre JSON est versionné, écrit atomiquement et refuse les données corrompues. Il ne contacte aucun employeur et n'envoie aucun message.

## Tableau de bord local (v0.12.0)

Le module `kamou_vision.dashboard` génère une page HTML autonome en lecture seule à partir du registre local des candidatures. Elle affiche les volumes par statut, les relances échues et l'historique. Les contenus dynamiques sont échappés, une politique CSP restrictive est incluse et aucune ressource externe n'est chargée.

Après installation (`pip install -e .`), lancer `kamou-dashboard --applications data/applications.json --output dashboard.html`, puis ouvrir le fichier HTML local dans un navigateur. Ce tableau de bord n'est pas hébergé et n'effectue aucune synchronisation réseau.

## Analyse des flux RSS et Atom (v0.13.0)

Le module `kamou_vision.collection.feeds` analyse les flux RSS 2.0 et Atom 1.0
fournis par une source explicitement autorisée. Il rejette les déclarations DTD/ENTITY,
les flux trop volumineux, les liens HTTP, les domaines non autorisés et les doublons.
Chaque entrée est marquée `A_VERIFIER` : le flux ne prouve ni que l'offre est encore
active, ni que l'employeur accepte les candidatures depuis le Sénégal, ni qu'il aide
à obtenir un permis ou un visa. Le parseur est hors ligne; le connecteur réseau contrôlé a été ajouté en v0.15.0, mais aucun flux réel n'est activé par défaut.


## Connecteur RSS/Atom — v0.15.0 et registre candidat — v0.16.0

`kamou_vision.collection.feed_connector.FeedConnector` orchestre le transport HTTPS durci, vérifie le type MIME RSS/Atom/XML et transmet le contenu au parseur RSS 2.0 / Atom 1.0. Les URL doivent appartenir aux hôtes autorisés de la source. Les éléments restent `A_VERIFIER`; aucune conclusion sur l'employeur, le recrutement depuis le Sénégal ou le permis/visa n'est produite.

Commande de test manuel (elle ne crée aucune planification) :

```bash
kamou-feed-check --source it_min_lavoro_flussi --feed-url https://lavoro.gov.it/_layouts/15/Lavoro.Web/AppPages/RSS --output data/min_lavoro_feed_check.json
```

**État au 26-11-2026 (v0.16.0) :** le lien RSS a été suivi directement depuis le pied de page du site officiel du Ministère : `https://www.lavoro.gov.it/_layouts/15/Lavoro.Web/AppPages/RSS`. La consultation web a reçu le type `application/rss+xml`, mais n'a pas exposé le contenu du flux. Le test du connecteur depuis l'environnement de développement s'arrête avant HTTP car la résolution DNS sortante est indisponible. L'endpoint est donc inscrit comme **candidat non homologué** dans le registre; `collection_enabled` reste `false`, `DEFAULT_SOURCES` reste vide et aucune collecte n'est planifiée. Un test réseau réussi et l'inspection du contenu restent obligatoires avant homologation.

### Journal durable des collectes (v0.17.0)

Les résultats du connecteur peuvent être persistés dans SQLite sans être qualifiés automatiquement :

```python
from kamou_vision.collection.store import CollectionStore
store = CollectionStore("data/collection.sqlite3")
# store.record(result) après FeedConnector.collect(...)
print(store.summary())
store.export_report("reports/collection.json")
```

Commande de diagnostic/export : `kamou-collection-report --db data/collection.sqlite3 --export reports/collection.json`.
Tous les éléments restent `A_VERIFIER`; un échec réseau est journalisé et ne crée aucun élément.


### Planification des collectes (0.18.0)

Le planificateur fonctionne par cycle unique : `kamou-scheduler --db data/collection.sqlite3 --limit 10`. Il peut être appelé par cron ou systemd, sans processus permanent. Les priorités, intervalles et relances sont configurables dans l'API Python (`SchedulePolicy`). Les états sont persistés dans SQLite et consultables via `kamou-collection-report`. Les sources du catalogue restent désactivées tant qu'une homologation explicite n'a pas été effectuée.


### Historique des annonces et détection des changements (0.19.0)

Chaque élément identifié est conservé avec son historique d'observations. Si son titre, son URL, son résumé ou sa date de publication change alors que son empreinte d'identité reste stable, KAMOU VISION ajoute un instantané, incrémente `change_count` et expose l'annonce via `CollectionStore.changed_items()`. Les anciennes versions restent consultables avec `CollectionStore.item_history(source_id, fingerprint)`. Le rapport JSON exporte les observations et les annonces modifiées. Les migrations ajoutent les nouvelles tables/colonnes sans effacer les bases existantes. Une annonce modifiée demeure `A_VERIFIER` : le changement n'atteste ni que l'offre est encore active, ni que l'employeur accepte les candidatures depuis le Sénégal, ni qu'il accompagne le permis ou le visa.


## Vérification renforcée des preuves (v0.20.0)

Le moteur applique maintenant une fraîcheur maximale par affirmation (notamment 30 jours
pour une annonce publiée), refuse par défaut les URL HTTP non chiffrées et exige un
`official_domain` de référence pour confirmer une affirmation attribuée à l'employeur.
La preuve doit provenir de ce domaine ou d'un sous-domaine strict. Cette comparaison
technique ne prouve pas à elle seule que le domaine appartient juridiquement à la société;
ce lien doit être vérifié séparément.

Une neuvième affirmation `EMPLOYER_PERMIT_SUPPORT` sépare l'engagement de l'entreprise
à aider aux démarches du cadre administratif du permis/visa publié par les autorités.
Une preuve gouvernementale sur les règles de visa ne confirme donc jamais l'aide d'un
employeur précis. La politique de fraîcheur est configurable via `VerificationPolicy`.

### Commande hors ligne

Après installation du projet, générer un rapport à partir de preuves déjà collectées et
qualifiées manuellement :

```bash
kamou-verify-company --input dossier_entree.json --output rapport_entreprise.json
```

Le fichier d'entrée contient `dossier_id`, `company` (`name`, `country_code`,
`official_domain`), et une liste `evidence` avec `claim`, `source_url`, `grade`,
`collected_at` (ISO 8601 avec fuseau) et `excerpt`. Les champs HTTP et MIME sont
facultatifs mais recommandés. Cette commande est strictement hors ligne : elle ne
visite aucune URL et ne qualifie pas automatiquement les preuves.

### Sonde d'une référence institutionnelle (v0.21.0)

Une seule référence enregistrée peut être testée explicitement, par exemple :

```bash
kamou-official-probe --source-id it_registro_imprese --live --ledger data/official_captures.jsonl
```

Sans `--live`, aucune requête réseau n'est autorisée. La sonde vérifie uniquement l'accessibilité HTTPS et consigne la provenance (URL, statut HTTP, type MIME, IP résolue, empreinte SHA-256) dans un journal chaîné. Elle ne confirme pas l'existence d'une entreprise, la validité d'une offre, le recrutement hors UE ou une prise en charge de visa. Les flux de collecte d'offres restent désactivés tant qu'ils ne sont pas homologués séparément.

## Import contrôlé des annonces (v0.22.0)

La commande `kamou-import-offers --input export.jsonl --output rapport.json` importe
un export local JSON, JSONL ou CSV. Chaque annonce doit référencer une source du
catalogue italien et une URL appartenant à son domaine autorisé. Les dates fournies
doivent être ISO 8601 avec fuseau horaire. Les doublons sont signalés et les annonces
restent `A_VERIFIER`; ce traitement hors ligne ne confirme ni l'actualité de l'offre,
ni le recrutement depuis le Sénégal, ni une aide au permis/visa.


## Dossiers employeurs à partir des annonces (v0.23.0)

Après avoir importé ou exporté des annonces structurées, générer un dossier groupé par employeur :

```bash
kamou-build-dossiers --input data/offers.json --output data/company_dossiers.json
```

Le module regroupe les noms équivalents, rattache les annonces à chaque entreprise et initialise les neuf vérifications métier. Les preuves restent vides et les statuts `INCONNU` tant qu'aucune pièce propre à l'affirmation n'est ajoutée. Le domaine du portail de publication n'est jamais présenté comme le domaine officiel de l'employeur. Cette commande est hors ligne.


## Rattachement de preuves aux dossiers (v0.25.0)

Le générateur de dossiers accepte désormais un fichier JSON facultatif `--evidence`. Sa racine doit contenir `records`, un tableau d'objets ciblant chacun un `dossier_id` existant, le nom exact de l'entreprise (normalisation casse/espaces) et un lot `evidence` au format du moteur `kamou-verify-company`. Exemple minimal :

```json
{
  "records": [
    {
      "dossier_id": "it-edilizia-alfa-0123456789",
      "company": {
        "name": "Edilizia Alfa Srl",
        "official_domain": "alfa.example",
        "domain_validation": {
          "status": "human_validated",
          "source_url": "https://registroimprese.it/azienda/alfa",
          "reviewer": "operateur",
          "rationale": "Domaine recoupé avec les coordonnées officielles de l'entreprise.",
          "reviewed_at": "2026-11-26T12:00:00+00:00"
        }
      },
      "evidence": []
    }
  ]
}
```

Commande : `kamou-build-dossiers --input data/offers.json --evidence data/company_evidence.json --output data/company_dossiers.json`. Le rattachement est hors ligne. Un domaine sans objet `domain_validation` complet reste un simple candidat : il est conservé dans `company.domain_validation` avec le statut `candidate_not_validated`, tandis que `official_domain` reste nul et ne peut pas servir à confirmer une preuve employeur.

La promotion exige `status: human_validated`, une `source_url` HTTPS, un `reviewer`, une `rationale` et un `reviewed_at` avec fuseau horaire. Cette trace documente une revue humaine; elle ne certifie pas automatiquement l'authenticité juridique du domaine. Le vérificateur doit recouper le site avec une source officielle fiable avant d'attester cette validation. Les preuves elles-mêmes restent à contrôler séparément.

## Audit de provenance des annonces (v0.26.0)

La commande `kamou-build-dossiers` ajoute désormais à chaque annonce son `publication_host` et un champ `publication_origin` : `MEME_DOMAINE_REFERENCE`, `DOMAINE_EXTERNE` ou `ORIGINE_NON_VERIFIEE`. Le résumé `offer_source_audit` donne les hôtes distincts et les compteurs. Sans domaine officiel validé, toutes les origines restent non vérifiées. Un hôte identique ou un sous-domaine du domaine de référence ne prouve pas à lui seul la propriété juridique du site; cet audit ne confirme ni l'authenticité de l'offre ni le recrutement depuis le Sénégal.


## Détection des variantes de noms employeurs (v0.27.0)

Le rapport `kamou-build-dossiers` comprend désormais `identity_match_review`. Il signale les noms identiques après normalisation des accents, de la ponctuation et de formes juridiques italiennes courantes, ainsi que certaines ressemblances très élevées. Chaque suggestion contient les deux identifiants de dossier, les noms, un score et une justification. **Les dossiers ne sont jamais fusionnés automatiquement** : le contrôle d'un numéro d'immatriculation et d'une adresse reste nécessaire pour éviter de confondre deux sociétés.


## Comparaison des profils d'identité légale (v0.28.0)

Le module `kamou_vision.dossiers.identity` expose `compare_company_profiles(left, right)` pour comparer des profils enrichis manuellement. Champs facultatifs : `country_code`, `registration_number`, `vat_id`, `address` et `official_domain` (avec `name`). Les numéros identiques produisent un signal à contrôler auprès du registre officiel; des numéros contradictoires sont signalés comme tels. Une adresse ou un domaine identique ne prouve pas l'identité juridique. Le rapport de construction inclut `identity_profile_review` lorsque des profils enrichis sont présents. Aucune fusion automatique n'est effectuée.


## Priorisation des employeurs depuis le Sénégal (v0.29.0)

`kamou_vision.opportunities.employer_priority` évalue huit dimensions de preuve utiles à une candidature internationale : existence légale, activité BTP, annonce publiée, contact employeur, recrutement hors UE, acceptation d'une candidature depuis le Sénégal, voie d'autorisation de travail et accompagnement permis/visa. Chaque dimension conserve son statut `CONFIRMEE`, `A_CONFIRMER`, `NON_ADAPTEE` ou `INCONNU`. Les inconnues restent non confirmées.

Le score de preuves (pondérations explicites) est présenté séparément du score de correspondance professionnelle. Le score combiné est un indicateur de tri et non une probabilité d'embauche. Une piste ne reçoit le statut `CONFIRMEE` que si toutes les dimensions sont confirmées et si la correspondance professionnelle atteint 80/100. Une affirmation critique infirmée classe la piste `NON_ADAPTEE`. Le module est hors ligne : il ne collecte pas de preuves et n'envoie aucun contact.


## File de qualification manuelle des annonces — v0.30.0

La commande `kamou-feed-review --db data/collection.sqlite3 --output reports/review_queue.json`
exporte les annonces déjà stockées dans une file de revue. Les champs employeur, lieu et
domaine employeur restent volontairement vides : le flux RSS ne les garantit pas et le
logiciel ne les invente pas. L'utilisateur complète ces champs en consultant la page source.
Le statut reste `A_VERIFIER` jusqu'à qualification séparée des preuves.

Options : `--limit 1000` (maximum 10000). L'export JSON est écrit atomiquement. Cette
fonction ne déclenche aucune requête réseau, ne soumet aucune candidature et ne confirme
ni l'activité de l'offre, ni le recrutement hors UE, ni l'aide au permis/visa.

### Qualification manuelle des annonces — v0.31.0

Après export avec `kamou-feed-review`, compléter dans le JSON les champs `employer_name`, `location`, `review_status` (`PRET` ou `REJETE`), `reviewed_by`, `reviewed_at` (date ISO 8601 avec fuseau), `employer_source_url` (source HTTPS consultée) et, si disponible, `employer_domain_candidate`. Puis lancer :

```bash
kamou-qualify-review --input data/review_completed.json --output data/qualification_report.json
```

`PRETE_RECHERCHE_EMPLOYEUR` signifie uniquement que les informations minimales sont réunies pour une recherche approfondie. Cela ne confirme ni l'identité légale de l'employeur, ni le recrutement hors UE, ni l'acceptation d'une candidature depuis le Sénégal, ni l'aide au permis/visa. Le domaine candidat n'est jamais promu automatiquement en domaine officiel.


## File de recherche employeur (v0.32.0)

Après revue manuelle avec `kamou-qualify-review`, générer la file de recherche documentaire :

```bash
kamou-employer-research --input data/qualified_offers.json --output data/employer_research_queue.json
```

La commande regroupe les annonces prêtes par nom normalisé, conserve les sources et domaines candidats, et prépare les vérifications à effectuer. Elle n'authentifie pas les entreprises, ne fait aucune requête réseau et ne confirme jamais le recrutement hors UE ou le soutien au permis/visa.

## Gestion pratique des candidatures

La commande `kamou-applications` permet désormais de gérer le registre existant sans ouvrir le JSON manuellement. Elle propose `add` (enregistrer une candidature), `list` (consulter l'historique), `transition` (ajouter un événement et changer le statut), `due` (voir les relances échues) et `summary` (compter les candidatures par statut).

Exemples :

```bash
kamou-applications --data data/applications.json add --id app-001 --offer-id offre-001 --employer "Entreprise" --role "Maçon coffreur-ferrailleur" --url https://entreprise.example/offre/1 --follow-up-at 2026-12-04T09:00:00+00:00
kamou-applications --data data/applications.json list
kamou-applications --data data/applications.json transition --id app-001 --status ENVOYEE --note "CV envoyé par e-mail"
kamou-applications --data data/applications.json due
kamou-applications --data data/applications.json summary
```

Les dates saisies doivent inclure un fuseau horaire. Cette commande ne contacte aucun employeur et n'envoie aucun message.

## Client Android et API (socle 0.35.0)

Un premier client Android natif est disponible dans `android/`. Il se connecte à l'API HTTPS `GET /api/v1/opportunities` et programme une synchronisation WorkManager (15 minutes minimum demandé à Android). Le backend FastAPI en lecture seule est dans `src/kamou_vision/api.py`; un `Dockerfile` permet sa conteneurisation.

**Ce socle n'est pas encore un service de recherche opérationnel 24h/24.** L'API doit être hébergée avec stockage persistant, le registre des sources doit être alimenté et chaque flux doit être audité/activé. Le catalogue de sources par défaut reste vide. WorkManager est soumis aux décisions d'Android; les notifications instantanées nécessitent un backend en ligne et un service push qui ne sont pas encore configurés.

Depuis la version 0.36.0, l’API accepte les filtres facultatifs `status` et `q` (recherche littérale dans le titre et le résumé). Les cartes Android affichent le résumé et permettent d’ouvrir le lien HTTPS de l’annonce. Le registre documentaire comprend les sources institutionnelles italiennes et les huit flux RSS du SEPE espagnol publiés sur sa page officielle. Ces flux espagnols sont enregistrés mais restent désactivés jusqu’à validation réseau et inspection des annonces. Le flux RSS du ministère italien répond techniquement, mais ses éléments sont des actualités institutionnelles et non des offres d’emploi; il reste donc désactivé. EURES interdit l’extraction automatisée non autorisée et réserve l’accès API aux organisations partenaires reconnues.

L’application Android 0.43.0 comprend la recherche textuelle, les favoris et le suivi de candidature enregistrés localement, le rafraîchissement manuel, la synchronisation périodique et les notifications locales lorsqu’une nouvelle annonce arrive. Les favoris, préférences et statuts de candidature restent sur l’appareil. Le client refuse les réponses API supérieures à 5 Mo et les redirections vers HTTP. Il affiche aussi le lieu, la date du dernier contrôle et l'échéance de revalidation des annonces, ainsi qu'un accès direct aux offres IEFP portugaises réservées aux candidats hors UE non résidents. Le workflow `.github/workflows/android-apk.yml` compile un APK debug et le publie comme artefact GitHub Actions. Cet APK debug est installable pour les essais, mais n'est pas une version release signée avec une clé de publication durable pour un store.

Tests du noyau et de l'API : `PYTHONPATH=src pytest -q`.


## Marketplace membres et localisation (Android 0.70.0)

Le fil Android réunit désormais les opportunités institutionnelles et les annonces membres approuvées. Un membre peut créer un compte, déposer une annonce avec catégorie, prix, localisation manuelle ou GPS facultatif, téléphone et jusqu'à cinq photos JPEG/PNG/WebP (5 Mo maximum chacune). Les annonces restent privées en attente de modération. Le propriétaire peut consulter ses annonces et retirer une publication; les fiches publiques affichent les miniatures, le lieu, le prix et un accès au composeur téléphonique.

Les alertes périodiques tiennent compte de la résidence enregistrée (commune, ville, région, pays) pour les opportunités et les annonces membres. Le GPS n'est pas suivi en continu.

Le backend Marketplace exige un serveur HTTPS configuré dans l'application et un stockage persistant. Docker Compose monte les bases employeurs/membres et les médias dans le volume `kamou_data`. L'URL statique GitHub par défaut ne prend pas en charge les comptes ni la publication. Le déploiement réel, le stockage persistant hébergé et FCM ne sont pas confirmés.
