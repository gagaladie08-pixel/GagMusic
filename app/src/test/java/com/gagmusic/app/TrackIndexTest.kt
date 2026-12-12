package com.gagmusic.app

import com.gagmusic.app.data.IndexedTrack
import com.gagmusic.app.data.ReleaseKind
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.TrackIndexCodec
import com.gagmusic.app.data.diffIndex
import com.gagmusic.app.data.ArtistCredit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackIndexTest {
    private fun track(id: String, title: String = "Titre $id") = Track(
        id = id, title = title, artist = "Artiste", album = "Album", albumId = 7,
        albumArtist = "Artiste", durationMs = 180_000, dateAdded = 1_000, year = 2020, number = 1,
        fileName = "f$id.mp3", size = 4_096, mimeType = "audio/mpeg",
        credits = listOf(ArtistCredit("Beyoncé"), ArtistCredit("J Balvin", "abc-123")),
        albumCredits = listOf(ArtistCredit("Artiste")),
        releaseGroupId = "rg-1", releaseId = "rel-1", releaseKind = ReleaseKind.ALBUM,
        recordingId = "rec-1", isrc = "FRX081900001", discNumber = 1, originalYear = 2019,
        nativeAlbumArtist = "Artiste",
    )

    // -- Incremental diff --

    @Test fun anUntouchedLibraryProducesAnEmptyDiff() {
        val revisions = mapOf("a" to "100:1", "b" to "200:2")
        val diff = diffIndex(revisions, revisions)
        assertTrue(diff.isNoop)
        assertEquals(2, diff.unchanged)
        assertTrue(diff.needsTagRead.isEmpty())
    }

    @Test fun aNewFileIsAddedAndAnEditedFileIsChanged() {
        val previous = mapOf("a" to "100:1", "b" to "200:2")
        val current = mapOf("a" to "100:1", "b" to "200:9", "c" to "300:3")
        val diff = diffIndex(current, previous)
        assertEquals(listOf("c"), diff.added)
        assertEquals(listOf("b"), diff.changed)
        assertEquals(1, diff.unchanged)
        assertEquals(setOf("b", "c"), diff.needsTagRead)
    }

    @Test fun aDeletedFileIsReportedAsRemoved() {
        val diff = diffIndex(mapOf("a" to "100:1"), mapOf("a" to "100:1", "b" to "200:2"))
        assertEquals(listOf("b"), diff.removed)
        assertEquals(1, diff.unchanged)
        assertTrue(diff.needsTagRead.isEmpty())
    }

    @Test fun aFirstRunNeedsEveryTagRead() {
        val diff = diffIndex(mapOf("a" to "1:1", "b" to "2:2"), emptyMap())
        assertEquals(listOf("a", "b"), diff.added)
        assertEquals(setOf("a", "b"), diff.needsTagRead)
        assertEquals(0, diff.unchanged)
    }

    // -- Persistence --

    @Test fun theIndexSurvivesASaveAndLoadRoundTrip() {
        val rows = mapOf("id1" to IndexedTrack(track("id1"), "100:1"))
        val decoded = TrackIndexCodec.decode(TrackIndexCodec.encode(rows))
        assertNotNull(decoded)
        val row = decoded!!.getValue("id1")
        assertEquals("100:1", row.revision)
        assertEquals(track("id1"), row.track)   // data class equality covers every field
    }

    @Test fun artistCreditsIncludingAccentsAndMbidArePreserved() {
        val decoded = TrackIndexCodec.decode(TrackIndexCodec.encode(mapOf("id1" to IndexedTrack(track("id1"), "1:1"))))!!
        val credits = decoded.getValue("id1").track.credits
        assertEquals(listOf("Beyoncé", "J Balvin"), credits.map { it.name })
        assertEquals("abc-123", credits[1].mbid)
    }

    @Test fun aCorruptOrMissingPayloadIsIgnoredInsteadOfCrashing() {
        assertNull(TrackIndexCodec.decode(null))
        assertNull(TrackIndexCodec.decode(""))
        assertNull(TrackIndexCodec.decode("{not json"))
        assertNull(TrackIndexCodec.decode("""{"version":1}"""))          // no "tracks"
        assertNull(TrackIndexCodec.decode("""{"version":99,"tracks":[]}""")) // future schema
    }

    @Test fun anEmptyIndexIsValidAndReturnsAnEmptyMap() {
        assertEquals(emptyMap<String, IndexedTrack>(), TrackIndexCodec.decode(TrackIndexCodec.encode(emptyMap())))
    }
}
