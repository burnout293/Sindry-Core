## Tuiles des Réglages rapides

Nombre de tuiles, choisi par l'utilisateur le 26/12/2026 (remplace l'ancien minimum de quatre) :
- Launcher : aucune.
- Explorer : deux, « Accès PC » et « Envoi QR ».
- News : une, « Télécharger les actus » (nom gardé, même coupé dans le volet).
- Wallpapers : quatre au maximum, personnalisables dans les réglages.
- Nouvelle application : lui demander quelles tuiles il veut, ne pas en ajouter d'office.

Une bonne tuile
- Elle agit d'un geste (allumer, couper, changer, écouter) ou mène droit à une chose précise. Une tuile qui ne fait qu'ouvrir l'application n'a pas sa place.
- Son état est toujours vrai : allumée seulement si la fonction tourne, même quand elle a été changée ailleurs (application, notification, geste).
- Quand il manque une condition, l'appui mène à l'écran qui la règle. Elle ne reste jamais muette.

Apparence
- Nom de 13 caractères au plus, clair sans connaître l'application. Sous-titre (Android 10 et plus) : parfois coupé après 6 lettres, donc l'essentiel d'abord et rien d'indispensable.
- Icône de la même famille que l'application (Lucide), en vecteur blanc de 24 dp sur fond transparent. Android colore la pastille : ne rien imposer.


Règles techniques
- Une tuile se dessine dès onTileAdded (nom, sous-titre, état), sans attendre qu'Android l'écoute : sinon elle arrive sans sous-titre, ou grisée.
- Un TileService par tuile, exporté, protégé par BIND_QUICK_SETTINGS_TILE, en mode ACTIVE_TILE et mis à jour par requestListeningState quand son état ne dépend que de l'application (sinon sans ce mode : Android la relit à chaque ouverture du volet) ; TOGGLEABLE_TILE pour les interrupteurs. Aucune autorisation de plus.
- ACTIVE_TILE n'est pas obligatoire : en mode normal, Android relit la tuile à chaque ouverture du volet. À préférer quand l'état peut changer sans l'appli (place libre, nombre de fichiers).
- Téléphone verrouillé : attendre que isLocked soit faux (3 s au plus) avant d'ouvrir l'écran, sur toutes les versions ; ou ouvrir directement et laisser l'écran attendre le déverrouillage (Explorer).
- Redonner tile.label avant updateTile() : une tuile active garde sinon son ancien nom après une mise à jour.
- Le nom de classe ne change plus après la sortie, sinon la tuile disparaît du volet de l'utilisateur.
- Ouvrir un écran : startActivityAndCollapse(PendingIntent immuable) dès Android 14, la forme Intent avant.
- Appui long (QS_TILE_PREFERENCES) : l'écran de l'application lié à cette tuile.
- Écran verrouillé : tout ce qui montre ou expose du contenu personnel passe par unlockAndRun, et le sous-titre n'en dit rien. Éteindre ou mettre en pause reste possible sans déverrouiller.
- Application fermée, Android 14 refuse un service lancé depuis une tuile (constaté) : intercepter le refus et passer par l'écran de l'application.

Dans les réglages : une page « Tuiles rapides »
- Une ligne par tuile : icône, nom, ce qu'elle fait en une phrase, et un bouton « Ajouter » (requestAddTileService, Android 13 et plus) ou « Ajoutée » (onTileAdded, onTileRemoved).
- Avant Android 13, ou si Android ne répond plus à la demande : la marche à suivre en deux phrases (ouvrir le volet, crayon, glisser la tuile).
- Avec les composants de réglages existants, sans nouveau style.
