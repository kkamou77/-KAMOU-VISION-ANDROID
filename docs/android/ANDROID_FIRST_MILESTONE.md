# KAMOU VISION Android — premier socle (0.1.0)

Cette application Android est le client mobile du moteur KAMOU VISION existant. Le noyau Python 0.34.0 n'est pas remplacé.

## État honnête
- Interface Android native : socle créé.
- Connexion API : contrat client attendu `GET /api/v1/opportunities?limit=50`.
- Configuration du serveur HTTPS : saisie dans l'application.
- Synchronisation de fond : WorkManager périodique, intervalle minimal Android de 15 minutes.
- Notifications locales : nouvelle opportunité détectée dans le flux API.
- API serveur : NON déployée dans ce jalon.
- Alertes push instantanées 24/7 : NON disponibles tant qu'un backend hébergé et un fournisseur push (par ex. FCM) ne sont pas configurés.
- APK : générable par GitHub Actions; aucun APK signé de production n'est inclus.

## Contrat API attendu
Réponse JSON :

```json
{
  "items": [
    {
      "id": "identifiant-stable",
      "title": "Maçon coffreur",
      "employer": "Entreprise vérifiée ou à vérifier",
      "country": "Italie",
      "status": "A_CONFIRMER",
      "url": "https://..."
    }
  ]
}
```

Ne jamais retourner `CONFIRME` sans preuve datée. Les statuts doivent distinguer l'existence de l'offre, l'acceptation de candidats hors UE, la candidature depuis le Sénégal et le soutien au permis/visa.

## Générer l'APK
Le workflow `.github/workflows/android-apk.yml` compile `android/app/build/outputs/apk/debug/app-debug.apk` et le publie comme artefact GitHub Actions. Il faut placer le projet dans un dépôt GitHub puis lancer le workflow `Build KAMOU VISION Android APK`.

## Limites Android
WorkManager n'est pas un service permanent : Android décide du moment exact d'exécution et peut retarder les tâches selon batterie, réseau et restrictions constructeur. La collecte 24/7 doit donc tourner sur un serveur en ligne; le téléphone reçoit les alertes et consulte les résultats.
