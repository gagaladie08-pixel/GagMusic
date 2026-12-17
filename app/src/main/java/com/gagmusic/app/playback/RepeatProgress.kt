package com.gagmusic.app.playback

import android.content.SharedPreferences

/**
 * "Repeat N times" has a countdown, and until now only the service could see it.
 *
 * The queue sheet needs it to write "3/7" on the playing row, the user asked to know
 * where the count stands. It is persisted instead of passed around: the service writes
 * it, the UI reads it, and both survive a process restart without new plumbing.
 */
object RepeatProgress {
    /** Key written by the service after every replay decision (empty string = no budget). */
    const val KEY = "repeat_progress"

    /** `current/total` for the track [trackId], or null when no budget is running for it. */
    fun label(preferences: SharedPreferences, trackId: String?): String? {
        if (trackId.isNullOrBlank()) return null
        val stored = preferences.getString(KEY, null) ?: return null
        // Format: id|current|total, so a track id containing anything but '|' is safe.
        val parts = stored.split('|')
        if (parts.size != 3 || parts[0] != trackId) return null
        val current = parts[1].toIntOrNull() ?: return null
        val total = parts[2].toIntOrNull() ?: return null
        if (total < 2 || current !in 1..total) return null
        return "$current/$total"
    }

    fun write(preferences: SharedPreferences, trackId: String?, current: Int, total: Int) {
        if (trackId == null || total < 2) preferences.edit().remove(KEY).apply()
        else preferences.edit().putString(KEY, "$trackId|$current|$total").apply()
    }
}
