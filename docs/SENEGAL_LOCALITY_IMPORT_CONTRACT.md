# Contrat d'échange — localités du Sénégal

Ce contrat est un format intermédiaire de validation pour KAMOU VISION. Il ne remplace pas les fichiers sources ANSD ou ONDDL et ne transforme pas une source candidate en source officielle.

## Colonnes CSV

Obligatoires :

| Colonne | Règle |
|---|---|
| source_name | Organisme ou jeu source exact |
| source_year | Année du millésime, sur 4 chiffres |
| locality_id | Identifiant fourni par la source; ne pas en inventer |
| locality_name | Libellé original fourni par la source |
| entity_type | REGION, DEPARTMENT, ARRONDISSEMENT, COMMUNE, CITY, VILLAGE, NEIGHBORHOOD ou LOCALITY |
| region_code | Code régional stable du référentiel KAMOU VISION (DK, DB, FK, KA, KL, KE, KD, LG, MT, SL, SE, TC, TH, ZG) |
| region_name | Libellé original ou officiel de la région |

Facultatives : department_name, arrondissement_name, commune_name, latitude, longitude.

## Contrôles automatiques

- Colonnes obligatoires, identifiants manquants et doublons.
- Noms, types d'entités, année et codes des 14 régions.
- Cohérence indicative entre code et libellé de région (avertissement, sans écraser le libellé source).
- Présence des coordonnées par paire, valeurs numériques et enveloppe géographique de contrôle du Sénégal.
- Colonnes inconnues signalées sans faire échouer la validation.

## Exécution

Après installation du paquet avec ses dépendances de test :

```bash
pip install -e .
kamou-validate-localities chemin/vers/localites-normalisees.csv --json-out rapport.json
```

Le code de sortie vaut 0 si le fichier respecte le schéma et 1 s'il comporte des erreurs.

## Limites impératives

Un rapport valide signifie uniquement que le CSV respecte le contrat technique. Il ne prouve pas :
- que le jeu est exhaustif ou représente les 25 224 localités annoncées par l'ANSD;
- que la source est officielle ou que les données sont à jour;
- que les coordonnées représentent précisément le centre d'une localité;
- que la licence autorise l'intégration ou la redistribution dans une application.

Archiver le fichier source original, sa licence, sa date de téléchargement et son empreinte SHA-256 avant toute transformation. Conserver les identifiants et libellés originaux.
