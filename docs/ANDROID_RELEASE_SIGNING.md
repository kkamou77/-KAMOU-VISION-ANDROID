# Signature de publication Android

KAMOU VISION compile actuellement un APK debug installable pour les essais. Une publication publique durable doit être signée avec une clé privée appartenant au propriétaire du projet. Cette clé ne doit jamais être commise dans le dépôt ni transmise dans une issue publique.

Le workflow Android est préparé : dès que les quatre secrets ci-dessous sont configurés dans GitHub, il construit et publie aussi un artefact `kamou-vision-release-apk`.

## Créer une clé de publication

Sur un ordinateur de confiance équipé du JDK, générer une clé une seule fois :

```bash
keytool -genkeypair -v \
  -keystore kamou-vision-release.jks \
  -alias kamou-vision \
  -keyalg RSA -keysize 4096 -validity 10000
```

Conserver le fichier `kamou-vision-release.jks` et les mots de passe dans un endroit sûr, avec une copie de sauvegarde. Perdre cette clé empêchera de publier une mise à jour qui remplace l'application installée.

Encoder le fichier pour le secret GitHub :

```bash
base64 -w 0 kamou-vision-release.jks
```

Sur macOS, si l'option `-w` n'existe pas :

```bash
base64 kamou-vision-release.jks | tr -d '\n'
```

## Ajouter les secrets dans GitHub

Dans le dépôt `kkamou77/-KAMOU-VISION-ANDROID` :

1. ouvrir **Settings** ;
2. ouvrir **Secrets and variables** puis **Actions** ;
3. choisir **New repository secret** ;
4. créer les quatre secrets suivants :

| Nom du secret | Valeur |
|---|---|
| `KAMOU_RELEASE_KEYSTORE_BASE64` | Résultat Base64 du fichier JKS |
| `KAMOU_RELEASE_KEYSTORE_PASSWORD` | Mot de passe du keystore |
| `KAMOU_RELEASE_KEY_ALIAS` | `kamou-vision` (ou l'alias choisi) |
| `KAMOU_RELEASE_KEY_PASSWORD` | Mot de passe de la clé |

Ne jamais mettre les mots de passe ou le contenu du keystore dans le code source, le README ou une conversation publique.

## Résultat attendu

À la prochaine exécution du workflow Android :
- l'artefact `kamou-vision-debug-apk` sera toujours construit pour les essais ;
- si les quatre secrets sont présents, l'artefact `kamou-vision-release-apk` sera également construit et signé avec la clé durable du projet ;
- si les secrets sont absents, l'étape de signature est ignorée explicitement et aucun APK release n'est présenté comme signé.
