# Ce qu'Android laisse faire à Core

Lu le 27/12/2026 dans la documentation d'Android et dans son code source (branche `master`).
**Rien de ceci n'est encore essayé sur émulateur.**

## Avec ou sans confirmation

| Cas | Confirmation |
|---|---|
| Android 8 à 11 | toujours |
| Nouvelle appli | toujours |
| Mise à jour d'une appli que Core n'a pas installée | oui |
| Mise à jour suivante, si la dernière a été faite par Core (Android 12 et suivants) | non |
| L'appli s'est mise à jour elle-même entre-temps | oui, de nouveau (déduit du code) |
| Core se met à jour elle-même (Android 12 et suivants) | non |

Sans confirmation, il faut tout ceci : `REQUEST_INSTALL_PACKAGES` accordée, `UPDATE_PACKAGES_WITHOUT_USER_ACTION`
déclarée, `USER_ACTION_NOT_REQUIRED` demandé, être l'installateur connu d'Android pour cette appli, et une appli
qui vise une API assez récente (34 sur Android 16, 35 sur Android 17 ; les applis Sindry visent 36).
Android refuse aussi deux mises à jour silencieuses de la même appli à moins de 30 secondes d'intervalle.
Toujours gérer `STATUS_PENDING_USER_ACTION`.

**Conséquence** : tant que les applis se mettent aussi à jour seules, Core peut redemander une confirmation.
Le relais de la 0.2.0 règle ce point.

## « Propriétaire de mise à jour » (Android 14)

- Se demande avec `setRequestUpdateOwnership(true)` et l'autorisation `ENFORCE_UPDATE_OWNERSHIP`, **à la première
  installation seulement**. Sur une appli déjà installée, la demande est sans effet.
- Elle n'enlève aucune confirmation à Core : elle en ajoute une aux autres, y compris, d'après le code, à l'appli
  qui se met à jour elle-même.
- **Ne pas l'utiliser en 0.1.0** : une appli installée par Core ne pourrait plus se mettre à jour seule en silence.

## Développeurs vérifiés (concerne toutes les applis Sindry)

Google étend en 2027 une vérification des développeurs à tous les pays et à toutes les sources d'installation,
progressivement à partir de janvier. Aucune date trouvée pour la France. Une appli non enregistrée ne pourra alors
être installée **ni mise à jour** que par ADB, ou après un réglage à faire une fois sur chaque téléphone (24 h d'attente).

Le compte « distribution limitée » de Google est gratuit, sans pièce d'identité, pour 50 appareils au plus. Il demande
un compte Google, la validation en deux étapes et un profil de paiement (nom et adresse).

## Sources

- <https://developer.android.com/reference/android/content/pm/PackageInstaller.SessionParams>
- <https://developer.android.com/about/versions/14/features>
- <https://github.com/aosp-mirror/platform_frameworks_base> : `PackageInstallerSession.java`,
  `SilentUpdatePolicy.java`, `InstallPackageHelper.java`
- <https://developer.android.com/developer-verification/guides/faq>
- <https://developer.android.com/developer-verification/guides/limited-distribution>
- <https://developer.android.com/blog/posts/android-developer-verification-2027>
