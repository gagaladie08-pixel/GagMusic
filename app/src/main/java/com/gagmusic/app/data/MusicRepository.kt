package com.gagmusic.app.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.gagmusic.app.enrichment.ArtistRequest
import com.gagmusic.app.enrichment.artistRequestsForTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class MusicRepository(private val context: Context, private val scope: CoroutineScope) {
    private val database = GagDatabase(context)
    private val artistCatalog by lazy {
        runCatching { context.assets.open("artists.tsv").bufferedReader().useLines(FileNameParser::catalog) }
            .getOrDefault(emptyMap())
    }
    private val _library = MutableStateFlow(LibraryState())
    val library = _library.asStateFlow()
    private val _data = MutableStateFlow(LocalData())
    val data = _data.asStateFlow()
    private val _trackById = MutableStateFlow<Map<String, Track>>(emptyMap())
    /** Index by id, rebuilt only when the library changes — not once per lookup. */
    val trackById = _trackById.asStateFlow()
    private val _lastDiff = MutableStateFlow(IndexDiff())
    /** What the last scan actually changed, exposed so the UI can tell "nothing moved". */
    val lastDiff = _lastDiff.asStateFlow()
    private val _localDataReady = MutableStateFlow(false)
    val localDataReady = _localDataReady.asStateFlow()
    private val tagCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, NativeCatalogTags>>()
    // Last scan persisted on disk: id -> (track, size:date_modified). Read once at startup,
    // so the library is usable before MediaStore has even answered.
    private val indexPrefs = context.getSharedPreferences("gagmusic_index", Context.MODE_PRIVATE)
    @Volatile private var index: Map<String, IndexedTrack> = emptyMap()
    @Volatile private var lastScanAt = 0L
    private var refreshJob: Job? = null
    private var observerRegistered = false
    private val dataMutex = Mutex()
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { refresh(debounce = true) }
    }
    init {
        scope.launch(Dispatchers.IO) {
            dataMutex.withLock {
                // Empty shells left behind by the earlier tour carry a recipe's name with no
                // recipe: give them back their recipe before anything reads the screen.
                runCatching { database.adoptEmptyRecipeLists(_library.value.tracks.mapTo(HashSet()) { it.id }) }
                updateLocalData()
            }
            loadIndex()
        }
    }

    /**
     * Reads the index stored on the previous run and publishes it immediately: opening the
     * app must not wait for a full MediaStore scan to show something. `refreshOnStartup`
     * then reconciles it in the background if it is older than [STALE_AFTER_MS].
     */
    private fun loadIndex() {
        val stored = TrackIndexCodec.decode(indexPrefs.getString(KEY_INDEX, null)) ?: return
        index = stored
        lastScanAt = indexPrefs.getLong(KEY_SCAN_AT, 0L)
        _library.value = _library.value.copy(tracks = decorate(stored.values.map { it.track }))
    }

    private fun storeIndex(rows: Map<String, IndexedTrack>) {
        index = rows
        lastScanAt = System.currentTimeMillis()
        indexPrefs.edit().putString(KEY_INDEX, TrackIndexCodec.encode(rows)).putLong(KEY_SCAN_AT, lastScanAt).apply()
    }

    private val indexAgeMs: Long get() = if (lastScanAt <= 0L) Long.MAX_VALUE else System.currentTimeMillis() - lastScanAt

    /**
     * Non-blocking resume path: keeps what is on screen unless the index is older than
     * [maxAgeMs]. A real file change still arrives through the ContentObserver, so the
     * 60 second window only removes pointless scans when the user merely switches apps.
     */
    fun refreshIfStale(maxAgeMs: Long = STALE_AFTER_MS) {
        if (indexAgeMs <= maxAgeMs) return
        refresh()
    }

    /** Whether a scan is currently running, exposed for tests and the UI. */
    val scanning: Boolean get() = refreshJob?.isActive == true

    private fun updateLocalData() {
        _data.value = database.snapshot()
        _localDataReady.value = true
        _library.value = _library.value.copy(tracks = decorate(_library.value.tracks))
    }
    private fun decorate(tracks: List<Track>): List<Track> {
        var named = FileNameParser.organize(
            FileNameParser.withoutCopies(FileNameParser.withoutVoiceNotes(tracks)).map(FileNameParser::apply), artistCatalog)
        // Only once favourites and playlists are loaded, so none of their files gets hidden.
        if (localDataReady.value) {
            val data = _data.value
            val keep = data.favorites + data.playlists.flatMap { it.trackIds } +
                com.gagmusic.app.playback.QueueStore(context).ids()
            val (hidden, visible) = named.partition { it.id in data.hidden }
            named = FileNameParser.withoutDoubles(visible, keep) + hidden
        }
        val choices = com.gagmusic.app.playback.PlayerPrefs(context)
        val result = named.map(choices::renamed).map { it.copy(displayCover = _data.value.covers[it.albumKey]?.uri) }
        _trackById.value = result.associateBy { it.id }
        return result
    }
    fun hasPermission(): Boolean = ContextCompat.checkSelfPermission(context, audioPermission()) == PackageManager.PERMISSION_GRANTED
    fun audioPermission(): String = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun refresh(debounce: Boolean = false) {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            if (debounce) delay(450)
            if (!hasPermission()) {
                _library.value = LibraryState(permission = false)
                return@launch
            }
            if (!observerRegistered) {
                runCatching { context.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer) }
                    .onSuccess { observerRegistered = true }
            }
            // `loading` is a progress hint for the first run only: once the persisted index is
            // on screen, a refresh must not blank the library while it re-scans.
            _library.value = _library.value.copy(permission = true, loading = _library.value.tracks.isEmpty(), error = null)
            try {
                val (tracks, diff) = withContext(Dispatchers.IO) {
                    val (scanned, revisions) = scan()
                    // Diff first: unchanged rows reuse what was already stored, so adding one
                    // file does not rewrite the whole index, and only new or edited files
                    // needed their tags read during the scan itself.
                    val diff = diffIndex(revisions, index.mapValues { it.value.revision })
                    val byId = scanned.associateBy { it.id }
                    val rows = HashMap<String, IndexedTrack>(revisions.size)
                    revisions.forEach { (id, revision) ->
                        val fresh = byId[id] ?: return@forEach
                        val stored = index[id]?.takeIf { it.revision == revision }
                        rows[id] = if (stored != null) stored else IndexedTrack(fresh, revision)
                    }
                    storeIndex(rows)
                    scanned to diff
                }
                _lastDiff.value = diff
                _library.value = LibraryState(permission = true, tracks = decorate(tracks))
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                _library.value = LibraryState(permission = false, error = "L’accès à la musique a été retiré. Accordez-le dans les paramètres Android.")
            } catch (_: Exception) {
                _library.value = _library.value.copy(loading = false, error = "La bibliothèque n’a pas pu être lue. Réessayez sans modifier vos fichiers.")
            }
        }
    }
    private fun scan(): Pair<List<Track>, Map<String, String>> {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val columns = arrayOf("_id", "title", "artist", "album", "album_id", if (Build.VERSION.SDK_INT >= 30) "album_artist" else "artist", "duration", "date_added", "year", "track", "_display_name", "_size", "mime_type", "date_modified", "_data")
        val result = ArrayList<Track>()
        val revisions = LinkedHashMap<String, String>()
        context.contentResolver.query(collection, columns, "is_music != 0", null, "date_added DESC, _id DESC")?.use { c ->
            while (c.moveToNext()) {
                fun text(i: Int) = if (c.isNull(i)) "" else TextEncoding.repair(c.getString(i).orEmpty())
                fun known(value: String, fallback: String) = if (value.isBlank() || value == "<unknown>") fallback else value
                val duration = c.getLong(6)
                if (duration in 1 until MIN_TRACK_DURATION_MS) continue
                if (FileNameParser.isVoiceNote(text(10), text(14))) continue
                val uri = ContentUris.withAppendedId(collection, c.getLong(0))
                val id = uri.toString()
                val revision = "${c.getLong(11)}:${c.getLong(13)}"
                revisions[id] = revision
                // The persisted index counts as a cache too: a file whose revision did not
                // move keeps its tags without opening the file at all.
                val cached = tagCache[id]?.takeIf { it.first == revision }?.second
                    ?: index[id]?.takeIf { it.revision == revision }?.track?.let(::tagsOf)
                val tags = cached ?: runCatching {
                    context.contentResolver.openInputStream(uri)?.use(NativeCatalogTagReader::read) ?: NativeCatalogTags()
                }.getOrDefault(NativeCatalogTags()).also {
                    if (tagCache.size >= 5000) tagCache.clear()
                    tagCache[id] = revision to it
                }
                result += Track(
                    id,
                    known(text(1), text(10).substringBeforeLast('.')), known(text(2), "Artiste inconnu"),
                    known(text(3), "Album inconnu"), c.getLong(4), known(text(5), ""), duration,
                    c.getLong(7) * 1000, c.getInt(8), c.getInt(9) % 1000, text(10), c.getLong(11), text(12),
                    credits = tags.credits, releaseGroupId = tags.releaseGroupId, releaseId = tags.releaseId, releaseKind = tags.kind,
                    recordingId = tags.recordingId, isrc = tags.isrc, discNumber = tags.disc.takeIf { it > 0 } ?: (c.getInt(9) / 1000), originalYear = tags.originalYear, albumCredits = tags.albumCredits, nativeAlbumArtist = tags.albumArtist,
                )
            }
        }
        return result to revisions
    }

    /** Rebuilds the tag block of a persisted track, so a cache hit returns the same shape. */
    private fun tagsOf(track: Track) = NativeCatalogTags(
        credits = track.credits, albumCredits = track.albumCredits, releaseGroupId = track.releaseGroupId,
        releaseId = track.releaseId, kind = track.releaseKind, recordingId = track.recordingId,
        isrc = track.isrc, disc = track.discNumber, originalYear = track.originalYear,
        albumArtist = track.nativeAlbumArtist,
    )
    /** Gives an old list back its recipe, once its content proves it was that recipe. */
    suspend fun adoptAsRecipe(id: String, recipe: SmartRecipe) = withContext(Dispatchers.IO) {
        dataMutex.withLock {
            database.adoptAsRecipe(id, recipe)
            updateLocalData()
        }
    }

    suspend fun mutate(block: GagDatabase.() -> Unit) = withContext(Dispatchers.IO) {
        dataMutex.withLock { database.block(); updateLocalData() }
    }

    suspend fun importListenEvents(events: List<ListenEvent>): Int = withContext(Dispatchers.IO) {
        dataMutex.withLock { database.importListenEvents(events).also { updateLocalData() } }
    }
    suspend fun saveAutomaticLyrics(id: String, record: AutomaticLyricRecord): Boolean = withContext(Dispatchers.IO) {
        dataMutex.withLock {
            val track = _library.value.tracks.firstOrNull { it.id == id }
            if (track == null || track.lyricIdentity() != record.identity) return@withLock false
            database.saveAutomaticLyrics(id, record).also { updateLocalData() }
        }
    }
    suspend fun saveAutomaticArtist(trackId: String, request: ArtistRequest, note: ArtistNote): Boolean = withContext(Dispatchers.IO) {
        dataMutex.withLock {
            val local = _data.value
            val groups = artistGroups(_library.value.tracks.filter { it.id !in local.hidden }, local.catalog)
            val artistId = request.id
            val group = groups.firstOrNull { it.id == artistId } ?: return@withLock false
            // An empty track id comes from the library run: there is no single file to point at,
            // so the request is checked against every card that carries this identity instead.
            if (trackId.isNotEmpty()) {
                val track = _library.value.tracks.firstOrNull { it.id == trackId && it.id !in local.hidden } ?: return@withLock false
                if (artistRequestsForTrack(track, local, groups).none { it == request }) return@withLock false
            }
            if (group.inheritLegacy && artistId !in local.artists) local.artists[group.legacyId]?.let { database.saveArtist(artistId, it) }
            database.saveAutomaticArtist(artistId, note).also { updateLocalData() }
        }
    }
    suspend fun createPlaylist(name: String, ids: List<String>): LocalPlaylist = withContext(Dispatchers.IO) {
        dataMutex.withLock {
            database.createPlaylist(name, ids).also { updateLocalData() }
        }
    }
    suspend fun addToPlaylists(destinations: Set<String>, ids: List<String>): Int = withContext(Dispatchers.IO) {
        dataMutex.withLock {
            var ignored = 0
            val current = database.snapshot()
            current.playlists.filter { it.id in destinations }.forEach { playlist ->
                ignored += ids.distinct().count { it in playlist.trackIds }
                database.savePlaylist(playlist.copy(trackIds = prependUnique(playlist.trackIds, ids)))
            }
            updateLocalData()
            ignored
        }
    }
    fun recordListen(id: String) { scope.launch { mutate { addEvent(eventAt(id)) } } }

    private companion object {
        const val KEY_INDEX = "tracks"
        const val KEY_SCAN_AT = "scan_at"
        /** Past this age, coming back to the app triggers a real scan. */
        const val STALE_AFTER_MS = 60_000L
    }
}
