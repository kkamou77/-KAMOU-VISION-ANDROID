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

### 1 bis. ANSD — outil officiel de consultation du Répertoire des localités

- Fiche officielle ANSD : https://www.ansd.sn/node/15936
- L'ANSD décrit explicitement un outil de recherche sémantique sur les communes, quartiers et villages du Sénégal, avec données de population, concessions et ménages et export possible en JSON et CSV.
- Cette source est prioritaire pour identifier les localités, car l'outil est présenté par l'ANSD elle-même. Le lien externe exact de l'application et le mécanisme d'export complet ne sont pas encore récupérés depuis l'environnement de développement; la page ANSD n'est pas accessible au téléchargement depuis cet environnement le 23 décembre 2026 (échec DNS). Aucun endpoint API n'est donc supposé ni codé.
- L'export doit être testé avec plusieurs régions et avec pagination/limites connues avant d'affirmer qu'il contient l'ensemble du répertoire. Les formats JSON/CSV sont annoncés, mais l'exhaustivité, les champs d'identification et les conditions de redistribution doivent être vérifiés dans l'outil.

### 2. ONDDL / ADL — Répertoire administratif territorial (2024)

- Portail : https://onddl.sn/decentralisation/
- Répertoire des collectivités : https://onddl.sn/repertoire-collectivites/
- Catalogue des données : https://onddl.sn/donnees/
- Le portail présente le référentiel territorial 2024 : 14 régions, 553 communes et 5 villes. La page distingue 43 départements dans la rubrique des collectivités territoriales, mais affiche aussi 46 départements dans le repère des circonscriptions administratives. Pour le schéma de données, conserver séparément les notions de département (circonscription administrative) et de collectivité territoriale; vérifier le fichier JSON original avant de fixer le nombre définitif.
- Le répertoire public des collectivités affiche 601 entrées, cohérentes avec les 553 communes + 43 départements collectivités + 5 villes présentés dans sa rubrique, tandis que le même portail distingue 46 départements administratifs. Ne pas mélanger ces catégories.
- Le catalogue mentionne un « Répertoire administratif ONDDL (2024) » au format JSON (184 Ko) et un fichier de correspondances administratives (2024) au format JSON (440 Ko).
- Le portail de gouvernance de proximité présente séparément 14 249 villages répertoriés par DAGAT / PNDL et 25 224 localités recensées par l'ANSD en 2023. Ce ne sont pas des jeux de données interchangeables.
- La page ONDDL « Démographie du Sénégal » expose également une table « Quartiers, villages et hameaux » annoncée à 25 224 lignes, avec les colonnes localité, commune, département, concessions, ménages, hommes, femmes et population. Elle propose une recherche et un export Excel. La page affiche comme source « ANSD · Recensement 2023 · Fichier transmis à l’ONDDL » et précise que les rattachements « COM ARRT/VILLE » sont conservés dans le fichier source. Lien public de téléchargement associé à cette page : `https://onddl.sn/wp-admin/admin-post.php?action=cartoia_data_download&id=stat_ansd_recensement_2023`. La récupération binaire depuis l’environnement de travail a échoué le 23 décembre 2026 : le fichier n’a donc pas encore été inspecté. Source de consultation : `https://onddl.sn/demographie-senegal/`.
- La page « Gouvernance de proximité » annonce un répertoire officiel de 14 249 villages (DAGAT / PNDL), dans un fichier source de 1,3 Mo, et propose un téléchargement DOCX depuis l'action `https://onddl.sn/wp-admin/admin-post.php?action=cartoia_data_download&id=builtin_villages`. Le catalogue ONDDL référence aussi un classeur XLSX du même répertoire. Le lien de téléchargement a été confirmé sur la page officielle, mais la récupération binaire a échoué depuis l'environnement de travail (échec d'accès réseau) : aucun fichier n'est encore présent ni contrôlé dans le dépôt. Source de la page et du catalogue : `https://onddl.sn/decentralisation/gouvernance-proximite/` et `https://onddl.sn/donnees/`.
- La page « Décentralisation » annonce le fichier JSON du répertoire administratif ONDDL 2024 (184 Ko), mais le lien de téléchargement direct du JSON n'est pas encore extrait. Le portail propose également un JSON de correspondances administratives (440 Ko).

### 3. Jeu dérivé publié par 221 / ORV Labs — piste de travail, non source officielle directe

- Page du jeu : https://221.orvlabs.com/donnees/geographie
- Fichiers annoncés : `localites.csv` (1,8 Mo), `localites.json` (4,7 Mo), XLSX et Parquet; le jeu annonce 25 241 localités et 25 975 lignes au total (entités territoriales hiérarchiques comprises).
- Le portail attribue le contenu à « ANSD, répertoire des localités RGPH-5 2023, via 221 », indique une licence CC BY 4.0 et demande l'attribution « ANSD, RGPH-5 2023, via 221 ».
- Le mainteneur déclaré est l'équipe 221. Ce n'est donc pas un fichier publié directement par l'ANSD. L'écart entre les 25 241 localités annoncées par 221 et les 25 224 annoncées par l'ANSD doit être expliqué avant import.
- Le portail précise que les centroïdes et contours proviennent d'OCHA / HDX et ne sont pas officiels. Ne pas utiliser ces coordonnées comme coordonnées officielles ANSD, ni comme position exacte d'un village ou quartier.
- Le jeu indique que 70,1 % des cellules sont renseignées. Les lignes et champs incomplets doivent être analysés avant usage.
- Lien direct annoncé pour le fichier JSON complet : `https://221.orvlabs.com/donnees/geographie/localites.json` (4,7 Mo). La page confirme aussi les exports CSV/XLSX/Parquet et la base SQLite. Le lien direct JSON répond actuellement par une erreur d'accès depuis l'outil de consultation et le téléchargement depuis l'environnement de développement a échoué; présence et contenu du fichier non vérifiés localement.
- La documentation officielle de l'API associée (`https://221.orvlabs.com/documentation/api/geographie`) documente `GET /v1/geographie` avec pagination (`page`, `per_page`, maximum 100), recherche `q`, filtre `parent_id`, et uniquement les niveaux `region`, `departement`, `arrondissement`, `ville`, `commune`. Les niveaux quartier, village et hameau ne sont pas documentés comme filtres de cette API. La réponse documentée fournit `id`, `level`, `name`, `parent_id`, `search_key`, `lat`, `lon`, `population_2023` et des métadonnées de provenance/licence/version.
- Conséquence technique : ne pas étendre artificiellement le filtre API Android aux quartiers/villages/hameaux en supposant que l'API les renvoie. Pour une recherche hors connexion à ces niveaux, le fichier statique complet doit être récupéré, son schéma réel inspecté, puis importé et validé (id, hiérarchie, doublons, champs vides, rattachements).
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


## Utilisation actuelle dans KAMOU VISION Android — 23 décembre 2026

- Le sélecteur Android interroge l'API géographique 221 pour les niveaux `commune` et `ville`, sur la base du référentiel ANSD RGPH-5 2023 diffusé par 221.
- Le service expose aussi les niveaux `region`, `departement` et `arrondissement`; le sélecteur actuel affiche seulement les villes et communes. La recherche des quartiers, villages et hameaux n'est pas encore intégrée dans l'interface Android.
- L'API anonyme est soumise à un quota documenté de 100 appels par jour et par adresse IP. Le client Android conserve les résultats de recherche localement pendant 30 jours; le serveur KAMOU VISION conserve un cache mémoire de six heures. Ces caches réduisent les appels mais ne garantissent pas une disponibilité illimitée.
- Les résultats doivent conserver l'attribution `ANSD, RGPH-5 2023, via 221` et la licence CC BY 4.0. Les métadonnées de source, de version et de date de vérification doivent être transmises quand le fournisseur les renvoie.
- Le jeu 221 indique 25 241 localités et 25 975 lignes totales, avec 70,1 % de cellules renseignées. Les centroïdes/contours OCHA ne sont pas des coordonnées officielles ANSD. Aucun fichier complet `localites.json` n'est encore intégré au dépôt.
