package com.gagmusic.app.enrichment

import com.gagmusic.app.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface ArtistLookup {
    suspend fun resolve(request: ArtistRequest, biography: Boolean, portrait: Boolean): ArtistResult
}
data class ArtistRequest(val id: String, val name: String, val mbid: String = "", val context: ArtistLocalContext? = null)
data class ArtistResult(val biography: Biography? = null, val portrait: ImageCandidate? = null,
                        val proposals: List<ImageCandidate> = emptyList(), val note: String = "", val identityVerified: Boolean = false, val verifiedMbid: String = "")
data class ArtistAutomation(val biography: Boolean = true, val portrait: Boolean = true)
data class ArtistPlayback(val trackId: String, val artists: List<ArtistRequest>, val playing: Boolean)
/** Where the library run stands: how many done, how many remain, and why it stopped. */
data class LibraryQueueState(val done: Int = 0, val total: Int = 0, val skipped: Int = 0, val current: String = "",
                             val running: Boolean = false, val paused: Boolean = false, val finished: Boolean = false, val lastNote: String = "")
/** A source that said "not now": a quota, a limit, a suspension. Retrying at once would be rude. */
private fun Throwable.asksToWait(): Boolean =
    this is RemoteFailure && Regex("(?i)suspendu|limite|quota|trop de requêtes|429").containsMatchIn(message.orEmpty())

data class AutoArtistState(val loading: Boolean = false, val note: String = "", val proposals: List<PreparedPhoto> = emptyList(), val verifiedMbid: String = "")

/** Current listening only; bounded session cache, debounce, cancellation and transactional manual priority. */
class AutomaticArtists(private val scope: CoroutineScope, private val lookup: ArtistLookup,
                       private val prepare: suspend (List<ImageCandidate>) -> List<PreparedPhoto>,
                       private val saveImage: suspend (ImageCandidate) -> String,
                       private val discardImage: suspend (String) -> Unit,
                       private val persist: suspend (String, ArtistRequest, ArtistNote) -> Boolean,
                       private val now: () -> Long = System::currentTimeMillis,
                       private val discoverPortraits: suspend (ArtistRequest, String) -> PortraitBatch? = { _, _ -> null }) {
    private data class CacheKey(val request: ArtistRequest, val bio: Boolean, val photo: Boolean)
    private val cache = linkedMapOf<CacheKey, Long>()
    private val _state = MutableStateFlow<Map<String, AutoArtistState>>(emptyMap())
    val state = _state.asStateFlow()
    private var current = ""
    private var job: Job? = null
    private var generation = 0

    // Share attempts across tracks only when their own native/chosen MBID proves the identity.
    // Otherwise the current file's context remains part of the key; fields expire independently.
    private fun cacheRequest(request: ArtistRequest): ArtistRequest = if (validMusicId(request.mbid)) request.copy(context = null) else request
    private fun rememberAttempt(wanted: CacheKey, duration: Long) {
        val request = cacheRequest(wanted.request)
        if (wanted.bio) cache[CacheKey(request, true, false)] = now() + duration
        if (wanted.photo) cache[CacheKey(request, false, true)] = now() + duration
    }

    fun onPlayback(playback: ArtistPlayback?, settings: ArtistAutomation, notes: Map<String, ArtistNote>, ready: Boolean) {
        val key = playback?.takeIf { it.playing }?.let { "${it.trackId}|${it.artists}|$settings" }.orEmpty()
        if (key != current) { generation++; job?.cancel(); job = null; current = key; _state.value = _state.value.mapValues { it.value.copy(loading = false) } }
        if (key.isEmpty() || !ready || (!settings.biography && !settings.portrait) || job?.isActive == true) return
        val needed = playback!!.artists.distinctBy { it.id }.take(16).mapNotNull { request ->
            val saved = notes[request.id] ?: ArtistNote()
            val identity = cacheRequest(request)
            val bio = settings.biography && !saved.biographyLocked && saved.biography.isBlank() && (cache[CacheKey(identity, true, false)] ?: 0) <= now()
            val photo = settings.portrait && !saved.portraitLocked && saved.portrait == null && (cache[CacheKey(identity, false, true)] ?: 0) <= now()
            CacheKey(request, bio, photo).takeIf { bio || photo }
        }
        if (needed.isEmpty()) return
        val token = ++generation
        job = scope.launch {
            delay(750)
            for (wanted in needed) {
                if (token != generation) break
                val request = wanted.request
                publish(request.id, AutoArtistState(loading = true, note = "Recherche automatique : identité, biographie FR et portrait admissible…"))
                var pendingImage: String? = null
                try {
                    withTimeout(45_000) {
                        val result = lookup.resolve(request, wanted.bio, wanted.photo)
                        ensureActive()
                        if (!result.identityVerified || token != generation) {
                            publish(request.id, AutoArtistState(note = result.note.ifBlank { "Identité ambiguë : aucun contenu attribué automatiquement." }))
                            rememberAttempt(wanted, 600_000)
                            return@withTimeout
                        }
                        var prepared = emptyList<PreparedPhoto>()
                        var selected: ImageCandidate? = null
                        var photoNotice = ""
                        var photoFailed = false
                        if (wanted.photo) try {
                            val images = listOfNotNull(result.portrait).ifEmpty { result.proposals }
                            prepared = if (images.isNotEmpty()) prepare(images) else emptyList()
                            ensureActive()
                            selected = result.portrait?.takeIf { candidate -> prepared.any { it.image.id == candidate.id } && automaticPortraitAllowed(candidate, candidate.title) }
                            if (selected != null) pendingImage = saveImage(selected)
                            else if (validMusicId(result.verifiedMbid)) {
                                val batch = discoverPortraits(request, result.verifiedMbid)
                                if (batch != null) {
                                    prepared = batch.photos
                                    val failures = batch.reports.filter { it.status == PortraitStatus.FAILED }
                                    photoFailed = failures.isNotEmpty()
                                    photoNotice = failures.joinToString("") { "\n${it.source.label} : ${it.detail}" }
                                }
                            }
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (error: Exception) { photoFailed = true; photoNotice = "\nPortrait : ${error.publicMessage()}" }
                        ensureActive()
                        if (token != generation) return@withTimeout
                        val bio = result.biography?.takeIf { wanted.bio && it.language == "fr" }
                        val note = ArtistNote(bio?.text.orEmpty(), bio?.credit?.text().orEmpty(), pendingImage,
                            selected?.let { it.credit.text() + "\n" + it.date + "\nPortrait lié à l’identité vérifiée ; copie JPEG d’affichage GagMusic." }.orEmpty())
                        withContext(NonCancellable) {
                            if (token == generation) {
                                val imageUsed = if (note.biography.isNotBlank() || note.portrait != null) persist(playback.trackId, request, note) else false
                                if (imageUsed) pendingImage = null
                            }
                        }
                        if (token == generation) publish(request.id, AutoArtistState(note = result.note + photoNotice, proposals = prepared, verifiedMbid = result.verifiedMbid))
                        rememberAttempt(wanted, if (photoFailed) 120_000 else 600_000)
                    }
                } catch (_: TimeoutCancellationException) {
                    if (token == generation) publish(request.id, AutoArtistState(note = "Recherche automatique bornée interrompue. Les choix locaux restent disponibles ; les recherches manuelles restent accessibles."))
                    rememberAttempt(wanted, 120_000)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) {
                    if (token == generation) publish(request.id, AutoArtistState(note = error.publicMessage()))
                    rememberAttempt(wanted, 120_000)
                } finally {
                    pendingImage?.let { image -> withContext(NonCancellable) { discardImage(image) } }
                }
                while (cache.size > 32) cache.remove(cache.keys.first())
            }
        }
    }
    private fun publish(id: String, state: AutoArtistState) {
        val copy = _state.value.toMutableMap().apply { remove(id); put(id, state) }
        while (copy.size > 8) copy.remove(copy.keys.first())
        _state.value = copy
    }
    fun stop() { generation++; job?.cancel(); job = null; current = "" }

    // ------------------------------------------------------------------------------------
    // The whole library, not just the track being played.
    //
    // The reading above answers "who is this, right now". This one answers "cover the library",
    // and it only runs when asked: it works through the artists from the one with the most
    // titles down, keeps going while the app is in front, and stops at the first request that
    // fails rather than hammering a source that just refused. A source that answered "come back
    // later" pauses the run; the run does not lose its place.
    // ------------------------------------------------------------------------------------

    data class Mission(val artists: List<ArtistRequest>, val biography: Boolean, val portrait: Boolean)

    private val _queue = MutableStateFlow<LibraryQueueState?>(null)
    val queue: StateFlow<LibraryQueueState?> = _queue.asStateFlow()
    private var queueJob: Job? = null

    /**
     * Artists to work on, the one with the most titles first.
     *
     * A request appears once, and only when something is actually missing and not locked by
     * hand: an artist whose portrait you chose is never a target, and an artist whose biography
     * you wrote keeps it. An artist with nothing missing is not even asked about.
     */
    fun plan(ranked: List<Pair<ArtistRequest, ArtistNote>>, biography: Boolean, portrait: Boolean): List<ArtistRequest> =
        ranked.filter { (_, note) ->
            (biography && !note.biographyLocked && note.biography.isBlank()) ||
                (portrait && !note.portraitLocked && note.portrait == null)
        }.distinctBy { it.first.id }.map { it.first }

    /**
     * Works through the library, largest artist first.
     *
     * It only runs when asked, it yields between two artists so the interface stays usable, and
     * it never spends a second request on an artist whose tags did not prove who they are. When
     * a source answers "come back later", the run stops there instead of burning requests: the
     * position is kept and the next press resumes from the same artist.
     */
    fun start(missions: List<Mission>) {
        if (queueJob?.isActive == true) return
        val steps = missions.flatMap { mission -> mission.artists.map { mission to it } }
        if (steps.isEmpty()) { _queue.value = LibraryQueueState(total = 0, finished = true); return }
        _queue.value = LibraryQueueState(total = steps.size, current = steps.first().second.name, running = true)
        queueJob = scope.launch {
            var done = 0
            for ((mission, request) in steps) {
                if (!isActive) break
                try {
                    withTimeout(60_000) {
                        val result = lookup.resolve(request, mission.biography, mission.portrait)
                        if (!result.identityVerified) {
                            _queue.value = _queue.value?.copy(skipped = (_queue.value?.skipped ?: 0) + 1,
                                lastNote = result.note.takeIf { it.isNotBlank() } ?: "Identité ambiguë ; artiste sauté.")
                            return@withTimeout
                        }
                        var portrait: String? = null
                        val photo = result.portrait?.takeIf { automaticPortraitAllowed(it, it.title) }
                        if (mission.portrait && photo != null) portrait = saveImage(photo)
                        val bio = result.biography?.takeIf { mission.biography && it.language == "fr" }
                        if (bio != null || portrait != null) {
                            // Same shape as a choice made by hand: the copy is written first, so
                            // the merge below sees a portrait field that is still free.
                            persist("", request, ArtistNote(bio?.text.orEmpty(), bio?.credit?.text().orEmpty(), portrait,
                                photo?.let { it.credit.text() + "\n" + it.date + "\nPortrait lié à l’identité vérifiée ; copie JPEG d’affichage GagMusic." }.orEmpty()))
                        }
                        _queue.value = _queue.value?.copy(lastNote = result.note)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: TimeoutCancellationException) {
                    _queue.value = _queue.value?.copy(lastNote = "Délai dépassé ; artiste sauté.")
                } catch (error: Exception) {
                    if (error.asksToWait()) {
                        _queue.value = _queue.value?.copy(running = false, paused = true,
                            lastNote = "La source demande une pause. La position est conservée : relancez plus tard.")
                        break
                    }
                    _queue.value = _queue.value?.copy(lastNote = error.publicMessage())
                }
                done++
                _queue.value = _queue.value?.copy(done = done, current = steps.getOrNull(done)?.second?.name.orEmpty(),
                    running = done < steps.size, finished = done >= steps.size)
                yield()
            }
            if (_queue.value?.paused != true && _queue.value?.finished != true) _queue.value = _queue.value?.copy(running = false)
        }
    }

    fun cancelQueue() { queueJob?.cancel(); queueJob = null; _queue.value = _queue.value?.copy(running = false, paused = false) }
}
