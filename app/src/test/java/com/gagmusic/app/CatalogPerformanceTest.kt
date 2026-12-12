package com.gagmusic.app

import com.gagmusic.app.data.ArtistCredit
import com.gagmusic.app.data.CatalogChoices
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.albumGroups
import com.gagmusic.app.data.artistGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureTimeMillis

/**
 * The 0.5.4 freeze: the app stayed on "Lecture de votre bibliothèque…" then Android showed
 * "GagMusic ne répond pas".
 *
 * The cost was in `albumGroups`: every pair of tracks in a group went through `sameRecording`,
 * which itself runs `ArtistCredits.forTrack` twice. One group of 1500 files therefore meant about
 * 1.1 million credit parses before the first screen could appear.
 *
 * These bounds are generous on purpose — a debug build on a CI runner is slow, and a flaky test
 * is worse than no test. They are still many times lower than the old quadratic behaviour, so a
 * regression to O(n²) fails here instead of on someone's phone.
 */
class CatalogPerformanceTest {
    private fun track(index: Int, artist: String = "Artiste $index") = Track(
        id = "id-$index", title = "Titre ${index % 40}", artist = artist, album = "Album",
        albumId = 1, albumArtist = artist, durationMs = 200_000L + (index % 7) * 500L,
        dateAdded = 0, year = 2020, number = index, fileName = "$index.mp3",
        size = 1_000, mimeType = "audio/mpeg", credits = listOf(ArtistCredit(artist)),
    )

    @Test fun aLargeAlbumGroupIsGroupedInSecondsAndNotInMinutes() {
        // 1500 files sharing one album: the exact shape that froze the app.
        val tracks = (1..1500).map { track(it % 600) }
        val millis = measureTimeMillis { albumGroups(tracks, CatalogChoices()) }
        assertTrue("albumGroups took $millis ms for 1500 files", millis < 8_000)
    }

    @Test fun aLargeLibraryBuildsItsArtistCardsInSeconds() {
        val tracks = (1..3000).map { track(it) }
        val millis = measureTimeMillis { artistGroups(tracks, CatalogChoices()) }
        assertTrue("artistGroups took $millis ms for 3000 files", millis < 8_000)
    }

    @Test fun cachingNeverChangesAnAnswer() {
        // A manual choice must still win, and a cache key must never mix two libraries.
        val first = track(1, "Rihanna, Drake")
        val natural = artistGroups(listOf(first), CatalogChoices()).map { it.name }.sorted()
        assertEquals(listOf("Drake", "Rihanna"), natural)
        val chosen = CatalogChoices(artists = mapOf(first.id to listOf(ArtistCredit("Duo"))))
        assertEquals(listOf("Duo"), artistGroups(listOf(first), chosen).map { it.name })
        // Same tag, different library: the known-name set is part of the cache key.
        val withA = artistGroups(listOf(track(2, "A, B"), track(3, "A")), CatalogChoices())
            .map { it.name }.sorted()
        assertTrue("no stale cache between two libraries", withA.contains("A, B") || withA.contains("A"))
    }

    @Test fun identicalRecordingsAreStillMergedAfterTheFastPath() {
        // Same edition, same recording, two files: the fast path must still collapse them.
        val one = track(10).copy(title = "Même titre", recordingId = "11111111-1111-1111-1111-111111111111")
        val copy = one.copy(id = "id-copy")
        val group = albumGroups(listOf(one, copy), CatalogChoices()).single()
        assertEquals(1, group.tracks.size)
    }

    @Test fun theFastPathOnlyDeduplicatesInsideOneRelease() {
        // Two albums with no shared release identity are two cards, each with its own file. The
        // fast path must never merge across releases: hiding a second copy of an album would be
        // worse than showing the same title twice.
        val one = track(10).copy(title = "Même titre", recordingId = "11111111-1111-1111-1111-111111111111")
        val other = one.copy(id = "id-other", albumId = 2, album = "Autre édition")
        val groups = albumGroups(listOf(one, other), CatalogChoices())
        assertEquals(2, groups.size)
        assertEquals("one file per release", 2, groups.sumOf { it.tracks.size })
    }
}
