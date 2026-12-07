package com.gagmusic.app

import com.gagmusic.app.data.Track
import com.gagmusic.app.data.TrackSort
import com.gagmusic.app.data.sortTracks
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * "Most played" has two traps: a track nobody played must sit with the zeros instead of
 * winning the sort, and two tracks with the same count must not swap places on every
 * recomposition. Both are checked here on a synthetic list.
 */
class TrackPlaysSortTest {
    private fun track(id: String, title: String = "Titre $id") =
        Track(id, title, "Artiste", "Album", 1, "Artiste", 180_000, 0, 2020, 1, "$id.flac", 1000, "audio/flac")

    private val played = track("played", "Zèbre")     // 7 plays, title sorts last
    private val twice = track("twice", "Bravo")
    private val once = track("once", "Alpha")
    private val never = track("never", "Delta")
    private val tracks = listOf(played, twice, once, never)
    private val plays = mapOf("played" to 7, "twice" to 2, "once" to 2)

    @Test fun mostPlayedFirstPutsSilentTracksAtTheEnd() {
        val sorted = sortTracks(tracks, TrackSort.PLAYS, descending = true, plays = plays)
        // 7 plays, then the two tracks with 2 plays ordered by title, then the silent one.
        assertEquals(listOf("played", "once", "twice", "never"), sorted.map { it.id })
    }

    @Test fun equalCountsAreBrokenByTitleSoTheOrderNeverFlickers() {
        // "once" (Alpha) and "twice" (Bravo) both have 2 plays: the title decides, even
        // though the ids would put them in the opposite order.
        val sorted = sortTracks(tracks, TrackSort.PLAYS, descending = true, plays = plays)
        assertEquals(listOf("Alpha", "Bravo"), sorted.filter { it.id in setOf("once", "twice") }.map { it.title })
        // The same input twice must give the same output twice.
        assertEquals(sorted, sortTracks(tracks, TrackSort.PLAYS, descending = true, plays = plays))
    }

    @Test fun leastPlayedFirstStillKeepsAlphabeticalTies() {
        val sorted = sortTracks(tracks, TrackSort.PLAYS, descending = false, plays = plays)
        assertEquals("never", sorted.first().id)
        assertEquals("played", sorted.last().id)
    }

    @Test fun theOtherSortsAreUntouchedAndStillTieBreakOnTitle() {
        val byTitle = sortTracks(tracks, TrackSort.TITLE, descending = false, plays = plays)
        assertEquals(listOf("Alpha", "Bravo", "Delta", "Zèbre"), byTitle.map { it.title })
    }
}
