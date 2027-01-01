package com.gagmusic.app

import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.ui.components.PinkStage
import com.gagmusic.app.ui.components.PinkStage.*
import com.gagmusic.app.ui.components.pinkChorusAt
import com.gagmusic.app.ui.components.pinkPartAt
import com.gagmusic.app.ui.components.pinkPlan
import org.junit.Assert.assertEquals
import org.junit.Test

class PinkPlanTest {
    private var at = 2_000L
    private var n = 0
    private fun line(text: String, gap: Long = 0L): LyricLine {
        at += gap
        return LyricLine(at, text, endMs = at + 3_000L).also { at += 3_000L }
    }
    private fun verse(count: Int) = List(count) { line("ligne unique ${n++}") }
    private fun chorus() = listOf(line("allô bubblegum"), line("colle à mon cœur"))
    private fun stages(lines: List<LyricLine>): List<PinkStage> = pinkPlan(lines).map { it.stage }

    @Test fun fullSongFollowsTheDescription() {
        val song = verse(6) + chorus() + verse(6) + chorus() + verse(6)
        assertEquals(listOf(INTRO, SMS, TOKEN, MACHINE, DISCMAN, TOKEN, MACHINE, BRIDGE, VERSE3, OUTRO), stages(song))
    }

    @Test fun thirdChorusMakesTheBlockBeforeItTheBridge() {
        val song = verse(4) + chorus() + verse(4) + chorus() + verse(4) + chorus()
        assertEquals(listOf(INTRO, SMS, TOKEN, MACHINE, DISCMAN, TOKEN, MACHINE, BRIDGE, MACHINE, OUTRO), stages(song))
    }

    @Test fun longBlockBeforeTheLastChorusIsVerseThenBridge() {
        val song = verse(4) + chorus() + verse(4) + chorus() + verse(12) + chorus()
        assertEquals(listOf(INTRO, SMS, TOKEN, MACHINE, DISCMAN, TOKEN, MACHINE, VERSE3, BRIDGE, MACHINE, OUTRO), stages(song))
    }

    @Test fun eachChorusHasItsOwnShow() {
        val parts = pinkPlan(verse(4) + chorus() + verse(4) + chorus() + verse(4) + chorus())
        val levels = parts.indices.filter { parts[it].stage == MACHINE }.map { pinkChorusAt(parts, it).level }
        assertEquals(listOf(1, 2, 3), levels)
    }

    @Test fun songWithoutChorusStaysOnThePhone() {
        assertEquals(listOf(INTRO, SMS, OUTRO), stages(verse(5)))
    }

    @Test fun shortSilenceIsTypingAndLongOneIsBreak() {
        val song = listOf(line("un"), line("deux", 2_000L), line("trois", 6_000L))
        assertEquals(listOf(INTRO, SMS, TYPING, SMS, BREAK, SMS, OUTRO), stages(song))
    }

    @Test fun noSilenceWhenTheLineEndIsUnknown() {
        val song = listOf(LyricLine(0L, "un"), LyricLine(20_000L, "deux"))
        assertEquals(listOf(SMS, OUTRO), stages(song))
    }

    @Test fun emptyLineMarksTheSilence() {
        val song = listOf(LyricLine(0L, "un"), LyricLine(3_000L, ""), LyricLine(12_000L, "deux"))
        assertEquals(listOf(SMS, BREAK, SMS, OUTRO), stages(song))
    }

    @Test fun loneRepeatedLineIsNotAChorus() {
        val song = verse(2) + line("répétée seule") + verse(2) + chorus() + verse(2) + line("répétée seule") + chorus()
        assertEquals(2, stages(song).count { it == MACHINE })
    }

    @Test fun seekingFindsThePartAndEmptyLyricsStayOnIntro() {
        val parts = pinkPlan(verse(4) + chorus() + verse(2) + chorus())
        assertEquals(MACHINE, parts[pinkPartAt(parts, 15_000L)].stage)
        assertEquals(INTRO, parts[pinkPartAt(parts, 0L)].stage)
        assertEquals(listOf(INTRO), stages(emptyList()))
    }
}
