package com.gagmusic.app

import com.gagmusic.app.data.*
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewRecipesTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 25)
    private fun track(id: String, artist: String) =
        Track(id, "T$id", artist, "Al", 1, artist, 200_000, 0, 2020, 1, "$id.mp3", 1, "audio/mpeg")
    private fun event(id: String, days: Long): ListenEvent {
        val at = today.minusDays(days).atStartOfDay(zone).plusHours(12).toInstant().toEpochMilli()
        return ListenEvent(0, id, at, zone.id, today.minusDays(days).toString(), 12)
    }
    private val songs = (1..12).map { track("$it", "Artiste $it") }
    private val heard = songs.flatMap { s -> listOf(1L, 2L, 14L).map { event(s.id, it) } }
    private val library = SmartLibrary(songs, emptySet(), heard, emptyList(), today = today, zone = zone)

    @Test fun moinsDeCeTitreLeRetire() {
        assertEquals(12, chameleon(songs, library, "").size)
        val raw = encodeReactions(listOf(Reaction(false, "T", "1", today.toEpochDay())))
        assertTrue(chameleon(songs, library, raw).none { it.id == "1" })
    }

    @Test fun passerelleSansLienNeRemplitPas() {
        assertTrue(passage(songs, library, "1", "2").tracks.isEmpty())
    }

    @Test fun passerelleSuitLesFeats() {
        val chain = (1..5).map { track("$it", "A$it").copy(credits = listOf(ArtistCredit("A$it"), ArtistCredit("A${it + 1}"))) }
        val lib = SmartLibrary(chain, emptySet(), emptyList(), emptyList(), today = today, zone = zone)
        assertEquals(listOf("1", "2", "3", "4", "5"), passage(chain, lib, "1", "5").tracks.map { it.id })
    }
}
