# Skill 03 — Persistance SQLite / Room

> **Bugs couverts :** données perdues après mise à jour, migration qui plante, base corrompue, requête lente sur une grosse bibliothèque.

## La règle la plus importante : toute migration est testée

Le schéma est déjà passé par **v1 → v2 → v4 → v5**. Chaque migration est un risque de perdre les données de l'utilisateur.

```kotlin
// ✅ Chaque version a SA migration, jamais de modification rétroactive
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tracks ADD COLUMN albumFamilyId TEXT")
        db.execSQL("CREATE INDEX index_tracks_albumFamilyId ON tracks(albumFamilyId)")
    }
}
```

```kotlin
// ❌ FAUX : destructif
.fallbackToDestructiveMigration()
```

## Les 5 bugs classiques

### Bug 1 — `fallbackToDestructiveMigration()` → toutes les playlists effacées

Une seule ligne suffit à perdre les données d'un utilisateur. **Interdit dans GagMusic**, sauf sur une base explicitement *cache* qu'on accepte de perdre.

### Bug 2 — Migration déclarée mais non testée → crash au lancement

```kotlin
// ✅ Test obligatoire : créer la base en vN-1, migrer, vérifier les données
@Test
fun `migration 4 to 5 keeps playlists`() {
    val db = helper.createDatabase(TEST_DB, 4)
    db.execSQL("INSERT INTO playlists (id, name) VALUES ('p1', 'Mes titres')")
    db.close()
    val migrated = helper.runMigrationsAndValidate(TEST_DB, 5, true, MIGRATION_4_5)
    migrated.query("SELECT name FROM playlists WHERE id = 'p1'").use {
        assertTrue(it.moveToFirst())
        assertEquals("Mes titres", it.getString(0))
    }
}
```

### Bug 3 — Requête sur le thread principal → ANR

```kotlin
// ❌ FAUX
val tracks = db.trackDao().getAll()   // sur le main thread

// ✅ JUSTE
val tracks = withContext(Dispatchers.IO) { db.trackDao().getAll() }
```

Room refuse le main thread par défaut — **ne jamais** ajouter `allowMainThreadQueries()`.

### Bug 4 — Index manquants → bibliothèque de 5 000 titres qui rame

```kotlin
// ✅ Indexer les colonnes utilisées dans WHERE / ORDER BY
@Entity(tableName = "tracks", indices = [Index("artist"), Index("album"), Index("titleSort")])
data class TrackEntity(...)
```

### Bug 5 — `@Insert` sans `OnConflictStrategy`

```kotlin
// ❌ FAUX : crash si le morceau existe déjà (re-scan de la bibliothèque)
@Insert suspend fun insert(track: TrackEntity)

// ✅ JUSTE : idempotent
@Insert(onConflict = OnConflictStrategy.REPLACE)
suspend fun insert(track: TrackEntity)
```

## Règles GagMusic

| # | Règle |
|---|---|
| D1 | **Aucune** `fallbackToDestructiveMigration()` sur une base contenant des données utilisateur. |
| D2 | Chaque migration a **son test** (base vN-1 → vN avec données réelles). |
| D3 | Aucune requête sur le main thread (`allowMainThreadQueries` interdit). |
| D4 | Toute colonne de `WHERE`/`ORDER BY` a un **index**. |
| D5 | Tout `@Insert` a un `OnConflictStrategy` explicite. |
| D6 | Toute écriture qui touche plusieurs tables est dans une **`@Transaction`**. |
| D7 | Le schéma exporté (`room.schemaLocation`) est **committé** dans le repo. |
| D8 | Toute nouvelle colonne est `nullable` ou a une `defaultValue`. |

## Checklist de ce skill

- [ ] Aucune migration destructive
- [ ] Un test par migration
- [ ] Schéma exporté et committé
- [ ] Index sur les colonnes de recherche/tri
- [ ] `OnConflictStrategy` sur tous les `@Insert`
- [ ] Requêtes hors main thread
