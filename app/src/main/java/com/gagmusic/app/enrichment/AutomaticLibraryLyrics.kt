package com.gagmusic.app.enrichment

import com.gagmusic.app.data.AutomaticLyricRecord
import com.gagmusic.app.data.LocalData
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.lyricIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Sequential, connectivity-triggered library backfill. It is deliberately independent of playback. */
class AutomaticLibraryLyrics(
    private val scope: CoroutineScope,
    private val lookup: LyricLookup,
    private val persist: suspend (String, AutomaticLyricRecord) -> Boolean,
    private val currentData: () -> LocalData,
) {
    private val _state = MutableStateFlow(LibraryLyricsState())
    val state = _state.asStateFlow()
    private var job: Job? = null
    private var generation = 0
    private var priorityTrackId: String? = null
    private val attempted = mutableMapOf<String, String>()

    fun networkLost() { attempted.clear(); cancel() }

    fun start(tracks: List<Track>, currentTrackId: String?, enabled: Boolean) {
        if (!enabled || tracks.isEmpty()) { cancel(); return }
        val local = currentData()
        val ordered = AutomaticSearchPlan.lyrics(tracks, currentTrackId, local.hidden, local.lyrics, local.automaticLyrics)
            .filter { attempted[it.id] != it.lyricIdentity() }
        if (ordered.isEmpty()) { _state.value = LibraryLyricsState(done = 0, total = 0, finished = true); return }
        if (job?.isActive == true && currentTrackId == priorityTrackId) return
        if (job?.isActive == true) job?.cancel()
        priorityTrackId = currentTrackId
        val token = ++generation
        job = scope.launch {
            var done = 0
            var last = ""
            _state.value = LibraryLyricsState(total = ordered.size, running = true)
            try {
                for (track in ordered) {
                    if (token != generation) break
                    // Re-read local choices before every request: edits made while this queue runs win.
                    val fresh = currentData()
                    if (!fresh.lyrics[track.id]?.original.isNullOrBlank() || fresh.hidden.contains(track.id) ||
                        fresh.automaticLyrics[track.id]?.forTrack(track) != null) {
                        done++
                        _state.value = LibraryLyricsState(done, ordered.size, running = true, current = track.title)
                        continue
                    }
                    if (!LyricMatch.queryAllowed(MusicQuery(track.title, track.artist, track.album, track.durationMs))) {
                        attempted[track.id] = track.lyricIdentity()
                        done++
                        continue
                    }
                    _state.value = LibraryLyricsState(done, ordered.size, running = true, current = track.title)
                    try {
                        delay(500)
                        val query = MusicQuery(track.title, track.artist, track.album, track.durationMs)
                        val providers = lookup.availableLyricProviders().distinct()
                            .filter { it in setOf(Provider.LRCRED, Provider.LRCLIB, Provider.LIRIQO) }.take(3)
                        var best: LyricCandidate? = null
                        for (provider in providers) {
                            if (token != generation) break
                            val found = lookup.lyrics(provider, query).filter { LyricMatch.accepts(query, it) }
                            val candidate = found.maxByOrNull { LyricMatch.quality(it) }
                            if (candidate != null && (best == null || LyricMatch.quality(candidate) > LyricMatch.quality(best!!))) best = candidate
                        }
                        val loaded = best?.let { lookup.loadLyrics(it) }
                        if (loaded != null && loaded.text.isNotBlank() && LyricMatch.accepts(query, loaded)) {
                            val latest = currentData()
                            if (latest.lyrics[track.id]?.original.isNullOrBlank() && track.id !in latest.hidden) {
                                persist(track.id, AutomaticLyricRecord(query.lyricIdentity(), loaded.asSavedLyrics()))
                            }
                        }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { last = error.publicMessage() }
                    attempted[track.id] = track.lyricIdentity()
                    done++
                    _state.value = LibraryLyricsState(done, ordered.size, running = true, current = track.title, lastNote = last)
                }
                if (token == generation) _state.value = LibraryLyricsState(done, ordered.size, finished = true, lastNote = last)
            } catch (cancelled: CancellationException) { throw cancelled }
        }
    }

    fun cancel() {
        generation++
        job?.cancel()
        job = null
        if (_state.value.running) _state.value = _state.value.copy(running = false, paused = true)
    }
}

data class LibraryLyricsState(val done: Int = 0, val total: Int = 0, val running: Boolean = false,
                              val current: String = "", val paused: Boolean = false,
                              val finished: Boolean = false, val lastNote: String = "")
