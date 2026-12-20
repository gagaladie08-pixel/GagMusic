package com.gagmusic.app

import com.gagmusic.app.data.ListenEvent
import com.gagmusic.app.data.StatsBridge
import com.gagmusic.app.data.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatsBridgeTest {
    private fun track(id: String, title: String = "Titre", artist: String = "Artiste", album: String = "Album", albumArtist: String = "", durationMs: Long = 200_000) =
        Track(id, title, artist, album, 1L, albumArtist, durationMs, 0L, 2024, 1, "f.mp3", 1L, "audio/mpeg")

    private fun event(id: Long, trackId: String, at: Long = 1_000L) = ListenEvent(id, trackId, at, "UTC", "2026-01-01", 0)

    @Test fun aListenIsDescribedWithItsSong() {
        val result = StatsBridge.toStatsEvents(listOf(event(7, "a", 5_000L)), mapOf("a" to track("a", "SERVE", "Xlov", "Album X", "Xlov & co")))
        val sent = result.single()
        assertEquals(7L, sent.eventId)
        assertEquals("SERVE", sent.title)
        assertEquals("Xlov", sent.artist)
        assertEquals("Album X", sent.album)
        assertEquals("Xlov & co", sent.albumArtist)
        assertEquals(200_000L, sent.trackDurationMs)
        assertEquals(5_000L, sent.validatedAt)
    }

    @Test fun aSongWithoutAlbumOrAlbumArtistStillWorks() {
        val sent = StatsBridge.toStatsEvents(listOf(event(1, "a")), mapOf("a" to track("a", album = "", albumArtist = ""))).single()
        assertNull(sent.album)
        assertEquals("Artiste", sent.albumArtist) // falls back to the artist
    }

    @Test fun aListenOfASongThatLeftTheLibraryIsSkipped() {
        assertEquals(emptyList<Any>(), StatsBridge.toStatsEvents(listOf(event(1, "gone")), mapOf("a" to track("a"))))
    }

    @Test fun anUnusableListenIsSkipped() {
        val tracks = mapOf("a" to track("a"), "b" to track("b", title = " "), "c" to track("c", artist = ""))
        assertEquals(emptyList<Any>(), StatsBridge.toStatsEvents(listOf(event(0, "a"), event(2, "b"), event(3, "c")), tracks))
    }

    @Test fun listensArriveInOrderOfTheirNumber() {
        val tracks = mapOf("a" to track("a"))
        assertEquals(listOf(1L, 2L, 9L), StatsBridge.toStatsEvents(listOf(event(9, "a"), event(1, "a"), event(2, "a")), tracks).map { it.eventId })
    }
}
