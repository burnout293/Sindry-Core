# Sindry Core : cadrage (27/12/2026)

L'appli qui réunit toutes les autres applis Sindry pour Android. Nom, idée et choix ci-dessous : l'utilisateur.

## Demandé
- Lister les applis Sindry et les gérer : télécharger, mettre à jour, ouvrir les propriétés Android, lire les nouveautés de chaque version.
- Une fois Core installée, elle prend le relais des mises à jour : un seul réglage, une seule notification. Sans Core, chaque appli continue seule.
- Sauvegarde commune : les réglages de toutes les applis dans un seul fichier, à remettre sur un autre téléphone.
- Style commun : couleur et apparence choisies une fois, appliquées à toutes.
- Diagnostic : plantages et état de chaque appli, avec un rapport à copier.
- Une tuile du volet : « Tout mettre à jour ».

## Plus tard, à la demande de l'utilisateur
- Accès avancé (Shizuku ou root) : batterie, dossiers système, installations sans confirmation, interface d'Android.
- Le tableau des autorisations a été proposé et n'a pas été retenu.

## Contraintes
- Une appli ne peut pas transmettre ses autorisations à une autre. Shizuku ou le root le permettraient pour une partie d'entre elles.
- Toutes les applis ont la même clé de signature : elles vérifient la signature de celle qui leur parle, sans autorisation à
  déclarer (voir `CONTRAT.md`).
- Installation silencieuse : Android ne l'accepte que pour une appli que Core a elle-même installée. La première mise à jour
  faite par Core demandera donc une confirmation par appli. À vérifier sur émulateur avant de l'écrire dans l'appli.
- Launcher : deux éditions (complète et `-legere`), ne jamais passer de l'une à l'autre sans le demander.
- Reprendre `update/` des autres applis (cinq refus, hôtes de GitHub, empreinte), `STYLE-SINDRY.md`, `MISES-A-JOUR.md`, `TUILES-RAPIDES.md`.
- Pas de liste d'autorisations sensibles : Core ne doit pas être bloquée par Play Protect.

## Étapes, réponse de l'utilisateur le 27/12/2026
- « Fais tout d'un coup » : la première version réunit liste, installation, mises à jour, nouveautés, tuile, relais des mises
  à jour, diagnostic, sauvegarde et style communs. Une petite version de chaque appli est nécessaire : voir `CONTRAT.md`.
- Maquette validée. Nom de la tuile : « MàJ Sindry ».
- Vérification des développeurs par Google : « Voir plus tard » (voir `INSTALLATION-ANDROID.md`).
- Réglages : option A, voir `REGLAGES.md`.
- L'accès avancé reste pour plus tard, après un nouveau cadrage.

## Avant de coder
Maquette à valider par l'utilisateur, puis dépôt `Sindry-Core` et conversation dédiée (étiquette `sindry-android`).
