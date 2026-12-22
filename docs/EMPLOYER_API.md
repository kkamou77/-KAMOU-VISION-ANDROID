# API des employeurs — KAMOU VISION

## Routes disponibles

- `POST /api/v1/employers/register` : crée un compte employeur.
- `POST /api/v1/employers/login` : délivre un jeton Bearer valable 12 heures.
- `POST /api/v1/employers/jobs` : crée une annonce en statut `PENDING_REVIEW`. `latitude` et `longitude` peuvent être ajoutées ensemble pour géolocaliser le lieu de travail (coordonnées dans l'emprise du Sénégal).
- `GET /api/v1/senegal/jobs` : recherche uniquement les annonces publiées. Filtres facultatifs : `region_code`, `city`, `q`; pour une recherche de proximité, envoyer `latitude`, `longitude` et `radius_km` (1 à 100 km). La réponse contient `distance_km` pour les annonces géolocalisées retenues.
- `POST /api/v1/admin/jobs/{job_id}/publish` : publie une annonce après contrôle humain.

## Variables serveur obligatoires

- `KAMOU_EMPLOYER_DATABASE` : chemin vers la base employeurs persistante (par défaut `data/employers.sqlite3`).
- `KAMOU_EMPLOYER_TOKEN_SECRET` : secret aléatoire d'au moins 32 caractères pour signer les jetons.
- `KAMOU_ADMIN_TOKEN` : secret aléatoire d'au moins 32 caractères, réservé à l'administration/modération.
- `KAMOU_DATABASE` : base de collecte existante, séparée et ouverte en lecture seule.

Ne jamais placer ces secrets dans l'application Android, dans Git ou dans une réponse API. Utiliser le gestionnaire de secrets de l'hébergeur. La base employeurs doit résider sur un volume persistant avec sauvegardes et accès disque restreint. Un disque éphémère d'hébergement ferait perdre les comptes et annonces lors d'un redémarrage.

## Protection et limites connues

- Les mots de passe sont dérivés avec PBKDF2-HMAC-SHA256 et un sel aléatoire.
- Les jetons sont signés HMAC-SHA256 et expirent après 12 heures.
- Une annonce n'est jamais visible publiquement avant publication par la modération.
- Les régions sont validées contre les 14 codes administratifs connus; les villes restent en texte libre tant que le référentiel officiel des localités n'est pas intégré.
- Les coordonnées du chantier sont facultatives et doivent être fournies par paire. Les annonces sans coordonnées restent accessibles par région/ville/métier, mais ne sont pas retournées dans une recherche GPS par rayon.
- La recherche par rayon calcule une distance géodésique en ligne droite (Haversine), pas un temps ni une distance routière. La position du candidat est facultative; l'application ne suit pas l'utilisateur en arrière-plan.
- Cette première version ne vérifie pas encore l'identité juridique de l'entreprise, ne gère pas les pièces justificatives, la récupération de compte, les rôles multiples, ni les limites anti-abus par IP/compte.
- Avant ouverture au public, ajouter HTTPS obligatoire au niveau de l'hébergeur, limitation de débit, vérification d'e-mail, procédure de récupération, journal d'audit de modération, sauvegardes restaurables et politique de conservation des données.
- Ne pas déployer publiquement cette API tant que ces mesures et un hébergement avec stockage persistant ne sont pas configurés et vérifiés.

## Test local

```bash
pip install -e '.[server,test]'
export KAMOU_EMPLOYER_DATABASE=/tmp/kamou-employers.sqlite3
export KAMOU_EMPLOYER_TOKEN_SECRET="$(python -c 'import secrets; print(secrets.token_urlsafe(48))')"
export KAMOU_ADMIN_TOKEN="$(python -c 'import secrets; print(secrets.token_urlsafe(48))')"
uvicorn kamou_vision.api:app --app-dir src --host 127.0.0.1 --port 8000
```

L'API de collecte existante demeure indépendante; son absence n'empêche pas l'utilisation de l'espace employeur.
