# Contrat entre Sindry Core et les autres applis (version 1)

Relais des mises à jour, diagnostic, sauvegarde et style. Chaque appli reste entière sans Core, et Core
fonctionne avec une appli qui ne connaît pas encore ce contrat : elle dit alors ce qui manque.

Le code à copier dans chaque appli est `app/src/main/java/io/github/burnout293/core/link/` de ce dépôt
(même principe que `update/` : rien n'y dépend de l'appli). Core l'utilise pour elle-même.

## Qui a le droit

Une autorisation de niveau signature, `io.github.burnout293.CORE`. **Les cinq applis la déclarent et la demandent**,
pour que l'ordre d'installation ne compte pas :

```xml
<permission android:name="io.github.burnout293.CORE" android:protectionLevel="signature" />
<uses-permission android:name="io.github.burnout293.CORE" />
```

Chaque fournisseur porte `android:permission="io.github.burnout293.CORE"` et vérifie en plus l'appelant dans son code.
Une version d'essai signée avec une autre clé ne peut pas cohabiter avec une version signée : désinstaller avant.

## Ce que Core demande à une appli

Fournisseur `<paquet>.core`, méthode `call()`. Toute réponse porte `ok` (booléen) et, si `ok` est faux, `message`
(une phrase courte en français). Méthode inconnue : `ok` faux, jamais d'exception.

| Méthode | Extras | Réponse |
|---|---|---|
| `hello` | | `contract` (entier, 1), `methods` (String[]) |
| `may_install` | | `ok` vrai si fermer l'appli maintenant ne coupe rien ; sinon `message` dit quoi |
| `status` | | `lines` (String[], « Fond animé : en place »), `crashes` (texte JSON, voir plus bas) |
| `clear_crashes` | | |
| `export` | `file` (ParcelFileDescriptor, écriture) | y écrit ses réglages |
| `restore` | `file` (ParcelFileDescriptor, lecture) | remplace ses réglages, ou n'y touche pas si le fichier ne va pas |

- `may_install` reprend le tableau « Attendre que » de `MISES-A-JOUR.md`. L'écran éteint est vérifié par Core.
- `crashes` : les cinq derniers plantages, `[{"time":0,"version":"","android":0,"trace":""}]`. Aucun contenu personnel
  dans `status` : ni titre, ni nom de fichier, ni adresse, ni nom de Wi-Fi. Le rapport est fait pour être copié ailleurs.
- `export` : le même texte que la sauvegarde de l'appli. **Jamais** de mot de passe, de clé ni de jeton.

## Ce qu'une appli demande à Core

Fournisseur `io.github.burnout293.core.hub`, méthode `call()`. Core absente ou muette : l'appli continue seule.

| Méthode | Réponse |
|---|---|
| `relay` | `on` : Core s'occupe des mises à jour de l'appli qui appelle |
| `style` | `on` : suivre Core ; `style` : `GLASS`, `INK` ou `WALLPAPER` ; `color` (entier, facultatif) : couleur à utiliser à la place de celle du fond d'écran |

- **Relais** : demander au démarrage et avant chaque recherche. Si `on` est vrai, ne rien chercher, annoncer ni installer.
  Réglages > Mises à jour montre alors « Sindry Core s'occupe des mises à jour » et un bouton qui ouvre Core.
  Le réglage de l'appli est gardé pour le jour où Core s'en va.
- **Style** : demander au démarrage, puis à chaque signal sur `content://io.github.burnout293.core.hub/style`.
  Si `on` est vrai, la section Apparence renvoie à Core. Le choix propre à l'appli est gardé.
- Android 11 et suivants : déclarer `<queries><package android:name="io.github.burnout293.core" /></queries>`.

## Par appli

| Appli | À prévoir |
|---|---|
| Launcher | `export` et `restore` existent (`ConfigStore`). Édition légère : même contrat |
| News | `export` et `restore` existent (`Store`), sans la clé d'IA |
| Wallpapers | pas de sauvegarde trouvée dans le code : réglages, favoris et playlists ; pas les vidéos |
| Explorer | pas de sauvegarde trouvée dans le code : accueil, raccourcis, préférences ; pas les mots de passe ni les comptes |

## Le fichier de sauvegarde

```json
{"format":"sindry","version":1,"date":"2026-12-27","apps":{"launcher":{"version":"0.3.0","settings":"…"}}}
```

`settings` est le texte rendu par `export`, sans y toucher. Une appli absente du téléphone est laissée de côté et annoncée.
