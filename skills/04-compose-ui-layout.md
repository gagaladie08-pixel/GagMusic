# Skill 04 — UI Compose : layouts qui ne cassent pas

> **Bugs couverts (réellement rencontrés sur ce projet) :** commandes coupées en bas d'écran, boutons sous la barre de navigation, contenu qui passe sous la barre d'état, texte tronqué, recomposition infinie.

## Le bug #1 du projet : les commandes coupées

Le README de la version précédente disait littéralement : *« commandes encore coupées malgré les tests 0.2.2 »*, puis *« commandes dans la fenêtre mesurée de l'activité, protégées aussi par les insets Android racine ; marge basse de 20 dp »*.

C'est **le** bug de layout Android classique. Voici pourquoi il arrive et comment il ne revient pas.

### Cause racine

```
┌─────────────────────┐
│   barre d'état      │ ← l'app dessine SOUS cette zone si elle est edge-to-edge
├─────────────────────┤
│                     │
│      contenu        │
│                     │
├─────────────────────┤
│  barre de navigation│ ← les boutons tombent DERRIÈRE si on n'applique pas l'inset
└─────────────────────┘
```

Sur Android 15 (targetSdk 35), **edge-to-edge est obligatoire** : l'app dessine sous les barres système par défaut. Si tu n'appliques pas les insets, tes boutons sont **derrière** la barre de navigation.

### Le correctif correct (une seule fois, au bon endroit)

```kotlin
// ✅ 1) Edge-to-edge au niveau de l'Activity
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { GagApp() }
    }
}
```

```kotlin
// ✅ 2) Le Scaffold applique les insets à la zone de contenu
Scaffold(
    modifier = Modifier.fillMaxSize(),
    // le Scaffold gère padding des barres système
) { innerPadding ->
    Box(Modifier.padding(innerPadding)) {
        Content()
    }
}
```

```kotlin
// ✅ 3) Les commandes du player : une marge en PLUS des insets
@Composable
fun PlayerTransport() {
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = navBarInset + 20.dp)   // inset + marge de confort
    ) { /* boutons */ }
}
```

### La règle qui empêche le retour du bug

> **Toute barre d'action fixe en bas d'écran applique `navigationBars` inset + une marge de 20 dp.**
> Pas de `padding(bottom = 80.dp)` en dur — ça marche sur un téléphone et casse sur un autre.

## Les 4 autres bugs classiques

### Bug 2 — Taille en dur au lieu de `weight`/`fillMaxHeight`

```kotlin
// ❌ FAUX : dépasse sur un écran court
Column { Cover(Modifier.size(400.dp)); Controls() }
```

```kotlin
// ✅ JUSTE : le cover prend la place disponible, les contrôles gardent leur taille
Column {
    Cover(Modifier.weight(1f).aspectRatio(1f))
    Controls()
}
```

### Bug 3 — Recomposition infinie

```kotlin
// ❌ FAUX : la lambda modifie l'état qu'elle lit → boucle
val list = remember { mutableStateListOf<Int>() }
LaunchedEffect(Unit) { while (true) list.add(list.size) }
```

```kotlin
// ✅ JUSTE : effet qui se déclenche sur une clé stable
LaunchedEffect(trackId) {
    list.addAll(repository.loadTracks(trackId))
}
```

### Bug 4 — `remember` sans clé → ne se met pas à jour

```kotlin
// ❌ FAUX : l'image ne change jamais quand l'id change
val artwork = remember { loadArtwork(trackId) }

// ✅ JUSTE : la clé déclenche le recalcul
val artwork = remember(trackId) { loadArtwork(trackId) }
```

### Bug 5 — Liste lourde sans `key`

```kotlin
// ❌ FAUX : recomposition complète de la liste
items(tracks) { track -> TrackRow(track) }

// ✅ JUSTE : identité stable
items(tracks, key = { it.id }) { track -> TrackRow(track) }
```

## Règles GagMusic

| # | Règle |
|---|---|
| U1 | `enableEdgeToEdge()` dans l'Activity, une fois. |
| U2 | Les barres d'action basses = **`navigationBars` inset + 20 dp**. Jamais de padding en dur. |
| U3 | Aucune taille fixe pour un élément qui doit s'adapter (`weight`, `fillMaxHeight`, `aspectRatio`). |
| U4 | Tout `remember` qui dépend d'une valeur a **cette valeur en clé**. |
| U5 | Toute `LazyColumn` a des **`key`** stables. |
| U6 | Toute animation respecte `LocalMotionDurationScale` (accessibilité). |
| U7 | Toute couleur vient du **thème**, aucune couleur hexadécimale en dur dans un écran. |
| U8 | Toute cible tactile fait **au moins 48 dp**. |

## Tests qui prouvent que c'est bon

```kotlin
@Test
fun `transport controls stay above navigation bar`() {
    composeRule.setContent { GagApp() }
    composeRule.onNodeWithTag("transport_play").assertIsDisplayed()
    // vérifier que le bouton n'est pas sous l'inset
    val bounds = composeRule.onNodeWithTag("transport_play").fetchSemanticsNode().boundsInRoot
    val navBar = composeRule.activity.windowInsets.bottom
    assertTrue("bouton coupé par la barre", bounds.bottom <= screenHeight - navBar)
}
```

**Test sur 3 configurations minimum** (c'est déjà la règle des tests instrumentés de GagMusic) :
- Android 10, boutons physiques
- Android 15, navigation gestuelle
- Android 15, 3 boutons

## Checklist de ce skill

- [ ] Edge-to-edge + insets appliqués
- [ ] Barres basses = inset + 20 dp
- [ ] Aucune dimension fixe pour du contenu adaptatif
- [ ] `key` sur toutes les listes
- [ ] Aucune couleur en dur
- [ ] Cibles tactiles ≥ 48 dp
- [ ] Test sur 3 configurations (API 29, API 35 gestes, API 35 3 boutons)
