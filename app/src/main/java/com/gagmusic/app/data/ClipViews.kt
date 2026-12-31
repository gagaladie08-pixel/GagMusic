package com.gagmusic.app.data

import android.content.Context

/** When each clip was watched. Listening to the song in the music library does not count here. */
class ClipViews(context: Context) {
    private val preferences = context.getSharedPreferences("gagtube_views", Context.MODE_PRIVATE)

    fun add(id: Long, at: Long) {
        val times = (times(preferences.getString(id.toString(), null)) + at).takeLast(KEPT)
        preferences.edit().putString(id.toString(), times.joinToString(",")).apply()
    }

    fun all(): Map<Long, List<Long>> = preferences.all.mapNotNull { (key, value) ->
        (key.toLongOrNull() ?: return@mapNotNull null) to times(value as? String)
    }.toMap()

    private fun times(value: String?): List<Long> = value?.split(',')?.mapNotNull(String::toLongOrNull).orEmpty()

    private companion object { const val KEPT = 2000 }
}
