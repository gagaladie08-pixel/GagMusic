package com.gagmusic.app.ambient

import com.gagmusic.app.data.SavedLyrics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The piece of playback the night screen is allowed to know.
 *
 * The wake screen is a separate task from the player: it cannot receive a MediaController
 * callback without starting the session service, which Android 15 and 16 refuse while the
 * application is in the background. So the service publishes here, in the same process, and the
 * screen only reads. Nothing is duplicated: this is the *current* value of the player, replaced
 * on every position tick, never a queue and never an extrapolation.
 */
data class AmbientNow(
    val trackId: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artwork: String? = null,
    val durationMs: Long = 0,
    val positionMs: Long = 0,
    val playing: Boolean = false,
    /** Published once per track change so the screen does not re-read the database per tick. */
    val lyrics: SavedLyrics? = null,
    val fix: String = "",
) {
    val valid: Boolean get() = trackId.isNotBlank()
}

object AmbientSession {
    private val _now = MutableStateFlow(AmbientNow())
    val now = _now.asStateFlow()

    fun publish(value: AmbientNow) {
        val previous = _now.value
        // Lyrics are attached to a track, not to a position: keeping the old text on a new track
        // would show the previous song's words over the new one, which is the worst possible bug.
        _now.value = if (previous.trackId == value.trackId) value.copy(lyrics = previous.lyrics ?: value.lyrics)
        else value.copy(lyrics = value.lyrics)
    }

    fun withLyrics(trackId: String, lyrics: SavedLyrics?) {
        val current = _now.value
        if (current.trackId == trackId) _now.value = current.copy(lyrics = lyrics)
    }

    fun clear() { _now.value = AmbientNow() }
}
