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

## Endpoints REST HTTPS — implémentés

- GET /api/v1/senegal/regions — liste des 14 régions et codes stables.
- GET /api/v1/senegal/localities?q=...&level=commune,ville&limit=50 — recherche de villes et communes ANSD RGPH-5 2023 via 221.
- POST /api/v1/employers/register — créer un compte employeur.
- POST /api/v1/employers/login — connexion et jeton Bearer.
- POST /api/v1/employers/jobs — déposer une annonce authentifiée, initialement en attente de modération.
- GET /api/v1/employers/jobs — consulter uniquement les annonces du compte employeur connecté.
- GET /api/v1/admin/jobs/pending — file de modération protégée par le jeton administrateur.
- POST /api/v1/admin/jobs/{job_id}/reject — refuser une annonce en attente sans la rendre publique.
- GET /api/v1/senegal/jobs?region_code=...&city=...&q=... — rechercher les annonces publiées.
- GET /api/v1/senegal/jobs?latitude=...&longitude=...&radius_km=... — recherche de proximité facultative.
- POST /api/v1/admin/jobs/{job_id}/publish — publier après validation humaine avec jeton d'administration.

## Endpoints encore à développer

- Modification, pause et clôture d'une annonce par son employeur.
- Candidature intégrée à une annonce locale.
- Signalement d'une annonce et procédure de retrait.
- Vérification d'identité et d'existence légale de l'entreprise.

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

## État actuel au 23 décembre 2026

### Intégré dans le code

- L'entrée « Découvrir ensemble — Sénégal » est visible depuis l'accueil et le menu principal Android.
- Les 14 régions et leurs codes administratifs sont disponibles.
- La recherche de villes et communes utilise le référentiel ANSD RGPH-5 2023 via 221 (CC-BY 4.0). L'API source distingue un seul niveau par requête ; le backend effectue les recherches « commune » et « ville » séparément.
- Le candidat peut saisir la ville manuellement, utiliser le GPS après autorisation explicite, ouvrir la carte et rechercher les annonces publiées par région, ville, métier ou rayon kilométrique.
- Un employeur peut créer un compte, se connecter, saisir le lieu du chantier et envoyer une annonce en modération.
- L'application Android propose « Mes annonces » : l'employeur connecté consulte ses propres annonces et voit leur état (en vérification, publiée ou refusée).
- L'API fournit une file de modération protégée par jeton administrateur, ainsi que l'action de refus d'une annonce en attente.
- Les annonces en attente ou refusées ne sont pas visibles aux candidats. La recherche publique ne retourne que les annonces modérées et publiées.
- Le backend dispose d'une base employeurs SQLite séparée, prévue sur un volume persistant. Le dépôt contient un paquet Docker Compose + Caddy pour HTTPS et stockage persistant.

### Ce qui empêche encore l'ouverture réelle au public

- Le serveur n'est pas encore déployé sur un hébergeur. Il faut un serveur/volume persistant, un domaine DNS et les secrets d'environnement. Aucun service public n'est déclaré actif.
- Le contrôle d'abus, la vérification des entreprises, les sauvegardes restaurables, l'interface de modération et la gestion des candidatures locales doivent être renforcés avant une ouverture publique large.
- Les annonces employeurs ne sont pas visibles tant qu'un administrateur ne les a pas approuvées.
- Les coordonnées GPS des employeurs doivent correspondre au lieu de travail, jamais à leur domicile privé.

Ne pas présenter un formulaire de brouillon local comme une annonce publiée, ni une annonce en attente comme une offre disponible.
