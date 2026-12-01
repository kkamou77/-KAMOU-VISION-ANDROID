# API KAMOU VISION — contrat et déploiement

Le client Android utilise une API HTTPS en lecture seule. Le backend lit la base SQLite créée par `CollectionStore`.

## Routes
- `GET /health` : état du processus et présence de la base.
- `GET /api/v1/opportunities?limit=50` : éléments collectés, limite 1 à 200.

## Déploiement conteneur
Construire l'image depuis la racine du dépôt :

```sh
docker build -t kamou-vision-api .
docker run --rm -p 8080:8080 -v kamou-data:/data kamou-vision-api
```

Pour production : utiliser un hébergeur avec volume persistant, HTTPS, sauvegardes et supervision. Ne pas exposer le port HTTP directement à Internet sans reverse proxy TLS.

## Limite métier actuelle
Le catalogue `DEFAULT_SOURCES` du noyau est vide et les flux ne sont pas homologués/activés. Le backend peut exposer les annonces déjà collectées, mais ne crée pas des offres. Avant la recherche automatique réelle, il faut ajouter des sources publiques autorisées, vérifier leur accès et activer chaque flux après audit. Les éléments restent `A_VERIFIER` tant que les preuves ne sont pas examinées.
