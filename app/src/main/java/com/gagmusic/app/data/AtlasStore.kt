package com.gagmusic.app.data

import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Titles heard at least to their half since Atlas Nova exists. */
object AtlasStore {
    private val state = MutableStateFlow<Set<String>>(emptySet())
    val half = state.asStateFlow()

    private fun prefs(context: Context) = context.getSharedPreferences("gagmusic_atlas", Context.MODE_PRIVATE)

    /** The first call dates Atlas: listens older than this count as explored. */
    fun since(context: Context): Long {
        val prefs = prefs(context)
        state.value = prefs.getStringSet("half", emptySet()).orEmpty().toSet()
        val saved = prefs.getLong("since", 0L)
        if (saved > 0) return saved
        val now = System.currentTimeMillis()
        prefs.edit().putLong("since", now).apply()
        return now
    }

    fun markHalf(context: Context, id: String) {
        if (id in state.value) return
        since(context)
        if (id in state.value) return
        state.value = state.value + id
        prefs(context).edit().putStringSet("half", state.value).apply()
    }
}

/** Genre of each file as Android reads it, keyed by track id. Files without one are absent. */
fun readGenres(context: Context): Map<String, String> {
    val result = mutableMapOf<String, String>()
    val resolver = context.contentResolver
    runCatching {
        val genres = MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI
        resolver.query(genres, arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME), null, null, null)?.use { g ->
            while (g.moveToNext()) {
                val name = g.getString(1)?.trim().orEmpty()
                if (name.isEmpty()) continue
                val members = MediaStore.Audio.Genres.Members.getContentUri("external", g.getLong(0))
                resolver.query(members, arrayOf(MediaStore.Audio.Genres.Members.AUDIO_ID), null, null, null)?.use { m ->
                    while (m.moveToNext()) {
                        val id = android.content.ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, m.getLong(0))
                        result[id.toString()] = name
                    }
                }
            }
        }
    }
    return result
}
