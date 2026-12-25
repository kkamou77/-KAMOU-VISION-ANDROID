# KAMOU VISION — Référence vidéo d'interface

**Référence source :** vidéo fournie dans la conversation le 24 décembre 2026, fichier `139295.mp4` (31,8 s, capture verticale 720 × 1640).  
**Statut :** référence visuelle et fonctionnelle obligatoire pour les prochains travaux d'interface.  
**Branche de travail :** `feature/video-reference-parity`, basée sur `foundation/engineering-quality-main`.

## 1. Écrans observés dans la vidéo

L'ordre ci-dessous suit la progression visible de la capture :

1. **Offres / fil principal** — plusieurs cartes d'opportunités affichées dans un flux vertical. Chaque carte présente une catégorie (emploi ou formation), un intitulé, un employeur ou organisme, une localisation, un statut de vérification et une rémunération ou indication financière lorsqu'elle existe.
2. **Recherche** — champ de recherche en haut, avec une formulation qui couvre poste, région et mobilité. Les résultats restent consultables sous le champ.
3. **Régions** — écran « Territoires du Sénégal & International », avec filtres/puces territoriales, une liste d'opportunités et une distinction Sénégal / autres pays.
4. **Hors-ligne / favoris** — écran « Favoris & Hors-ligne », avec état de synchronisation locale, dossiers préparés hors ligne et offres favorites.
5. **Suivi** — écran « Mes Candidatures », affichant les candidatures enregistrées et leurs états (exemples visibles : en étude, transmise, entretien programmé), avec actions de consignation/mise à jour.
6. **Profil & Paramètres** — écran de paramètres avec options de synchronisation, rappels/alertes, historique des signalements, engagement KAMOU VISION et suppression des données.

## 2. Structure et navigation observées

- Barre de navigation applicative persistante en bas, à cinq destinations : **Offres**, **Régions**, **Hors-ligne**, **Suivi**, **Profil**.
- L'onglet actif est distingué par l'accent or ; les autres restent lisibles sur une surface bleu foncé.
- La barre applicative est distincte de la barre système Android située encore plus bas.
- Les écrans sont organisés par destination : les favoris et candidatures hors ligne ne sont pas noyés dans le fil principal.
- La recherche est disponible dans les écrans de découverte/offres et ne doit pas masquer la navigation.

## 3. Direction visuelle observée

- Interface sombre, fond bleu très foncé, surfaces de cartes bleu ardoise, texte blanc et gris clair.
- Or utilisé comme accent de sélection, de statut et de mise en évidence, sans jaune vif ni vert dominant.
- Cartes compactes, coins arrondis, bordures discrètes, densité d'information élevée mais lisible.
- Icônes simples, petites à moyennes, alignées avec leurs libellés.
- Les informations importantes sont hiérarchisées : titre, localisation, statut, puis rémunération ou précision.
- Le rendu est mobile-first et occupe la largeur du téléphone sans grandes zones vides.

## 4. Correspondance avec les fonctions existantes à préserver

Avant toute modification, vérifier les fonctions existantes et les rattacher à la destination appropriée sans en supprimer :

- chargement, actualisation et cache des opportunités ;
- recherche par métier, pays, région et ville ;
- couverture des 14 régions du Sénégal et recherche GPS facultative ;
- statuts de vérification et provenance des annonces ;
- favoris et préparation hors ligne ;
- suivi des candidatures et historique de statut ;
- profil professionnel, préférences, synchronisation et notifications ;
- espaces communautaires et vidéos, qui restent accessibles sans encombrer les cinq destinations principales.

## 5. État d'implémentation dans l'application Android

- [x] Ajouter une navigation à cinq destinations et des vues dédiées Offres, Régions, Hors-ligne, Suivi et Profil, en réutilisant les fonctions existantes.
- [x] Garder la barre inférieure fixe, visible et distincte de la barre système Android dans la structure de l'activité ; validation multi-tailles encore à effectuer.
- [x] Mettre le flux d'offres au premier plan et retirer de l'accueil les grands panneaux qui repoussaient les annonces.
- [x] Donner à « Régions » son propre écran avec les 14 régions et l'accès à la recherche manuelle par ville et au GPS.
- [x] Donner à « Hors-ligne » son écran de favoris et de préparations locales, avec état vide explicite.
- [x] Donner à « Suivi » son écran de candidatures, avec statuts et dates lisibles.
- [x] Regrouper le profil professionnel, la synchronisation, les notifications et la sauvegarde dans « Profil ».
- Conserver les statuts « confirmé / à vérifier » sans promouvoir une annonce non contrôlée.
- Réduire les contenus des cartes à une présentation compacte et développer les détails à la demande.

## 6. Critères d'acceptation avant livraison

- [x] Les cinq destinations sont accessibles par la barre fixe et indiquent clairement l'onglet actif au niveau du code.\n- [ ] Confirmer l'affichage et l'interaction des cinq destinations sur émulateur et appareils physiques.
- Aucun contenu ne recouvre la barre inférieure ; aucun libellé n'est tronqué sur les tailles d'écran cibles.
- Les actions de recherche, filtre, favori, préparation hors ligne et mise à jour de candidature fonctionnent après navigation entre les écrans.
- Les données locales persistent après fermeture/réouverture de l'application.
- Une erreur réseau ne vide pas le cache local.
- Les états vides, chargements et erreurs sont compréhensibles et visuellement cohérents.
- Tests unitaires et tests de non-régression ajoutés pour les comportements modifiés.
- Compilation Android, tests automatisés et smoke test sur émulateur réussis avant de déclarer l'APK prêt.
- Comparaison visuelle sur téléphone avec les écrans de la vidéo, en particulier Offres, Régions, Hors-ligne, Suivi et Profil.

## 7. Limites de l'observation

La vidéo permet d'observer la présentation et les états affichés, mais ne démontre pas à elle seule le comportement interne de chaque commande, les API, les règles métier complètes, les permissions ni les traitements réseau. Ces comportements doivent être vérifiés dans le code existant et les tests avant toute modification. Ne pas inventer une fonction absente de la vidéo et ne pas supposer qu'un bouton visible prouve qu'un service distant est opérationnel.
