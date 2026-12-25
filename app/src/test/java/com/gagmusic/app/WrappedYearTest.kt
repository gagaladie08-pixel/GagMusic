package com.gagmusic.app

import com.gagmusic.app.data.ListenEvent
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.WrappedYear
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class WrappedYearTest {
    private fun track(id: String) = Track(id, id, "artist $id", "album", 1L, "artist $id", 180_000L, 0L, 2026, 1, "$id.mp3", 1L, "audio/mpeg")
    private fun heard(id: String, at: String) = ListenEvent(0L, id, Instant.parse(at).toEpochMilli(), "UTC", at.take(10), 12)

    @Test fun aFavouriteCanFallWhileAnotherArtistClimbs() {
        val events = listOf(
            heard("a", "2026-01-01T12:00:00Z"), heard("a", "2026-01-02T12:00:00Z"),
            heard("b", "2026-12-01T12:00:00Z"), heard("b", "2026-12-02T12:00:00Z"), heard("b", "2026-12-03T12:00:00Z"),
        )
        val year = WrappedYear(2026, events, listOf(track("a"), track("b"), track("c")), ZoneOffset.UTC)
        assertEquals("artist b", year.twists().single().artist)
        assertEquals("a", year.falls().single().song.id)
        assertEquals(listOf("c"), year.forgotten().map { it.id })
    }
}
