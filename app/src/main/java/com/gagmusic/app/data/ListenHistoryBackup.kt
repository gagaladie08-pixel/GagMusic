package com.gagmusic.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A portable reference for a track. MediaStore ids alone are not stable across phones. */
data class ListenHistoryTrackRef(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
)

data class ListenHistoryBackup(val tracks: Map<String, ListenHistoryTrackRef>, val events: List<ListenHistoryEntry>) {
    data class ListenHistoryEntry(val trackRefId: String, val at: Long, val zone: String, val localDate: String, val localHour: Int)
}

data class ResolvedListenHistory(val events: List<ListenEvent>, val unmatchedEvents: Int, val duplicateEventsInFile: Int)

data class ListenHistoryImportSummary(val imported: Int, val skippedDuplicates: Int, val unmatched: Int)

/** Versioned, human-readable JSON backup for local listening events only. */
object ListenHistoryBackupCodec {
    const val MAX_BYTES = 50 * 1024 * 1024
    private const val MAX_EVENTS = 500_000
    private const val MAX_TRACKS = 100_000
    private const val VERSION = 1

    fun encode(events: List<ListenEvent>, tracks: Map<String, Track>): String {
        require(events.size <= MAX_EVENTS) { "L’historique dépasse la limite de 500 000 écoutes." }
        val refs = events.asSequence().map { it.trackId }.distinct().associateWith { id ->
            tracks[id]?.let { ListenHistoryTrackRef(id, it.title, it.artist, it.album, it.durationMs) }
                ?: ListenHistoryTrackRef(id, "", "", "", 0)
        }
        val trackArray = JSONArray()
        refs.values.forEach { ref ->
            trackArray.put(JSONObject().put("id", ref.id).put("title", ref.title).put("artist", ref.artist)
                .put("album", ref.album).put("durationMs", ref.durationMs))
        }
        val eventArray = JSONArray()
        events.forEach { event ->
            eventArray.put(JSONObject().put("track", event.trackId).put("at", event.at).put("zone", event.zone)
                .put("localDate", event.localDate).put("localHour", event.localHour))
        }
        val result = JSONObject().put("format", "gagmusic-listening-history").put("version", VERSION)
            .put("exportedAt", System.currentTimeMillis()).put("tracks", trackArray).put("events", eventArray).toString()
        require(result.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Le fichier dépasse la limite de 50 Mo." }
        return result
    }

    fun decode(raw: String): ListenHistoryBackup {
        require(raw.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Le fichier dépasse la limite de 50 Mo." }
        val root = runCatching { JSONObject(raw) }.getOrElse { throw IllegalArgumentException("Le fichier n’est pas un JSON GagMusic valide.") }
        require(root.optString("format") == "gagmusic-listening-history") { "Ce fichier n’est pas un export d’écoutes GagMusic." }
        require(root.optInt("version", -1) == VERSION) { "Cette version du fichier d’écoutes n’est pas prise en charge." }
        val trackRows = root.optJSONArray("tracks") ?: throw IllegalArgumentException("Le fichier ne contient pas la liste des morceaux.")
        val eventRows = root.optJSONArray("events") ?: throw IllegalArgumentException("Le fichier ne contient pas l’historique des écoutes.")
        require(trackRows.length() <= MAX_TRACKS) { "Le fichier contient trop de morceaux." }
        require(eventRows.length() <= MAX_EVENTS) { "Le fichier contient plus de 500 000 écoutes." }

        val refs = LinkedHashMap<String, ListenHistoryTrackRef>()
        for (i in 0 until trackRows.length()) {
            val row = trackRows.optJSONObject(i) ?: throw IllegalArgumentException("Référence de morceau invalide (ligne ${i + 1}).")
            val id = row.optString("id").trim()
            require(id.isNotEmpty() && id.length <= 200) { "Identifiant de morceau invalide (ligne ${i + 1})." }
            val duration = row.optLong("durationMs", 0)
            require(duration in 0..86_400_000L) { "Durée invalide (ligne ${i + 1})." }
            val ref = ListenHistoryTrackRef(id, row.optString("title").take(500), row.optString("artist").take(500),
                row.optString("album").take(500), duration)
            require(refs.put(id, ref) == null) { "Le fichier répète une référence de morceau." }
        }

        val entries = ArrayList<ListenHistoryBackup.ListenHistoryEntry>(eventRows.length())
        for (i in 0 until eventRows.length()) {
            val row = eventRows.optJSONObject(i) ?: throw IllegalArgumentException("Écoute invalide (ligne ${i + 1}).")
            val trackId = row.optString("track").trim()
            require(trackId in refs) { "Une écoute pointe vers un morceau absent du fichier (ligne ${i + 1})." }
            val at = row.optLong("at", -1L)
            require(at >= 0) { "Date d’écoute invalide (ligne ${i + 1})." }
            val zone = row.optString("zone")
            val date = row.optString("localDate")
            val hour = row.optInt("localHour", -1)
            require(hour in 0..23) { "Heure locale invalide (ligne ${i + 1})." }
            val validLocalTime = runCatching {
                val local = Instant.ofEpochMilli(at).atZone(ZoneId.of(zone))
                local.toLocalDate() == LocalDate.parse(date) && local.hour == hour
            }.getOrDefault(false)
            require(validLocalTime) { "Date, heure ou fuseau incohérent (ligne ${i + 1})." }
            entries += ListenHistoryBackup.ListenHistoryEntry(trackId, at, zone, date, hour)
        }
        return ListenHistoryBackup(refs, entries)
    }

    /** Match by exact, normalized metadata and close duration. Ambiguous matches are never guessed. */
    fun resolve(backup: ListenHistoryBackup, library: List<Track>): ResolvedListenHistory {
        val byId = library.associateBy { it.id }
        val resolvedIds = backup.tracks.mapValues { (exportId, ref) ->
            val candidates = library.filter { candidate ->
                candidate.title.normalized() == ref.title.normalized() &&
                    candidate.artist.normalized() == ref.artist.normalized() &&
                    candidate.album.normalized() == ref.album.normalized() &&
                    ref.durationMs > 0 && kotlin.math.abs(candidate.durationMs - ref.durationMs) <= 3_000L
            }
            when {
                candidates.size == 1 -> candidates.single().id
                // Same-library restore: MediaStore ids usually persist, but only trust the id
                // when its metadata also matches the archived entry.
                else -> byId[exportId]?.takeIf { current ->
                    current.title.normalized() == ref.title.normalized() &&
                        current.artist.normalized() == ref.artist.normalized() &&
                        current.album.normalized() == ref.album.normalized() &&
                        ref.durationMs > 0 && kotlin.math.abs(current.durationMs - ref.durationMs) <= 3_000L
                }?.id
            }
        }
        val mapped = ArrayList<ListenEvent>()
        var unmatched = 0
        var duplicates = 0
        val seen = HashSet<String>()
        backup.events.forEach { entry ->
            val localId = resolvedIds[entry.trackRefId]
            if (localId == null) {
                unmatched++
            } else {
                val key = "$localId\u0000${entry.at}\u0000${entry.zone}\u0000${entry.localDate}\u0000${entry.localHour}"
                if (!seen.add(key)) duplicates++
                else mapped += ListenEvent(0, localId, entry.at, entry.zone, entry.localDate, entry.localHour)
            }
        }
        return ResolvedListenHistory(mapped, unmatched, duplicates)
    }
}
