package com.gagmusic.app.playback

import android.content.Context
import com.gagmusic.app.data.ArtistCredit
import com.gagmusic.app.data.Track

/** Choices made from the player, kept on the phone. The audio files are never touched. */
class PlayerPrefs(context: Context) {
    private companion object {
        /** Read along with the timings, so lyrics on screen redraw on a change even while paused. */
        val revision = androidx.compose.runtime.mutableIntStateOf(0)
    }

    private val store = context.getSharedPreferences("gagmusic_player", 0)

    /** Positive: lyrics come later than their own timing. Negative: earlier. */
    fun delay(id: String): Long { revision.intValue; return store.getLong("delay:$id", 0L) }
    fun setDelay(id: String, value: Long) {
        store.edit().apply { if (value == 0L) remove("delay:$id") else putLong("delay:$id", value) }.apply()
        revision.intValue++
    }

    /** Line and pace corrections, as encoded by LyricFix. */
    fun fix(id: String): String { revision.intValue; return store.getString("fix:$id", "").orEmpty() }
    fun setFix(id: String, value: String) {
        store.edit().apply { if (value.isEmpty()) remove("fix:$id") else putString("fix:$id", value) }.apply()
        revision.intValue++
    }

    /** 0 = off, -1 = end of the current track, otherwise the wall-clock time to pause at. */
    var sleepUntil: Long
        get() = store.getLong("sleep", 0L)
        set(value) { store.edit().putLong("sleep", value).apply() }

    /** Lyrics in a small window when leaving the player. Off until asked for. */
    var floatingLyrics: Boolean
        get() = store.getBoolean("floating_lyrics", false)
        set(value) { store.edit().putBoolean("floating_lyrics", value).apply() }

    /** -1 = equalizer off. */
    var equalizer: Int
        get() = store.getInt("eq", -1)
        set(value) { store.edit().putInt("eq", value).apply() }

    /** Preset names of this phone, filled by the player service. */
    var equalizerNames: List<String>
        get() = store.getString("eq_names", "").orEmpty().lines().filter { it.isNotEmpty() }
        set(value) { store.edit().putString("eq_names", value.joinToString("\n")).apply() }

    /** Empty values give the file's own names back. */
    fun rename(id: String, title: String, artist: String) {
        store.edit().putString("title:$id", title.trim()).putString("artist:$id", artist.trim()).apply()
    }

    fun renamed(track: Track): Track {
        val title = store.getString("title:${track.id}", null).orEmpty()
        val artist = store.getString("artist:${track.id}", null).orEmpty()
        if (title.isEmpty() && artist.isEmpty()) return track
        return track.copy(title = title.ifEmpty { track.title }, artist = artist.ifEmpty { track.artist },
            credits = if (artist.isEmpty() || artist == track.artist) track.credits else listOf(ArtistCredit(artist, "")))
    }
}
