package com.gagmusic.app

import com.gagmusic.app.data.PlayPeriod
import com.gagmusic.app.data.StatsInsights
import com.gagmusic.app.data.Track
import com.novastats.app.HostListen
import com.novastats.app.HostListening
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class StatsInsightsTest {
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 12, 23) // a Wednesday

    private fun track(id: String, title: String, artist: String) =
        Track(id, title, artist, "Album", 1L, "", 200_000, 0L, 2024, 1, "$id.mp3", 1L, "audio/mpeg")

    private fun at(date: LocalDate) = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun listen(title: String, artists: List<String>, date: LocalDate = today, rawTitle: String? = null, rawArtist: String? = null) =
        HostListen(at(date), title, rawTitle, rawArtist, artists)

    private fun build(tracks: List<Track>, vararg listens: HostListen, photos: List<Pair<String, String>> = emptyList()) =
        StatsInsights.build(HostListening(listens.toList(), photos), tracks, zone)

    @Test fun aListenHandedOverByGagMusicFindsItsExactFile() {
        val tracks = listOf(track("a", "Ambition", "Zara Larsson"), track("b", "Ambition (Remix)", "Zara Larsson/ MNEK"))
        val insights = build(tracks, listen("Ambition", listOf("Zara Larsson", "MNEK"), rawTitle = "Ambition (Remix)", rawArtist = "Zara Larsson/ MNEK"))
        assertEquals(listOf("b"), insights.events.map { it.trackId })
    }

    @Test fun anImportedListenIsMatchedByTitleAndArtist() {
        val tracks = listOf(track("a", "SERVE", "Xlov"), track("b", "Serve", "Another"))
        val insights = build(tracks, listen("Serve", listOf("XLOV")))
        assertEquals(listOf("a"), insights.events.map { it.trackId })
    }

    @Test fun featuringWrittenInTheTitleStillMatches() {
        val insights = build(listOf(track("a", "Midnight (feat. MNEK)", "Zara Larsson")), listen("Midnight", listOf("Zara Larsson", "MNEK")))
        assertEquals(listOf("a"), insights.events.map { it.trackId })
    }

    @Test fun aSongByAnotherArtistNeverMatches() {
        val insights = build(listOf(track("a", "Home", "Aya")), listen("Home", listOf("Bea")))
        assertEquals(emptyList<String>(), insights.events.map { it.trackId })
        // The artist figure is still the one Stats shows, even without the file.
        assertEquals(1, insights.artistPlays("Bea", PlayPeriod.ALL, today))
    }

    @Test fun periodsAreCalendarOnesLikeTheStatsTab() {
        val tracks = listOf(track("a", "Titre", "Aya Nakamura"))
        val insights = build(
            tracks,
            listen("Titre", listOf("Aya Nakamura"), today),
            listen("Titre", listOf("Aya Nakamura"), LocalDate.of(2026, 12, 20)), // Sunday: previous week
            listen("Titre", listOf("Aya Nakamura"), LocalDate.of(2026, 11, 30)),
            listen("Titre", listOf("Aya Nakamura"), LocalDate.of(2025, 12, 23)),
        )
        assertEquals(listOf(1, 2, 3, 4), PlayPeriod.entries.map { insights.artistPlays("aya nakamura", it, today) })
        assertEquals(1, insights.trackPlays(PlayPeriod.WEEK, today)["a"])
        assertEquals(4, insights.trackPlays(PlayPeriod.ALL, today)["a"])
    }

    @Test fun aPhotoComesFromStatsOrNotAtAll() {
        val insights = build(emptyList(), photos = listOf("Beyoncé" to "https://example.org/b.jpg"))
        assertEquals("https://example.org/b.jpg", insights.photo("Beyonce"))
        assertNull(insights.photo("Aya"))
    }
}
