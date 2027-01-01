package com.gagmusic.app

import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.ui.components.SolaraKind
import com.gagmusic.app.ui.components.SolaraKind.*
import com.gagmusic.app.ui.components.solaraPlan
import org.junit.Assert.assertEquals
import org.junit.Test

class SolaraPlanTest {
    /** One line every 2 s from 10 s; a text starting with "+n " comes n seconds later. */
    private fun song(vararg texts: String): List<LyricLine> {
        var at = 8_000L
        return texts.map { raw ->
            val late = Regex("^\\+(\\d+) ").find(raw)
            at += 2_000L + (late?.groupValues?.get(1)?.toLong() ?: 0L) * 1_000L
            LyricLine(at, raw.removePrefix(late?.value.orEmpty()))
        }
    }

    private fun kinds(lines: List<LyricLine>, title: String = "Golden Summer"): List<SolaraKind> =
        solaraPlan(lines, title).map { it.kind }

    private val chorus = arrayOf("golden summer tonight", "we never let it go")
    private val pre = arrayOf("closer to the fire", "closer to the flame")

    @Test fun noLyricsStaysAtDawn() = assertEquals(listOf(INTRO), kinds(emptyList()))

    @Test fun fullSongFollowsTheStory() {
        val lines = song("one", "two", *pre, *chorus, "three", "four", *pre, *chorus,
            "under the moon", "+7 on my towel", *chorus)
        assertEquals(listOf(INTRO, VERSE1, PRE1, CHORUS1, VERSE2, PRE2, CHORUS2, BRIDGE, VERSE3, CHORUS3, OUTRO),
            kinds(lines))
    }

    @Test fun repeatedPreChorusIsCutAtThePause() {
        val hook = arrayOf("+7 oh we shine", "we never let it go")
        val lines = song("one", "two", *pre, *hook, "three", "four", *pre, *hook)
        assertEquals(listOf(INTRO, VERSE1, PRE1, CHORUS1, VERSE2, PRE2, CHORUS2, OUTRO), kinds(lines, "Other"))
    }

    @Test fun missingPartsAreSkipped() {
        val lines = song("one", "two", *chorus, *chorus)
        assertEquals(listOf(INTRO, VERSE1, CHORUS1, OUTRO), kinds(lines))
    }

    @Test fun singleBlockBetweenChorusTwoAndThreeIsTheBridge() {
        val lines = song("one", *chorus, "two", *chorus, "alone now", "in the dark", *chorus)
        assertEquals(listOf(INTRO, VERSE1, CHORUS1, VERSE2, CHORUS2, BRIDGE, CHORUS3, OUTRO), kinds(lines))
    }

    @Test fun eightSecondsWithoutSingingIsASilence() {
        val plan = solaraPlan(song("one", "two", "+12 three"), "Golden Summer")
        assertEquals(listOf(INTRO, VERSE1, SILENCE, VERSE1, OUTRO), plan.map { it.kind })
        assertEquals(16_500L, plan[2].from)
        assertEquals(26_000L, plan[2].to)
    }

    @Test fun partsCoverTheWholeSongWithoutHoles() {
        val plan = solaraPlan(song("one", *pre, *chorus, "+20 two", *chorus), "Golden Summer")
        assertEquals(0L, plan.first().from)
        assertEquals(Long.MAX_VALUE, plan.last().to)
        plan.zipWithNext { a, b -> assertEquals(a.to, b.from) }
    }
}
