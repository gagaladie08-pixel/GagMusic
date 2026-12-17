package com.gagmusic.app

import com.gagmusic.app.data.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ListenHistoryBackupTest {
    private fun track(id: String) = Track(
        id = id, title = "Élévation", artist = "Beyoncé", album = "Rêves", albumId = 12,
        albumArtist = "Beyoncé", durationMs = 183_000, dateAdded = 1, year = 2024, number = 1,
        fileName = "elevation.flac", size = 1000, mimeType = "audio/flac",
    )

    @Test
    fun `exported history remaps to a new MediaStore id by unambiguous metadata`() {
        val event = eventAt("old-42", Instant.parse("2026-06-15T20:30:00Z").toEpochMilli(), ZoneId.of("Africa/Ouagadougou"))
        val json = ListenHistoryBackupCodec.encode(listOf(event), mapOf("old-42" to track("old-42")))
        val decoded = ListenHistoryBackupCodec.decode(json)

        val mapped = ListenHistoryBackupCodec.resolve(decoded, listOf(track("new-85")))
        assertEquals(0, mapped.unmatchedEvents)
        assertEquals(0, mapped.duplicateEventsInFile)
        assertEquals("new-85", mapped.events.single().trackId)
        assertEquals(event.at, mapped.events.single().at)
        assertEquals(event.zone, mapped.events.single().zone)
        assertEquals(event.localDate, mapped.events.single().localDate)
        assertEquals(event.localHour, mapped.events.single().localHour)
    }

    @Test
    fun `ambiguous track matches are skipped instead of assigning history to the wrong file`() {
        val event = eventAt("old-42", Instant.parse("2026-06-15T20:30:00Z").toEpochMilli(), ZoneId.of("Africa/Ouagadougou"))
        val decoded = ListenHistoryBackupCodec.decode(ListenHistoryBackupCodec.encode(listOf(event), mapOf("old-42" to track("old-42"))))

        val mapped = ListenHistoryBackupCodec.resolve(decoded, listOf(track("new-1"), track("new-2")))
        assertTrue(mapped.events.isEmpty())
        assertEquals(1, mapped.unmatchedEvents)
    }

    @Test
    fun `repeated records in one file are deduplicated`() {
        val event = eventAt("file-1", Instant.parse("2026-06-15T20:30:00Z").toEpochMilli(), ZoneId.of("Africa/Ouagadougou"))
        val decoded = ListenHistoryBackupCodec.decode(ListenHistoryBackupCodec.encode(listOf(event, event), mapOf("file-1" to track("file-1"))))

        val mapped = ListenHistoryBackupCodec.resolve(decoded, listOf(track("file-1")))
        assertEquals(1, mapped.events.size)
        assertEquals(1, mapped.duplicateEventsInFile)
    }

    @Test
    fun `unsupported backup versions fail with a user-readable error`() {
        val failure = assertThrows(IllegalArgumentException::class.java) {
            ListenHistoryBackupCodec.decode("""{"format":"gagmusic-listening-history","version":99,"tracks":[],"events":[]}""")
        }
        assertTrue(failure.message.orEmpty().contains("pas prise en charge"))
    }
}
