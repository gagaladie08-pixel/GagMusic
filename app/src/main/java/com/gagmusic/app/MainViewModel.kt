package com.gagmusic.app

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.gagmusic.app.data.*
import com.gagmusic.app.playback.PlaybackStart
import com.gagmusic.app.playback.SandboxPlayer
import com.gagmusic.app.playback.PlaybackService
import com.gagmusic.app.playback.RepeatCycle
import com.gagmusic.app.playback.RepeatMode
import com.gagmusic.app.playback.RepeatProgress
import com.gagmusic.app.playback.queueDuplicateIndices
import com.gagmusic.app.enrichment.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val SOURCE_PLAYLIST = "source_playlist"

data class PlaybackUi(
    val connected: Boolean = false,
    /** The queue was built from a smart playlist: shuffle must not be offered for it. */
    val fromSmart: Boolean = false,
    val currentId: String? = null,
    val playing: Boolean = false,
    val position: Long = 0,
    val duration: Long = 0,
    val queue: List<String> = emptyList(),
    val index: Int = 0,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val repeatTimes: Int = 3,
    /** "current/total" of a running "repeat N times" budget, null otherwise. */
    val repeatProgress: String? = null,
    val sourcePlaylist: String? = null,
)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as GagApplication
    val repository = app.repository
    val themes = app.themes
    /** Viewing preferences of the night screen. */
    val ambient = app.ambientSettings
    val credentials = app.credentials
    val remote = app.remote
    val lyricPreferences = app.lyricPreferences
    val automaticLyrics = app.automaticLyrics
    val automaticArtists = app.automaticArtists
    val artistPreferences = app.artistPreferences
    val artistPortraits = app.artistPortraits
    private val _playerOpenRequests = MutableStateFlow(PlayerOpenRequest())
    val playerOpenRequests = _playerOpenRequests.asStateFlow()
    fun lyricsFor(id: String): SavedLyrics {
        val local = repository.data.value
        val track = repository.trackById.value[id]
        return resolveLyrics(id, local.lyrics[id], automaticLyrics.state.value, local.automaticLyrics[id]?.forTrack(track))
    }
    val remoteImages = app.remoteImages
    val translation = app.translation
    private val _playback = MutableStateFlow(PlaybackUi())
    val playback = _playback.asStateFlow()
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 5)
    val messages = _messages.asSharedFlow()
    private var controller: MediaController? = null
    /** When true, the queue runs on [sandbox] instead of Media3; no audio at all. */
    private val sandboxMode = MutableStateFlow(false)
    private val sandbox = SandboxPlayer()
    private val controllerFuture = MediaController.Builder(application, SessionToken(application, ComponentName(application, PlaybackService::class.java))).buildAsync()
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) { updatePlayer() }
        override fun onPlayerError(error: PlaybackException) {
            message("Ce fichier n’est pas lisible ou n’est plus accessible. Vos autres morceaux restent disponibles.")
        }
    }
    init {
        viewModelScope.launch { credentials.refresh() }
        repository.refresh()
        controllerFuture.addListener({
            runCatching {
                controller = controllerFuture.get().also { it.addListener(listener) }
                updatePlayer()
            }.onFailure { message("Le lecteur n’a pas pu démarrer. Fermez puis rouvrez GagMusic.") }
        }, androidx.core.content.ContextCompat.getMainExecutor(application))
        viewModelScope.launch {
            while (isActive) {
                if (sandboxMode.value) { sandbox.poll(); updateSandbox() } else updatePlayer()
                delay(250)
            }
        }
    }
    fun message(text: String) { _messages.tryEmit(text) }
    /** Mirrors the sandbox player into the same UI state the real player produces. */
    private fun updateSandbox() {
        val s = sandbox.snapshot()
        _playback.value = PlaybackUi(true, false, s.items.getOrNull(s.index), s.playing, s.positionMs, s.durationMs, s.items, s.index,
            storedRepeat(), storedTimes(), null, null)
    }

    /**
     * Switches between the real player and the demo one.
     *
     * Demo mode plays no audio: it exists so the queue can be tried on a phone with an
     * empty library, or in a browser preview. The real queue is remembered before the
     * switch and handed back afterwards, so nothing the user built is lost.
     */
    fun useSandbox(on: Boolean, tracks: List<Track> = emptyList()) {
        if (sandboxMode.value == on) return
        if (on) {
            val real = _playback.value
            sandbox.setDurations(tracks.associate { it.id to it.durationMs })
            val ids = real.queue.ifEmpty { tracks.take(12).map { it.id } }
            sandbox.play(ids, real.index.coerceAtLeast(0))
            sandbox.setShuffle(real.repeatMode == RepeatMode.SHUFFLE)
            sandboxMode.value = true
            updateSandbox()
            message("Mode démo : la file fonctionne sans audio.")
        } else {
            sandboxMode.value = false
            controller?.let { updatePlayer() }
            message("Mode démo désactivé.")
        }
    }

    val demoMode = sandboxMode.asStateFlow()

    private fun updatePlayer() {
        val c = controller ?: return
        val currentId = c.currentMediaItem?.mediaId
        _playback.value = PlaybackUi(true, _smartQueue.value, currentId, c.isPlaying, c.currentPosition.coerceAtLeast(0), c.duration.coerceAtLeast(0), (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }, c.currentMediaItemIndex.coerceAtLeast(0), storedRepeat(), storedTimes(),
            RepeatProgress.label(repeatPreferences, currentId), c.currentMediaItem?.mediaMetadata?.extras?.getString(SOURCE_PLAYLIST))
    }
    private fun item(track: Track, source: String?): MediaItem = MediaItem.Builder().setMediaId(track.id).setUri(track.id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album)
            .setArtworkUri(android.net.Uri.parse(track.artwork)).setExtras(Bundle().apply { putLong("duration_ms", track.durationMs); source?.let { putString(SOURCE_PLAYLIST, it) } }).build()).build()

    private fun eligible(tracks: List<Track>): List<Track> {
        val live = playableTracks(repository.library.value.tracks, repository.data.value.hidden).associateBy { it.id }
        return tracks.mapNotNull { live[it.id] }
    }
    fun play(tracks: List<Track>, selected: Track? = null, shuffled: Boolean = false, sourcePlaylist: String? = null) {
        if (sandboxMode.value) {
            val list = eligible(tracks)
            if (list.isEmpty()) return message("Aucun morceau disponible dans cette sélection.")
            val start = list.indexOfFirst { it.id == selected?.id }.coerceAtLeast(0)
            sandbox.setDurations(list.associate { it.id to it.durationMs })
            sandbox.play(list.map { it.id }, start)
            updateSandbox()
            _playerOpenRequests.value = PlayerOpenRequest(java.util.UUID.randomUUID().toString(), list[start].id)
            return
        }
        val c = controller ?: return message("Initialisation du lecteur…")
        val list = eligible(tracks)
        if (list.isEmpty()) return message("Aucun morceau disponible dans cette sélection.")
        val index = list.indexOfFirst { it.id == selected?.id }.coerceAtLeast(0)
        c.setMediaItems(list.map { item(it, sourcePlaylist) }, index, 0)
        // Shuffle is a mode, not a one-shot list copy: the original order stays
        // recoverable and the transport button can show that shuffle is on.
        // A smart playlist's order is the order its rules produced. Shuffle is refused there,
        // and a shuffle inherited from a previous queue is dropped rather than applied silently.
        val fromSmartList = sourcePlaylist?.let { id -> repository.data.value.playlists.firstOrNull { it.id == id } }?.isSmart == true
        _smartQueue.value = fromSmartList
        val smartSource = fromSmartList
        if (shuffled && !smartSource) storeRepeat(RepeatMode.SHUFFLE)
        else if (smartSource && storedRepeat() == RepeatMode.SHUFFLE) storeRepeat(RepeatMode.OFF)
        val state = RepeatCycle.toPlayer(storedRepeat())
        c.repeatMode = state.mediaRepeatMode
        c.shuffleModeEnabled = state.shuffle
        c.prepare(); c.play(); updatePlayer()
        _playerOpenRequests.value = PlayerOpenRequest(java.util.UUID.randomUUID().toString(), list[index].id)
    }
    fun next(tracks: List<Track>) {
        val c = controller ?: return
        if (sandboxMode.value) {
            val incoming = eligible(tracks).distinctBy { it.id }
            if (incoming.isEmpty()) return
            sandbox.append(incoming.map { it.id }, sandbox.snapshot().index + 1)
            updateSandbox()
            message("${incoming.size} morceau(x) programmé(s) ensuite")
            return
        }
        val incoming = eligible(tracks).distinctBy { it.id }
        if (incoming.isEmpty()) return
        if (c.mediaItemCount == 0) {
            c.setMediaItems(incoming.map { item(it, null) }); c.prepare(); c.pause()
        } else {
            val insertAt = c.currentMediaItemIndex + 1
            val ids = incoming.map { it.id }.toSet()
            val source = c.currentMediaItem?.mediaMetadata?.extras?.getString(SOURCE_PLAYLIST)
            for (i in c.mediaItemCount - 1 downTo insertAt) if (c.getMediaItemAt(i).mediaId in ids) c.removeMediaItem(i)
            c.addMediaItems(insertAt, incoming.map { item(it, source) })
        }
        updatePlayer(); message("${incoming.size} morceau(x) programmé(s) ensuite")
    }
    fun toggle() {
        if (sandboxMode.value) { sandbox.toggle(); return updateSandbox() }
        controller?.let { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_ENDED) it.seekToDefaultPosition(); it.prepare(); it.play() } }; updatePlayer()
    }
    fun previous() {
        if (sandboxMode.value) { sandbox.previous(); return updateSandbox() }
        controller?.let { if (it.hasPreviousMediaItem()) it.seekToPreviousMediaItem() else it.seekTo(0) }; updatePlayer()
    }
    fun forward() {
        if (sandboxMode.value) { sandbox.next(); return updateSandbox() }
        controller?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem() }; updatePlayer()
    }
    fun seek(ms: Long) {
        if (sandboxMode.value) { sandbox.seek(ms); return updateSandbox() }
        controller?.seekTo(ms.coerceAtLeast(0)); updatePlayer()
    }
    fun jumpTo(index: Int) {
        if (sandboxMode.value) { sandbox.jump(index); return updateSandbox() }
        controller?.let { if (index in 0 until it.mediaItemCount) { it.seekTo(index, 0); it.play() } }; updatePlayer()
    }

    /** Reorders one row of the queue; Media3 refuses out-of-range moves, we guard anyway. */
    fun moveInQueue(from: Int, to: Int) {
        if (sandboxMode.value) { sandbox.move(from, to); return updateSandbox() }
        val c = controller ?: return
        if (from !in 0 until c.mediaItemCount || to !in 0 until c.mediaItemCount || from == to) return
        c.moveMediaItem(from, to)
        updatePlayer()
    }

    /** Removes a row and returns what is needed to put it back (undo). */
    fun removeFromQueue(index: Int): Pair<MediaItem, Int>? {
        val c = controller ?: return null
        if (index !in 0 until c.mediaItemCount) return null
        val removed = c.getMediaItemAt(index)
        c.removeMediaItem(index)
        updatePlayer()
        return removed to index
    }

    /** Puts a previously removed row back where it was. */
    fun restoreToQueue(item: MediaItem, index: Int) {
        val c = controller ?: return
        c.addMediaItem(index.coerceIn(0, c.mediaItemCount), item)
        updatePlayer()
    }

    /** Removes the duplicate rows of the queue; the row playing right now is always kept. */
    fun removeQueueDuplicates() {
        if (sandboxMode.value) {
            val s = sandbox.snapshot()
            val duplicates = queueDuplicateIndices(s.items, s.index).sortedDescending()
            if (duplicates.isEmpty()) return message("Aucun doublon dans la file.")
            duplicates.forEach { sandbox.remove(it) }
            updateSandbox()
            message(if (duplicates.size == 1) "1 doublon retiré de la file" else "${duplicates.size} doublons retirés de la file")
            return
        }
        val c = controller ?: return
        val ids = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
        val duplicates = queueDuplicateIndices(ids, c.currentMediaItemIndex).sortedDescending()
        if (duplicates.isEmpty()) return message("Aucun doublon dans la file.")
        duplicates.forEach { c.removeMediaItem(it) }
        updatePlayer()
        message(if (duplicates.size == 1) "1 doublon retiré de la file" else "${duplicates.size} doublons retirés de la file")
    }

    /** Jumps to a queue row without starting playback: searching the queue must not start music. */
    fun revealInQueue(index: Int) {
        if (sandboxMode.value) { sandbox.jump(index); updateSandbox(); return }
        val c = controller ?: return
        if (index !in 0 until c.mediaItemCount) return
        c.seekTo(index, 0)
        updatePlayer()
    }
    private val repeatPreferences get() = getApplication<Application>().getSharedPreferences("gagmusic_playback", 0)
    /** Read from preferences every time: the service may have changed it meanwhile. */
    private fun storedRepeat(): RepeatMode =
        runCatching { RepeatMode.valueOf(repeatPreferences.getString("repeat_mode", RepeatMode.OFF.name)!!) }.getOrDefault(RepeatMode.OFF)
    private fun storeRepeat(value: RepeatMode) { repeatPreferences.edit().putString("repeat_mode", value.name).apply() }

    // True while the queue was built from a smart playlist: the mode panel must not offer
    // Aléatoire there, and no other screen may smuggle it in.
    private val _smartQueue = MutableStateFlow(false)
    val smartQueueState = _smartQueue.asStateFlow()
    private fun storedTimes(): Int = repeatPreferences.getInt("repeat_times", 3).coerceIn(2, 99)
    private fun storeTimes(value: Int) { repeatPreferences.edit().putInt("repeat_times", value.coerceIn(2, 99)).apply() }

    /** Applies a mode to the controller and remembers it across sessions. */
    fun setRepeat(mode: RepeatMode) {
        if (_smartQueue.value && mode == RepeatMode.SHUFFLE) return
        storeRepeat(mode)
        val state = RepeatCycle.toPlayer(mode)
        controller?.let { it.repeatMode = state.mediaRepeatMode; it.shuffleModeEnabled = state.shuffle }
        sandbox.setShuffle(state.shuffle)
        sandbox.setRepeat(state.mediaRepeatMode)
        if (sandboxMode.value) updateSandbox() else updatePlayer()
    }

    /** Five-state cycle: off → all → shuffle → one → N times → off. */
    /**
     * The queue currently playing was built from a smart playlist, where shuffle has no meaning:
     * the order is the recipe's and its titles are recomputed from the library. Going forward
     * from here skips the shuffle state instead of offering a mode that would contradict it.
     */
    val shuffleAllowed: Boolean get() = !_smartQueue.value

    fun cycleRepeat() {
        var next = storedRepeat().next()
        if (!shuffleAllowed && next == RepeatMode.SHUFFLE) next = next.next()
        setRepeat(next)
    }

    /** Sets how many plays [RepeatMode.TIMES] allows, then selects that mode. */
    fun setRepeatTimes(times: Int) {
        // Any count is allowed now that the dialog is a free field; the bounds are only a
        // safety net, because 0 or 1 would make RepeatMode.TIMES meaningless.
        storeTimes(times.coerceIn(2, 99))
        setRepeat(RepeatMode.TIMES)
    }
    fun stop() {
        if (sandboxMode.value) { sandbox.stop(); updateSandbox() } else { controller?.let { it.stop(); it.clearMediaItems() }; updatePlayer() }
        _playerOpenRequests.value = PlayerOpenRequest()
    }
    fun favorite(track: Track) { viewModelScope.launch { repository.mutate { setFlag(track.id, "favorite", track.id !in repository.data.value.favorites) } } }
    fun hide(tracks: List<Track>) { viewModelScope.launch { repository.mutate { tracks.forEach { setFlag(it.id, "hidden", true) } }; message("Masqué dans toute l’application · fichier conservé") } }
    fun unhide(track: Track) { viewModelScope.launch { repository.mutate { setFlag(track.id, "hidden", false) } } }
    private fun persist(success: String, operation: suspend () -> Unit) {
        viewModelScope.launch {
            try { operation(); if (success.isNotBlank()) message(success) }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { message("La sauvegarde locale a échoué. Vos fichiers musicaux sont intacts ; vérifiez l’espace disponible et réessayez.") }
        }
    }
    fun saveLyrics(id: String, lyrics: SavedLyrics) { persist("Paroles sauvegardées dans GagMusic, hors ligne") { repository.mutate { saveLyrics(id, lyrics) } } }
    fun saveCover(id: String, cover: SavedCover?) { persist(if (cover == null) "Pochette du fichier rétablie dans l’affichage" else "Pochette d’affichage sauvegardée dans GagMusic, pas dans le fichier audio") { repository.mutate { saveCover(id, cover) } } }
    fun saveIdentity(id: String, mbid: String?) { persist("") { repository.mutate { saveIdentity(id, mbid) } } }
    /**
     * A title corrected by hand for one release.
     *
     * Nothing else follows: the edition keeps its identity, so two releases that the tags keep
     * apart do not merge because they were given the same name, and a corrected release does not
     * split from its family. Removing the correction shows the tag value again.
     */
    fun renameRelease(group: AlbumGroup, name: String?) {
        // Every edition of the card is stamped, and each one remembers the tag title it replaces:
        // correcting one row corrects the release, and the correction survives a re-encoding of
        // the files instead of dying with the edition key.
        val editions = group.editions.map { it.id to it.name }
        persist(if (name.isNullOrBlank()) "Nom du fichier rétabli dans l’affichage" else "Nom corrigé dans l’affichage, pas dans le fichier") {
            repository.mutate { editions.forEach { (id, tag) -> saveDisplayName(id, name, tag) } }
        }
    }
    fun clearRemotePreviews() { viewModelScope.launch { remoteImages.clearPreviews() } }

    /**
     * Covers the library in the background, starting with the artist who has the most titles.
     *
     * The ranking is the one the Artistes tab uses for "Plus de titres → moins de titres": every
     * playable track, hidden ones excluded, counted per artist card. The run is announced in
     * the settings, never silent, and it stops by itself when the app leaves the foreground —
     * a phone in a pocket has no reason to keep asking.
     */
    fun startLibraryPhotos() {
        val local = repository.data.value
        val ranked = artistGroups(playableTracks(repository.library.value.tracks, local.hidden), local.catalog)
            .sortedWith(compareByDescending<ArtistGroup> { it.tracks.size }.thenBy { it.name.normalized() })
        val settings = artistPreferences.state.value
        val targets = automaticArtists.plan(ranked.map { group ->
            val note = artistNote(group, local)
            val chosen = local.identities["artist:${group.id}"] ?: if (group.inheritLegacy) local.identities["artist:${group.legacyId}"] else null
            ArtistRequest(group.id, group.name, chosen?.takeIf(::validMusicId) ?: group.mbid.takeIf(::validMusicId).orEmpty(),
                group.tracks.firstOrNull()?.let { ArtistLocalContext(it.title, it.album, it.durationMs, it.recordingId) }) to note
        }, settings.biography, settings.portrait)
        if (targets.isEmpty()) { message("Rien à compléter : biographies choisies et portraits déjà en place."); return }
        automaticArtists.start(listOf(AutomaticArtists.Mission(targets, settings.biography, settings.portrait)))
    }

    /** Nothing runs once the app is not in front: the queue stops at the next artist. */
    fun stopLibraryPhotos() = automaticArtists.cancelQueue()

    init {
        // The run belongs to the foreground. Leaving the app is a clear enough instruction:
        // it ends the queue rather than leaving requests going from a pocket.
        viewModelScope.launch {
            ProcessLifecycleOwner.get().lifecycle.currentStateFlow.collect { state ->
                if (state != Lifecycle.State.STARTED) automaticArtists.cancelQueue()
            }
        }
    }
    /**
     * What a smart playlist holds right now.
     *
     * Recomputed from the library, the hearts and the validated listening history every time it
     * is asked for — a recipe stores rules, not files, so nothing can go stale and nothing on
     * disk is touched. Hidden tracks never appear: `playableTracks` excludes them.
     */
    fun smartResult(playlist: LocalPlaylist): SmartResult? {
        val spec = playlist.smart ?: return null
        val local = repository.data.value
        val tracks = playableTracks(repository.library.value.tracks, local.hidden)
        return SmartPlaylists.compute(
            spec,
            SmartLibrary(
                tracks = tracks,
                favourites = local.favorites,
                events = local.events,
                albums = albumGroups(tracks, local.catalog),
                hidden = local.hidden,
            ),
        )
    }

    fun smartTracks(playlist: LocalPlaylist): List<Track> = smartResult(playlist)?.tracks.orEmpty()

    /**
     * What the library can offer the smart recipes, computed once and shared.
     *
     * This is what decides whether a smart playlist *exists*: nothing is created and nothing is
     * named, the recipe appears when its ingredients are there. Recomputing it on every card
     * would parse the whole history as many times as there are recipes.
     */
    fun smartReadiness(): SmartReadiness {
        val local = repository.data.value
        val library = repository.library.value.tracks
        val playable = playableTracks(library, local.hidden)
        val played = local.events.mapNotNullTo(HashSet()) { event -> playable.firstOrNull { it.id == event.trackId }?.id }
        return SmartReadiness(
            playable = playable.size,
            listened = played.size,
            listens = local.events.count { event -> event.trackId in played },
            favourites = local.favorites.count { id -> playable.any { it.id == id } },
            releases = albumGroups(playable, local.catalog).size,
            artists = playable.map { it.artistKey }.filter { it.isNotBlank() }.distinct().size,
        )
    }

    /** True when a track was listened to recently enough for the recency rules to mean anything. */
    fun smartHistorySpanDays(): Long {
        val events = repository.data.value.events
        if (events.isEmpty()) return 0
        val today = java.time.LocalDate.now()
        return events.maxOf { event -> today.toEpochDay() - java.time.LocalDate.parse(event.localDate).toEpochDay() }
    }

    /**
     * The smart playlists that currently exist, as recipes rather than stored rows.
     *
     * Returned in the order the design lists them, not sorted by size: the recipes are a
     * catalogue, and a card that jumps around between two openings is unsettling.
     */
    fun presentSmartRecipes(): List<SmartRecipe> {
        val readiness = smartReadiness()
        return SmartRecipe.available.filter { recipe -> recipeAvailable(recipe, readiness) }
    }

    /** The recipe a stored smart row stands for, or null when it was removed from the catalogue. */
    private fun recipeOf(playlist: LocalPlaylist): SmartRecipe? = playlist.smart?.recipe

    /**
     * A stored smart row whose recipe no longer computes is not shown.
     *
     * Its rules are kept — a user may return to a library where they hold again — but a card
     * that would open on nothing is exactly what the user asked never to see.
     */
    fun smartPlaylistVisible(playlist: LocalPlaylist): Boolean {
        val recipe = recipeOf(playlist) ?: return true
        return recipeAvailable(recipe, smartReadiness())
    }

    /**
     * Opens the screen of a smart playlist that may not be stored yet.
     *
     * Since the recipes appear by themselves, a card can be opened without any row existing.
     * The row is created on first open so the screen keeps one identity — its scroll position,
     * its pin, its cover — and it is created here, once, rather than in the middle of drawing.
     */
    fun ensureSmartPlaylist(recipe: SmartRecipe): LocalPlaylist {
        val existing = repository.data.value.playlists.firstOrNull { it.smart?.recipe == recipe }
        if (existing != null) return existing
        val created = LocalPlaylist(SmartPlaylists.newId(), recipe.title, emptyList(), System.currentTimeMillis(), smart = SmartSpec(recipe))
        savePlaylist(created)
        return created
    }

    /** The cover chosen by hand for a recipe, if any; recipes are not renamed. */
    fun smartCoverOf(recipe: SmartRecipe): String? =
        repository.data.value.playlists.firstOrNull { it.smart?.recipe == recipe }?.cover

    /** The tracks of a list, classic or smart: one entry point for every caller. */
    fun contentsOf(playlist: LocalPlaylist): List<Track> =
        if (playlist.isSmart) smartTracks(playlist) else {
            // The counters on a card must describe what the list can actually play: a hidden
            // file stays referenced but is never counted nor offered.
            val local = repository.data.value
            val byId = playableTracks(repository.library.value.tracks, local.hidden).associateBy { it.id }
            playlist.trackIds.mapNotNull { byId[it] }
        }

    fun artistNoteFor(id: String): ArtistNote {
        val local = repository.data.value
        val group = artistGroups(playableTracks(repository.library.value.tracks, local.hidden), local.catalog).find { it.id == id }
        return group?.let { artistNote(it, local) } ?: local.artists[id] ?: ArtistNote()
    }
    /** Writes the biography without ever overwriting a text the user had chosen. */
    fun saveArtistNote(id: String, note: String) { persist("Note personnelle enregistrée") {
        val seed = artistNoteFor(id)
        repository.mutate { saveArtistNote(id, note.take(30_000), seed) }
    } }
    fun saveArtistBiography(id: String, biography: String, source: String) { persist("Biographie choisie sauvegardée hors ligne") {
        val seed = artistNoteFor(id)
        repository.mutate { saveArtistBiography(id, biography, source, seed) }
    } }
    fun saveArtistPortrait(id: String, portrait: String?, source: String) { persist("Portrait choisi sauvegardé hors ligne") {
        val seed = artistNoteFor(id)
        repository.mutate { saveArtistPortrait(id, portrait, source, seed) }
    } }
    fun allowMissingArtistFields(id: String) { persist("Les champs vides de cette fiche peuvent être complétés pendant l’écoute, selon vos réglages") {
        val seed = artistNoteFor(id)
        repository.mutate { allowMissingArtistFields(id, seed) }
    } }
    fun correctArtists(track: String, names: List<String>?) { persist("Crédits corrigés dans GagMusic · fichiers inchangés") {
        repository.mutate { saveArtistCredits(track, names?.filter(String::isNotBlank)?.map { ArtistCredit(it.substringBefore('|').trim(), it.substringAfter('|', "").trim()) }) }
    } }
    fun groupEditions(editions: Set<String>, original: String, done: (String) -> Unit) {
        val id = "family:${java.util.UUID.randomUUID()}"
        persist("Éditions regroupées · fichiers et versions conservés") {
            repository.mutate {
                val db = writableDatabase; db.beginTransaction()
                try {
                    snapshot().catalog.families.values.filter { family -> family.editions.any(editions::contains) }.forEach { family ->
                        require(editions.containsAll(family.editions)); removeAlbumFamily(family.id)
                    }
                    saveAlbumFamily(AlbumFamily(id, editions, original)); db.setTransactionSuccessful()
                } finally { db.endTransaction() }
            }
            done(id)
        }
    }
    fun chooseEdition(group: AlbumGroup, edition: String, original: Boolean = false) { persist("Édition représentative enregistrée dans GagMusic") {
        repository.mutate { saveAlbumFamily(AlbumFamily(group.id, group.editions.map { it.id }.toSet(), if (original) edition else group.originalId, edition)) }
    } }
    fun separateEditions(group: AlbumGroup) { persist("Regroupement annulé · toutes les éditions sont conservées") {
        repository.mutate {
            val db = writableDatabase; db.beginTransaction()
            try { group.familyId?.let(::removeAlbumFamily); group.editions.forEach { separateEdition(it.id) }; db.setTransactionSuccessful() } finally { db.endTransaction() }
        }
    } }
    fun classifyRelease(id: String, kind: ReleaseKind?) { persist("Type de sortie enregistré localement") { repository.mutate { saveReleaseKind(id, kind) } } }
    fun keepRecordingsDistinct(ids: Set<String>) { persist("Variantes conservées séparément") {
        repository.mutate { ids.forEach { id -> saveRecordingAssociation(setOf(id), "distinct:${java.util.UUID.randomUUID()}") } }
    } }
    fun associateRecordings(ids: Set<String>, together: Boolean = true) { persist("Association d’enregistrement sauvegardée · aucun fichier supprimé") {
        repository.mutate { saveRecordingAssociation(ids, if (together) java.util.UUID.randomUUID().toString() else null) }
    } }
    fun createPlaylist(name: String, tracks: List<Track> = emptyList(), done: (LocalPlaylist) -> Unit = {}) {
        if (name.isBlank()) return
        viewModelScope.launch { done(repository.createPlaylist(name.take(100), eligible(tracks).map { it.id })) }
    }
    fun addToPlaylists(destinations: Set<String>, tracks: List<Track>) {
        viewModelScope.launch {
            val ignored = repository.addToPlaylists(destinations, eligible(tracks).map { it.id })
            message("Ajout enregistré${if (ignored > 0) " · $ignored ajout(s) déjà présent(s), ignoré(s)" else ""}")
        }
    }
    fun savePlaylist(playlist: LocalPlaylist) { viewModelScope.launch { repository.mutate { savePlaylist(playlist) } } }
    fun deletePlaylist(playlist: LocalPlaylist, done: () -> Unit = {}) {
        if (playback.value.sourcePlaylist == playlist.id) stop()
        viewModelScope.launch { repository.mutate { deletePlaylist(playlist.id) }; done() }
    }
    override fun onCleared() { controller?.removeListener(listener); MediaController.releaseFuture(controllerFuture); super.onCleared() }
}
