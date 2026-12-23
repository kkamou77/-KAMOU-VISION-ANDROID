# Déploiement public KAMOU VISION — serveur persistant

Ce paquet prépare un déploiement Docker avec HTTPS automatique et volume persistant pour les comptes employeurs et les annonces. Il ne crée pas lui-même un compte chez un hébergeur et ne fournit pas de nom de domaine.

## Prérequis

- Un serveur Linux accessible sur Internet (VPS ou hébergement de conteneurs avec stockage persistant).
- Docker Engine et le plugin Docker Compose.
- Un nom de domaine ou sous-domaine dont l'enregistrement DNS A/AAAA pointe vers le serveur.
- Les ports TCP 80 et 443 ouverts.

## Installation

1. Copier le dépôt sur le serveur.
2. Copier `.env.example` vers `.env`.
3. Renseigner `KAMOU_API_DOMAIN` avec le vrai sous-domaine.
4. Générer deux secrets différents d'au moins 32 caractères pour `KAMOU_EMPLOYER_TOKEN_SECRET` et `KAMOU_ADMIN_TOKEN`. Ne jamais les mettre dans Git ni dans l'APK.
5. Lancer `docker compose up -d --build`.
6. Vérifier `https://VOTRE-DOMAINE/health` et `https://VOTRE-DOMAINE/docs`.

Caddy obtient et renouvelle automatiquement le certificat TLS. Le service API n'est pas exposé directement sur Internet : seul Caddy publie les ports web.

## Persistance et sauvegardes

- `kamou_data` contient `collection.sqlite3` et `employers.sqlite3`.
- Les comptes employeurs et les annonces survivent aux redémarrages du conteneur grâce au volume Docker.
- Sauvegarder régulièrement le volume `kamou_data` et tester la restauration sur une copie.
- Ne pas utiliser un disque éphémère d'une plateforme d'hébergement.

## Contrôle avant ouverture publique

- Remplacer les secrets d'exemple.
- Tester inscription, connexion, dépôt d'annonce, statut `PENDING_REVIEW`, modération et recherche publique.
- Mettre en place une procédure d'administration/modération sûre, une limitation de débit, une vérification de l'entreprise et une procédure de signalement.
- Configurer des sauvegardes restaurables et surveiller les journaux.
- Ne jamais exposer le jeton administrateur dans l'application Android.

## Limite

Le fichier `.env` et le DNS sont propres au serveur qui sera choisi. Aucun service public n'est déclaré actif tant que le déploiement réel et les tests HTTPS n'ont pas été effectués.
