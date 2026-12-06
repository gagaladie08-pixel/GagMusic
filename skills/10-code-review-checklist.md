# Skill 10 — Checklist de revue avant chaque commit

> Cette checklist est **la porte d'entrée**. Aucun commit ne passe sans elle.
> Elle prend 3 minutes et évite les bugs qui coûtent 3 jours.

## ✅ Avant de coder

- [ ] J'ai lu le skill de la zone que je touche (ex. player → skills 01, 02, 04)
- [ ] Je sais **quel bug** je corrige ou **quelle fonction** j'ajoute
- [ ] J'ai écrit le **test qui échoue** (pour un bug)

## ✅ Pendant

### Code
- [ ] Aucune couleur hexadécimale en dur (tout vient du thème)
- [ ] Aucune dimension fixe pour du contenu adaptatif
- [ ] Aucun `Context` Activity stocké dans un objet long-vie
- [ ] Aucune `CancellationException` avalée
- [ ] Aucun `try/catch` qui avale une erreur silencieusement
- [ ] Aucun `Thread.sleep` (utiliser `delay`)
- [ ] Aucun `allowMainThreadQueries`
- [ ] Aucun `fallbackToDestructiveMigration`

### UI
- [ ] Les barres basses appliquent `navigationBars` inset + 20 dp
- [ ] Les listes ont des `key` stables
- [ ] Les cibles tactiles font ≥ 48 dp
- [ ] Les animations respectent `LocalMotionDurationScale`
- [ ] L'écran fonctionne en thème **clair** ET **sombre**

### Données
- [ ] Toute migration a son test
- [ ] Tout `@Insert` a un `OnConflictStrategy`
- [ ] Toute colonne filtrée/triée a un index
- [ ] Toute écriture multi-tables est en transaction

### Réseau
- [ ] Toute requête a des timeouts
- [ ] Le cache sert de filet de sécurité
- [ ] La raison d'un échec est explicite (pas juste `null`)
- [ ] Aucune clé API dans le code ou les logs

### Playback
- [ ] Le player est dans le service, pas dans l'Activity
- [ ] `handleAudioFocus = true`
- [ ] `setHandleAudioBecomingNoisy(true)`
- [ ] La position est sauvegardée périodiquement
- [ ] Une erreur de lecture ne bloque pas la file

## ✅ Avant de dire « fini »

### Tests
- [ ] Le test qui échoue avant le correctif passe après
- [ ] Les tests existants passent tous (`./gradlew testDebugUnitTest`)
- [ ] Lint ne remonte aucune erreur (`./gradlew lintDebug`)
- [ ] Les tests instrumentés passent (`./gradlew connectedDebugAndroidTest`)

### Vérification visuelle
- [ ] Testé sur un écran **court** (petit téléphone)
- [ ] Testé sur un écran **haut** (grand téléphone)
- [ ] Testé en **rotation**
- [ ] Testé avec **navigation gestuelle** ET **3 boutons**
- [ ] Testé avec un **thème clair** ET un **thème sombre**

### Documentation
- [ ] Le README ne ment pas sur ce qui est fait
- [ ] Si un comportement change, le doc est à jour
- [ ] Aucun fichier de build (`build/`, `.gradle/`, `.apk`) committé
- [ ] Aucun secret committé (`*.jks`, `*.keystore`, `local.properties`, clés API)

## 🔴 Les 10 erreurs qui ne doivent JAMAIS passer

| # | Erreur | Pourquoi c'est grave |
|---|---|---|
| 1 | Clé de signature non sauvegardée | Plus jamais de mise à jour possible (GagMusic) |
| 2 | `fallbackToDestructiveMigration()` | Toutes les playlists effacées |
| 3 | Padding en dur pour la barre du bas | Boutons coupés sur un autre téléphone |
| 4 | Correctif sans test | Le bug revient (GagMusic : « encore coupées malgré les tests ») |
| 5 | Requête DB sur le main thread | ANR |
| 6 | Clé API dans le code | Fuite publique, compte facturé |
| 7 | `while(true)` sans sortie | Batterie vidée, ANR |
| 8 | Avaler une `CancellationException` | Coroutines qui fuient |
| 9 | Publier un APK non vérifié | L'utilisateur installe autre chose que prévu |
| 10 | Dire « c'est testé » sans avoir lancé les tests | Perte de confiance, régressions |

## Le format de commit qui aide

```
fix(player): les commandes ne passent plus sous la barre de navigation

Cause : padding en dur (80dp) au lieu de l'inset navigationBars.
Correctif : WindowInsets.navigationBars + 20dp.
Test : PlayerLayoutTest.transport_stays_above_nav_bar (échouait avant).

Fixes #12
```

**Pourquoi :** dans 6 mois, quand le bug reviendra, le message dira pourquoi le correctif existait.

## 🎯 La question finale

Avant chaque commit, se poser cette question :

> **« Si quelqu'un reprend ce code dans 6 mois, comprendra-t-il pourquoi j'ai fait ça ? »**

Si la réponse est non — un commentaire, ou un meilleur nom.
