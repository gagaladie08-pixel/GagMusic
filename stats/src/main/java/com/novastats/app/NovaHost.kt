package com.novastats.app

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What the application that embeds Stats tells it. Embedded (inside GagMusic), Stats no longer detects anything:
 * the host is the only player, records each listen through [HostRecorder] and says what is playing right now.
 */
object NovaHost {
    @Volatile var embedded: Boolean = false

    val brandName: String get() = if (embedded) "GAGSTATS" else "NOVASTATS"

    data class NowPlaying(
        val title: String, val artist: String, val album: String, val artworkUrl: String?,
        val playing: Boolean, val positionMs: Long, val durationMs: Long,
    )

    /** The track loaded in the host's player, or null when there is none. */
    val nowPlaying = MutableStateFlow<NowPlaying?>(null)
}
