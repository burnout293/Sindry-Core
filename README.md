# Sindry Core

L’appli Android qui réunit les autres applis Sindry : Launcher, Wallpapers, News, Explorer et Icon Pack.
Usage personnel, sans compte ni publicité.

## Ce qu’elle fait

| | |
|---|---|
| **Liste** | chaque appli, sa version, et de quoi l’installer, la mettre à jour ou l’ouvrir |
| **Fiche** | les nouveautés de chaque version encore en ligne, les propriétés Android |
| **Mises à jour** | automatique, prévenir ou ne rien faire ; données mobiles au choix ; un seul réglage pour toutes |
| **Tuile rapide** | *MàJ Sindry* : combien de versions attendent, et les installer |
| **Diagnostic** | l’état et les plantages de chaque appli, avec un rapport à copier |
| **Sauvegarde** | les réglages de toutes les applis dans un seul fichier, sans mot de passe ni clé |
| **Apparence** | trois styles, à étendre à toutes les applis si on le veut |
| **Réglages** | une page par sujet et une recherche, comme dans les autres applis |

Chaque appli reste entière sans Core. Pour les mises à jour en commun, le diagnostic, la sauvegarde et
l’apparence, il faut une version de l’appli qui suit [le contrat](docs/CONTRAT.md) ; Core dit laquelle ne le fait pas encore.

## Bon à savoir

- La première mise à jour d’une appli par Core demande une confirmation. Ensuite, à partir d’Android 12, Android peut
  la laisser passer sans rien demander ; avant, il demande toujours ([détails et sources](docs/INSTALLATION-ANDROID.md)).
- Une mise à jour s’arrête à tout moment, seule ou avec toute la série, tant qu’Android n’a pas commencé à l’installer.
  Une demande d’Android sans réponse laisse la place à la suite au bout de 3 minutes, et peut être relancée.
- Quand Core se met à jour elle-même, Android la ferme. Il ne garantit pas de la rouvrir : une notification y ramène.
- En automatique, Core installe écran éteint, et seulement les applis qui savent dire qu’elles ne font rien d’important.
  Les autres sont annoncées.
- Pour chercher les versions, Core interroge GitHub une fois par jour, sans rien envoyer sur toi ni sur ton téléphone.
  Une version est refusée si son adresse, sa taille, son empreinte, son nom, son numéro ou sa signature ne conviennent pas.
- L’édition légère du Launcher reste légère.

## Autorisations

| Autorisation | Pour quoi | Demandée |
|---|---|---|
| Internet, état du réseau | chercher et télécharger les versions | |
| Installer des applis | installer les applis Sindry, et rien d’autre | à la première installation |
| Mettre à jour sans demander | quand Android l’accepte, pour les applis que Core a installées | |
| Notifications | annoncer les versions et les confirmations à donner | à la mise en route |
| Démarrage | garder la recherche du jour après un redémarrage | |

## Construire

JDK 17 ou plus récent et SDK Android.

```bash
./gradlew assembleDebug        # essai
./gradlew assembleRelease      # version signée, avec keystore.properties
./gradlew testDebugUnitTest lintDebug
./gradlew testDebugUnitTest -Pshots=/un/dossier   # garde une image de chaque écran
```

La clé de signature est **la même** pour toutes les applis Sindry : sans elle, Core ne peut ni les mettre à jour ni
leur parler. Elle n’est jamais dans les sources.

Publier : onglet *Actions*, *Publier*, *Run workflow*. GitHub teste, signe, contrôle et publie la version écrite dans
`app/build.gradle.kts`, avec le texte de `nouveautes/<version>.md`.

## Le code

Dans `app/src/main/java/io/github/burnout293/core/` :

| Dossier | Rôle |
|---|---|
| `update/` | versions sur GitHub, contrôles, installation l’une après l’autre, notifications |
| `link/` | le lien entre Core et les applis, à copier dans chacune ([mode d’emploi](app/src/main/java/io/github/burnout293/core/link/README.md)) |
| `data/` | la famille d’applis, les réglages, la sauvegarde |
| `tiles/` | la tuile rapide ; ne jamais renommer sa classe, elle disparaîtrait du volet |
| `ui/` | pages, panneaux, style commun |
| `HubProvider.kt`, `CoreLink.kt` | ce que Core répond aux autres applis, et à elle-même |

Composants : AndroidX et Kotlin (Apache 2.0), icônes [Lucide](licences/Lucide-ISC.txt) (ISC), police
[Archivo](licences/Archivo-OFL.txt) (OFL 1.1).
