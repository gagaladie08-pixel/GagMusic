package com.novastats.app.data.importer

import androidx.room.withTransaction
import com.novastats.app.data.db.NovaDatabase
import com.novastats.app.data.db.entity.ExternalListenImportEntity
import com.novastats.app.data.db.entity.ScrobbleEntity
import com.novastats.app.data.db.entity.ScrobbleStatus
import com.novastats.app.data.repository.LibraryRepository

/** Minimal event snapshot supplied by GagMusic after its own listen row has been persisted. */
data class GagListenForStats(
    val eventId: Long,
    val title: String,
    val artist: String,
    val album: String?,
    val trackDurationMs: Long,
    val validatedAt: Long,
    val albumArtist: String? = null,
)

/**
 * Copies GagMusic's durable listen log into NovaStats' statistical model inside the same APK.
 * GagMusic remains the source of truth; the source id makes repeated snapshots idempotent.
 * GagMusic's log has no listened time, so the song's length stands in for it.
 */
class GagListenStatsImporter(
    private val database: NovaDatabase,
    private val library: LibraryRepository,
) {
    suspend fun import(events: List<GagListenForStats>): Int {
        val imports = database.externalListenImportDao()
        val seenInBatch = HashSet<Long>()
        return database.withTransaction {
            var inserted = 0
            val scrobbles = database.scrobbleDao()
            for (event in events.sortedBy { it.eventId }) {
                if (event.eventId <= 0L || event.validatedAt <= 0L || event.title.isBlank() || event.artist.isBlank()) continue
                if (!seenInBatch.add(event.eventId) || imports.isImported(SOURCE_APP, event.eventId)) continue

                val resolved = library.resolve(
                    rawTitleIn = event.title,
                    rawArtistsIn = event.artist,
                    rawAlbumIn = event.album,
                    durationMs = event.trackDurationMs.takeIf { it > 0L },
                    albumArtist = event.albumArtist,
                    useReaderAlbum = true,
                )
                val toleranceMs = 5_000L
                val fromAt = (event.validatedAt - toleranceMs).coerceAtLeast(0L)
                val toAt = if (Long.MAX_VALUE - event.validatedAt < toleranceMs) Long.MAX_VALUE else event.validatedAt + toleranceMs
                val duplicate = scrobbles.findByTrackAndStart(resolved.trackId, event.validatedAt)
                    ?: scrobbles.findGagListenNearValidation(resolved.trackId, fromAt, toAt, event.validatedAt)
                val scrobbleId = duplicate?.scrobbleId ?: scrobbles.insert(
                    ScrobbleEntity(
                        trackId = resolved.trackId,
                        artistId = resolved.primaryArtistId,
                        albumId = resolved.albumIdAt(event.validatedAt),
                        startedAt = event.validatedAt,
                        validatedAt = event.validatedAt,
                        // Only the song's length is known for these listens: an estimate.
                        durationListenedMs = event.trackDurationMs.coerceAtLeast(0L),
                        sourceApp = SOURCE_APP,
                        detectionSource = "IMPORT",
                        confidenceScore = 100,
                        status = ScrobbleStatus.CONFIRMED,
                        rawTitle = event.title,
                        rawArtist = event.artist,
                        rawAlbum = event.album,
                    )
                )
                val linkedScrobbleId = if (scrobbleId > 0L) scrobbleId else
                    scrobbles.findByTrackAndStart(resolved.trackId, event.validatedAt)?.scrobbleId
                if (linkedScrobbleId != null) {
                    imports.insert(
                        ExternalListenImportEntity(
                            sourceApp = SOURCE_APP,
                            sourceEventId = event.eventId,
                            scrobbleId = linkedScrobbleId,
                            importedAt = System.currentTimeMillis(),
                        )
                    )
                    if (duplicate == null && scrobbleId > 0L) inserted++
                }
            }
            inserted
        }
    }

    companion object {
        const val SOURCE_APP = "com.gagmusic.app"
    }
}
