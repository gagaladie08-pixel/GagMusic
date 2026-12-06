# Skill 07 — Stratégie de test

> **Bugs couverts :** bug qui revient, test qui passe sans rien tester, régression silencieuse, « ça marche chez moi ».

## La règle d'or

> **Un bug n'est corrigé que si un test échoue AVANT le correctif et passe APRÈS.**
> Sinon le bug revient. C'est arrivé sur ce projet : *« la capture ultérieure du téléphone montrait des commandes encore coupées malgré les tests 0.2.2 »*.

Pourquoi ? Parce que le test 0.2.2 testait la **présence** des boutons, pas leur **position réelle à l'écran**.

## La pyramide adaptée à GagMusic

```
        ┌──────────────────────┐
        │  3–5 tests manuels   │  ← sur un vrai téléphone, avant livraison
        ├──────────────────────┤
        │  Tests instrumentés  │  ← UI, insets, rotation, navigation (8 existants)
        ├──────────────────────┤
        │   Tests unitaires    │  ← logique métier, parsing, règles (17 existants)
        └──────────────────────┘
```

## Ce qu'on teste à chaque niveau

| Niveau | Ce qu'on teste | Exemple GagMusic |
|---|---|---|
| **Unitaire** (JVM, rapide) | Logique pure, parsing, règles, calculs | Parsing LRC/TTML, comptage des écoutes, tri, cascade de sources |
| **Instrumenté** (émulateur) | UI, insets, navigation, persistance réelle | Commandes non coupées, position restaurée, swipe |
| **Manuel** | Ce qu'un émulateur ne voit pas | Son réel, Bluetooth, casque, batterie |

## Les 5 règles de test

### Règle 1 — Un test qui ne peut pas échouer ne teste rien

```kotlin
// ❌ TEST INUTILE : passe toujours
@Test fun `player exists`() { assertNotNull(player) }

// ✅ TEST UTILE : échoue si la logique casse
@Test fun `player skips to next when current track is unavailable`() {
    val queue = queueOf("a", "b")
    queue.markUnavailable("a")
    controller.playNext()
    assertEquals("b", queue.current)
}
```

### Règle 2 — Nommer le test par le bug qu'il empêche

```kotlin
// ✅ Le nom dit ce qui ne doit jamais revenir
@Test fun `transport controls stay above navigation bar on api 35 with gestures`()
@Test fun `queue position survives process death`()
@Test fun `lyrics are restored offline without network call`()
```

### Règle 3 — Chaque test est indépendant

```kotlin
// ✅ Base en mémoire, jamais partagée entre tests
@Before fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, GagDatabase::class.java).build()
}
@After fun tearDown() { db.close() }
```

### Règle 4 — Tester les cas limites, pas juste le cas heureux

Pour chaque fonction, se demander :

- Que se passe-t-il si la liste est **vide** ?
- Si l'élément est **introuvable** ?
- Si le **réseau est coupé** ?
- Si la **permission manque** ?
- Si l'utilisateur **quitte au milieu** ?
- Si le fichier **n'existe plus** ?

### Règle 5 — Toute correction de bug arrive avec son test de non-régression

```
Commit de correctif :
  ✅ le test qui reproduit le bug
  ✅ le correctif
  ✅ la preuve que le test échoue sans le correctif
```

## Les 3 tests indispensables avant chaque livraison

### 1. Test de persistance

```kotlin
@Test fun `queue and position survive process death`() { /* SavedStateHandle + DB */ }
```

### 2. Test de layout sur 3 configurations

```kotlin
@Test fun `transport controls are above navigation bar`() { /* API 29, 35 gestes, 35 3 boutons */ }
```

### 3. Test de résilience réseau

```kotlin
@Test fun `app remains usable with no network`() = runTest { /* ... */ }
```

## Couverture : la vérité

> La couverture de ligne **ne dit rien** sur la qualité.
> 145 tests avec 80 % de couverture peuvent rater le bug qui te casse l'app.
>
> **Ce qui compte :** as-tu un test pour **chaque bug que tu as déjà rencontré** ?

## Règles GagMusic

| # | Règle |
|---|---|
| T1 | Tout correctif de bug arrive avec **son test de non-régression**. |
| T2 | Le nom du test décrit **le bug empêché**, pas la fonction testée. |
| T3 | Aucun test ne dépend d'un autre (base en mémoire, `@Before`/`@After`). |
| T4 | Chaque test couvre au moins **un cas limite**. |
| T5 | Les tests instrumentés couvrent **au moins 3 configurations d'écran**. |
| T6 | Aucun `Thread.sleep` dans un test (utiliser `runTest` + `advanceTimeBy`). |
| T7 | Aucun test ne touche au **vrai réseau** ni à un **vrai fichier utilisateur**. |
| T8 | Un test qui échoue en CI **bloque la livraison**. |

## Checklist de ce skill

- [ ] Chaque bug corrigé a son test
- [ ] Les noms de test décrivent le bug empêché
- [ ] Tests indépendants (base en mémoire)
- [ ] Cas limites couverts
- [ ] 3 configurations d'écran
- [ ] Pas de `Thread.sleep`
- [ ] Pas de réseau réel dans les tests
- [ ] CI bloque si un test échoue
