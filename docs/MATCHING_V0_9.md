# Matching du profil candidat — v0.9.0

## Finalité

Classer les offres selon leur adéquation professionnelle avec un profil. Le résultat est un outil de tri explicable, pas une validation de l'offre ni une décision de recrutement.

## Pondérations

| Critère | Poids | Règle |
|---|---:|---|
| Métier | 35 % | Correspondance du métier cible avec l'intitulé de l'offre après normalisation |
| Compétences | 35 % | Part des compétences exigées présentes dans le profil |
| Expérience | 20 % | Progression jusqu'au minimum d'années demandé |
| Langues | 10 % | Part des langues exigées présentes dans le profil |

Bandes : 80–100 `BONNE_CORRESPONDANCE`, 50–79 `CORRESPONDANCE_PARTIELLE`, 0–49 `FAIBLE_CORRESPONDANCE`.

Si l'offre ne précise pas un critère (compétences ou langues, par exemple), ce critère n'est pas pénalisé. Les critères inconnus ne sont pas transformés en faits positifs.

## Séparation impérative

Le score professionnel n'intègre pas l'acceptation des candidatures depuis l'étranger ni l'aide au permis/visa. Ces deux éléments restent des états distincts : `CONFIRMEE`, `INFIRMEE`, `INCONNU`. `INCONNU` signifie qu'aucune preuve exploitable n'a été enregistrée. Seule une preuve liée à l'affirmation correspondante peut faire évoluer cet état.

## Profil de départ

- Identifiant : `bakary-camara`
- Métier : maçon coffreur-ferrailleur (métiers cibles connexes : coffreur, ferrailleur)
- Expérience déclarée : 17 ans
- Résidence pour les candidatures : Sénégal (`SN`)
- Compétences déclarées : maçonnerie, béton armé, ferraillage, coffrage, gros œuvre
- Langue déclarée : français

Le profil ne présume pas d'une maîtrise de l'italien, d'un permis de conduire, d'un permis de travail européen ou d'une autorisation de séjour.

## Limites

- La correspondance du titre utilise une normalisation textuelle simple, pas un modèle sémantique multilingue.
- Les données de l'offre doivent provenir d'une source vérifiée et rester reliées à leur dossier de preuves.
- Le statut de permis/visa ne peut être confirmé par le matching.
- Aucun message, candidature ou contact n'est envoyé par ce module.

## Classement prudent des offres (v0.10.0)

Le module `kamou_vision.opportunities.ranking` classe les annonces à partir du
matching professionnel et de quatre contrôles indépendants : statut d'expiration,
vérification de l'employeur, vérification de l'offre, acceptation des candidatures
depuis l'étranger et aide au permis/visa.

Les recommandations possibles sont `PRIORITAIRE_A_ETUDIER`,
`A_CONFIRMER_AVANT_CANDIDATURE`, `CORRESPONDANCE_PARTIELLE`,
`FAIBLE_CORRESPONDANCE`, `NON_ADAPTEE` et `EXPIREE`.

Une offre n'est prioritaire que si la correspondance professionnelle est forte,
l'offre est datée comme encore valide, l'employeur et l'annonce sont confirmés,
et l'acceptation depuis l'étranger ainsi que l'aide au permis/visa sont confirmées
séparément. Une date d'expiration absente reste inconnue et empêche le statut
prioritaire. Une annonce expirée est exclue. Un refus explicite de candidatures
internationales ou d'aide au permis/visa classe la piste comme non adaptée au
profil sans permis européen existant.

Le classement ne consulte pas Internet et ne crée aucune preuve. Il ordonne
uniquement les données déjà enregistrées. L'ordre est déterministe et conserve
l'ordre d'entrée en cas d'égalité.
