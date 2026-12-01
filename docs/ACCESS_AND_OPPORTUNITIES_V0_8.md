# Audit d'accès et suivi des offres — v0.8.0

Date de référence : 26 novembre 2026.

## Résultat de l'audit documentaire

| Source | Lecture | Action/candidature | Limite opérationnelle |
|---|---|---|---|
| Registro Imprese | Information descriptive publique | Services dépendants d'un compte; documents détaillés potentiellement payants | Ne pas assimiler page informative et extrait juridique complet |
| Unioncamere | Information publique | Sans objet pour une candidature | Source de cadrage institutionnel, pas un registre d'offres |
| Ministère du Travail | Information publique | Sans objet | Prouve le cadre normatif, pas l'engagement d'un employeur |
| Portail ALI | Démarche administrative authentifiée | Réservée aux démarches habilitées | Ne pas automatiser les connexions ni contourner les contrôles |
| Ministère des Affaires étrangères | Information publique | Parcours consulaire selon le cas | Les règles générales ne décident pas l'éligibilité individuelle |
| Lavoro per Te | Consultation d'offres selon les pages publiques | La page officielle indique nom, prénom, e-mail, codice fiscale et CV | Le codice fiscale peut empêcher une candidature directe depuis le Sénégal; vérifier avant toute recommandation |

## Sources de référence

- Ministère du Travail, circulaire opérationnelle Flussi 2027, publiée le 1 octobre 2026 : https://www.lavoro.gov.it/notizie/pagine/decreto-flussi-2027-pubblicata-la-circolare-con-le-indicazioni-operative
- Ministère de l'Intérieur, calendrier Flussi 2027, publié le 20 octobre 2026 : https://www.interno.gov.it/it/notizie/decreto-flussi-2027-dal-23-ottobre-precompilazione-domande
- Lavoro per Te, modalités de consultation et candidature : https://www.agenzialavoro.emr.it/lavoro-per-te/servizi/per-le-persone/consulta-le-offerte-di-lavoro
- Lavoro per Te, conditions d'accès au compte : https://www.agenzialavoro.emr.it/lavoro-per-te/servizi/per-le-persone/registrati-lavoro-per-te

## Test de collecte réelle

La tentative exécutée dans l'environnement de développement sur la page du Ministère du Travail a échoué avant la connexion HTTP, au stade de résolution DNS. Le message renvoyé était `Hôte privé, local ou non résolu : requête bloquée`. Comme l'environnement peut ne pas disposer d'un DNS sortant, cet échec n'est pas une preuve d'indisponibilité du site. Aucune collecte réelle n'est donc déclarée réussie dans cette version.

## Nouvelles fonctions

- `AccessProfile` : mode d'accès, prérequis, limites et références.
- `Opportunity` : annonce avec source, employeur, intitulé, lieu, dates et URL.
- `OfferStatus.UNKNOWN` si aucune date d'expiration explicite n'est fournie.
- `find_duplicates()` : doublons par URL canonique ou empreinte employeur/intitulé/lieu.

Aucune fonction n'envoie une candidature ou ne contacte un employeur.
