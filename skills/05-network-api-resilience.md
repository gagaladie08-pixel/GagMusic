# Skill 05 — Réseau et API : survivre à la panne

> **Bugs couverts :** app qui tourne dans le vide quand l'API est lente, crash sans clé API, rate limit qui bloque tout, IOException non gérée, données périmées affichées comme fraîches.

## Le principe : le réseau est une zone de panne, pas un chemin normal

GagMusic appelle Genius, TheAudioDB, Commons, Openverse, Discogs, fanart.tv, Wikipédia, Wikidata, Last.fm, ML Kit, Azure. **Chacun peut échouer indépendamment.**

> **Règle :** aucune fonctionnalité de base ne dépend du réseau. L'app doit être **100 % utilisable hors ligne** ; les API **enrichissent** seulement.

## Les 6 bugs classiques

### Bug 1 — Pas de timeout → app qui tourne dans le vide

```kotlin
// ✅ TOUJOURS les 3 timeouts
val client = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .writeTimeout(20, TimeUnit.SECONDS)
    .build()
```

### Bug 2 — Crash quand la clé API est absente

```kotlin
// ❌ FAUX
val response = api.getLyrics(key = BuildConfig.GENIUS_KEY)

// ✅ JUSTE
val key = credentials.get(CredentialVault.Key.GENIUS)
if (key.isNullOrBlank()) return Result.Skipped(Reason.NoCredential)
```

**Règle du projet à conserver** : *une source qui saute doit dire POURQUOI elle a sauté* (pas de cred, quota, erreur réseau, 404). C'est déjà leur design — on le garde.

### Bug 3 — Rate limit → tous les appels bloqués

```kotlin
// ✅ Limiteur partagé, pas une requête par seconde et par source
class RequestLimiter(private val maxConcurrent: Int = 2) {
    private val semaphore = Semaphore(maxConcurrent)
    suspend fun <T> run(block: suspend () -> T): T = semaphore.withPermit { block() }
}
```

Le projet a validé **2 requêtes simultanées au total** pour les photos. **On garde cette règle.**

### Bug 4 — Pas de cache → la même requête 50 fois

```kotlin
// ✅ Cache local en base, avec date d'expiration
suspend fun getArtistBio(artistId: String, force: Boolean = false): Bio? {
    val cached = db.bioDao().get(artistId)
    if (!force && cached != null && !cached.isExpired()) return cached.bio
    return try {
        val fresh = api.fetch(artistId)
        db.bioDao().upsert(cached.copy(bio = fresh, fetchedAt = now()))
        fresh
    } catch (e: Exception) {
        cached?.bio   // ← le cache sert de filet de sécurité
    }
}
```

### Bug 5 — Confondre « pas de réseau » et « pas de résultat »

```kotlin
// ✅ Distinction obligatoire (design d'origine conservé)
sealed interface LookupResult {
    data class Found(val value: String) : LookupResult
    object NotFound : LookupResult              // la source a répondu : rien
    data class Failed(val reason: String) : LookupResult   // la source n'a pas répondu
    object NoCredential : LookupResult           // pas de clé
    object NoNetwork : LookupResult              // pas de connexion
}
```

### Bug 6 — `IOException` non attrapée → crash

```kotlin
// ✅ Une seule frontière d'erreur réseau
suspend fun <T> safeRequest(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: IOException) {
    Result.failure(NetworkException(e))
} catch (e: HttpException) {
    Result.failure(ApiException(e.code()))
} catch (e: CancellationException) {
    throw e          // ← JAMAIS avaler une CancellationException
} catch (e: Exception) {
    Result.failure(UnexpectedException(e))
}
```

## Règles GagMusic

| # | Règle |
|---|---|
| N1 | L'app est **100 % fonctionnelle hors ligne**. Le réseau n'est jamais bloquant. |
| N2 | Tout appel HTTP a **connect/read/write timeouts**. |
| N3 | Toute source dit **pourquoi** elle a sauté (`NoCredential`, `NoNetwork`, `NotFound`, `RateLimited`, `Failed`). |
| N4 | **2 requêtes simultanées maximum** pour un parcours d'enrichissement. |
| N5 | Tout résultat d'API est **mis en cache en base** avec une date de fraîcheur. |
| N6 | Une **`CancellationException` n'est jamais avalée**. |
| N7 | Les clés API sont dans le **CredentialVault chiffré** (AES-GCM + Keystore), jamais dans le code. |
| N8 | Aucun `Log` ne contient une clé API ou une donnée personnelle. |

## Tests qui prouvent que c'est bon

```kotlin
@Test fun `returns cached value when network fails`() = runTest { /* ... */ }
@Test fun `reports NoCredential when key is blank`() = runTest { /* ... */ }
@Test fun `timeout does not crash`() = runTest { /* ... */ }
@Test fun `cancellation is propagated`() = runTest { /* ... */ }
```

## Checklist de ce skill

- [ ] Fonctionne hors ligne
- [ ] Timeouts sur tous les clients
- [ ] Raison de chaque source sautée
- [ ] Limiteur de requêtes
- [ ] Cache avec fraîcheur
- [ ] `CancellationException` propagée
- [ ] Clés dans le vault chiffré
- [ ] Aucun secret dans les logs
