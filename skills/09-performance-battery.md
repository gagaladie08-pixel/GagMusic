# Skill 09 — Performance et batterie

> **Bugs couverts :** app qui rame en défilant, batterie vidée en 2 h, ANR au lancement, scan de bibliothèque qui bloque 30 s, jank.

## Les 5 causes réelles de lenteur dans un lecteur audio

### Cause 1 — Décoder des pochettes en pleine résolution dans une liste

```kotlin
// ❌ FAUX : décode une image de 3000×3000 px pour une vignette de 48 dp
Image(painter = rememberAsyncImagePainter(track.artworkUri), ...)
```

```kotlin
// ✅ JUSTE : demander la taille exacte à Coil
AsyncImage(
    model = ImageRequest.Builder(context)
        .data(track.artworkUri)
        .size(96.dp.roundToPx())      // ← la taille réelle affichée
        .crossfade(true)
        .build(),
    contentDescription = null
)
```

> Coil fait déjà du sous-échantillonnage, **mais** si on ne donne pas de `size`, il utilise la taille de l'écran — trop grand pour une vignette.

### Cause 2 — Requête en base à chaque recomposition

```kotlin
// ❌ FAUX : 60 requêtes par seconde pendant un scroll
@Composable fun TrackRow(id: String) {
    val track = db.trackDao().getById(id)   // sur le main thread, et à chaque recomposition
}
```

```kotlin
// ✅ JUSTE : la liste est chargée UNE fois dans le ViewModel
val tracks by viewModel.tracks.collectAsStateWithLifecycle()
LazyColumn { items(tracks, key = { it.id }) { TrackRow(it) } }
```

### Cause 3 — Scan de bibliothèque sur le main thread

```kotlin
// ✅ JUSTE : scan en IO, avec pagination et progression
viewModelScope.launch(Dispatchers.IO) {
    val cursor = contentResolver.query(...)
    var count = 0
    while (cursor.moveToNext()) {
        // ...
        if (++count % 100 == 0) _progress.value = count   // ← progression visible
    }
}
```

### Cause 4 — WakeLock / service qui tourne sans raison

```kotlin
// ✅ Le service ne tourne QUE pendant la lecture
// En pause prolongée → libérer le foreground service (ou le passer en mode "en pause")
```

### Cause 5 — `LaunchedEffect` infini / boucle de recomposition

```kotlin
// ❌ FAUX : boucle infinie
LaunchedEffect(Unit) { while (true) { position.value = player.currentPosition } }
```

```kotlin
// ✅ JUSTE : un seul ticker, qui s'arrête quand la lecture s'arrête
LaunchedEffect(isPlaying) {
    while (isPlaying) {
        position.value = player.currentPosition
        delay(500)
    }
}
```

## Les cibles de performance de GagMusic

| Métrique | Cible | Comment mesurer |
|---|---|---|
| **Démarrage à froid** | < 2 s | `adb shell am start -W` |
| **Scroll de 1 000 titres** | 60 fps, aucun frame > 16 ms | Profiler Compose |
| **Scan de 1 000 fichiers** | < 10 s, sans bloquer l'UI | Log + chrono |
| **Consommation en lecture** | < 5 % batterie/h | Batterystats |
| **ANR** | 0 | Play Console / logs |
| **Mémoire** | < 200 Mo pour 5 000 titres | Android Studio Profiler |

## Les 4 outils à connaître

| Outil | Usage |
|---|---|
| **Android Studio Profiler** | CPU, mémoire, batterie en temps réel |
| **Layout Inspector** | Recompositions excessives |
| **`adb shell dumpsys gfxinfo`** | Jank par frame |
| **`adb shell dumpsys batterystats`** | Consommation détaillée |

## Règles GagMusic

| # | Règle |
|---|---|
| F1 | Toute image de liste passe par Coil **avec une `size` explicite**. |
| F2 | Aucune requête en base dans un Composable — tout passe par le ViewModel. |
| F3 | Tout travail long (scan, décodage, réseau) est sur `Dispatchers.IO`. |
| F4 | Aucune boucle `while(true)` : toute boucle a une condition de sortie. |
| F5 | Toute `LazyColumn` a des `key` et un `itemExtent` si les hauteurs sont fixes. |
| F6 | Le service ne tourne que pendant la lecture. |
| F7 | Toute animation respecte `LocalMotionDurationScale` (0 si l'utilisateur a désactivé les animations). |
| F8 | Aucune allocation dans un `draw` / `Modifier.drawBehind` (créer les objets en amont). |

## Checklist de ce skill

- [ ] Coil avec `size` sur toutes les vignettes
- [ ] Aucune requête DB dans un Composable
- [ ] Travail long sur IO
- [ ] Aucune boucle infinie
- [ ] `key` + `itemExtent` sur les listes
- [ ] Service limité à la lecture
- [ ] Animations respectueuses de l'accessibilité
- [ ] Démarrage < 2 s mesuré
