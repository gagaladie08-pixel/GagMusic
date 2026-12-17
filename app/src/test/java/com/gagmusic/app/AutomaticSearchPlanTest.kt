package com.gagmusic.app

import com.gagmusic.app.data.AutomaticLyricRecord
import com.gagmusic.app.data.SavedLyrics
import com.gagmusic.app.data.Track
import com.gagmusic.app.enrichment.AutomaticSearchPlan
import org.junit.Assert.assertEquals
import org.junit.Test

class AutomaticSearchPlanTest {
    private fun track(id: String, added: Long) = Track(
        id = id, title = "Titre $id", artist = "Artiste", album = "Album", albumId = 1,
        albumArtist = "Artiste", durationMs = 180_000, dateAdded = added, year = 2025, number = 1,
        fileName = "$id.mp3", size = 100, mimeType = "audio/mpeg",
    )

    @Test fun currentMissingSongFirstThenNewestMissingByDateAdded() {
        val rows = listOf(track("old", 10), track("current", 20), track("new", 30), track("middle", 20))
        val result = AutomaticSearchPlan.lyrics(rows, "current", emptySet(), emptyMap(), emptyMap())
        assertEquals(listOf("current", "new", "middle", "old"), result.map { it.id })
    }

    @Test fun alreadySavedAndHiddenSongsAreSkippedWithoutChangingPriority() {
        val rows = listOf(track("newest", 30), track("saved", 20), track("hidden", 40), track("current", 10))
        val chosen = mapOf("saved" to SavedLyrics(original = "chosen words"))
        val stored = mapOf("newest" to AutomaticLyricRecord("stale-identity", SavedLyrics(original = "stale words")))
        val result = AutomaticSearchPlan.lyrics(rows, "current", setOf("hidden"), chosen, stored)
        assertEquals(listOf("current", "newest"), result.map { it.id })
    }
}
