# Découvrir ensemble — contrat API à implémenter

Version de conception : 1.0  
Date : 22 décembre 2026  
Portée : annonces d'emploi locales au Sénégal dans KAMOU VISION Android.

## Objectif

Permettre à un employeur de publier une annonce et à un travailleur de la consulter depuis n'importe quelle région ou ville du Sénégal. La recherche doit fonctionner avec une région/ville saisie manuellement. La géolocalisation est facultative, demandée uniquement après une action explicite et ne doit jamais être suivie en arrière-plan.

## Couverture géographique

Le serveur doit référencer les 14 régions administratives :
Dakar, Diourbel, Fatick, Kaffrine, Kaolack, Kédougou, Kolda, Louga, Matam, Saint-Louis, Sédhiou, Tambacounda, Thiès et Ziguinchor.

Les villes et communes doivent provenir d'un référentiel administratif fiable, versionné et maintenable. Ne pas prétendre que la liste des villes est exhaustive tant que ce référentiel n'a pas été importé et vérifié.

## Modèle de données

### Employer
- id (UUID)
- account_id (identifiant du compte authentifié)
- display_name
- organization_name (facultatif)
- phone (privé par défaut)
- email (privé par défaut)
- verification_status: UNVERIFIED | PENDING | VERIFIED | REJECTED
- created_at, updated_at

### Job listing
- id (UUID)
- employer_id
- title
- description
- profession_category
- contract_type
- salary_min, salary_max, salary_currency (facultatifs; ne jamais inventer)
- positions_count (facultatif)
- region_code
- locality_id (référence au référentiel des villes/communes)
- address_text (facultatif; ne pas exposer une adresse privée)
- latitude, longitude (facultatifs; coordonnées du lieu de travail, pas du domicile de l'employeur)
- contact_method (in-app par défaut)
- status: DRAFT | PENDING_REVIEW | PUBLISHED | PAUSED | CLOSED | REJECTED
- published_at, expires_at, created_at, updated_at

## Endpoints REST HTTPS

- GET /api/v1/senegal/regions — liste des 14 régions.
- GET /api/v1/senegal/localities?region_code=...&q=... — villes/communes du référentiel.
- POST /api/v1/employer/listings — créer un brouillon authentifié.
- PATCH /api/v1/employer/listings/{id} — modifier son annonce.
- POST /api/v1/employer/listings/{id}/submit — soumettre à modération.
- GET /api/v1/employer/listings — annonces de l'employeur connecté.
- GET /api/v1/jobs?country=SN&region_code=...&locality_id=...&q=... — rechercher les annonces publiées.
- GET /api/v1/jobs/nearby?lat=...&lon=...&radius_km=... — proximité facultative, uniquement après autorisation.
- GET /api/v1/jobs/{id} — détail d'une annonce publiée.
- POST /api/v1/jobs/{id}/applications — candidature authentifiée.
- POST /api/v1/reports — signaler une annonce ou un compte.

## Règles de sécurité et de confiance

1. Authentification obligatoire pour publier, modifier, soumettre ou candidater.
2. Un employeur ne peut modifier que ses propres annonces.
3. Les annonces ne deviennent visibles publiquement qu'après validation de modération.
4. Prévoir limitation de débit, validation serveur, journal d'audit et protection contre les doublons/spam.
5. Ne jamais afficher publiquement les coordonnées privées du domicile d'un employeur ou d'un travailleur.
6. Le GPS est facultatif. Ne pas demander la permission au démarrage et ne pas conserver la position du travailleur.
7. Permettre le signalement, le blocage et le retrait d'une annonce frauduleuse.
8. Afficher clairement les annonces vérifiées/non vérifiées et les dates de publication.
9. Ne jamais demander à un candidat de payer pour postuler ou obtenir un emploi.
10. Les données personnelles et la conservation doivent respecter les règles applicables au Sénégal.

## Critères d'acceptation Android

- L'utilisateur peut choisir l'une des 14 régions sans activer le GPS.
- Il peut saisir une ville/commune et un métier.
- Le GPS n'est demandé qu'après pression sur le bouton correspondant.
- Un employeur peut préparer et conserver un brouillon local hors connexion.
- L'application ne présente jamais un brouillon local comme une annonce publiée.
- Une annonce publiée par un employeur authentifié et modérée est visible sur les appareils des travailleurs via l'API.
- Les erreurs réseau, absence de résultats et annonces expirées sont gérées clairement.

## État actuel

L'application Android contient le premier formulaire local de brouillon et le socle de localisation facultative. Le backend partagé, l'authentification, le référentiel exhaustif des localités, la modération et la publication multi-utilisateur ne sont pas encore implémentés. Aucun faux résultat ni annonce de démonstration ne doit être affiché comme réel.
