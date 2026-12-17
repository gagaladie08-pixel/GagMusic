package com.gagmusic.app.enrichment

import com.gagmusic.app.data.AutomaticLyricRecord
import com.gagmusic.app.data.SavedLyrics
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.lyricIdentity
import com.gagmusic.app.data.normalized

/** Stable priority order for internet-triggered background enrichment. */
object AutomaticSearchPlan {
    /** Missing lyrics: currently playing item first, then newest library additions, never play count. */
    fun lyrics(
        tracks: List<Track>,
        currentTrackId: String?,
        hidden: Set<String>,
        chosen: Map<String, SavedLyrics>,
        automatic: Map<String, AutomaticLyricRecord>,
    ): List<Track> {
        val eligible = tracks.asSequence()
            .filter { it.playable && it.id !in hidden }
            .filter { track ->
                chosen[track.id]?.original.isNullOrBlank() &&
                    automatic[track.id]?.forTrack(track) == null &&
                    LyricMatch.queryAllowed(MusicQuery(track.title, track.artist, track.album, track.durationMs))
            }
            .toList()
        val current = eligible.firstOrNull { it.id == currentTrackId }
        return buildList {
            current?.let(::add)
            addAll(eligible.asSequence().filterNot { it.id == current?.id }
                .sortedWith(compareByDescending<Track> { it.dateAdded }.thenBy { it.title.normalized() }.thenBy { it.id })
                .toList())
        }
    }
}
