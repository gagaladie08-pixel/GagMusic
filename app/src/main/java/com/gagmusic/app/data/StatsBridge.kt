package com.gagmusic.app.data

import com.novastats.app.data.importer.GagListenForStats

/**
 * What GagMusic tells the Stats tab. GagMusic keeps its own listen log; Stats copies it into its own model,
 * and each listen carries a stable number, so the same listen is never counted twice however often this runs.
 */
object StatsBridge {
    /**
     * The listens of [events] described with their song's title, artist, album and length.
     * A listen whose song has left the library cannot be described and is skipped: it was already
     * handed over on the day it happened.
     */
    fun toStatsEvents(events: List<ListenEvent>, tracks: Map<String, Track>): List<GagListenForStats> =
        events.asSequence().mapNotNull { event ->
            val track = tracks[event.trackId] ?: return@mapNotNull null
            if (event.id <= 0L || track.title.isBlank() || track.artist.isBlank()) return@mapNotNull null
            GagListenForStats(
                eventId = event.id,
                title = track.title,
                artist = track.artist,
                album = track.album.takeIf(String::isNotBlank),
                trackDurationMs = track.durationMs,
                validatedAt = event.at,
                albumArtist = track.catalogAlbumArtist,
            )
        }.sortedBy { it.eventId }.toList()
}
