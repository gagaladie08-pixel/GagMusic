package com.gagmusic.app.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Persisted view of the MediaStore scan plus the per-file tag revision.
 *
 * The point is not to cache forever: Android can change a file behind our back, so
 * a stored row is only trusted while its revision (`size:date_modified`) still matches
 * what MediaStore reports. That revision is also what lets [diffIndex] skip re-reading
 * tags for unchanged files — the expensive part of a scan is opening every audio file.
 */
data class IndexedTrack(val track: Track, val revision: String)

/** What changed between two scans. Only [added] and [changed] need their tags re-read. */
data class IndexDiff(
    val added: List<String> = emptyList(),
    val changed: List<String> = emptyList(),
    val removed: List<String> = emptyList(),
    val unchanged: Int = 0,
) {
    val needsTagRead: Set<String> get() = (added + changed).toSet()
    val isNoop: Boolean get() = added.isEmpty() && changed.isEmpty() && removed.isEmpty()
}

/**
 * Compares the new scan with the persisted index.
 * [revisions] maps a track id to its current `size:date_modified`; [previous] holds the
 * rows that were stored on the last run.
 */
fun diffIndex(revisions: Map<String, String>, previous: Map<String, String>): IndexDiff {
    val added = ArrayList<String>()
    val changed = ArrayList<String>()
    var unchanged = 0
    for ((id, revision) in revisions) {
        val old = previous[id]
        when {
            old == null -> added += id
            old != revision -> changed += id
            else -> unchanged++
        }
    }
    val removed = previous.keys.filter { it !in revisions }
    return IndexDiff(added.sorted(), changed.sorted(), removed.sorted(), unchanged)
}

/**
 * JSON (de)serialisation of the index. One object per row keeps the file readable and
 * lets a future schema bump drop unknown keys instead of failing the whole load.
 */
object TrackIndexCodec {
    private const val VERSION = 1

    fun encode(rows: Map<String, IndexedTrack>): String {
        val array = JSONArray()
        rows.values.forEach { row ->
            val t = row.track
            array.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("album", t.album)
                    .put("albumId", t.albumId)
                    .put("albumArtist", t.albumArtist)
                    .put("durationMs", t.durationMs)
                    .put("dateAdded", t.dateAdded)
                    .put("year", t.year)
                    .put("number", t.number)
                    .put("fileName", t.fileName)
                    .put("size", t.size)
                    .put("mimeType", t.mimeType)
                    .put("revision", row.revision)
                    .put("credits", creditsToJson(t.credits))
                    .put("albumCredits", creditsToJson(t.albumCredits))
                    .put("releaseGroupId", t.releaseGroupId)
                    .put("releaseId", t.releaseId)
                    .put("releaseKind", t.releaseKind.name)
                    .put("recordingId", t.recordingId)
                    .put("isrc", t.isrc)
                    .put("discNumber", t.discNumber)
                    .put("originalYear", t.originalYear)
                    .put("nativeAlbumArtist", t.nativeAlbumArtist)
            )
        }
        return JSONObject().put("version", VERSION).put("tracks", array).toString()
    }

    /** Returns null when the payload is absent, truncated or from a future version. */
    fun decode(raw: String?): Map<String, IndexedTrack>? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            if (root.optInt("version", 0) != VERSION) return null
            val array = root.optJSONArray("tracks") ?: return null
            buildMap {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    val track = Track(
                        id = o.getString("id"), title = o.getString("title"), artist = o.getString("artist"),
                        album = o.getString("album"), albumId = o.getLong("albumId"),
                        albumArtist = o.optString("albumArtist"), durationMs = o.getLong("durationMs"),
                        dateAdded = o.optLong("dateAdded"), year = o.optInt("year"), number = o.optInt("number"),
                        fileName = o.optString("fileName"), size = o.optLong("size"), mimeType = o.optString("mimeType"),
                        credits = creditsFromJson(o.optJSONArray("credits")),
                        albumCredits = creditsFromJson(o.optJSONArray("albumCredits")),
                        releaseGroupId = o.optString("releaseGroupId"), releaseId = o.optString("releaseId"),
                        releaseKind = runCatching { ReleaseKind.valueOf(o.optString("releaseKind")) }.getOrDefault(ReleaseKind.UNKNOWN),
                        recordingId = o.optString("recordingId"), isrc = o.optString("isrc"),
                        discNumber = o.optInt("discNumber"), originalYear = o.optInt("originalYear"),
                        nativeAlbumArtist = o.optString("nativeAlbumArtist"),
                    )
                    put(track.id, IndexedTrack(track, o.optString("revision")))
                }
            }
        }.getOrNull()
    }

    private fun creditsToJson(credits: List<ArtistCredit>): JSONArray = JSONArray().apply {
        credits.forEach { put(JSONObject().put("name", it.name).put("mbid", it.mbid)) }
    }

    private fun creditsFromJson(array: JSONArray?): List<ArtistCredit> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            runCatching { array.getJSONObject(index) }.getOrNull()?.let { ArtistCredit(it.optString("name"), it.optString("mbid")) }
        }
    }
}
