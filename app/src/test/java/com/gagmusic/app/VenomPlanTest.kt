package com.gagmusic.app

import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.ui.components.VenomKind
import com.gagmusic.app.ui.components.venomPlan
import org.junit.Assert.assertEquals
import org.junit.Test

class VenomPlanTest {
    private fun song(vararg texts: String) = texts.mapIndexed { i, t -> LyricLine(10_000L + i * 2000L, t) }

    @Test fun noLyricsKeepsTheWall() {
        assertEquals(listOf(VenomKind.INTRO), venomPlan(emptyList()).map { it.kind })
    }

    @Test fun repeatedLinesAreChorusAndTheirRunUpIsPreChorus() {
        val plan = venomPlan(song("verse one", "verse two", "verse three", "almost there", "closer now",
            "the refrain", "sing it loud", "second verse", "the refrain", "sing it loud"))
        assertEquals(listOf(VenomKind.INTRO, VenomKind.VERSE1, VenomKind.PRE1, VenomKind.CHORUS1,
            VenomKind.VERSE2, VenomKind.CHORUS2, VenomKind.OUTRO), plan.map { it.kind })
        assertEquals(10_000L, plan.first().to)
    }

    @Test fun silenceBecomesAnInterlude() {
        val lines = listOf(LyricLine(1000L, "the refrain"), LyricLine(3000L, ""), LyricLine(20_000L, "after the break"),
            LyricLine(22_000L, "the refrain"))
        assertEquals(VenomKind.INTERLUDE, venomPlan(lines)[2].kind)
    }
}
