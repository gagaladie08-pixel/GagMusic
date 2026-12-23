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
        fun uri(id: Long): Uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
    }
}
