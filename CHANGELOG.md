# KAMOU VISION 0.69.0 — acquisition GPS renforcée et état réel de la recherche

- La localisation ponctuelle interroge désormais les fournisseurs réseau et GPS activés au lieu de s'arrêter au premier fournisseur disponible.
- Ajout d'un délai maximal de 15 secondes, d'un repli sur la dernière position connue récente et d'un nettoyage des requêtes de localisation.
- Ajout de tests unitaires pour vérifier la sélection des fournisseurs GPS/réseau.
- Le parcours « Découvrir ensemble » indique clairement que la recherche d'annonces locales nécessite le déploiement du serveur employeurs; aucune recherche ni annonce fictive n'est présentée comme disponible.
- Le service employeurs n'est pas encore hébergé publiquement et le catalogue de collecte générale reste à activer : ces dépendances serveur ne sont pas résolues par cette version.
- Version Android 0.69.0 / versionCode 69.

# KAMOU VISION 0.68.0 — filtres fiables et classification officielle des pays

- Le bouton « Effacer les filtres » reconnaît désormais le filtre de type de publication (Offres / Actualités), même lorsque celui-ci ne renvoie aucun résultat.
- L'inférence du pays Canada ne se déclenche plus à partir d'une simple mention dans le titre ou le résumé : elle exige un indice provenant du nom de source ou d'une URL officielle IRCC / Canada.ca.
- Ajout de tests de non-régression pour le filtre de type de publication et pour éviter les faux positifs « Canada ».
- Les cinq corrections précédentes (GPS, date de vérification, pays Canada officiel, compteurs séparés et tri chronologique) sont conservées.
- Version Android 0.68.0 / versionCode 68.
- Validation CI et nouvel APK en attente; ne pas installer la version 0.67.0 en pensant qu'elle contient ces deux correctifs additionnels.


- Les champs JSON réellement nuls sont normalisés; la fiche affiche « Dernière vérification de la fiche : Pas encore vérifiée » si aucun contrôle humain n'est enregistré.
- Le bouton GPS affiche un état de recherche immédiat, puis le résultat de localisation ou le refus d'autorisation.
- Les publications IRCC/Canada.ca dont le pays manque dans le flux sont classées « Canada ».
- Les compteurs « Offres » et « Actualités » sont séparés; les publications de type EMPLOI seules alimentent le compteur des offres.
- Le fil est trié par date réelle de publication, de la plus récente à la plus ancienne; le score de compatibilité est secondaire.
- Test Android de régression ajouté pour les valeurs nulles et la détection du Canada.
- Version Android 0.67.0 / versionCode 67.

# KAMOU VISION 0.59.0 — identité bleu nuit et or sur toute l’application

- Application forcée sur une identité unique bleu nuit profond (#071426), surfaces bleu profond (#10243D), or (#D6AE55) et ivoire (#F5F3EC).
- Suppression de l'ancien thème clair vert/ivoire et de son basculement, qui réintroduisait des couleurs turquoise/vertes sur les écrans.
- Application du thème Android partagé aux dialogues, champs et contrôles natifs, en plus de l'accueil, des cartes, des boutons et de la navigation.
- Harmonisation de la barre d’état et de la barre système inférieure.
- Version Android 0.59.0 / versionCode 59.

## 0.58.0 — accueil dynamique navy & or

- Ajout d'un carrousel automatique de bannières qui met en avant les publications récentes réellement présentes dans le flux, puis les informations de mobilité légale et le suivi personnel.
- Ajout d'un accès direct au centre de notifications dans l'en-tête, à côté du menu.
- Ajout de trois illustrations vectorielles locales (emploi, mobilité légale, profil) dans les bannières; aucun téléchargement d'image externe n'est requis.
- Conservation de la palette bleu nuit et or, de la grille des accès rapides, des cartes de statistiques et de la navigation inférieure permanente.
- Les bannières ouvrent les écrans correspondants; les publications affichées restent soumises à vérification.
- Version Android 0.58.0 / versionCode 58.

- Added six primary shortcut cards immediately below the home hero: jobs, agriculture, training, visas, offer verification, and personal journey.
- Kept existing profile, opportunity feed, tracking, favorites, and navigation flows.
- Corrected the official-news section title contrast in dark mode.
- Set the light-mode accent to gold to match the selected navy-and-gold visual direction.
- Added automatic retry against the public feed when a saved custom API endpoint fails, in both foreground refresh and background sync.
- Updated the bottom navigation to match maquette A: Home, Search, Favorites, Applications, and Profile.

## 0.55.0 — Confidentialité et contrôle des données locales

- Ajout d'une rubrique « Confidentialité et effacement des données » dans le menu.
- Explication des données enregistrées localement, de la synchronisation HTTPS, des notifications et de la recherche vocale Android.
- Ajout d'une suppression confirmée du profil, des favoris, du suivi et des préférences locales.
- Annulation du travail périodique avant effacement; la synchronisation est recréée au prochain lancement.
- Mise à jour de la politique de confidentialité et des conditions d'utilisation.

## 0.37.0 — Premier registre documentaire européen

- Ajout de quatre sources officielles européennes : EURES, annuaire des services publics de l’emploi, EU Immigration Portal et règles Your Europe sur les travailleurs saisonniers hors UE.
- Chaque source précise ce qu’elle peut documenter et ce qu’elle ne peut pas prouver (notamment recrutement depuis le Sénégal et visa individuel).
- Le registre consolidé contient 10 entrées avec les 6 sources italiennes déjà documentées.
- `kamou-sources` exporte désormais le registre européen par défaut; `--scope italy` conserve l’export italien historique.
- Collecte automatique maintenue désactivée : les conditions EURES interdisent le scraping non autorisé et limitent l’API aux organisations partenaires reconnues.
- Tests : 212 réussis.

## 0.36.0 — API filtrable et ouverture des annonces Android

- Ajout des filtres API `status` et `q`, avec paramètres SQL liés et échappement des jokers de recherche.
- L’application Android affiche désormais le résumé de l’annonce et ouvre son lien dans le navigateur du téléphone.
- Aucun employeur, pays, visa ou statut de recrutement n’est inventé lorsque les données sources ne les fournissent pas.
- Tests du noyau/API : 206 réussis.
- APK non compilé dans cet environnement : Gradle/SDK Android non disponibles.

## Correctif qualité du socle 0.34.0 — SQLite mémoire

- Correction d'un défaut réel : `CollectionStore(":memory:")` perdait son schéma dès la fermeture de la connexion d'initialisation, car chaque opération utilise une nouvelle connexion.
- La base mémoire utilise maintenant une URI SQLite partagée et une connexion d'ancrage dont le cycle de vie est explicite (`close()` et gestionnaire de contexte).
- Ajout de tests de non-régression couvrant l'enregistrement, l'historique et la fermeture idempotente.
- Numéro de version conservé à 0.34.0.

## Améliorations continues du socle 0.34.0 — suivi des candidatures

- Ajout de la commande `kamou-applications follow-up` pour programmer ou déplacer une relance sans changer le statut.
- Ajout d'un événement horodaté à l'historique à chaque programmation de relance.
- Refus de planifier une relance sur une candidature acceptée, refusée ou retirée.
- Tri des relances échues par date limite croissante.
- Aucun e-mail ni contact externe n'est envoyé automatiquement; le numéro de version du projet reste 0.34.0.
- Tests : 201 réussis.

## 0.33.0 — Plan de vérification documentaire des employeurs

- Ajout d’un plan de recherche structuré par entreprise et par affirmation.
- Ajout des champs d’identité à collecter : dénomination, codice fiscale/Partita IVA, REA, siège et statut.
- Référencement explicite du Registro Imprese pour l’existence légale et l’activité déclarée; contrôle ATECO demandé sans inférer une activité opérationnelle.
- Contrôle séparé de l’annonce active, du domaine officiel, des coordonnées, du recrutement hors UE, de l’acceptation depuis le Sénégal et du soutien permis/visa.
- Extension à neuf affirmations indépendantes, toutes `UNKNOWN` par défaut.
- Aucun accès réseau, aucune promotion automatique de domaine et aucun contact employeur ajoutés.
- Tests : plan par étapes, source compétente, séparation des affirmations et absence d’inférence.

## 0.20.0 — Vérification renforcée des employeurs et des offres

- Passage de huit à neuf affirmations indépendantes avec `EMPLOYER_PERMIT_SUPPORT`, distincte du cadre légal du permis/visa publié par les autorités.
- Refus de confirmer les affirmations attribuées à l'employeur tant qu'un domaine officiel de référence n'est pas déclaré et que la preuve ne provient pas de ce domaine ou d'un sous-domaine.
- Contrôle de fraîcheur configurable par affirmation : 30 jours pour une offre publiée, 365 jours pour les conditions de recrutement et d'aide employeur, durées adaptées pour les données institutionnelles.
- Refus par défaut des preuves HTTP non chiffrées.
- Conservation des contradictions en `A_CONFIRMER`; aucune preuve n'est transférée d'une affirmation à une autre.
- Précision importante : l'alignement d'un URL sur un domaine de référence ne prouve pas à lui seul que ce domaine appartient légalement à l'entreprise; l'identité du domaine doit être établie séparément.
- Tests couvrant les domaines absents/usurpés, les preuves périmées, HTTP et la séparation permis employeur / cadre administratif.

## 0.19.0 — Historique et détection des changements d'annonces

- Ajout d'un journal d'observations append-only pour chaque annonce vue lors d'une collecte.
- Détection des changements de titre, URL, résumé et date de publication à empreinte d'annonce constante.
- Conservation des instantanés précédents, empreintes de contenu et indicateur de changement.
- Exposition des annonces modifiées et de leur compteur de changements dans le rapport JSON.
- Migration SQLite compatible avec les bases v0.17/v0.18 existantes.
- Les annonces restent `A_VERIFIER`; une modification ne constitue pas une preuve d'activité, d'embauche ou de visa.
- Aucun flux n'est activé et aucune collecte réseau réelle n'est revendiquée.

# Journal des versions

## 0.16.0 — 26 novembre 2026
- Enregistrement d'un endpoint RSS du Ministère du Travail italien découvert via le lien RSS du pied de page officiel.
- L'URL est conservée comme candidate dans le registre documentaire; la collecte reste désactivée.
- Vérification via la consultation web : le serveur annonce `application/rss+xml`, mais le contenu n'a pas été inspecté par cet outil.
- Test du connecteur local : échec avant HTTP car la résolution DNS sortante n'est pas disponible dans l'environnement.
- Aucun flux homologué, aucune collecte planifiée et aucune preuve métier créée.
- Ajout d'un test garantissant que le candidat reste enregistré sans activer la collecte.


## 0.15.0 — 26 novembre 2026
- Ajout d'un connecteur RSS/Atom qui orchestre le collecteur HTTPS durci et le parseur existant.
- Prise en charge explicite des types MIME `application/rss+xml` et `application/atom+xml`.
- Vérification HTTPS, port 443 et hôtes autorisés avant tout accès réseau.
- Ajout de `kamou-feed-check` pour tester manuellement un flux et exporter un rapport JSON atomique.
- Les éléments restent `A_VERIFIER`; aucune preuve de recrutement international ou de permis/visa n'est inférée.
- Le flux candidat du Ministère du Travail n'est pas homologué : résolution DNS indisponible depuis l'environnement et contenu non inspecté. Aucun flux n'est activé.
- Tests du connecteur, des MIME RSS/Atom, des échecs réseau et des contrôles de sécurité.


## 0.14.0 — 26 novembre 2026
- Ajout d'un registre documentaire structuré des six sources institutionnelles italiennes.
- Validation des domaines officiels, des références HTTPS, des identifiants uniques et des dates de contrôle.
- Séparation explicite entre validation documentaire et activation réseau; aucune source ni aucun flux n'est activé.
- Export JSON atomique via `kamou-sources`.
- Les sources ne peuvent pas prouver les affirmations qui ne relèvent pas de leur compétence.
- Tests dédiés au registre, à ses garde-fous et à l'export.

## 0.12.0 — 26 novembre 2026
- Ajout d'un tableau de bord HTML local et statique pour le suivi des candidatures.
- Affichage des compteurs par statut, des relances échues et de l'historique.
- Échappement des données affichées, politique CSP restrictive et aucune ressource externe.
- Ajout de la commande `kamou-dashboard` pour générer le fichier local.
- Tests dédiés au rendu vide, aux relances, à l'échappement et à l'écriture du rapport.
- Le tableau de bord n'est ni hébergé ni synchronisé; aucune action externe n'est déclenchée.


## 0.11.0 — 26 novembre 2026
- Ajout du registre local des candidatures avec statuts, événements horodatés et notes.
- Détection des doublons par offre et identifiant, sans supprimer l'historique.
- Suivi des dates d'envoi et des relances échues; exclusion des dossiers terminés.
- Écriture JSON atomique, format versionné et refus des registres corrompus.
- Aucun e-mail, contact externe ou envoi de candidature n'est exécuté.


## 0.7.0
- Ajout d'un modèle de dossier d'entreprise structuré autour des huit affirmations indépendantes.
- Ajout de validations de cohérence et d'un export JSON versionné.
- Le dossier refuse les domaines mal formés et toute preuve du rapport absente du dossier source.
- Ajout de tests dédiés à la séparation des statuts, à la sérialisation et aux entrées invalides.
- Aucun accès réseau ni aucune activation de source réelle n'est ajouté.


## 0.6.0
- Ajout d’un journal append-only des collectes avec horodatage UTC, source, URL, statut HTTP, type MIME, IP épinglée et empreinte SHA-256 du contenu reçu.
- Ajout d’une chaîne de hachage permettant de détecter les modifications, suppressions et réordonnancements du journal.
- Séparation explicite entre une trace technique de collecte et une preuve métier : le journal ne confirme aucune des huit affirmations.
- Tests dédiés à la provenance, à la validation des domaines et à la détection des altérations.


## 0.5.0
- Remplacement du client HTTP qui pouvait refaire une résolution DNS par un transport HTTPS épinglé sur l'IP publique validée.
- Conservation de la validation TLS avec le nom d'hôte original.
- Rejet des réponses DNS mixtes public/privé et limitation au port 443.
- Tests supplémentaires sur l'IP réellement utilisée, le nom TLS, les redirections et le nombre de résolutions DNS.
- Le catalogue italien reste documentaire ; aucune source réseau réelle n'est activée.

## 0.4.0
- Ajout du catalogue documentaire de six sources institutionnelles italiennes.
- Séparation explicite entre affirmations qu'une source peut étayer et affirmations qu'elle ne peut pas prouver.

## 0.3.0
- Ajout du collecteur HTTP borné, du registre explicite des sources et des tests associés.

## 0.8.0 — 26 novembre 2026

- Ajout des profils d'accès documentés pour les six sources italiennes.
- Signalement du `codice fiscale` comme prérequis mentionné par Lavoro per Te pour répondre aux offres.
- Ajout du modèle d'annonce, de la normalisation d'URL, de la détection des doublons et du statut d'expiration prudent.
- Une annonce sans date d'expiration reste `UNKNOWN`.
- Tentative de collecte réelle non concluante car la résolution DNS sortante n'était pas disponible dans l'environnement de développement; aucune collecte réussie n'est revendiquée.
- `DEFAULT_SOURCES` reste vide et aucune automatisation réseau n'est activée.
- Tests : 63 réussis.


## 0.9.0 — 26 novembre 2026
- Ajout d'un moteur de matching professionnel explicable entre profil et offre.
- Pondérations documentées : métier 35 %, compétences 35 %, expérience 20 %, langues 10 %.
- Affichage des compétences, langues et exigences d'expérience manquantes.
- Séparation stricte du score professionnel et des preuves d'acceptation hors UE / permis-visa.
- Profil initial Bakary Camara, 17 ans déclarés, maçon coffreur-ferrailleur, Sénégal.
- Aucun envoi de candidature, aucune collecte réseau supplémentaire et aucun déploiement.

## 0.10.0 — 26 novembre 2026
- Ajout du classement prudent des offres à partir du matching professionnel et des états de preuve séparés.
- Une offre n'est prioritaire que si l'employeur, l'annonce, l'acceptation hors UE et l'aide permis/visa sont tous confirmés, avec une forte correspondance et une date d'expiration future connue.
- Distinction des offres à confirmer, partielles, faibles, non adaptées et expirées.
- Les dates d'expiration inconnues ne sont pas assimilées à une offre active.
- Aucun scraping, envoi de candidature, contact employeur ou déploiement n'est activé.
- Tests : 81 réussis.

## 0.13.0
- Ajout d'un parseur hors ligne RSS 2.0 / Atom 1.0.
- Filtrage des liens HTTPS par liste d'hôtes autorisés et déduplication stable.
- Rejet des DTD/ENTITY, XML invalide et flux dépassant 2 Mo.
- Les entrées importées restent explicitement `A_VERIFIER`; aucune preuve de visa ou de recrutement international n'est inférée.

## 0.17.0 — Persistance et déduplication des collectes

- Ajout d'un stockage SQLite transactionnel pour les tentatives RSS/Atom et les éléments collectés.
- Déduplication durable par source et empreinte, avec mise à jour de `last_seen_at`.
- Conservation explicite des échecs réseau et des statuts `A_VERIFIER`.
- Export JSON atomique et commande `kamou-collection-report`.
- Aucun connecteur n'est activé automatiquement; cette version ne prétend pas avoir effectué de collecte réseau réelle.


## 0.18.0 — Planification et santé des collectes

- Ajout d'un planificateur à cycle unique, appelable par un ordonnanceur externe (cron/systemd), sans daemon caché.
- Priorisation déterministe des sources et limitation du nombre de collectes par cycle.
- Relances exponentielles bornées, plafond d'échecs consécutifs et état persistant SQLite.
- Tableau de santé par source : tentatives, échecs, dernier succès, prochaine échéance et erreurs.
- Les sources désactivées ou dont le flux sort de la liste d'hôtes autorisés sont ignorées.
- Le catalogue italien fourni reste désactivé : le CLI ne déclenche donc aucune requête réseau pour ces sources.
- Les éléments collectés restent `A_VERIFIER`; aucune preuve d'embauche, d'acceptation hors UE ou de visa n'est inférée.
- Ajout de `kamou-verify-company` : génération hors ligne d'un dossier JSON à partir de preuves fournies, avec validation des champs et écriture atomique du rapport.

## 0.21.0 - 2026-11-26
- Ajout d'une sonde HTTPS explicite pour une référence officielle italienne du registre documentaire.
- Allowlist limitée au domaine officiel exact; aucune redirection suivie par SafeFetcher.
- Journalisation append-only avec chaîne SHA-256 de provenance, y compris les échecs techniques.
- Nouvelle commande `kamou-official-probe`; aucune requête réseau sans option `--live` et identifiant de source explicite.
- Une capture technique reste distincte d'une preuve métier et ne confirme aucune affirmation sur un employeur, une offre ou un visa.

## 0.22.0 — Import contrôlé des annonces
- Ajout d'un import hors ligne JSON, JSONL et CSV pour les annonces exportées depuis les portails du catalogue italien.
- Vérification stricte du schéma, de l'identifiant de source et de l'appartenance de chaque URL au domaine autorisé.
- Contrôle des dates ISO 8601 avec fuseau horaire obligatoire; les dates inconnues restent inconnues.
- Détection des doublons par URL canonique ou identité employeur/intitulé/lieu.
- Rapport JSON atomique avec lignes rejetées et statut explicite `A_VERIFIER`.
- Nouvelle commande `kamou-import-offers`; aucune requête réseau et aucune qualification automatique du recrutement hors UE ou du visa.


## 0.23.0 — Dossiers employeurs reliés aux annonces
- Ajout de `kamou-build-dossiers` pour générer un dossier par employeur à partir d'un import accepté.
- Regroupement déterministe des noms d'employeurs (espaces et casse normalisés), avec identifiants stables.
- Conservation de toutes les annonces rattachées à chaque dossier, avec URL canonique, dates et statut de validité connu/inconnu.
- Aucun domaine de portail d'emploi n'est assimilé au domaine officiel de l'employeur.
- Sans preuves dédiées, les neuf affirmations restent `INCONNU`; aucune conclusion sur l'existence légale, le recrutement hors UE ou le permis/visa n'est inventée.
- Génération hors ligne uniquement; aucun scraping ni contact employeur.


## 0.24.0 — Rattachement contrôlé des preuves aux dossiers employeurs
- Ajout de `attach_company_evidence` pour rattacher un lot de preuves à un `dossier_id` existant.
- Contrôle obligatoire de correspondance du nom normalisé de l'entreprise et rejet des identifiants inconnus ou des lots dupliqués.
- Recalcul des neuf évaluations avec le moteur central, en conservant les règles de fraîcheur, de source admissible et de domaine officiel.
- Extension de `kamou-build-dossiers` avec `--evidence` pour importer un JSON de preuves qualifiées hors ligne.
- Les pièces ne sont pas authentifiées automatiquement; les affirmations non étayées restent inconnues ou à confirmer. Aucun accès réseau ni contact externe n'est ajouté.


## 0.25.0 — Validation humaine et traçabilité des domaines employeurs
- Un domaine saisi comme candidat n'est plus transmis au moteur comme domaine officiel par défaut.
- Promotion en `official_domain` uniquement avec `domain_validation.status=human_validated` et une trace d'audit : URL HTTPS de contrôle, identité du vérificateur, justification et horodatage avec fuseau.
- Conservation explicite des domaines candidats non validés, sans leur permettre de confirmer des preuves employeur.
- Validation stricte du format du nom d'hôte et des métadonnées de revue.
- Ajout de tests empêchant qu'un domaine candidat ou une validation incomplète confirme le recrutement hors UE.
- La validation humaine reste une attestation traçable, pas une authentification automatique; aucun accès réseau ni contrôle externe n'est prétendu.

## 0.26.0 — Audit de provenance des annonces
- Ajout d'un audit des hôtes de publication pour chaque annonce rattachée à un dossier.
- Distinction entre même domaine de référence validé, domaine externe et origine non vérifiée.
- Le rapport conserve les hôtes distincts et les compteurs par catégorie.
- L'audit ne déduit jamais la propriété d'un site et ne transforme pas une annonce tierce en preuve de recrutement international.
- Intégration automatique de l'audit à la commande `kamou-build-dossiers`.


## 0.27.0 — Détection prudente des variantes d'identité employeur
- Ajout d'une normalisation des noms (accents, ponctuation, espaces et formes juridiques italiennes courantes).
- Comparaison déterministe des noms et proposition de rapprochements uniquement au-delà d'un seuil conservateur ou après normalisation exacte.
- Ajout de `identity_match_review` au rapport des dossiers, avec score, justification et identifiants des deux dossiers.
- Aucune fusion automatique : les homonymies et variantes doivent être contrôlées avec des identifiants légaux et des adresses avant regroupement.
- Les dossiers initiaux et leurs annonces restent distincts; aucun rapprochement ne vaut preuve d'identité juridique.


## 0.28.0 — Comparaison des profils d'identité légale
- Ajout d'une comparaison facultative des numéros d'immatriculation, identifiants TVA, pays, adresses et domaines de référence.
- Les identifiants légaux identiques sont signalés pour contrôle auprès d'un registre officiel; les identifiants contradictoires empêchent de conclure à une identité commune.
- Une adresse ou un domaine commun ne constitue jamais une preuve d'identité juridique.
- Ajout de `identity_profile_review` aux rapports de dossiers; aucune fusion automatique et aucune donnée légale ne sont inventées.


## 0.29.0 — Priorisation des employeurs pour une candidature depuis le Sénégal
- Ajout d’un évaluateur distinct des offres, centré sur les preuves nécessaires pour contacter un employeur BTP depuis le Sénégal.
- Huit dimensions évaluées séparément : existence légale, activité BTP, annonce, contact employeur, recrutement hors UE, candidature depuis le Sénégal, voie d’autorisation de travail et accompagnement permis/visa.
- Score de complétude pondéré et score professionnel affichés séparément; score combiné indicatif, sans valeur de probabilité d’embauche.
- Une inconnue ne rapporte aucun point et reste à confirmer; une affirmation critique explicitement infirmée bloque la piste.
- Le statut CONFIRMEE exige toutes les dimensions confirmées et une correspondance professionnelle d’au moins 80/100. Aucun réseau, scraping ou contact employeur n’est déclenché.


## 0.30.0 — File de qualification manuelle des annonces collectées
- Ajout de `kamou-feed-review` pour exporter les annonces SQLite dans une file de revue exploitable.
- Les champs employeur, lieu et domaine employeur restent vides lorsqu'ils ne sont pas explicitement fournis par le flux; aucune déduction depuis le titre ou le portail.
- Conservation de l'URL, du résumé, de la date de publication, de l'historique d'observation et du statut `A_VERIFIER`.
- Export JSON atomique, limite de volume et instructions de qualification manuelle.
- Aucun réseau, scraping, envoi de candidature ou statut positif automatique.

## 0.31.0 — Qualification traçable des annonces avant recherche employeur
- Ajout de `kamou-qualify-review` pour traiter une file de revue manuellement complétée.
- Une annonce n'est marquée `PRETE_RECHERCHE_EMPLOYEUR` que si employeur, lieu, source HTTPS, vérificateur et date de revue horodatée sont présents.
- Les rejets exigent un motif; les dossiers incomplets restent `A_COMPLETER`.
- Le domaine employeur candidat reste distinct du domaine officiel; les affirmations sur le recrutement hors UE, les candidats sénégalais, le permis et le visa restent `UNKNOWN`.
- Le statut signifie uniquement que les informations minimales sont réunies pour lancer une recherche approfondie sur l'employeur; il ne confirme pas son identité ni son recrutement international.
- Ajout de tests sur les métadonnées de revue, les URL HTTPS, les rejets et la conservation des inconnues.


## 0.32.0 — File de recherche documentaire des employeurs
- Ajout de `kamou-employer-research`, qui transforme les annonces `PRETE_RECHERCHE_EMPLOYEUR` en une file structurée par nom d'employeur normalisé.
- Seules les annonces ayant franchi la revue humaine précédente sont incluses; les annonces `A_COMPLETER` ou rejetées sont exclues.
- Conservation des URL d'annonce, pages employeur, hôtes, traces de revue et domaines candidats.
- Le domaine officiel reste nul; les candidats ne sont jamais promus automatiquement et les rapprochements de noms ne confirment aucune identité juridique.
- Huit affirmations indépendantes restent `UNKNOWN`; la file contient les tâches nécessaires pour la recherche documentaire et la vérification des démarches depuis le Sénégal.
- Traitement hors ligne uniquement : aucun scraping, aucune requête réseau et aucun contact employeur.


## 0.34.0 — Fiches structurées de recherche employeur
- Ajout de `kamou-company-cards` pour générer une fiche JSON versionnée par employeur depuis la file documentaire v0.33.
- Séparation des identifiants légaux à collecter, domaines candidats/officiel, annonces, preuves par affirmation, contacts sourcés et réponses employeur sur recrutement hors UE, candidat du Sénégal et accompagnement permis/visa.
- Calcul explicite des lacunes et reprise des actions prioritaires du plan documentaire.
- Validation du schéma, des neuf affirmations, des identifiants uniques et interdiction de renseigner un domaine officiel sans statut confirmé.
- Génération hors ligne uniquement : aucun registre consulté, aucune donnée légale ou coordonnée inventée, aucun contact envoyé.

## 0.35.0 — Socle Android et API (2026-12-01)
- Ajout d'un client Android natif (Kotlin) pour consulter les opportunités via une API HTTPS.
- Ajout d'une synchronisation Android en arrière-plan via WorkManager (période minimale demandée : 15 minutes, horaire exact contrôlé par Android).
- Ajout de notifications locales lors de la détection de nouvelles identifiants après la synchronisation initiale.
- Ajout d'une API FastAPI en lecture seule pour exposer les éléments de la base SQLite sans inventer employeur, pays ou confirmation.
- Ajout d'un Dockerfile et d'un workflow GitHub Actions pour compiler un APK debug.
- Limites : backend non hébergé, sources de collecte toujours non homologuées/activées, notifications push instantanées non configurées, APK non compilé dans cet environnement faute d'Android SDK/Gradle.


## Android 0.61.0 — harmonisation noir profond et or (2026-12-14)
- Harmonisation des ressources système Android avec le fond noir profond (#07090D), l'or métallique (#D4AF37) et le texte ivoire (#F4F1E8).
- Mise à jour du fond de l'icône de lancement, de l'accent natif, du fond de fenêtre et des barres système.
- Version Android portée à 0.61.0 (versionCode 61).
- Contrôle préalable 0.60.0 : tests unitaires, compilation debug, validation de l'API et smoke test sur émulateur réussis. La version 0.61.0 doit repasser ces contrôles avant livraison.
