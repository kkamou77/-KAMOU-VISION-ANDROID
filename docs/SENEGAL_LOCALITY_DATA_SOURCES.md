# Référentiel territorial et localités du Sénégal — sources et règles d'intégration

Dernière vérification documentaire : 22 décembre 2026.

## Sources identifiées

### 1. ANSD — Répertoire des localités issu du RGPH-5 (2023)

- Publication : https://www.ansd.sn/mademba/repertoire-des-localites-issu-du-rgph-5-2023
- Bases de données ANSD : https://www.ansd.sn/bases-de-donnees
- Le répertoire du RGPH-5 permet de rechercher des quartiers et villages et annonce des exports en formats ouverts (notamment JSON et CSV) sur l'outil de consultation. L'export est présenté comme celui des résultats de recherche; ne pas présumer qu'un export depuis une page paginée représente automatiquement l'intégralité des 25 224 localités.
- La page de recensement indique 25 224 localités recensées en 2023.
- Les champs visibles du système de codification comprennent région, département, commune/arrondissement/ville, commune, quartier/village/hameau et des données démographiques.
- La cellule de gestion des partenariats ANSD précise que l'accès au répertoire détaillé et aux données géospatiales est défini selon les informations sollicitées et les charges de traitement : ne pas présumer que tous les fichiers ou coordonnées sont librement redistribuables.

### 2. ONDDL / ADL — Répertoire administratif territorial (2024)

- Portail : https://onddl.sn/decentralisation/
- Répertoire des collectivités : https://onddl.sn/repertoire-collectivites/
- Catalogue des données : https://onddl.sn/donnees/
- Le portail présente le référentiel territorial 2024 : 14 régions, 553 communes et 5 villes. La page distingue 43 départements dans la rubrique des collectivités territoriales, mais affiche aussi 46 départements dans le repère des circonscriptions administratives. Pour le schéma de données, conserver séparément les notions de département (circonscription administrative) et de collectivité territoriale; vérifier le fichier JSON original avant de fixer le nombre définitif.
- Le répertoire public des collectivités affiche 601 entrées, cohérentes avec les 553 communes + 43 départements collectivités + 5 villes présentés dans sa rubrique, tandis que le même portail distingue 46 départements administratifs. Ne pas mélanger ces catégories.
- Le catalogue mentionne un « Répertoire administratif ONDDL (2024) » au format JSON (184 Ko) et un fichier de correspondances administratives (2024) au format JSON (440 Ko).
- Le portail de gouvernance de proximité présente séparément 14 249 villages répertoriés par DAGAT / PNDL et 25 224 localités recensées par l'ANSD en 2023. Ce ne sont pas des jeux de données interchangeables.
- La page « Gouvernance de proximité » annonce un répertoire officiel de 14 249 villages (DAGAT / PNDL), dans un fichier source de 1,3 Mo, et propose un téléchargement DOCX depuis l'action `https://onddl.sn/wp-admin/admin-post.php?action=cartoia_data_download&id=builtin_villages`. Le catalogue ONDDL référence aussi un classeur XLSX du même répertoire. Le lien de téléchargement a été confirmé sur la page officielle, mais la récupération binaire a échoué depuis l'environnement de travail (échec d'accès réseau) : aucun fichier n'est encore présent ni contrôlé dans le dépôt. Source de la page et du catalogue : `https://onddl.sn/decentralisation/gouvernance-proximite/` et `https://onddl.sn/donnees/`.
- La page « Décentralisation » annonce le fichier JSON du répertoire administratif ONDDL 2024 (184 Ko), mais le lien de téléchargement direct du JSON n'est pas encore extrait. Le portail propose également un JSON de correspondances administratives (440 Ko).

### 3. Jeu dérivé publié par 221 / ORV Labs — piste de travail, non source officielle directe

- Page du jeu : https://221.orvlabs.com/donnees/geographie
- Fichiers annoncés : `localites.csv` (1,8 Mo), `localites.json` (4,7 Mo), XLSX et Parquet; le jeu annonce 25 241 localités et 25 975 lignes au total (entités territoriales hiérarchiques comprises).
- Le portail attribue le contenu à « ANSD, répertoire des localités RGPH-5 2023, via 221 », indique une licence CC BY 4.0 et demande l'attribution « ANSD, RGPH-5 2023, via 221 ».
- Le mainteneur déclaré est l'équipe 221. Ce n'est donc pas un fichier publié directement par l'ANSD. L'écart entre les 25 241 localités annoncées par 221 et les 25 224 annoncées par l'ANSD doit être expliqué avant import.
- Le portail précise que les centroïdes et contours proviennent d'OCHA / HDX et ne sont pas officiels. Ne pas utiliser ces coordonnées comme coordonnées officielles ANSD, ni comme position exacte d'un village ou quartier.
- Le jeu indique que 70,1 % des cellules sont renseignées. Les lignes et champs incomplets doivent être analysés avant usage.
- Tentative de téléchargement de `localites.csv` depuis l'environnement de développement le 22 décembre 2026 : échec d'accès réseau. Le fichier n'a donc pas été inspecté, validé ni intégré.
- Statut : **source candidate à auditer**, pas référentiel adopté. Si le fichier est récupéré, comparer les noms et rattachements à la source ANSD/ONDDL, expliquer les écarts, conserver la provenance et appliquer l'attribution CC BY 4.0. Écarter ou isoler les coordonnées OCHA.

### 4. Limites de la cartographie

Le portail ONDDL affiche une couche cartographique de 545 communes, alors que son répertoire administratif 2024 annonce 553 communes. Une couche de contours cartographiques n'est donc pas une liste juridique complète. Ne pas prendre les 545 géométries pour le référentiel de recherche des collectivités. Le répertoire web affiche 601 entrées; les nombres de collectivités, circonscriptions administratives et entités cartographiques sont des périmètres différents.

## Décision technique pour KAMOU VISION

1. Utiliser le répertoire administratif ONDDL / ADL 2024 comme base des rattachements administratifs (région, département, commune/ville), après récupération et validation du JSON original et de ses conditions de réutilisation.
2. Utiliser le répertoire ANSD RGPH-5 2023 comme source distincte pour les quartiers, villages et autres localités, après vérification des conditions d'accès et de redistribution. Si le fichier complet n'est pas librement réutilisable, obtenir l'autorisation ou utiliser le service public de recherche/export selon ses conditions.
3. Conserver la provenance, le millésime, le code source et le libellé original de chaque entrée.
4. Normaliser les accents et les variantes uniquement pour la recherche. Ne jamais écraser le libellé original.
5. Prévoir les types REGION, DEPARTMENT, COMMUNE, CITY, VILLAGE, NEIGHBORHOOD et LOCALITY et distinguer les communes des villes.
6. Ne pas intégrer la population dans l'interface de recherche d'emploi : elle n'est pas nécessaire à cette fonction.
7. Les coordonnées GPS ne seront ajoutées qu'avec une source autorisée et une précision documentée. La géolocalisation du travailleur reste facultative et ne doit pas être utilisée pour le suivre en arrière-plan.
8. Avant de déclarer la couverture exhaustive, contrôler le nombre d'entrées, les doublons, les rattachements manquants, les régions absentes et les écarts entre millésimes.

## État d'intégration

- Les 14 régions sont présentes dans le socle et dans l'API.
- Le code de recherche des annonces employeurs accepte la région et la ville saisie librement.
- Le référentiel complet des communes, villes, quartiers et villages n'est pas encore importé dans l'application.
- Aucun nombre d'entrées locales ne doit être présenté comme une couverture complète tant que les fichiers sources n'ont pas été récupérés, validés et intégrés.


## 5. Ville de Dakar — portail municipal officiel

- Portail : https://mairiedakar.sn/
- Publications / actualités : https://mairiedakar.sn/publications/actualites
- Références de programmes : https://mairiedakar.sn/certificats-professionnels ; https://mairiedakar.sn/cepem
- Le portail publie des informations municipales datées et des appels locaux. Exemple observé : IncubaSport, appel à candidatures de la Ville de Dakar via le FODEM, ouvert aux jeunes et porteurs de projets de Dakar (publication du 31 août 2026). La page CPS décrit une campagne de candidature du 13 au 19 juillet 2026 et la réserve aux jeunes résidant à Dakar; cette campagne est indiquée comme clôturée. Ces pages illustrent pourquoi les annonces municipales doivent conserver leur période, leurs critères territoriaux et leur statut.
- La page Actualités est lisible dans l'index public. Aucun flux RSS, endpoint API ou autorisation de collecte automatisée n'a été confirmé à la date du 26 décembre 2026. Les chemins RSS, sitemap et WordPress API sont seulement des points d'entrée candidats à tester par le diagnostic CI; un code HTTP réussi ne suffira pas à lui seul à autoriser une collecte.
- Statut dans le registre : `sn_dakar_city_municipality`, source officielle documentée, **collecte désactivée** jusqu'à validation du point d'accès, des règles de consultation et de la qualité du parsing.
- Règle d'affichage KAMOU VISION : distinguer `PROGRAMME_MUNICIPAL`, `FORMATION`, `APPEL_A_CANDIDATURES`, `EVENEMENT_LOCAL` et `INFORMATION`; ne pas transformer une actualité municipale en offre d'emploi. Extraire explicitement commune/ville, public visé, période de dépôt, coût, pièces, formulaire officiel et date de vérification. Si la période est échue, afficher « Clôturé » et ne pas envoyer une alerte de candidature active.
- Pour un ciblage local, une publication de la Ville de Dakar peut être proposée aux personnes dont la résidence correspond au territoire et aux conditions déclarées par le programme. Ne pas déduire l'éligibilité personnelle à partir de la seule ville de résidence.


### FODEM — Fonds de Développement et de Solidarité Municipal

- Site officiel : https://fodem.sn/
- Page de financement : https://fodem.sn/demande-de-financement/
- Actualités IncubaSport : https://fodem.sn/incubasport/actualites/
- FODEM se présente comme un organisme municipal de la Ville de Dakar au service des jeunes et des femmes entrepreneurs. Ses pages présentent des programmes de formation, d'accompagnement, de formalisation et de financement.
- La page de demande de financement indique, entre autres, une condition de domiciliation dans l'une des 19 communes de Dakar, un projet économique identifié et un accompagnement FODEM. Les montants affichés (entrepreneur individuel : 200 000 à 2 500 000 FCFA; GIE : 200 000 à 5 000 000 FCFA) doivent être présentés comme des plafonds de dispositif et non comme un financement garanti.
- La page de clôture IncubaSport confirme que l'appel 2026 a fermé le 15 septembre 2026; il ne doit pas être affiché comme candidature ouverte.
- Registre : `sn_fodem_dakar`, source municipale active en mode recherche/référence uniquement; aucune utilisation pour entraînement ou génération IA.


### Diagnostic technique CI — 26 décembre 2026

- Le portail `mairiedakar.sn` répond en HTTP 200 mais le collecteur sécurisé ne reçoit que le texte de titre « Dakar Mairie » (12 caractères) pour Actualités, `/feed/`, `/rss.xml`, les sitemaps, `/wp-json` et `/robots.txt`. Il reste une référence officielle consultable via l'index public, mais il n'est pas exploitable par le collecteur direct actuel.
- Le site `fodem.sn` est directement lisible par le collecteur sécurisé : page d'accueil, page de financement et page de clôture IncubaSport. `/feed/` répond en RSS 2.0 (`application/rss+xml`) avec 10 éléments parseables; `/robots.txt` a été lu et ses directives `Content-Signal` vérifiées. La source est active pour recherche et affichage de référence seulement.


### Décision d'activation FODEM — 26 décembre 2026

- Le test réseau CI a confirmé `https://fodem.sn/feed/` en RSS 2.0, avec 10 éléments et 10 éléments parseables.
- `robots.txt` donne `Content-Signal: search=yes,ai-train=no,use=reference`, `User-agent: *` avec `Allow: /`, et limite le blocage global au répertoire `/wp-admin/` (les robots IA nommés sont explicitement bloqués).
- Décision technique : activer la collecte RSS FODEM uniquement pour recherche et affichage de référence, avec titre/date/description/lien et attribution à la source. Aucun contenu FODEM ne doit être envoyé à un prompt LLM, utilisé pour entraîner un modèle ou paraphrasé de manière générative. Le filtrage et le classement de KAMOU VISION restent déterministes.
- La page IncubaSport consultée par le probe affiche explicitement « candidatures closes » et une clôture au 15 septembre 2026 : cet appel ne doit pas être présenté comme ouvert.
- Le portail `mairiedakar.sn` reste désactivé : le collecteur ne reçoit que « Dakar Mairie » (12 caractères) pour ses pages candidates.


### Ciblage territorial FODEM — les 19 communes de la Ville de Dakar

La page officielle FODEM énumère le périmètre des 19 communes couvertes : Dakar-Plateau, Médina, Gueule Tapée-Fass-Colobane, Fann-Point E-Amitié, Grand Dakar, Biscuiterie, HLM, Hann Bel-Air, Sicap-Liberté, Dieuppeul-Derklé, Grand-Yoff, Patte d'Oie, Parcelles Assainies, Cambérène, Yoff, Ngor, Ouakam, Mermoz-Sacré-Cœur et Gorée. La page Géographie de la Ville de Dakar confirme les 19 communes réparties dans quatre arrondissements.

Règle de ciblage Android : les annonces FODEM ne doivent pas être envoyées à toute la région administrative de Dakar. Elles correspondent à l'une des 19 communes listées, ou à une résidence dont la ville est explicitement « Dakar » sans commune plus précise. Si une commune est renseignée et ne fait pas partie des 19, le ciblage est refusé, même si la région est Dakar.


### Fréquence de collecte et notification

- Les quatre sources publiques actives (EURES, IRCC Canada FR, JobSearch Suède et FODEM Dakar) sont configurées pour une collecte horaire. FODEM reçoit la priorité 20; les autres sources actives la priorité 60.
- Le workflow planifié s'exécute une fois par heure et respecte les intervalles de chaque source; les sondes diagnostiques des sources candidates ne tournent pas lors du cycle planifié.
- L'application Android synchronise périodiquement avec WorkManager. Cela donne des mises à jour régulières, mais ne constitue pas une notification instantanée garantie; Firebase Cloud Messaging n'est pas encore configuré.


### Publication des métadonnées dans les deux API

Le même module déterministe `kamou_vision.publication_metadata` est utilisé par l'API dynamique et par l'export JSON statique Android. Les éléments FODEM gardent ainsi le même type `PROGRAMME_MUNICIPAL`, la localisation Sénégal/Dakar, le lien de source et le statut `CLOTURE` si le texte annonce explicitement la fermeture d'un appel. Cette cohérence évite qu'un programme soit correctement ciblé dans l'API serveur mais perdu dans le flux statique utilisé par l'application.
