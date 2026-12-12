# Skills GagMusic — écrire du code qui marche

Ce dossier contient les **règles de travail** appliquées à GagMusic. Elles ne sont pas de la décoration : chaque fichier correspond à une **catégorie de bug réelle** dans une app Android de lecture audio, avec la **procédure** pour l'éviter et la **preuve** qui doit exister avant de dire « c'est fini ».

## Pourquoi ces skills existent

L'application dont GagMusic est issu avait déjà **145 tests unitaires + 30 tests instrumentés** et pourtant son README listait encore des bugs ouverts : commandes coupées en bas d'écran, paroles perdues à la réouverture, certificat de signature perdu, APK non livrable. Ces bugs ne viennent pas d'un manque de tests — ils viennent de **catégories de bugs qu'on ne testait pas**.

Chaque skill couvre une de ces catégories.

## Les 11 skills

| # | Fichier | Catégorie de bug couverte |
|---|---|---|
| 01 | [`01-android-lifecycle.md`](./01-android-lifecycle.md) | Perte d'état sur rotation, processus tué, recréation d'activité |
| 02 | [`02-media3-playback.md`](./02-media3-playback.md) | Lecteur bloqué, focus audio, interruptions, service tué |
| 03 | [`03-persistence-sqlite.md`](./03-persistence-sqlite.md) | Données perdues, migrations cassées, corruption Room |
| 04 | [`04-compose-ui-layout.md`](./04-compose-ui-layout.md) | Boutons coupés, insets, tailles d'écran, recomposition infinie |
| 05 | [`05-network-api-resilience.md`](./05-network-api-resilience.md) | API qui échoue, timeout, rate limit, clés absentes |
| 06 | [`06-permissions-scoped-storage.md`](./06-permissions-scoped-storage.md) | Permission refusée, fichier invisible, Android 13/14/15 |
| 07 | [`07-testing-strategy.md`](./07-testing-strategy.md) | Bug qui revient, test qui ne teste rien |
| 08 | [`08-build-signing-release.md`](./08-build-signing-release.md) | APK impossible à installer, clé perdue, CI cassée |
| 09 | [`09-performance-battery.md`](./09-performance-battery.md) | App lente, batterie vidée, ANR, jank |
| 10 | [`10-code-review-checklist.md`](./10-code-review-checklist.md) | Checklist de relecture avant chaque commit |
| 11 | [`11-lart-du-code-2026.md`](./11-lart-du-code-2026.md) | Coder avec l'IA (10 règles) + 20 conseils de grands programmeurs, sources datées |

## Comment on s'en sert

**Avant d'écrire** : lire le skill de la zone touchée (ex. toucher au player → skills 01, 02, 04).

**Pendant** : appliquer les règles `DO` / `DON'T` du skill.

**Avant de dire « fini »** : passer la [checklist de revue](./10-code-review-checklist.md) et exiger la **preuve** (test qui échoue sans le correctif).

## La règle d'or

> **Un bug n'est corrigé que si un test échoue avant le correctif et passe après.**
> Sans ce test, le bug reviendra. C'est la seule règle non négociable de ce dossier.

