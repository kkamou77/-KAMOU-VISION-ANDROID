# Politique de confidentialité — KAMOU VISION

Dernière mise à jour : 3 décembre 2026

## 1. Données enregistrées sur le téléphone

Les candidats peuvent consulter le catalogue sans créer de compte. Les informations qu'ils saisissent dans leur profil professionnel (nom, métier, expérience, compétences, langues, nationalité, pays de résidence, e-mail et téléphone) sont conservées dans les préférences privées de l'application sur leur appareil et ne sont pas envoyées au catalogue public. L'espace employeur est distinct et nécessite un compte.

Sont également conservés localement :
- les favoris et les statuts de suivi des candidatures ;
- les identifiants d'opportunités déjà vus pour éviter les notifications répétées ;
- les préférences d'affichage, dont le mode sombre ;
- l'adresse HTTPS du serveur si l'utilisateur la modifie ;
- l'état de la première synchronisation.

Ces données ne sont pas incluses dans les requêtes de lecture du catalogue public. KAMOU VISION ne téléverse pas le profil, le CV ou les documents d'identité vers son API.

## 2. Données transmises lorsque les fonctions concernées sont utilisées

- **Compte employeur :** l'adresse e-mail, le nom de l'entreprise et un mot de passe sont transmis au serveur pour créer le compte. Le serveur conserve un dérivé sécurisé du mot de passe, pas le mot de passe en clair. Le jeton de session est conservé sur le téléphone sous forme chiffrée avec Android Keystore.
- **Annonces employeur :** le titre du poste, la région, la ville, la description et, si l'employeur choisit de l'ajouter, les coordonnées GPS du chantier sont transmis au serveur. Une annonce est soumise à modération avant publication.
- **Signalements :** le motif et les précisions saisis pour signaler une annonce sont transmis au serveur.
- **Recherche locale :** si le candidat active volontairement le GPS et lance une recherche de proximité, les coordonnées sont envoyées dans la requête de recherche. Elles ne servent pas à suivre le candidat en arrière-plan.
- **Effacement :** l'effacement dans l'application supprime les données locales et la session employeur sur le téléphone. Il ne supprime pas les comptes, annonces ou signalements déjà transmis au serveur; une demande distincte doit être adressée au responsable du service.

## 3. Réseau et synchronisation

L'application consulte en lecture seule le catalogue public des opportunités par HTTPS. La synchronisation périodique utilise Android WorkManager. Le serveur reçoit les requêtes techniques nécessaires et peut traiter les journaux habituels (par exemple adresse IP, heure et métadonnées de requête) selon les règles de l'hébergeur.

L'application n'exige pas de permission de localisation, de contacts, de caméra ou de fichiers pour ses fonctions actuelles.

## 4. Recherche vocale

Si l'utilisateur choisit la recherche vocale, Android lance le service de reconnaissance vocale disponible sur l'appareil. Selon le service et les réglages du téléphone, le traitement de la voix peut être effectué par un fournisseur tiers. Consulter ses conditions et paramètres de confidentialité.

## 5. Notifications

Les notifications d'opportunités sont générées localement après la synchronisation. L'autorisation de notification Android peut être refusée dans les réglages du téléphone. Aucun service publicitaire ou de suivi comportemental n'est intégré intentionnellement.

## 6. Liens externes et candidatures

Lorsqu'un utilisateur ouvre une annonce, un portail officiel ou un site d'employeur, il quitte l'application et accède à un service tiers. Les données saisies ou les documents transmis sur ce service relèvent de sa propre politique de confidentialité. KAMOU VISION ne reçoit pas les candidatures et ne contacte pas les employeurs.

## 7. Contrôle et effacement

Dans le menu de l'application, la rubrique « Confidentialité et effacement des données » permet de supprimer le profil, les favoris, le suivi des candidatures et les préférences locales de KAMOU VISION. Cette opération ne supprime pas les données déjà transmises à des services tiers, ni l'historique du navigateur. La désinstallation de l'application supprime également ses données locales selon le fonctionnement d'Android.

## 8. Sécurité et limites

Les connexions à l'API exigent HTTPS. Les données locales sont conservées dans l'espace privé de l'application, mais elles ne sont pas présentées comme chiffrées de bout en bout. La protection dépend aussi de la sécurité du téléphone, de son verrouillage et de la version Android.

## 9. Modifications et contact

Cette politique doit être révisée avant toute fonction qui transmettrait des données personnelles ou introduirait des comptes, des candidatures en ligne ou des services tiers supplémentaires.

Pour signaler un problème, ouvrir une issue dans le dépôt GitHub KAMOU VISION. Ne jamais publier de document d'identité, mot de passe, CV ou donnée sensible dans une issue publique.
