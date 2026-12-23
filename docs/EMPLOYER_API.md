# API des employeurs — KAMOU VISION

## Routes disponibles

- `POST /api/v1/employers/register` : crée un compte employeur.
- `POST /api/v1/employers/login` : délivre un jeton Bearer valable 12 heures.
- `POST /api/v1/employers/jobs` : crée une annonce en statut `PENDING_REVIEW`. `latitude` et `longitude` peuvent être ajoutées ensemble pour géolocaliser le lieu de travail (coordonnées dans l'emprise du Sénégal).
- `GET /api/v1/senegal/localities?q=...&level=commune,ville&limit=50` : recherche les villes et communes du référentiel ANSD RGPH-5 2023 via 221 (CC-BY 4.0), avec cache serveur de 6 heures.
- `GET /api/v1/senegal/jobs` : recherche uniquement les annonces publiées. Filtres facultatifs : `region_code`, `city`, `q`; pour une recherche de proximité, envoyer `latitude`, `longitude` et `radius_km` (1 à 100 km). La réponse contient `distance_km` pour les annonces géolocalisées retenues.
- `POST /api/v1/senegal/jobs/{job_id}/reports` : reçoit un signalement public d'une annonce publiée avec un motif `SCAM`, `FALSE_INFORMATION`, `DISCRIMINATION`, `EXPIRED` ou `OTHER` et des précisions facultatives (2 000 caractères maximum). Le signalement n'entraîne aucun retrait automatique.
- `POST /api/v1/admin/jobs/{job_id}/publish` : publie une annonce après contrôle humain.

## Gestion employeur et modération

- `GET /api/v1/employers/jobs` : liste uniquement les annonces du compte employeur connecté, avec leur statut.
- `GET /api/v1/admin/jobs/pending` : file des annonces à examiner, protégée par `X-Admin-Token`.
- `POST /api/v1/admin/jobs/{job_id}/reject` : refuse une annonce en attente; elle ne devient jamais publique.
- `GET /api/v1/admin/job-reports` : liste les signalements ouverts, protégé par `X-Admin-Token`.
- `POST /api/v1/admin/job-reports/{report_id}/resolve?remove_listing=true|false` : clôture un signalement; retrait explicite possible uniquement après examen humain.
- La modération doit toujours publier ou refuser explicitement une annonce. Les annonces en attente ou refusées ne sont pas visibles dans la recherche publique.

## Variables serveur obligatoires

- `KAMOU_EMPLOYER_DATABASE` : chemin vers la base employeurs persistante (dans Docker : `/data/employers.sqlite3`).
- `KAMOU_EMPLOYER_TOKEN_SECRET` : secret aléatoire d'au moins 32 caractères pour signer les jetons.
- `KAMOU_ADMIN_TOKEN` : secret aléatoire d'au moins 32 caractères, réservé à l'administration/modération.
- `KAMOU_DATABASE` : base de collecte existante, séparée et ouverte en lecture seule.

Ne jamais placer ces secrets dans l'application Android, dans Git ou dans une réponse API. Utiliser le gestionnaire de secrets de l'hébergeur. La base employeurs doit résider sur le volume persistant monté sur `/data` avec sauvegardes et accès disque restreint. Le conteneur initialise la base employeurs au démarrage. Un disque éphémère d'hébergement ferait perdre les comptes et annonces lors d'un redémarrage.

## Protection et limites connues

- Les mots de passe sont dérivés avec PBKDF2-HMAC-SHA256 et un sel aléatoire.
- Les jetons sont signés HMAC-SHA256 et expirent après 12 heures.
- Une annonce n'est jamais visible publiquement avant publication par la modération.
- Les régions sont validées contre les 14 codes administratifs connus; le formulaire peut proposer les villes et communes via le référentiel ANSD RGPH-5 2023, sans bloquer la saisie manuelle en cas d'indisponibilité du fournisseur.
- Les coordonnées du chantier sont facultatives et doivent être fournies par paire. Les annonces sans coordonnées restent accessibles par région/ville/métier, mais ne sont pas retournées dans une recherche GPS par rayon.
- La recherche par rayon calcule une distance géodésique en ligne droite (Haversine), pas un temps ni une distance routière. La position du candidat est facultative; l'application ne suit pas l'utilisateur en arrière-plan.
- Cette première version ne vérifie pas encore l'identité juridique de l'entreprise, ne gère pas les pièces justificatives, la récupération de compte, les rôles multiples, ni les limites anti-abus par IP/compte.
- Avant ouverture au public, ajouter HTTPS obligatoire au niveau de l'hébergeur, limitation de débit, vérification d'e-mail, procédure de récupération, journal d'audit de modération, sauvegardes restaurables et politique de conservation des données.
- Ne pas déployer publiquement cette API tant que ces mesures et un hébergement avec stockage persistant ne sont pas configurés et vérifiés.

## Recherche géographique

Le point d'accès `/api/v1/senegal/localities` relaie la recherche vers `https://apps.orvlabs.com/v1/geographie`, filtre les niveaux `commune` et `ville`, et conserve les réponses en mémoire pendant six heures. En cas de panne du fournisseur, l'API retourne une erreur 503 explicite ; l'application conserve la possibilité de saisir la ville manuellement. Attribution à afficher : **ANSD, RGPH-5 2023, via 221 — CC-BY 4.0**.

## Test local

```bash
pip install -e '.[server,test]'
export KAMOU_EMPLOYER_DATABASE=/tmp/kamou-employers.sqlite3
export KAMOU_EMPLOYER_TOKEN_SECRET="$(python -c 'import secrets; print(secrets.token_urlsafe(48))')"
export KAMOU_ADMIN_TOKEN="$(python -c 'import secrets; print(secrets.token_urlsafe(48))')"
uvicorn kamou_vision.api:app --app-dir src --host 127.0.0.1 --port 8000
```

L'API de collecte existante demeure indépendante; son absence n'empêche pas l'utilisation de l'espace employeur.
