# Catalogue des sources institutionnelles — Italie

Version documentaire : 0.7.0 (26 novembre 2026)

Ce catalogue identifie des sources officielles et définit strictement les affirmations qu'elles peuvent alimenter. **Il ne signifie pas que les pages ont été collectées automatiquement, ni qu'une entreprise ou une offre est déjà vérifiée.** Les extraits et dates exactes doivent être conservés au moment de chaque future collecte.

## Sources retenues

| ID | Source / domaine exact | Affirmations pouvant être documentées | Ce que la source ne prouve pas | Accès / précaution |
|---|---|---|---|---|
| `it_registro_imprese` | Registro Imprese — `registroimprese.it` | Existence juridique, identité et statut d'une entreprise à partir d'une fiche pertinente et à jour | Domaine officiel d'un site d'entreprise, offre active, contact de recrutement, activité BTP réelle sur un chantier, recrutement hors UE, acceptation d'un candidat du Sénégal, visa | Recherche via Telemaco : inscription utilisateur gratuite; visure, certificats et blocs documentaires peuvent être payants. Contrôler dénomination, siège, identifiants et date. |
| `it_unioncamere` | Unioncamere — `unioncamere.gov.it` | Cadre institutionnel du registre des entreprises | Ne remplace pas la vérification d'une entreprise particulière et ne prouve aucune intention de recrutement | Source explicative; renvoie au registre officiel. |
| `it_min_lavoro_flussi` | Ministère du Travail — `lavoro.gov.it` | Cadre réglementaire du Decreto Flussi, quotas et calendrier publiés | Existence d'une offre, disponibilité d'un quota individuel, recrutement hors UE par une entreprise précise, candidature acceptée depuis le Sénégal | Pages publiques; chaque information doit être datée et rapprochée du texte/circulaire applicable. |
| `it_portale_ali` | Portail ALI — `portaleservizi.dlci.interno.it` | Existence du portail et procédure administrative accessible à l'employeur habilité | Offre d'emploi, engagement d'un employeur, disponibilité d'un quota ou visa accordé au candidat | Accès authentifié pour les démarches. Pas de connexion automatisée, contournement de CAPTCHA ou de contrôle d'accès. |
| `it_esteri` | Ministère des Affaires étrangères — `esteri.it` | Règles générales de visa, procédure, pièces et orientation vers le portail Visa for Italy | Éligibilité personnelle définitive, existence d'un employeur sponsor, offre active ou acceptation d'un candidat par une entreprise | Vérifier nationalité, résidence effective, motif et consulat compétent dans l'outil officiel. |
| `it_lavoro_per_te` | Région Emilia-Romagna — `lavoroperte.regione.emilia-romagna.it` | Existence d'une offre publiée sur le portail | Existence juridique complète de l'entreprise, authenticité du contact employeur, recrutement hors UE, acceptation des candidatures depuis le Sénégal, permis ou visa | Certaines fonctions nécessitent une inscription. Vérifier identifiant, date, état actif et modalités de candidature. |

## Références institutionnelles consultées

- Registro Imprese : <https://www.registroimprese.it/it/l-anagrafe-nazionale-delle-imprese>
- Unioncamere : <https://unioncamere.gov.it/registro-imprese-e-semplificazione/registro-delle-imprese-e-anagrafi-camerali>
- Decreto Flussi 2026–2028, Ministère du Travail (16 octobre 2025) : <https://lavoro.gov.it/notizie/pagine/decreto-flussi-2027-pubblicata-la-circolare-con-le-indicazioni-operative>
- Procédures Flussi, Ministère de l'Intérieur : <https://www.interno.gov.it/it/servizi/servizi-line/procedure-flussi>
- Portail ALI : <https://portaleservizi.dlci.interno.it/AliSportello/ali/home.htm>
- Entrée et visas, Ministère des Affaires étrangères : <https://www.esteri.it/en/ministero/sportello_info/domandefrequenti/sezione_visti_entrare_in_italia/>
- Offres régionales Lavoro per Te : <https://lavoroperte.regione.emilia-romagna.it/>

## Point de calendrier au 26 novembre 2026

Le décret triennal 2026–2028 prévoit 164 850 entrées en 2026, 165 850 en 2027 et 166 850 en 2028. Le Ministère du Travail a publié le 1er octobre 2026 la circulaire opérationnelle pour 2027 : 76 200 entrées non saisonnières, 89 000 saisonnières et 650 autonomes, soit 165 850 au total. La précompilation est annoncée du 23 octobre au 7 décembre 2026 sur ALI. Les click days sont annoncés le 12 janvier 2027 (agriculture saisonnière), le 9 février (tourisme saisonnier), le 16 février (travail non saisonnier des secteurs prévus par l’article 6, paragraphe 1) et le 18 février (assistance familiale). Ces dates ne prouvent pas qu’un poste de maçon est éligible à une catégorie précise : le rattachement sectoriel et les conditions du dossier employeur doivent être contrôlés dans le texte applicable. Ces chiffres sont des quotas nationaux par catégories : ils ne garantissent ni un quota disponible au moment d'une demande ni l'éligibilité d'un candidat particulier.

**À vérifier avant toute conclusion pour Bakary Camara :** la catégorie et le secteur exacts auxquels un poste de maçon/coffreur-ferrailleur pourrait être rattaché; les conditions applicables à un employeur demandeur; la répartition territoriale et la disponibilité réelle des quotas; et les démarches consulaires pour une personne résidant au Sénégal. Le catalogue ne présume pas qu’un poste donné est éligible, ni qu’un employeur accepte une candidature depuis le Sénégal.

## Règles de qualification obligatoires

1. Une source ne soutient que les affirmations explicitement listées dans `supported_claims`.
2. Une affirmation listée dans `cannot_prove` ne peut jamais être confirmée par cette source seule.
3. Le domaine officiel d'un ministère ne transforme pas automatiquement une page tierce en source gouvernementale.
4. Une offre affichée n'est pas nécessairement encore active : contrôler l'identifiant, la date, le statut et le lien de candidature.
5. Une entreprise inscrite au registre n'est pas nécessairement en activité opérationnelle dans le BTP ni en recrutement.
6. « Recrute des étrangers », « accepte les candidatures depuis le Sénégal » et « fournit une procédure de permis/visa » sont trois affirmations distinctes.
7. Si la preuve manque ou si la page est inaccessible, conserver `INCONNU` ou `A_CONFIRMER`; ne pas inférer une réponse positive ou négative.

## Limites techniques actuelles

Le catalogue Python est une liste documentaire statique. Il n'est pas branché à une collecte en direct. `DEFAULT_SOURCES` reste vide : le catalogue italien n'autorise pas encore le fetcher à accéder à ces sites. Le fetcher conserve par ailleurs la limite DNS-rebinding décrite dans `COLLECTION_POLICY.md`. Pas de scraping derrière authentification, CAPTCHA ou restrictions d'accès.
