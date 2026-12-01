# Décisions d'architecture initiales

1. **Nouveau dépôt séparé** : aucune modification des archives Kamou Intelligence.
2. **Noyau métier indépendant** : les règles de preuve ne dépendent ni du moteur de recherche, ni de la base de données, ni de l'interface.
3. **Preuves par affirmation** : existence juridique, domaine officiel, offre publiée, contact, activité BTP, recrutement hors UE, acceptation d'un candidat du Sénégal et permis/visa sont huit affirmations distinctes.
4. **Échec fermé** : URL invalide, réponse HTTP non réussie, contenu vide, PDF non extrait ou source non attribuable ne peuvent pas produire une confirmation.
5. **Traçabilité** : chaque preuve doit conserver au minimum URL, date de collecte, extrait, type de source et métadonnées HTTP disponibles.
6. **Déploiement différé** : développement local d'abord ; le VPS, PostgreSQL, tableau de bord et Telegram seront décidés après validation du noyau et estimation des coûts.
