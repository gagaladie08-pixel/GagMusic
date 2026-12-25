package com.gagmusic.app

import com.gagmusic.app.data.ListenEvent
import com.gagmusic.app.data.WrappedStory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class WrappedStoryTest {
    private fun at(text: String) = Instant.parse(text).toEpochMilli()

    @Test fun anEmptyLibraryGivesAnEmptyStory() {
        val story = WrappedStory.build(2026, emptyList(), emptyList(), ZoneOffset.UTC)
        assertNull(story.intro)
        assertEquals(0, story.listens)
    }

    @Test fun onlyTheListensOfTheYearAreCounted() {
        val events = listOf("2025-12-31T23:59:00Z", "2026-01-01T00:00:00Z", "2027-01-01T00:00:00Z")
            .mapIndexed { i, t -> ListenEvent(i + 1L, "gone", at(t), "UTC", t.take(10), 0) }
        assertEquals(1, WrappedStory.build(2026, events, emptyList(), ZoneOffset.UTC).listens)
    }
}
