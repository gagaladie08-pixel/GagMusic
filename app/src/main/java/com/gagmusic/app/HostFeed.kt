package com.gagmusic.app

import com.gagmusic.app.enrichment.resolveLyrics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The song on the host's player, with what its guests need to show it. */
data class HostSong(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val artwork: String?,
    val lyrics: String,
    val timing: String,
    val playing: Boolean,
) {
    /** Same song with the same lyrics: only play or pause may differ. */
    fun sameTrack(other: HostSong) = copy(playing = other.playing) == other
}

/** The host's player as the party sees it. It changes with the song, its lyrics and play or pause, not with the position. */
fun hostSongs(vm: MainViewModel): Flow<HostSong?> = combine(
    vm.playback.map { it.currentId to it.playing }.distinctUntilChanged(),
    vm.repository.trackById,
    vm.repository.data,
    vm.automaticLyrics.state,
) { (id, playing), tracks, data, automatic ->
    val track = id?.let { tracks[it] } ?: return@combine null
    val lyrics = resolveLyrics(track.id, data.lyrics[track.id], automatic, data.automaticLyrics[track.id]?.forTrack(track))
    HostSong(track.id, track.title, track.artist, track.durationMs, track.artwork, lyrics.original, lyrics.originalTiming, playing)
}.distinctUntilChanged()
