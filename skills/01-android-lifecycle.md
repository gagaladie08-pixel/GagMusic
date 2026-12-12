# Skill 01 — Cycle de vie Android

> **Bugs couverts :** état perdu à la rotation, playlist perdue quand Android tue l'app en arrière-plan, player qui redémarre au changement de thème, ViewModel qui fuit.

## Les 3 pièges qui font 80 % des bugs d'état

### Piège 1 — L'état dans le Composable au lieu du ViewModel

```kotlin
// ❌ FAUX : perdu à la rotation, recréé à chaque recomposition
@Composable
fun PlayerScreen() {
    var isPlaying by remember { mutableStateOf(false) }
}
```

```kotlin
// ✅ JUSTE : survit à la rotation et à la mort de l'activité
class MainViewModel : ViewModel() {
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()
}
```

### Piège 2 — Oublier `SavedStateHandle` pour ce qui doit survivre à la mort du processus

Le `ViewModel` **survit à la rotation**, mais **pas** à la mort du processus (Android peut tuer une app en arrière-plan pour libérer la RAM).

| Donnée | Où la mettre |
|---|---|
| État d'UI éphémère (dialogue ouvert, onglet actif) | `rememberSaveable` ou `SavedStateHandle` |
| Données métier qui doivent survivre à tout (file d'attente, position) | **SQLite/Room** ou `DataStore` |
| État calculable à partir du métier | Ne rien stocker — le recalculer |

```kotlin
// ✅ Position de lecture qui survit à un kill du processus
class MainViewModel(private val savedState: SavedStateHandle, private val db: GagDatabase) : ViewModel() {
    private val positionKey = "playback_position"
    fun savePosition(ms: Long) { savedState[positionKey] = ms }
}
```

### Piège 3 — `collectAsState` au lieu de `collectAsStateWithLifecycle`

```kotlin
// ❌ FAUX : continue de collecter quand l'écran n'est plus visible → batterie + fuites
val state by viewModel.state.collectAsState()
```

```kotlin
// ✅ JUSTE : s'arrête en arrière-plan
val state by viewModel.state.collectAsStateWithLifecycle()
```

## Règles GagMusic

| # | Règle |
|---|---|
| L1 | **Aucune** donnée métier dans un `remember` simple. `remember` = cosmétique uniquement. |
| L2 | Tout écran qui affiche de la donnée passe par un **ViewModel** + `StateFlow`. |
| L3 | La **file d'attente et la position** de lecture sont **persistées en base**, jamais seulement en mémoire. |
| L4 | `collectAsStateWithLifecycle()` partout, jamais `collectAsState()`. |
| L5 | Aucun `Context` Activity stocké dans un objet long-vie (utiliser `applicationContext`). |
| L6 | Toute coroutine lancée dans un `LaunchedEffect` doit se terminer à la sortie de l'écran. |
| L7 | Le player **ne redémarre pas** sur changement de configuration : le service média est indépendant de l'Activity. |

## Test qui prouve que c'est bon

```kotlin
// app/src/test/.../PlaybackPersistenceTest.kt
@Test
fun `position is restored after process death`() = runTest {
    val vm = MainViewModel(savedStateHandle, fakeDb)
    vm.savePosition(42_000)
    // simule la recréation du ViewModel avec le même SavedStateHandle
    val restored = MainViewModel(savedStateHandle, fakeDb)
    assertEquals(42_000, restored.savedPosition())
}
```

## Checklist de ce skill

- [ ] Chaque écran a un ViewModel si il affiche de la donnée
- [ ] `collectAsStateWithLifecycle` partout
- [ ] File d'attente + position en base, pas qu'en mémoire
- [ ] Test de rotation (instrumenté) sur les 2 écrans principaux
- [ ] Test de « mort du processus » sur la reprise de lecture
