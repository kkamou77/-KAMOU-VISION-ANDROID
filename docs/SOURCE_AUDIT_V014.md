# Audit documentaire des sources italiennes — v0.14.0

Date de contrôle documentaire : **26 novembre 2026**.

Cet audit confirme l'existence des références institutionnelles et précise leur portée. Il ne constitue pas un test HTTP depuis l'environnement d'exécution, ne confirme aucune offre d'emploi et n'active aucun connecteur. Les pages protégées ne doivent pas être automatisées.

| Source | Référence officielle examinée | Usage probatoire limité | Limite d'accès / d'interprétation |
|---|---|---|---|
| Registro Imprese / InfoCamere | https://www.registroimprese.it/it/l-anagrafe-nazionale-delle-imprese | Existence et données légales d'une entreprise inscrite | Certaines extractions peuvent être payantes; ne prouve ni offre ni recrutement international. |
| Unioncamere | https://unioncamere.gov.it/registro-imprese-e-semplificazione/registro-delle-imprese-e-anagrafi-camerali | Rôle institutionnel et fonctionnement du registre | Source explicative; les données d'entreprise sont consultées via Registro Imprese. |
| Ministero del Lavoro — Decreto Flussi | https://www.lavoro.gov.it/notizie/pagine/decreto-flussi-2027-pubblicata-la-circolare-con-le-indicazioni-operative | Règles générales, quotas, calendrier administratif | Ne prouve ni disponibilité de quota individuel, ni volonté d'un employeur, ni visa individuel. |
| Portale Servizi ALI — Ministero dell'Interno | https://portaleservizi.dlci.interno.it/AliSportello/ali/home.htm | Portail administratif et calendrier de précompilation / dépôt | Authentification SPID/CIE et espace réservé; aucune tentative de connexion ou d'automatisation. |
| Ministero degli Affari Esteri | https://www.esteri.it/en/ministero/sportello_info/domandefrequenti/sezione_visti_entrare_in_italia/ | Informations officielles sur les visas et orientation vers Visa per l'Italia | Les règles doivent être vérifiées selon nationalité, résidence et motif; ne prouve pas une embauche. |
| Lavoro per Te — Emilia-Romagna | https://lavoroperte.regione.emilia-romagna.it/ | Publication d'offres de la plateforme régionale | Une offre doit être examinée individuellement; le portail ne prouve pas l'acceptation d'un candidat résidant au Sénégal. |

## Décision technique

- Six sources sont inscrites dans `kamou_vision.collection.source_registry`.
- Les domaines et références sont contrôlés structurellement et datés.
- **0 source réseau activée** et **0 flux RSS/Atom réel homologué** dans cette version.
- Le collecteur HTTPS existant reste en mode explicitement autorisé par source; `DEFAULT_SOURCES` demeure vide.
- Toute activation future exige un contrôle des conditions d'accès, un endpoint public précis, un test réseau réussi, une limite de fréquence et une nouvelle revue humaine.

## Références de contrôle

- Ministero del Lavoro, publication Decreto Flussi 2027 (1 octobre 2026) : https://www.lavoro.gov.it/notizie/pagine/decreto-flussi-2027-pubblicata-la-circolare-con-le-indicazioni-operative
- Circolari e disposizioni attuative : https://lavoro.gov.it/temi-e-priorita/immigrazione/focus-on/ingresso-e-soggiorno-per-lavoro-in-italia/pagine/circolari-e-disposizioni-attuative
- Registro Imprese, Anagrafe Nazionale : https://www.registroimprese.it/it/l-anagrafe-nazionale-delle-imprese
- Unioncamere, Registro delle Imprese : https://unioncamere.gov.it/registro-imprese-e-semplificazione/registro-delle-imprese-e-anagrafi-camerali
- Portale ALI, avvisi e procédure 2027 : https://portaleservizi.dlci.interno.it/AliSportello/ali/home.htm
- MAECI, Entrare in Italia : https://www.esteri.it/it/ministero/sportello_info/domandefrequenti/sezione_visti_entrare_in_italia/
- Regione Emilia-Romagna, FAQ lavoro et liens vers les offres : https://www.regione.emilia-romagna.it/urp/domande-frequenti-faq/lavoro


## Complément v0.16.0 — endpoint RSS du Ministère du Travail

Le lien `RSS` du pied de page de la page d'accueil officielle `https://www.lavoro.gov.it/` a été suivi le 26 novembre 2026. Il pointe vers :

`https://www.lavoro.gov.it/_layouts/15/Lavoro.Web/AppPages/RSS`

La consultation web de cette URL a signalé le type MIME `application/rss+xml`, sans rendre le contenu lisible dans cet outil. Le test de `FeedConnector` depuis l'environnement local a échoué avant la requête HTTP avec `Hôte privé, local ou non résolu : requête bloquée`, en raison de l'indisponibilité de la résolution DNS sortante.

**Décision :** endpoint inscrit comme candidat dans le registre v0.16.0, mais non homologué et non activé (`collection_enabled=false`). Aucun élément de flux n'a été importé; aucune preuve métier n'a été créée. La prochaine homologation nécessite un test réseau réussi depuis un environnement autorisé, l'inspection du XML, la validation des liens d'articles et un contrôle de fréquence.
