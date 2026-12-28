# Contrat entre Sindry Core et les autres applis (version 1)

Relais des mises à jour, diagnostic, sauvegarde et style. Chaque appli reste entière sans Core, et Core
fonctionne avec une appli qui ne connaît pas encore ce contrat : elle dit alors ce qui manque.

Le code à copier dans chaque appli est `app/src/main/java/io/github/burnout293/core/link/` de ce dépôt
(même principe que `update/` : rien n'y dépend de l'appli). Core l'utilise pour elle-même.

## Qui a le droit

Les applis signées avec la même clé, et elles seules. Aucune autorisation à déclarer : Android peut retirer une autorisation
« signature » à toutes les applis quand celle qui l'a apportée est désinstallée.

- Les fournisseurs sont exportés, sans autorisation. `call()` vérifie d'abord l'appelant (`AppLink.family`, même signature)
  et lève `SecurityException` sinon.
- `query`, `insert`, `update`, `delete` et `openFile` ne donnent jamais rien.
- Android 11 et suivants : chaque appli déclare `<queries><package android:name="io.github.burnout293.core" /></queries>`.

## Ce que Core demande à une appli

Fournisseur `<paquet>.core`, méthode `call()`. Toute réponse porte `ok` (booléen) et, si `ok` est faux, `message`
(une phrase courte en français). Méthode inconnue : `ok` faux, jamais d'exception.

| Méthode | Extras | Réponse |
|---|---|---|
| `hello` | | `contract` (entier, 1), `methods` (String[]) |
| `may_install` | | `ok` vrai si fermer l'appli maintenant ne coupe rien ; sinon `message` dit quoi, en minuscule et sans point final (« une lecture est en cours ») : Core écrit « Pas maintenant : une lecture est en cours. » |
| `status` | | `lines` (String[], « Fond animé : en place »), `crashes` (texte JSON, voir plus bas) |
| `clear_crashes` | | |
| `export` | `file` (ParcelFileDescriptor, écriture) | y écrit ses réglages |
| `restore` | `file` (ParcelFileDescriptor, lecture) | remplace ses réglages, ou n'y touche pas si le fichier ne va pas |

- `may_install` reprend le tableau « Attendre que » de `MISES-A-JOUR.md`. L'écran éteint est vérifié par Core.
- `crashes` : les cinq derniers plantages, `[{"time":0,"version":"","android":0,"trace":""}]`. Aucun contenu personnel
  dans `status` : ni titre, ni nom de fichier, ni adresse, ni nom de Wi-Fi. Le rapport est fait pour être copié ailleurs.
  Les messages d'erreur ne sont jamais gardés, seulement les noms de classe et les lignes de pile, causes comprises.
- `restore` : tout lire, vérifier, puis remplacer d'un coup. Core demande l'accord de l'utilisateur avant.
- `export` et `restore` : 16 Mo au plus, refusé au-delà des deux côtés.
- `export` : le même texte que la sauvegarde de l'appli. **Jamais** de mot de passe, de clé ni de jeton.

## Ce qu'une appli demande à Core

Fournisseur `io.github.burnout293.core.hub`, méthode `call()`. Core absente : l'appli continue seule.

| Méthode | Réponse |
|---|---|
| `relay` | `on` : Core s'occupe des mises à jour de l'appli qui appelle ; faux tant que sa mise en route n'est pas finie |
| `style` | `on` : suivre Core ; `style` : `GLASS`, `INK` ou `WALLPAPER` ; `color` (entier, facultatif) : couleur à utiliser à la place de celle du fond d'écran |

- **Attente** : 4 s au plus, hors du fil principal. Sans réponse, le dernier état connu reste vrai (`Hub.relayed`, `Hub.looked`,
  lisibles tout de suite). Core désinstallée ou désactivée : il est oublié, l'appli reprend seule.
- **Retour à l'écran** : redemander `relay` et `style` à chaque fois. `Hub.watch` ne s'enregistre pas si Core est installée plus tard.
- **Core reconnue** : installée, activée et signée avec la même clé. Une autre appli pourrait prendre son nom.
- **Relais** : demander au démarrage et avant chaque recherche. Si `on` est vrai, ne rien chercher, annoncer ni installer.
  Réglages > Mises à jour montre alors « Sindry Core s'occupe des mises à jour » et un bouton qui ouvre Core.
  Le réglage de l'appli est gardé pour le jour où Core s'en va.
- **Style** : demander au démarrage, à chaque retour à l'écran, puis à chaque signal sur `content://io.github.burnout293.core.hub/style`.
  Si `on` est vrai, la section Apparence renvoie à Core. Le choix propre à l'appli est gardé.

## Par appli

| Appli | À prévoir |
|---|---|
| Launcher | `export` et `restore` existent (`ConfigStore`). Édition légère : même contrat |
| News | `export` et `restore` existent (`Store`), sans la clé d'IA |
| Wallpapers | `GuardWork` continue sous le relais (`MY_PACKAGE_REPLACED`). Core l'installe après les autres et attend 12 s avant sa propre mise à jour. Pas de sauvegarde trouvée dans le code : réglages, favoris et playlists ; pas les vidéos |
| Icon Pack | parle le contrat dès sa première version. Identifiant `icon-pack`, paquet `io.github.burnout293.iconpack` |
| Explorer | pas de sauvegarde trouvée dans le code : accueil, raccourcis, préférences ; pas les mots de passe ni les comptes |

## Le fichier de sauvegarde

Une appli absente du fichier est laissée comme elle est. Une appli que Core ne connaît pas est ignorée.

```json
{"format":"sindry","version":1,"date":"2026-12-27","apps":{"launcher":{"version":"0.3.0","settings":"…"}}}
```

`settings` est le texte rendu par `export`, sans y toucher. Une appli absente du téléphone est laissée de côté et annoncée.
