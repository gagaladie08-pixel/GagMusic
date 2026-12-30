package com.gagmusic.app

import com.gagmusic.app.playback.queueRestoredOrder
import com.gagmusic.app.playback.queueShuffledOrder
import android.app.Application
import android.content.ComponentName
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val automaticLibraryLyrics = app.automaticLibraryLyrics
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
    private val _smartQueue = MutableStateFlow(false)
    val smartQueueState = _smartQueue.asStateFlow()
    private val _playback = MutableStateFlow(PlaybackUi())
    val playback = _playback.asStateFlow()
    /** Coarse shell state prevents whole-app recomposition on every progress frame. */
    val shellPlayback = playback.map { it.copy(position = it.position / 2_000 * 2_000) }.distinctUntilChanged()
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
    private val internetAvailable = MutableStateFlow(false)
    private var automaticArtistSignature = ""
    // Initialized before init{} starts warmSmartTable(); that collector can run immediately
    // when the library flow is already populated (for example after Activity recreation).
    private val smartPublished = MutableStateFlow(SmartView())
    /** The recipes as the screens read them: a plain value, recomputed away from the drawing. */
    val smartView = smartPublished.asStateFlow()
    private val connectivity = application.getSystemService(ConnectivityManager::class.java)
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { refreshInternetState() }
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) { refreshInternetState() }
        override fun onLost(network: Network) { refreshInternetState() }
    }
    private fun refreshInternetState() {
        val active = connectivity.activeNetwork
        val online = active != null && connectivity.getNetworkCapabilities(active)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val wasOnline = internetAvailable.value
        internetAvailable.value = online
        if (online && !wasOnline) {
            val id = _playback.value.currentId
            val track = id?.let { repository.trackById.value[it] }
            val local = repository.data.value
            val request = track?.let { LyricPlayback(it.id, MusicQuery(it.title, it.artist, it.album, it.durationMs), _playback.value.playing) }
            automaticLyrics.retryOnNetwork(request?.takeIf { it.playing }, lyricPreferences.automatic.value,
                id?.let { local.lyrics[it] }, repository.localDataReady.value, id?.let { local.automaticLyrics[it] })
        }
        if (!online) {
            automaticLibraryLyrics.networkLost()
            automaticArtistSignature = ""
        }
    }
    init {
        runCatching { connectivity.registerDefaultNetworkCallback(networkCallback, Handler(Looper.getMainLooper())) }
        refreshInternetState()
        viewModelScope.launch { credentials.refresh() }
        warmSmartTable()
        repository.refresh()
        controllerFuture.addListener({
            runCatching {
                controller = controllerFuture.get().also { it.addListener(listener) }
                updatePlayer()
            }.onFailure { message("Le lecteur n’a pas pu démarrer. Fermez puis rouvrez GagMusic.") }
        }, androidx.core.content.ContextCompat.getMainExecutor(application))
        viewModelScope.launch {
            while (isActive) {
                val active = if (sandboxMode.value) sandbox.snapshot().playing else controller?.isPlaying == true
                if (active) {
                    if (sandboxMode.value) { sandbox.poll(); updateSandbox() } else updatePlaybackPosition()
                }
                delay(if (active) 500 else 2_000)
            }
        }
    }
    fun message(text: String) { _messages.tryEmit(text) }

    suspend fun exportListenHistoryJson(): String = withContext(Dispatchers.Default) {
        ListenHistoryBackupCodec.encode(repository.data.value.events, repository.trackById.value)
    }

    suspend fun importListenHistoryJson(json: String): ListenHistoryImportSummary {
        val backup = withContext(Dispatchers.Default) { ListenHistoryBackupCodec.decode(json) }
        val resolved = withContext(Dispatchers.Default) {
            ListenHistoryBackupCodec.resolve(backup, repository.library.value.tracks)
        }
        val inserted = repository.importListenEvents(resolved.events)
        val skipped = (backup.events.size - resolved.unmatchedEvents - inserted).coerceAtLeast(0)
        return ListenHistoryImportSummary(inserted, skipped, resolved.unmatchedEvents)
    }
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
        // A restored queue must remember that it came from a smart list.
        c.currentMediaItem?.mediaMetadata?.extras?.getString(SOURCE_PLAYLIST)?.let { id ->
            if (repository.data.value.playlists.any { it.id == id && it.isSmart }) _smartQueue.value = true
        }
        _playback.value = PlaybackUi(true, _smartQueue.value, currentId, c.isPlaying, c.currentPosition.coerceAtLeast(0), c.duration.coerceAtLeast(0), (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }, c.currentMediaItemIndex.coerceAtLeast(0), storedRepeat(), storedTimes(),
            RepeatProgress.label(repeatPreferences, currentId), c.currentMediaItem?.mediaMetadata?.extras?.getString(SOURCE_PLAYLIST))
    }
    /** Position ticks do not need to rebuild the queue or re-read repeat preferences. */
    private fun updatePlaybackPosition() {
        val player = controller ?: return
        val previous = _playback.value
        val position = player.currentPosition.coerceAtLeast(0)
        val duration = player.duration.coerceAtLeast(0)
        val playing = player.isPlaying
        if (previous.position != position || previous.duration != duration || previous.playing != playing) {
            _playback.value = previous.copy(position = position, duration = duration, playing = playing)
        }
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
        val random = shuffled && selected == null
        c.setMediaItems(list.map { item(it, sourcePlaylist) }, if (random) list.indices.random() else index, 0)
        queueStore.original = null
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
        c.shuffleModeEnabled = false
        applyShuffle(c, state.shuffle)
        c.prepare(); c.play(); updatePlayer()
        _playerOpenRequests.value = PlayerOpenRequest(java.util.UUID.randomUUID().toString(), c.currentMediaItem?.mediaId ?: list[index].id)
    }

    /** Shuffle rewrites the queue itself, so what the sheet shows is what will be played. */
    private fun applyShuffle(c: Player, on: Boolean) {
        val original = queueStore.original
        if (on == (original != null) || c.mediaItemCount < 2) return
        val ids = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
        val current = c.currentMediaItemIndex
        val order = if (original == null) queueShuffledOrder(ids.size, current) else queueRestoredOrder(ids, original)
        queueStore.original = if (on) ids else null
        val items = order.map { c.getMediaItemAt(it) }
        val at = order.indexOf(current)
        // The playing item is never removed, so the sound does not cut.
        c.removeMediaItems(current + 1, c.mediaItemCount)
        c.removeMediaItems(0, current)
        c.addMediaItems(0, items.subList(0, at))
        c.addMediaItems(items.subList(at + 1, items.size))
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
            val playing = c.currentMediaItem?.mediaId
            val added = incoming.filter { it.id != playing }
            if (added.isEmpty()) return message("Ce titre est déjà en cours.")
            val ids = added.map { it.id }.toSet()
            val source = c.currentMediaItem?.mediaMetadata?.extras?.getString(SOURCE_PLAYLIST)
            // Already played or still to come, a row is moved, never duplicated.
            for (i in c.mediaItemCount - 1 downTo 0) if (i != c.currentMediaItemIndex && c.getMediaItemAt(i).mediaId in ids) c.removeMediaItem(i)
            c.addMediaItems(c.currentMediaItemIndex + 1, added.map { item(it, source) })
        }
        updatePlayer(); message("${incoming.size} morceau(x) programmé(s) ensuite")
    }
    /** New names for one track, shown everywhere in GagMusic; empty values restore the file's own. */
    fun rename(track: Track, title: String, artist: String) {
        com.gagmusic.app.playback.PlayerPrefs(getApplication<Application>()).rename(track.id, title, artist)
        controller?.let { c ->
            if (title.isNotBlank()) for (i in 0 until c.mediaItemCount) {
                val old = c.getMediaItemAt(i)
                if (old.mediaId == track.id) c.replaceMediaItem(i, old.buildUpon().setMediaMetadata(
                    old.mediaMetadata.buildUpon().setTitle(title.trim()).setArtist(artist.trim().ifEmpty { track.artist }).build()).build())
            }
        }
        repository.refresh()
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
    private val queueStore by lazy { com.gagmusic.app.playback.QueueStore(getApplication<Application>()) }
    private val repeatPreferences get() = getApplication<Application>().getSharedPreferences("gagmusic_playback", 0)
    /** Read from preferences every time: the service may have changed it meanwhile. */
    private fun storedRepeat(): RepeatMode =
        runCatching { RepeatMode.valueOf(repeatPreferences.getString("repeat_mode", RepeatMode.OFF.name)!!) }.getOrDefault(RepeatMode.OFF)
    private fun storeRepeat(value: RepeatMode) { repeatPreferences.edit().putString("repeat_mode", value.name).apply() }

    // True while the queue was built from a smart playlist: the mode panel must not offer
    // Aléatoire there, and no other screen may smuggle it in.
    private fun storedTimes(): Int = repeatPreferences.getInt("repeat_times", 3).coerceIn(2, 99)
    private fun storeTimes(value: Int) { repeatPreferences.edit().putInt("repeat_times", value.coerceIn(2, 99)).apply() }

    /** Applies a mode to the controller and remembers it across sessions. */
    fun setRepeat(mode: RepeatMode) {
        if (_smartQueue.value && mode == RepeatMode.SHUFFLE) return
        storeRepeat(mode)
        val state = RepeatCycle.toPlayer(mode)
        controller?.let { it.repeatMode = state.mediaRepeatMode; it.shuffleModeEnabled = false; if (!sandboxMode.value) applyShuffle(it, state.shuffle) }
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
    fun downloadTranslationPack(source: String, wifiOnly: Boolean) {
        viewModelScope.launch {
            try {
                translation.download(source, wifiOnly)
                message("Pack $source prêt hors ligne.")
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Exception) { message(error.publicMessage()) }
        }
    }

    fun refreshTranslationPacks() {
        viewModelScope.launch {
            try { translation.refreshInstalledPacks(); message("État des packs actualisé.") }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Exception) { message(error.publicMessage()) }
        }
    }

    fun deleteTranslationPacks() {
        viewModelScope.launch {
            try { translation.deletePacks(); message("Packs supprimés. Les traductions sauvegardées sont conservées.") }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Exception) { message(error.publicMessage()) }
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

    /** Full-library backfill is user-started; reconnecting to the Internet must not scan the catalog. */
    fun startLibraryLyrics() {
        if (!internetAvailable.value) {
            message("Connectez-vous à Internet avant de lancer la recherche des paroles.")
            return
        }
        automaticLibraryLyrics.start(repository.library.value.tracks, _playback.value.currentId, enabled = true)
    }

    fun stopLibraryLyrics() = automaticLibraryLyrics.cancel()

    /**
     * Covers the library in the background, starting with the artist who has the most titles.
     *
     * The ranking is the one the Artistes tab uses for "Plus de titres → moins de titres": every
     * playable track, hidden ones excluded, counted per artist card. Network-triggered runs are
     * quiet, reported in settings, and continue during playback, including background playback.
     */
    fun startLibraryPhotos(silent: Boolean = false) {
        val local = repository.data.value
        val ranked = artistGroups(playableTracks(repository.library.value.tracks, local.hidden), local.catalog)
            .sortedWith(compareByDescending<ArtistGroup> { it.tracks.size }.thenBy { it.name.normalized() })
        // Artist photographs come from the Stats tab only: GagMusic no longer fetches its own.
        val settings = artistPreferences.state.value.copy(portrait = false)
        val targets = automaticArtists.plan(ranked.map { group ->
            val note = artistNote(group, local)
            val chosen = local.identities["artist:${group.id}"] ?: if (group.inheritLegacy) local.identities["artist:${group.legacyId}"] else null
            ArtistRequest(group.id, group.name, chosen?.takeIf(::validMusicId) ?: group.mbid.takeIf(::validMusicId).orEmpty(),
                group.tracks.firstOrNull()?.let { ArtistLocalContext(it.title, it.album, it.durationMs, it.recordingId) }) to note
        }, settings.biography, settings.portrait)
        val signature = "${targets.joinToString(",") { it.id }}|${settings.biography}|${settings.portrait}"
        if (silent && signature == automaticArtistSignature) return
        automaticArtistSignature = signature
        if (targets.isEmpty()) { if (!silent) message("Rien à compléter : biographies choisies et portraits déjà en place."); return }
        automaticArtists.start(listOf(AutomaticArtists.Mission(targets, settings.biography, settings.portrait)))
    }

    /** Explicit user stop for the automatic artist queue. */
    fun stopLibraryPhotos() = automaticArtists.cancelQueue()

    init {
        // Explicit full-library jobs may continue with playback, but merely returning online or
        // bringing the app to the foreground must never launch a catalog-wide network scan.
        viewModelScope.launch {
            ProcessLifecycleOwner.get().lifecycle.currentStateFlow.collect { state ->
                if (state != Lifecycle.State.STARTED && !_playback.value.playing) {
                    automaticArtists.cancelQueue()
                    automaticLibraryLyrics.cancel()
                }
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
    fun smartResult(playlist: LocalPlaylist): SmartResult? = playlist.smart?.let { smartResultFor(it, smartPublished.value.table) }

    /**
     * What one recipe holds, from a table the caller already has.
     *
     * A recipe with its own settings (a size limit, two chosen references) has no entry in the
     * shared table and answers for itself; every other recipe is a lookup. Nothing computes on
     * the caller's thread unless the caller asked for a recipe that is genuinely its own.
     */
    fun smartResultFor(spec: SmartSpec, table: Map<SmartRecipe, SmartResult>): SmartResult? =
        if (spec == SmartSpec(spec.recipe)) table[spec.recipe]
        else SmartPlaylists.compute(spec, libraryOf())

    /**
     * Every recipe applied to [state], computed once and kept.
     *
     * Nothing on the drawing side calls this: a screen that computed its own cards is exactly
     * what made the playlists tab stop answering. The result is cached against the state, and
     * a new listen, a removed heart or a hidden file is a new state — so nothing goes stale.
     */
    private fun computeTable(state: SmartState): Map<SmartRecipe, SmartResult> {
        smartCache?.let { (key, value) -> if (key.sameAs(state)) return value }
        val library = libraryOf(state)
        val computed = SmartRecipe.available.associateWith { recipe ->
            SmartPlaylists.compute(SmartSpec(recipe), library)
        }
        smartCache = state to computed
        return computed
    }

    /**
     * Everything the playlists screen shows about recipes, decided away from the drawing.
     *
     * One value, published whole: the results, the cards that can play, the cards that cannot
     * yet. The screen reads it and draws it — it never asks for a computation, never compares
     * a library, never groups an album. That separation is the whole point: computing inside a
     * composable, even once, is what froze the tab.
     */
    data class SmartView(
        val table: Map<SmartRecipe, SmartResult> = emptyMap(),
        val cards: List<SmartCard> = emptyList(),
        val pending: List<SmartPendingCard> = emptyList(),
        /** True once a first pass has been published: before that, an empty grid means "waiting". */
        val ready: Boolean = false,
    )

    /** The shared table as it stands, without ever computing on the caller's thread. */
    fun smartResults(): Map<SmartRecipe, SmartResult> = smartPublished.value.table

    /** One pass: results, then the two kinds of card, from the same library. */
    private fun viewOf(state: SmartState): SmartView {
        val table = computeTable(state)
        return SmartView(
            table = table,
            cards = smartCards(table),
            pending = smartPending(),
            ready = true,
        )
    }

    /**
     * Keeps the table current without ever pressing on the frame being drawn.
     *
     * The recipes are cheap once computed, but computing them on a library of several thousand
     * titles is not free; doing that inside a composable is exactly what froze the playlists
     * screen. Here the work happens off the main thread whenever the library, the hearts, the
     * history or the hidden files change, and the screens only ever read a finished value.
     */
    private fun warmSmartTable() {
        viewModelScope.launch {
            // The library is empty for the first frames, and a pass on an empty library would
            // be published as if it were the answer. Wait for the first real content instead.
            if (!awaitLibrary()) return@launch
            smartStateFlow().collect { state ->
                // The comparison and the work both happen off the main thread: a library of
                // several thousand titles must never be walked on the frame being drawn.
                val view = withContext(Dispatchers.Default) {
                    if (smartCache?.first?.sameAs(state) == true && smartPublished.value.ready) {
                        // Same inputs: only the cards could have moved, and they are cheap.
                        SmartView(smartCache!!.second, smartCards(smartCache!!.second), smartPending(), true)
                    } else viewOf(state)
                }
                smartPublished.value = view
            }
        }
    }

    /** True once the library holds anything, or once the scan said there is nothing to hold. */
    private suspend fun awaitLibrary(): Boolean = repository.library
        .map { it.tracks.isNotEmpty() || (!it.loading && it.permission) }
        .first { it }


    /** The history the recipes read: the Stats tab's, or GagMusic's own until Stats has been read once. */
    /** What this phone declares to a Terrain d'Entente: titles, artists and listens of the last 30 days. */
    fun ententeTitles(): List<com.gagmusic.app.data.EntenteTitle> {
        val since = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        val plays = listenEvents().filter { it.at >= since }.groupingBy { it.trackId }.eachCount()
        return ententeTracks().map { com.gagmusic.app.data.EntenteTitle(it.title, it.artist, plays[it.id] ?: 0) }
            .sortedByDescending { it.plays }.take(500)
    }

    fun ententeTracks() = playableTracks(repository.library.value.tracks, repository.data.value.hidden)

    fun atlasEvents(): List<ListenEvent> = listenEvents()

    private fun listenEvents(): List<ListenEvent> = app.insights.value?.events ?: repository.data.value.events

    /** The current moment of the day, read once a minute. */
    private fun momentClock(): Flow<Int> = kotlinx.coroutines.flow.flow {
        while (true) {
            emit(momentOf(java.time.LocalTime.now().hour).ordinal)
            kotlinx.coroutines.delay(60_000)
        }
    }

    private fun smartStateFlow(): Flow<SmartState> = combine(repository.library, repository.data, app.insights, momentClock()) { library, data, insights, moment ->
        SmartState(
            library.tracks, data.favorites, insights?.events ?: data.events, data.hidden, data.catalog,
            slot = moment,
        )
    }.distinctUntilChanged { a, b -> a.sameAs(b) }
        .flowOn(Dispatchers.Default)

    /**
     * Identity of the data the recipes read. The flows publish a new value on every write and
     * Compose may keep the previous list object, so this compares by value — over the five
     * small fields only, never over the lyrics or the artwork the recipes ignore.
     */
    private data class SmartState(
        val tracks: List<Track>,
        val favourites: Set<String>,
        val events: List<ListenEvent>,
        val hidden: Set<String>,
        val catalog: CatalogChoices,
        /** The moment of the day: Rendez-Vous changes with it, nothing else does. */
        val slot: Int = 0,
    )

    private var smartCache: Pair<SmartState, Map<SmartRecipe, SmartResult>>? = null

    /**
     * Identity first, value second.
     *
     * The flows republish the very same list objects on most writes — a heart, a lyric, a
     * cover — and comparing two thousand tracks by value on every read would be the same
     * freeze in a quieter form. Identity answers almost always; value catches the rest.
     */
    private fun SmartState.sameAs(other: SmartState): Boolean =
        this === other ||
            (tracks === other.tracks && favourites === other.favourites && events === other.events &&
                hidden === other.hidden && catalog === other.catalog && slot == other.slot)

    private fun smartState(): SmartState {
        val data = repository.data.value
        return SmartState(
            repository.library.value.tracks, data.favorites, listenEvents(), data.hidden, data.catalog,
            slot = momentOf(java.time.LocalTime.now().hour).ordinal,
        )
    }

    /**
     * The library a recipe reads: playable files with the albums they are in.
     *
     * The album regrouping is itself kept for the duration of one computation: it was being
     * rebuilt for each recipe and each card.
     */
    private var libraryCache: Pair<SmartState, SmartLibrary>? = null
    private fun libraryOf(state: SmartState = smartState()): SmartLibrary {
        libraryCache?.let { (key, library) -> if (key.sameAs(state)) return library }
        val playable = playableTracks(state.tracks, state.hidden)
        val library = SmartLibrary(
            tracks = playable,
            favourites = state.favourites,
            events = state.events,
            albums = albumGroups(playable, state.catalog),
            choices = state.catalog,
            hidden = state.hidden,
            localHour = Moment.entries[state.slot].from,
        )
        libraryCache = state to library
        return library
    }

    /** A recipe shown greyed: verified, but not ready to produce anything yet. */
    data class SmartPendingCard(val recipe: SmartRecipe, val pending: SmartPending) {
        val title: String get() = recipe.title
        val reason: String get() = when (pending) {
            is SmartPending.Waiting -> pending.reason
            is SmartPending.NeedsChoice -> pending.reason
        }
    }

    /** One card of the playlists screen: a recipe, what it holds, and the row that pins it. */
    data class SmartCard(
        val recipe: SmartRecipe,
        val tracks: List<Track>,
        /** The stored row, when one already exists for this recipe (pin, cover, scroll). */
        val rowId: String?,
        val pinned: Boolean,
    ) {
        val title: String get() = recipe.title
    }

    /**
     * Old lists named exactly after a recipe, left by an earlier tour.
     *
     * When such a list still references tracks, it is only adopted if what it stores is
     * exactly what the recipe computes: that is the proof it was that recipe and not a list
     * someone built by hand under the same name. Anything else is left untouched, and the user
     * keeps their list as it is.
     */
    private fun adoptLegacyRecipes(table: Map<SmartRecipe, SmartResult>) {
        if (legacyChecked) return
        legacyChecked = true
        val rows = repository.data.value.playlists.filter { !it.isSmart && it.trackIds.isNotEmpty() }
        if (rows.isEmpty()) return
        val byName = SmartRecipe.available.associateBy { it.title.normalized() }
        rows.forEach { row ->
            val recipe = byName[row.name.normalized()] ?: return@forEach
            val computed = table[recipe]?.tracks.orEmpty().map { it.id }.distinct()
            if (computed.isNotEmpty() && computed == row.trackIds.distinct()) {
                viewModelScope.launch { repository.adoptAsRecipe(row.id, recipe) }
            }
        }
    }

    private var legacyChecked = false

    /**
     * The cards to draw, computed from a table the caller already holds.
     *
     * Reading the table as a parameter is deliberate: the screens receive it as a state value,
     * so drawing a card can never trigger the calculation — that is what happened before, and
     * it is what stopped the screen from answering.
     *
     * A recipe appears when its ingredients are there *and* when it actually holds something:
     * a card that would open on an empty list is never drawn. Nothing is named and nothing is
     * created here; a row only exists once the user opened or pinned the card.
     */
    /**
     * The recipes that exist or will exist, ready or not.
     *
     * Every verified recipe gets an entry: the ready ones show their tracks, the others show
     * nothing but their reason, greyed at the end of the grid. A recipe still at concept level
     * is absent — its method is not validated, and a greyed card for it would be the dead list
     * of concepts the user rejected.
     */
    fun smartPending(): List<SmartPendingCard> {
        val readiness = smartReadiness()
        return SmartRecipe.available.mapNotNull { recipe ->
            if (recipeAvailable(recipe, readiness)) null
            else recipePendingReason(recipe, readiness)?.let { SmartPendingCard(recipe, it) }
        }
    }

    fun smartCards(table: Map<SmartRecipe, SmartResult>): List<SmartCard> {
        adoptLegacyRecipes(table)
        val readiness = smartReadiness()
        val library = libraryOf()
        val rows = repository.data.value.playlists
        // A row is the card: its id keeps the screen, its pin and its cover. A recipe without
        // a row still gets one, drawn from the shared table, and a row exists for it the moment
        // it is opened or pinned. Never both at once — that was the duplicate.
        val rowByRecipe = rows.mapNotNull { row -> row.smart?.recipe?.let { it to row } }.toMap()
        return SmartRecipe.available.mapNotNull { recipe ->
            if (!recipeAvailable(recipe, readiness)) return@mapNotNull null
            val row = rowByRecipe[recipe]
            // A row with settings of its own answers for itself; otherwise the shared table does.
            val tracks = when {
                row?.smart != null && row.smart != SmartSpec(recipe) -> SmartPlaylists.compute(row.smart, library).tracks
                else -> table[recipe]?.tracks.orEmpty()
            }
            // Nothing to hear, nothing to show: the user asked never to open on an empty list.
            // Decided on what the card would actually open, not on the ingredients alone — that
            // is how "Retour de Flamme · 0 titres" was drawn. No extra computation: the table
            // already holds the result, and asking for it again per recipe is the freeze again.
            if (tracks.isEmpty()) null
            else SmartCard(recipe, tracks, row?.id, row?.pinnedAt != null)
        }
    }

    fun reactChameleon(playlist: LocalPlaylist, track: Track, liked: Boolean, wholeArtist: Boolean) {
        val spec = playlist.smart ?: return
        val library = libraryOf()
        val reaction = com.gagmusic.app.data.Reaction(liked, if (wholeArtist) "A" else "T",
            if (wholeArtist) library.leadArtist(track) else track.id, library.today.toEpochDay())
        val all = com.gagmusic.app.data.decodeReactions(spec.params.second) + reaction
        savePlaylist(playlist.copy(smart = spec.copy(params = spec.params.copy(second = com.gagmusic.app.data.encodeReactions(all)))))
    }

    /** Saves the chosen ends of Passerelle only when a path exists between them. */
    fun choosePassage(playlist: LocalPlaylist, from: String, to: String, turn: Int) {
        val library = libraryOf()
        if (com.gagmusic.app.data.passage(library.tracks, library, from, to, turn).tracks.isEmpty()) { message("Pas de chemin entre ces titres"); return }
        savePlaylist(playlist.copy(smart = playlist.smart?.copy(params = com.gagmusic.app.data.SmartParams(seed = from, second = "$to|$turn"))))
    }

    fun smartTracks(playlist: LocalPlaylist): List<Track> = smartResult(playlist)?.tracks.orEmpty()

    /**
     * What the library can offer the smart recipes, kept for one state of the data.
     *
     * This decides whether a recipe has a card at all. It reads only counts, never the result,
     * so it is cheap next to the recipes themselves — but it still walks the history, and it
     * must therefore never be recomputed once per card while the screen is drawn.
     */
    fun smartReadiness(): SmartReadiness {
        val memoKey = smartState()
        readinessMemo?.let { (key, value) -> if (key.sameAs(memoKey)) return value }
        return smartReadinessUncached().also { readinessMemo = memoKey to it }
    }

    private var readinessMemo: Pair<SmartState, SmartReadiness>? = null

    private fun smartReadinessUncached(): SmartReadiness {
        val local = repository.data.value
        val library = repository.library.value.tracks
        // The same library the recipes read, albums already regrouped: asking twice would
        // regroup every release a second time for a single screen.
        val shared = libraryOf()
        val playable = shared.tracks
        // Indexed, not scanned: this runs on every redraw of the playlists tab.
        val playableIds = playable.mapTo(HashSet()) { it.id }
        val played = listenEvents().mapNotNullTo(HashSet()) { event -> event.trackId.takeIf { it in playableIds } }
        val today = java.time.LocalDate.now()
        val daysOfData = listenEvents().maxOfOrNull { event ->
            runCatching { today.toEpochDay() - java.time.LocalDate.parse(event.localDate).toEpochDay() }.getOrDefault(0L)
        }?.let { (it + 1).coerceAtMost(30L).toInt() } ?: 0
        // A constellation cannot exist without a feat, and counting the bridges is also the
        // cheapest way to know: the same scan answers readiness and the greyed card, so the
        // recipe is never announced on a library where its only promise is impossible.
        val feats = Constellation.bridges(playable, local.catalog).size
        val crushes = crushBursts(listenEvents()).keys.count { it in playableIds }
        val flame = flameState(playable, listenEvents(), java.time.LocalDate.now(), java.time.ZoneId.systemDefault(), local.catalog)
        val moment = momentOf(java.time.LocalTime.now().hour)
        val meetings = rendezVous(playable, listenEvents(), today, moment, local.catalog).size
        val forgotten = forgottenArtists(playable, listenEvents(), today, java.time.ZoneId.systemDefault(), local.catalog).size
        val voyage = constellationVoyage(playable, listenEvents(), today, java.time.ZoneId.systemDefault(), local.catalog).size
        val versions = backstage(playable, listenEvents(), today, java.time.ZoneId.systemDefault(), local.catalog).size
        val trios = com.gagmusic.app.data.triptychs(playable, listenEvents(), today, java.time.ZoneId.systemDefault(), local.catalog).size
        return SmartReadiness(
            playable = playable.size,
            listened = played.size,
            listens = listenEvents().count { event -> event.trackId in played },
            favourites = local.favorites.count { id -> id in playableIds },
            releases = shared.albums.size,
            artists = playable.map { it.artistKey }.filter { it.isNotBlank() }.distinct().size,
            daysOfData = daysOfData,
            crushes = crushes,
            flames = flame.tracks.size,
            flamesOpen = flame.open,
            meetings = meetings,
            meetingsNeeded = moment.opening,
            forgotten = forgotten,
            voyage = voyage,
            versions = versions,
            triptychs = trios,
            odyssey = com.gagmusic.app.data.odyssey(playable, shared).size,
            chameleon = com.gagmusic.app.data.chameleonBase(playable, shared).size,
            passage = com.gagmusic.app.data.passage(playable, shared).tracks.size,
            feats = feats,
            atlas = com.gagmusic.app.data.atlasTracks(playable, local.catalog).size,
        )
    }

    /** True when a track was listened to recently enough for the recency rules to mean anything. */
    fun smartHistorySpanDays(): Long {
        val events = listenEvents()
        if (events.isEmpty()) return 0
        val today = java.time.LocalDate.now()
        return events.maxOf { event -> today.toEpochDay() - java.time.LocalDate.parse(event.localDate).toEpochDay() }
    }

    /**
     * The recipes that currently have a card on this library, in catalogue order.
     *
     * Catalogue order, never sorted by size: the cards are a catalogue, and a card that jumps
     * around between two openings would be unsettling.
     */
    fun presentSmartRecipes(): List<SmartRecipe> = smartPublished.value.cards.map { it.recipe }

    /** The recipe a stored smart row stands for, or null when it was removed from the catalogue. */
    private fun recipeOf(playlist: LocalPlaylist): SmartRecipe? = playlist.smart?.recipe

    /**
     * A stored smart row whose recipe no longer holds anything is not shown.
     *
     * Its rules are kept — the same library may come back — but a card that would open on
     * nothing is exactly what the user asked never to see. Both conditions matter: the
     * ingredients (so the card never appears before its time) and a non-empty result.
     */
    fun smartPlaylistVisible(playlist: LocalPlaylist): Boolean {
        val recipe = recipeOf(playlist) ?: return true
        return smartPublished.value.cards.any { it.recipe == recipe }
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
    /** Manual merge: each track receives the credited names given; the files are not touched. */
    fun mergeArtist(credits: Map<String, List<String>>) {
        persist("Artistes fusionnés") {
            repository.mutate { credits.forEach { (track, names) -> saveArtistCredits(track, names.map { ArtistCredit(it, "") }) } }
        }
    }
    fun moveToParticipations(key: String, moved: Boolean) {
        persist(if (moved) "Sortie déplacée vers Participations" else "Sortie remise à sa place") {
            repository.mutate { saveReleaseKind(key, if (moved) ReleaseKind.UNKNOWN else null) }
        }
    }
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
    override fun onCleared() {
        runCatching { connectivity.unregisterNetworkCallback(networkCallback) }
        automaticLibraryLyrics.cancel()
        controller?.removeListener(listener)
        MediaController.releaseFuture(controllerFuture)
        super.onCleared()
    }
}
