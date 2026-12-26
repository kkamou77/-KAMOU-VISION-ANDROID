# API KAMOU VISION — contrat et déploiement

Le client Android utilise une API HTTPS. Le flux institutionnel et le Marketplace membres sont deux sources séparées réunies dans le fil de l'application.

## Routes principales

- `GET /health` : état du processus et présence de la base de collecte.
- `GET /api/v1/opportunities?limit=50` et alias compatible Android `GET /api/v1/opportunities.json?limit=50` : opportunités collectées.
- `POST /api/v1/members/register` et `POST /api/v1/members/login` : compte membre et session.
- `PUT /api/v1/marketplace/images` : téléversement authentifié JPEG/PNG/WebP, 5 Mo maximum par photo.
- `GET /api/v1/marketplace/images/{filename}` : lecture d'une photo publiée.
- `POST /api/v1/marketplace/listings` : dépôt d'annonce en attente de modération.
- `GET /api/v1/marketplace/listings` : annonces publiées.
- `GET /api/v1/members/listings` : annonces du membre connecté.
- `POST /api/v1/members/listings/{id}/remove` : retrait par le propriétaire.
- `GET /api/v1/admin/marketplace/pending`, `POST /api/v1/admin/marketplace/{id}/publish` et `/reject` : modération administrateur.

Les jetons utilisent `KAMOU_EMPLOYER_TOKEN_SECRET`; le secret administrateur est `KAMOU_ADMIN_TOKEN`. Ne jamais intégrer ces secrets dans l'APK.

## Déploiement conteneur

Le `Dockerfile` et `docker-compose.yml` configurent les chemins persistants :

- `/data/collection.sqlite3`
- `/data/employers.sqlite3`
- `/data/members.sqlite3`
- `/data/marketplace_media/`

Lancer sur un serveur Docker avec domaine DNS et ports 80/443 ouverts :

```sh
cp .env.example .env
# Renseigner KAMOU_API_DOMAIN et deux secrets indépendants de 32 caractères minimum.
docker compose up -d --build
```

Caddy fournit HTTPS et le volume `kamou_data` conserve les bases et photos. Sauvegarder régulièrement ce volume et tester sa restauration.

## Configuration automatique de l’URL API Android

- La variable GitHub Actions `KAMOU_API_BASE_URL` est l’URL publique HTTPS du serveur (par exemple `https://api.votre-domaine.sn`). Ce n’est pas un secret : la valeur est intégrée à l’APK au moment de la compilation.
- Définir cette valeur dans **Settings → Secrets and variables → Actions → Variables** du dépôt sous le nom `KAMOU_API_BASE_URL`.
- Si la variable est absente, l’application conserve le flux JSON statique GitHub comme mode de lecture de secours. Si elle est renseignée avec une URL non HTTPS, avec identifiants, paramètres, fragment ou port non standard, la compilation échoue au lieu de produire une APK mal configurée.
- Après le déploiement et le test HTTPS du serveur, relancer le workflow Android pour produire une APK qui se connecte automatiquement au serveur Marketplace.

## Limites opérationnelles

Le déploiement réel n'est pas encore effectué. L'URL par défaut de l'application sert uniquement le flux JSON statique GitHub; pour publier, téléverser des photos, consulter ou retirer des annonces, configurer dans Android l'adresse HTTPS du serveur déployé.

WorkManager synchronise périodiquement; cela ne garantit pas une notification instantanée. FCM n'est pas configuré. Le catalogue de sources officielles locales doit être alimenté et audité séparément.
