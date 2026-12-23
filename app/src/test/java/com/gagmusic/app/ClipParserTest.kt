package com.gagmusic.app

import com.gagmusic.app.data.ArtistIndex
import com.gagmusic.app.data.ClipParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipParserTest {
    private val index = ArtistIndex().apply {
        listOf("Lil Nas X", "aespa", "XLOV", "Zara Larsson", "Clean Bandit", "BABYMONSTER", "Stray Kids").forEach { add(it) }
    }
    private fun parse(name: String) = ClipParser.parse(name, index)

    @Test fun `decorations and qualities are removed`() {
        val clip = parse("Lil Nas X - Old Town Road Official Video (720p).mp4")
        assertEquals("Lil Nas X", clip.artist)
        assertEquals("Old Town Road", clip.title)
    }

    @Test fun `korean writing goes when the latin one exists`() {
        val clip = parse("aespa 에스파 Drama MV(1080p).mp4")
        assertEquals("aespa", clip.artist)
        assertEquals("Drama", clip.title)
    }

    @Test fun `a live counts with the song and a remix does not`() {
        val live = parse("XLOV 엑스러브  “Hush” Band LIVE   It s Live(1080p).mp4")
        assertEquals("Hush", live.statsTitle)
        assertTrue(live.shownTitle.startsWith("Hush (Band LIVE"))
        val remix = parse("Zara Larsson - WOW (Remix) - Official Music Video.mp4")
        assertEquals("WOW (Remix)", remix.statsTitle)
    }

    @Test fun `reversed names, several artists and apostrophes`() {
        assertEquals("XLOV", parse("l Only - XLOV.mp4").artist)
        assertEquals("Clean Bandit, Zara Larsson", parse("Clean Bandit and Zara Larsson - Symphony.mp4").artist)
        assertEquals("Ain’t My Fault", parse("Zara Larsson - Ain t My Fault.mp4").title)
    }

    @Test fun `words that look like decorations stay in names`() {
        assertEquals("Video Games", parse("aespa - Video Games.mp4").title)
    }

    @Test fun `an unknown artist is left to the user`() {
        assertTrue(parse("Somebody - Something.mp4").review)
    }
}
