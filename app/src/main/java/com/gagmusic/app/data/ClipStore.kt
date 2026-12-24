package com.gagmusic.app.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File

/** Reads the phone's videos and remembers the user's "clip" / "not a clip" answers. No file is touched. */
class ClipStore(private val context: Context) {
    private val preferences = context.getSharedPreferences("gagtube", Context.MODE_PRIVATE)

    fun choices(): Map<Long, Boolean> =
        preferences.all.mapNotNull { (key, value) -> (key.toLongOrNull() ?: return@mapNotNull null) to (value as? Boolean ?: return@mapNotNull null) }.toMap()

    fun choose(id: Long, isClip: Boolean) = preferences.edit().putBoolean(id.toString(), isClip).apply()

    fun favorites(): Set<Long> = preferences.getStringSet(FAVORITES, emptySet()).orEmpty().mapNotNull(String::toLongOrNull).toSet()

    fun setFavorite(ids: Collection<Long>, favorite: Boolean) {
        val next = if (favorite) favorites() + ids else favorites() - ids.toSet()
        preferences.edit().putStringSet(FAVORITES, next.map(Long::toString).toSet()).apply()
    }

    fun videos(): List<Video> {
        @Suppress("DEPRECATION")
        val folderColumn = if (Build.VERSION.SDK_INT >= 29) MediaStore.Video.Media.RELATIVE_PATH else MediaStore.Video.Media.DATA
        val columns = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, folderColumn, MediaStore.Video.Media.DURATION)
        val found = ArrayList<Video>()
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, columns, null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val path = cursor.getString(2).orEmpty()
                found += Video(
                    id = cursor.getLong(0),
                    name = cursor.getString(1).orEmpty(),
                    folder = if (Build.VERSION.SDK_INT >= 29) path.trimEnd('/') else File(path).parent.orEmpty(),
                    durationMs = cursor.getLong(3),
                )
            }
        }
        return found
    }

    companion object {
        private const val FAVORITES = "favorites"
        fun uri(id: Long): Uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
    }
}

/** The clips' names as read from their files, or as corrected by the user. */
class ClipNames(private val context: Context) {
    private val corrections = context.getSharedPreferences("gagtube_names", Context.MODE_PRIVATE)

    fun correct(id: Long, info: ClipInfo) =
        corrections.edit().putString(id.toString(), listOf(info.artist, info.title, info.version).joinToString(SEPARATOR)).apply()

    fun read(videos: List<Video>, tracks: List<Track>): Map<Long, ClipInfo> {
        val index = ArtistIndex()
        // The user's own writing comes first, then corrections, then the built-in list.
        tracks.forEach { index.add(it.artist) }
        val saved = videos.mapNotNull { video ->
            val parts = corrections.getString(video.id.toString(), null)?.split(SEPARATOR)
            if (parts?.size == 3) video.id to ClipInfo(parts[0], parts[1], parts[2]) else null
        }.toMap()
        saved.values.forEach { index.add(it.artist) }
        runCatching {
            context.assets.open("artists.tsv").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val name = line.substringBefore('\t')
                    index.add(name, line.substringAfter('\t', "").split('|'))
                }
            }
        }
        ClipParser.repeatedArtists(videos.map { it.name }, index).forEach { index.add(it) }
        val songs = tracks.map { it.artist to it.title }.groupBy { ClipRules.normalize(it.second) }
        return videos.associate { it.id to (saved[it.id] ?: ClipParser.parse(it.name, index, songs)) }
    }

    private companion object { const val SEPARATOR = "\u001F" }
}
