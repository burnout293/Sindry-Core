# Mises à jour sans le Play Store

Demande de l'utilisateur (26/12/2026) : « Chaque appli regarde son repo. Le comportement est
configurable dans les applis : Mises à jour : Comportement : Automatique, Prévenir, Ne rien faire.
Si Automatique, autoriser l'utilisation des données mobiles ».

Ce qui n'est pas entre guillemets ci-dessus est un choix technique de la centrale.

## Réglages > Mises à jour

| Ligne | Contenu |
|---|---|
| **Comportement** | Automatique, Prévenir, Ne rien faire. Au départ : **Prévenir** |
| **Utiliser les données mobiles** | interrupteur, visible seulement en Automatique, éteint au départ |
| **Version x.y.z** | bouton « Vérifier maintenant », puis le résultat en clair |

- **Automatique** : l'appli télécharge et installe seule.
- **Prévenir** : une notification et une ligne dans cette section. Rien n'est téléchargé avant l'appui.
- **Ne rien faire** : aucune demande à GitHub, sauf avec « Vérifier maintenant ».

## Où regarder

`https://api.github.com/repos/burnout293/<Dépôt>/releases/latest`, sans compte, une fois par jour.
Dépôts : `Sindry-Launcher`, `Sindry-Wallpapers`, `Sindry-News`, `Sindry-Explorer`.

- `tag_name` : `v0.4.0`. Comparer les nombres un par un (0.10.0 est plus récent que 0.9.0).
- `body` : les nouveautés, en français, à montrer telles quelles.
- `assets` : prendre le fichier au nom exact `sindry-<appli>-<version>.apk`. Launcher léger :
  `sindry-launcher-<version>-legere.apk`. La version légère ne doit jamais installer la complète, ni
  l'inverse.
- 404 : rien n'est publié, l'appli est à jour. 403 ou 429 : réessayer le lendemain.
- Aucun identifiant envoyé : ni téléphone, ni compte, ni liste d'applis.

## Avant d'installer

Refuser le fichier, l'effacer et le dire simplement si un seul point échoue :

1. adresse en `https://github.com/burnout293/<Dépôt>/releases/download/` ;
2. taille annoncée par `size`, et 150 Mo au plus ;
3. empreinte `digest` (`sha256:…`) identique, quand GitHub la donne ;
4. même nom de paquet, `versionCode` strictement supérieur à la version installée ;
5. même certificat de signature que l'appli installée.

## Installer

- `PackageInstaller`, session `MODE_FULL_INSTALL`, `setAppPackageName`.
- Android 12 et suivants : `setRequireUserAction(USER_ACTION_NOT_REQUIRED)`. Une appli peut se mettre
  à jour elle-même sans confirmation. Le téléphone peut quand même la demander : toujours gérer
  `STATUS_PENDING_USER_ACTION`. En arrière-plan, passer alors par une notification.
- Android 8 à 11 : Android demande toujours de confirmer. Le dire dans la section en Automatique.
- La première fois, Android demande d'autoriser l'appli à installer. Ouvrir la bonne page
  (`ACTION_MANAGE_UNKNOWN_APP_SOURCES`) après une phrase d'explication, quand l'utilisateur choisit
  Automatique ou touche « Installer ». Jamais au démarrage.
- L'installation ferme l'appli. En Automatique, ne jamais installer pendant qu'on s'en sert :

| Appli | Attendre que |
|---|---|
| Launcher | l'écran soit éteint |
| Wallpapers | l'écran soit éteint ; vérifier ensuite que le fond animé est toujours en place |
| News | rien ne soit lu ni téléchargé, appli fermée |
| Explorer | aucun transfert, Accès PC et Envoi QR éteints, appli fermée |

## Autorisations

À ajouter si elles manquent : `REQUEST_INSTALL_PACKAGES`, `UPDATE_PACKAGES_WITHOUT_USER_ACTION`,
`POST_NOTIFICATIONS` (demandée seulement quand elle sert), `ACCESS_NETWORK_STATE`.

`ACCESS_NETWORK_STATE` est **obligatoire** : sans elle, une appli qui vise l'API 34 ou plus plante au
démarrage sur Android 14 et suivants, dès que la vérification quotidienne est planifiée (vu le
27/12/2026 sur le Launcher). Android 11 ne le montre pas : toujours essayer sur Android 14 ou plus.

**Ne jamais ajouter** `RECEIVE_SMS`, `READ_SMS`, un service d'accessibilité ou un accès aux
notifications : Play Protect bloque les applis qui en déclarent hors du Play Store. Seul le Launcher
complet en a, et c'est voulu.

Vérification quotidienne avec `JobScheduler`, sans nouvelle dépendance. En Automatique sans données
mobiles, attendre un réseau non facturé (`NETWORK_TYPE_UNMETERED`).

## Publier

Chaque dépôt a un workflow « Publier » (`.github/workflows/publier.yml`), lancé à la main par
l'utilisateur : il teste, signe avec le secret `SIGNATURE_ZIP`, contrôle, publie et retire les anciennes
versions (3 derniers correctifs, dernière de la mineure précédente, dernière de la majeure précédente).

Les conversations des applis poussent leur code et écrivent les nouveautés dans
`nouveautes/<versionName>.md`. Elles **ne créent ni release ni tag** et ne demandent jamais la clé. La
centrale relit, signe et essaie chaque version avant que l'utilisateur ne la publie.

## Reprendre le code de News

Dossier `app/src/main/java/io/github/burnout293/news/update/` de `Sindry-News`, commit `2ff42c1`, avec
son `README.md`. L'écran se refait avec les composants de chaque appli. Deux points à adapter :

- `hand()` abandonne toutes les sessions `PackageInstaller` de l'appli. Dans Explorer, ne toucher que
  celles dont `appPackageName` est Explorer : les autres sont des APK que l'utilisateur installe.
- `visible` sert à deux choses : attendre avant d'installer, et ouvrir directement la confirmation
  d'Android. Pour le Launcher et Wallpapers, attendre l'écran éteint, mais n'ouvrir la confirmation que
  si un écran de l'appli est devant ; sinon, notification (Android bloque l'ouverture en arrière-plan).

## À essayer dans chaque appli

Le téléchargement se teste contre un petit serveur local, dans les tests seulement : pas d'adresse
réglable dans l'APK livré. Vérifier les cinq refus ci-dessus, la version égale ou plus ancienne, la
coupure du réseau, les trois comportements et l'interrupteur des données mobiles.

## Vu pendant les essais du 27/12/2026 (APK signés, Android 14, faux GitHub local)

- **Sans l'accord d'installer**, ne pas passer par la page d'Android : elle se referme après l'accord et
  rien ne s'installe. Annoncer la version et ouvrir Réglages > Mises à jour (fait par le Launcher).
- **Fond animé** : Android ne lui laisse que 10 s pour revenir après une mise à jour, puis remet le sien.
  Wallpapers 0.4.0 le détecte et prévient une minute après (essayé, perte par dépassement des 10 s).
- Outils de la centrale : `essai-mises-a-jour/`. Ne jamais compiler deux applis à la fois : le premier
  script fini arrête le compilateur de l'autre. Ne pas démarrer l'émulateur pendant une compilation.
- **État le 27/12/2026** : News 0.4.1, Launcher 0.3.0, Explorer 1.3.0 et Wallpapers 0.4.0 sont en ligne et savent se
  mettre à jour. Reste à essayer : un vrai téléphone et le workflow « Publier ».
- **Publication** (demandes du 27/12/2026) : chaque rapport de la centrale donne en section E les liens directs des versions
  pas encore en ligne : la page du workflow « Publier » de chaque dépôt.
