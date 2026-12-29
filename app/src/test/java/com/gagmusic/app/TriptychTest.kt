package com.gagmusic.app

import com.gagmusic.app.data.*
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ten agreed scenarios. J1 is the first day; [now] says which day it is. */
class TriptychTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val start = LocalDate.of(2026, 11, 1)

    private fun track(id: String) =
        Track(id, id, "Artiste", "Al", 1, "Artiste", 200_000, 0, 2020, 1, "$id.mp3", 1, "audio/mpeg")

    private val songs = listOf("A", "B", "C", "D").map { track(it) }

    private fun on(id: String, days: IntRange, count: Int) = days.flatMap { day ->
        val at = start.plusDays(day - 1L).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        List(count) { ListenEvent(0, id, at, zone.id, start.plusDays(day - 1L).toString(), 12) }
    }

    private fun trio(events: List<ListenEvent>, now: Int, library: List<Track> = songs): List<String> {
        val today = start.plusDays(now - 1L)
        val seen = events.filter { it.at < today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() }
        return triptychs(library, seen, today, zone, CatalogChoices()).flatten().map { it.id }
    }

    // 25 listens of A from J1 to J14, then D heard twice so that only C is left for tomorrow.
    private val passion = on("A", 1..1, 12) + on("A", 14..14, 13)
    private val spoiled = on("D", 2..2, 2)
    private val base = passion + spoiled + on("B", 23..27, 2)

    @Test fun `1 entree a J28`() {
        assertEquals(emptyList<String>(), trio(base, 27))
        assertEquals(listOf("A", "B", "C"), trio(base, 28))
    }

    @Test fun `2 vingt quatre ecoutes ne suffisent pas`() {
        val short = on("A", 1..1, 12) + on("A", 14..14, 12) + spoiled + on("B", 23..27, 2)
        assertTrue(trio(short, 28).isEmpty())
    }

    @Test fun `3 un retour sur A a J20 repousse l entree`() {
        assertTrue(trio(base + on("A", 20..20, 1), 28).isEmpty())
    }

    @Test fun `4 des jours manquent`() {
        assertTrue(trio(passion + spoiled + on("B", 23..24, 6), 28).isEmpty())
    }

    @Test fun `5 total trop faible`() {
        assertTrue(trio(passion + spoiled + on("B", 23..27, 1), 28).isEmpty())
    }

    @Test fun `6 sans titre pour demain`() {
        assertTrue(trio(base + on("C", 3..3, 2), 28).isEmpty())
    }

    @Test fun `7 le plus ecoute devient aujourd hui`() {
        val events = passion + on("B", 23..27, 2) + on("D", 23..27, 3)
        assertEquals(listOf("A", "D", "C"), trio(events, 28))
    }

    @Test fun `8 D remplace B apres dix jours`() {
        // E is the only title left for tomorrow once D has been heard.
        val library = listOf("A", "B", "C", "D").map { track(it) }
        val events = base + on("D", 31..37, 2)
        assertEquals(listOf("A", "B", "C"), trio(events, 37, library))
        assertEquals(listOf("A", "D", "C"), trio(events, 38, library))
    }

    @Test fun `9 une seule condition ne fait pas sortir`() {
        assertEquals(listOf("A", "B", "C"), trio(base, 36))
    }

    @Test fun `10 les trois conditions font sortir`() {
        val events = base + on("A", 29..33, 2) + on("C", 29..33, 2)
        assertEquals(listOf("A", "B", "C"), trio(events, 33))
        assertTrue(trio(events, 34).isEmpty())
    }
}
