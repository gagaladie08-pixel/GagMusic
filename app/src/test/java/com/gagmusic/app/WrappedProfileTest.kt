package com.gagmusic.app

import com.gagmusic.app.data.ListenEvent
import com.gagmusic.app.data.ListenerStatus
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.WrappedProfile
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class WrappedProfileTest {
    private fun track(id: String) = Track(id, id, "artist $id", "album", 1L, "artist $id", 180_000L, 0L, 2026, 1, "$id.mp3", 1L, "audio/mpeg")
    private fun heard(id: String, at: String) = ListenEvent(0L, id, Instant.parse(at).toEpochMilli(), "UTC", at.take(10), 12)

    @Test fun loopsStopAtAnotherSongOrAPause() {
        val events = listOf(
            heard("a", "2026-03-01T12:00:00Z"), heard("a", "2026-03-01T12:03:00Z"), heard("a", "2026-03-01T12:06:00Z"),
            heard("b", "2026-03-01T12:09:00Z"), heard("a", "2026-03-01T12:12:00Z"), heard("a", "2026-03-01T15:00:00Z"),
        )
        val profile = WrappedProfile.build(2026, events, listOf(track("a"), track("b")), ZoneOffset.UTC)
        assertEquals(3, profile.loops.single().count)
        assertEquals(5, profile.obsessions.first().count)
        assertEquals(5, profile.marathon.size)
        assertEquals(15L, profile.marathonMinutes)
    }

    @Test fun nightListeningMakesANightOwl() {
        val events = listOf(heard("a", "2026-03-01T23:00:00Z"), heard("b", "2026-03-02T02:00:00Z"))
        val profile = WrappedProfile.build(2026, events, listOf(track("a"), track("b")), ZoneOffset.UTC)
        assertEquals(ListenerStatus.NIGHT_OWL, profile.status)
    }
}
