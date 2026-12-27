# Page Réglages commune aux applis Sindry pour Android

Choix de l'utilisateur (27/12/2026) : « option A. Mais pour les pages vides comme News > Apparence où y a que 3 options
on peut se permettre de rajouter un peu de contenu genre un aperçu ou quelques descriptions supplémentaires ».

Maquette à suivre, privée, lisible avec `read_artifact` : https://claude.ai/artifact/2Rsm1AzZ4JC2hTjPDdPH4A
(`#a-news`, `#a-launcher-accueil`, `#a-explorer-tuiles-rapides`…). Les valeurs y sont des exemples. **Le code de l'appli gagne**
quand la maquette dit autre chose : signale l'écart à la centrale.

## Le principe
1. **Une liste de rubriques.** Chaque ligne : icône, nom, et l'état actuel en gris (« Verre flouté », « Prévenir, version 0.4.1 »).
   Les rubriques propres à l'appli d'abord, puis le titre « L'appli » et le bloc commun.
2. **Une page par rubrique**, avec retour et loupe en haut. Retour ferme la page, puis les réglages, et retrouve la même place.
3. **Une recherche** en haut de la liste et dans chaque page : sans accents, sans majuscules, « wifi » trouve « Wi-Fi ».
   Ordre des résultats : nom de page, titre de section, réglage, puis explications. Toucher un résultat ouvre la page au bon endroit.
4. Le titre d'une section ne répète pas celui de la page.
5. Une appli qui ouvre déjà un réglage précis (tuile, notification, autre appli) ouvre maintenant la bonne page.

## Bloc commun « L'appli », toujours dans cet ordre
| Page | Icône | Contenu |
|---|---|---|
| Apparence | `palette` | trois aperçus côte à côte, une phrase sur le choix fait |
| Tuile rapide ou Tuiles rapides | `layout_grid` | aperçu du volet, bouton d'ajout, ce que fait un appui |
| Mises à jour | `refresh_cw` | trois comportements expliqués, données mobiles, vérifier, nouveautés de la version installée |
| Sauvegarde | `upload` | exporter, restaurer, ce qui est dans le fichier et ce qui n'y est pas |
| À propos | `info` | icône, nom, version, vie privée, page GitHub, licences |

Une page sans objet n'existe pas (pas de tuile dans le Launcher). Wallpapers et Explorer n'ont pas encore de sauvegarde :
leur page Sauvegarde arrive avec `export` et `restore` du contrat. Avec Sindry Core, Apparence et Mises à jour renvoient à Core
quand elle s'en occupe (voir `CONTRAT.md`) : une phrase et un bouton « Ouvrir Sindry Core ».

## Pages courtes
Une page qui ne remplit pas l'écran peut recevoir, dans cet ordre de préférence :
- **un aperçu** qui montre l'effet du choix et change avec lui. Dessiné en Compose avec les couleurs de `Look.of` et les vraies
  positions, jamais une image enregistrée ;
- **une phrase par choix**, dans des lignes à bouton rond ;
- **ce que ça fait, ce qui est compris, ce qui ne l'est pas**, en trois à cinq lignes courtes.

Tout ce qui est écrit doit être vrai dans le code. Pas de réglage inventé pour remplir. Une page reste courte s'il n'y a rien
d'utile à ajouter. Les aperçus sont décoratifs pour TalkBack : c'est le nom du choix qui est lu, avec son état.

## Par appli
**News** : Mon fil (thèmes, sources, ordre, articles lus) ; Goûts et filtres (sujets, tags, mots, sources bloquées) ; Lecture
(ouvrir un article, hors connexion) ; Notifications et calme ; Mon IA. Apparence reçoit aussi la taille du texte avec un exemple :
le même réglage que dans la page de lecture, qui le garde.

**Launcher** : Mise en route (étapes, gestes de départ, déplacer une icône) ; Accueil (six dispositions en miniature, dessinées avec
`Placement.kt` ; fond d'écran) ; Gestes ; Icônes (aperçu qui suit pack, forme et pastilles) ; Applications (catégories, cachées) ;
Recherche ; Actualités. « Masquer les barres d'Android » va dans Apparence. Même page dans l'édition légère, sans ce qu'elle n'a pas.

**Wallpapers** : Batterie et fluidité ; Changer de fond (listes, double appui) ; Écran de verrouillage. Dans le volet, une tuile pas encore
ajoutée est en pointillé. Rendu du fond, gestes et fonctions inchangés.

**Explorer** : Accueil (liste ou grille en aperçu) ; Dossiers et corbeille (trois vues en aperçu ; Colonnes est un tableau nom, date, taille) ;
Accès PC (des raccourcis vers ses réglages, qui restent où ils sont) ; Sécurité et root (« Écriture en root » seulement si l'accès root est actif).

**Core** : relais, style commun et sauvegarde commune prennent la place de Mises à jour, Apparence et Sauvegarde dans le même bloc commun.

## À essayer
Chaque page ouverte une fois ; chaque ancien réglage retrouvé et relu après redémarrage ; recherche avec et sans accent ; les trois apparences ;
texte d'Android au plus grand ; retour ; ouverture directe depuis une tuile ou une notification.
