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

    fun playlists(): Map<String, Set<Long>> = preferences.all.filterKeys { it.startsWith(PLAYLIST) }
        .map { (key, value) -> key.removePrefix(PLAYLIST) to (value as? Set<*>).orEmpty().mapNotNull { (it as? String)?.toLongOrNull() }.toSet() }
        .sortedBy { it.first }.toMap()

    fun addToPlaylist(name: String, ids: Collection<Long>) {
        val next = playlists()[name].orEmpty() + ids
        preferences.edit().putStringSet(PLAYLIST + name, next.map(Long::toString).toSet()).apply()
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
        private const val PLAYLIST = "playlist_"
        fun uri(id: Long): Uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
    }
}

/** The clips' names as read from their files, or as corrected by the user. */
class ClipNames(private val context: Context) {
    private val corrections = context.getSharedPreferences("gagtube_names", Context.MODE_PRIVATE)

    // Names already read, so that opening GagTube does not read everything again.
    private val cache = context.getSharedPreferences("gagtube_read_v$RULES", Context.MODE_PRIVATE)

    fun correct(id: Long, info: ClipInfo) {
        corrections.edit().putString(id.toString(), listOf(info.artist, info.title, info.version).joinToString(SEPARATOR)).apply()
        // A new artist may settle the doubtful ones: they are read again.
        val doubtful = cache.all.filterValues { (it as? String)?.endsWith("${SEPARATOR}true") == true }.keys
        cache.edit().also { editor -> (doubtful + id.toString()).forEach(editor::remove) }.apply()
    }

    private fun corrected(id: Long): ClipInfo? {
        val parts = corrections.getString(id.toString(), null)?.split(SEPARATOR)
        return if (parts?.size == 3) ClipInfo(parts[0], parts[1], parts[2]) else null
    }

    private fun cached(video: Video): ClipInfo? {
        val parts = cache.getString(video.id.toString(), null)?.split(SEPARATOR)
        // A renamed file is read again.
        return if (parts?.size == 5 && parts[0] == video.name) ClipInfo(parts[1], parts[2], parts[3], parts[4] == "true") else null
    }

    /** [checkActive] throws when the screen no longer needs the result. */
    fun read(videos: List<Video>, tracks: List<Track>, checkActive: () -> Unit = {}): Map<Long, ClipInfo> {
        val done = HashMap<Long, ClipInfo>()
        videos.forEach { video -> (corrected(video.id) ?: cached(video))?.let { done[video.id] = it } }
        val missing = videos.filterNot { it.id in done }

        val index = ArtistIndex()
        // The user's own writing comes first, then corrections, then the built-in list.
        tracks.forEach { index.add(it.artist) }
        videos.forEach { video -> corrected(video.id)?.let { index.add(it.artist) } }
        // Names that stay whole although they hold a separator, and names that justify a cut.
        val whole = ArtistCredits.protectedNames().mapTo(HashSet()) { ClipRules.normalize(it) }.apply { remove("") }
        val known = HashSet<String>()
        runCatching {
            context.assets.open("artists.tsv").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val name = line.substringBefore('\t')
                    val aliases = line.substringAfter('\t', "").split('|')
                    index.add(name, aliases)
                    (aliases + name).forEach { known += ClipRules.normalize(it) }
                    whole += ClipRules.normalize(name)
                }
            }
        }
        // A tag such as "A/B" in the music library is two artists, not one known name.
        tracks.forEach { track -> ClipCredits.split(track.artist, whole) { false }.split(", ").forEach { known += ClipRules.normalize(it) } }
        known.remove("")
        fun cut(info: ClipInfo) = info.copy(artist = ClipCredits.split(info.artist, whole) { it in known })
        if (missing.isEmpty()) return done.mapValues { cut(it.value) }
        checkActive()
        ClipParser.repeatedArtists(videos.map { it.name }, index).forEach { index.add(it) }
        val songs = tracks.map { it.artist to it.title }.groupBy { ClipRules.normalize(it.second) }
        val editor = cache.edit()
        missing.forEach { video ->
            checkActive()
            val info = ClipParser.parse(video.name, index, songs)
            done[video.id] = info
            editor.putString(video.id.toString(), listOf(video.name, info.artist, info.title, info.version, info.review.toString()).joinToString(SEPARATOR))
        }
        editor.apply()
        return done.mapValues { cut(it.value) }
    }

    private companion object {
        const val SEPARATOR = "\u001F"
        /** Raise when the reading rules change, to read every name again. */
        const val RULES = 2
    }
}
