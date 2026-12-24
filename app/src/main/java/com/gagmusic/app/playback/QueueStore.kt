package com.gagmusic.app.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import org.json.JSONArray
import org.json.JSONObject

/** Keeps the queue across app closes, updates and reboots. */
class QueueStore(context: Context) {
    // Two files: the position changes often and must not rewrite the whole list.
    private val list = context.getSharedPreferences("gagmusic_queue", 0)
    private val place = context.getSharedPreferences("gagmusic_queue_place", 0)

    /** Track ids as they were before shuffle, or null when the queue is not shuffled. */
    var original: List<String>?
        get() = list.getString("original", null)?.let { text -> JSONArray(text).let { a -> List(a.length()) { a.getString(it) } } }
        set(value) { list.edit().putString("original", value?.let { JSONArray(it).toString() }).apply() }

    fun ids(): Set<String> = runCatching {
        val array = JSONArray(list.getString("items", "[]"))
        List(array.length()) { array.getJSONObject(it).getString("id") }.toSet()
    }.getOrDefault(emptySet())

    fun saveItems(player: Player) {
        val items = JSONArray()
        for (i in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(i)
            val m = item.mediaMetadata
            items.put(JSONObject().put("id", item.mediaId).put("title", m.title?.toString()).put("artist", m.artist?.toString())
                .put("album", m.albumTitle?.toString()).put("art", m.artworkUri?.toString())
                .put("duration", m.extras?.getLong("duration_ms") ?: 0L).put("source", m.extras?.getString(SOURCE)))
        }
        list.edit().putString("items", items.toString()).apply()
        savePlace(player)
    }

    fun savePlace(player: Player) {
        if (player.mediaItemCount == 0) return
        place.edit().putInt("index", player.currentMediaItemIndex).putLong("position", player.currentPosition.coerceAtLeast(0)).apply()
    }

    /** Puts the saved queue back, paused, on the same track and second. */
    fun restore(player: Player) {
        val items = runCatching {
            val array = JSONArray(list.getString("items", "[]"))
            List(array.length()) { i ->
                val o = array.getJSONObject(i)
                fun text(key: String) = if (o.has(key)) o.getString(key) else null
                val extras = Bundle().apply { putLong("duration_ms", o.optLong("duration")); text("source")?.let { putString(SOURCE, it) } }
                MediaItem.Builder().setMediaId(o.getString("id")).setUri(o.getString("id")).setMediaMetadata(
                    MediaMetadata.Builder().setTitle(text("title")).setArtist(text("artist")).setAlbumTitle(text("album"))
                        .setArtworkUri(text("art")?.let(Uri::parse)).setExtras(extras).build()).build()
            }
        }.getOrDefault(emptyList())
        if (items.isEmpty()) return
        player.setMediaItems(items, place.getInt("index", 0).coerceIn(0, items.lastIndex), place.getLong("position", 0))
        player.prepare()
    }

    private companion object { const val SOURCE = "source_playlist" }
}
