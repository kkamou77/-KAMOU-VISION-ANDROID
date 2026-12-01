# Politique de collecte — v0.5.0

## Périmètre
La collecte est limitée aux sources enregistrées explicitement dans `collection.sources.Source`.
Le registre réseau `DEFAULT_SOURCES` reste vide. Le catalogue italien est documentaire et
n'autorise pas à lui seul les requêtes réseau.

## Garde-fous du transport
- HTTPS seulement, port 443 seulement et URL sans identifiants ;
- hôte exact présent dans la liste autorisée de la source ;
- résolution DNS unique avant connexion ;
- rejet de toute réponse DNS contenant une IP non publique, y compris les réponses mixtes ;
- connexion TCP directe à l'IP publique sélectionnée, sans nouvelle résolution DNS ;
- validation TLS standard conservée avec le nom d'hôte original (SNI et certificat) ;
- redirections non suivies ;
- délai et volume maximal de réponse configurables ;
- types MIME textuels uniquement ;
- rejet des réponses vides et extraction HTML sans script/style.

## Ce que le collecteur ne garantit pas
Il ne prouve ni l'exactitude, ni l'actualité, ni la complétude ou la valeur juridique du contenu.
Il ne confirme pas qu'une offre est active, qu'un employeur recrute hors UE ou depuis le Sénégal,
ni qu'un permis ou visa sera accordé. La qualification de la preuve demeure indépendante.

## Limites résiduelles et conditions d'exploitation
Le transport épingle l'IP issue de la résolution contrôlée, ce qui supprime la seconde résolution
DNS au moment de la connexion. La validation TLS porte toujours sur le hostname demandé.
Le mécanisme doit encore être éprouvé dans un environnement réseau réel et surveillé.
Le collecteur n'est pas un proxy généraliste : ne pas accepter d'URL arbitraires, ne pas activer
les sources du catalogue sans revue des domaines et des conditions d'accès, et ne pas contourner
les authentifications, CAPTCHA ou restrictions des sites.

## Provenance requise avant usage métier
Toute intégration devra enregistrer l'URL demandée, l'URL finale, l'heure UTC, le statut HTTP,
le type MIME, l'identifiant de source, l'adresse IP réellement utilisée et l'extrait exact.
Une erreur réseau, une redirection, un contenu non textuel ou une réponse vide ne devient jamais
une preuve positive.
