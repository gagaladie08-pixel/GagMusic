package com.gagmusic.app

import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.ui.components.Stage
import com.gagmusic.app.ui.components.makedaPartAt
import com.gagmusic.app.ui.components.makedaPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MakedaPlanTest {
    private fun song(vararg blocks: String, step: Long = 3_000L, from: Long = 5_000L): List<LyricLine> {
        var at = from
        var n = 0
        return blocks.flatMap { block ->
            List(6) { i ->
                LyricLine(at, if (block == "R") "refrain line $i" else "verse number ${n++} here", endMs = at + step).also { at += step }
            }
        }
    }

    @Test fun fullSongWalksTheWholeRoad() {
        val stages = makedaPlan(song("V", "R", "V", "R", "V", "R")).map { it.stage }
        assertEquals(listOf(Stage.INTRO, Stage.DESERT, Stage.WIND, Stage.PARASOL, Stage.SEA, Stage.WAVES,
            Stage.DOORS, Stage.PALACE, Stage.WAVES, Stage.AKSOUM, Stage.OUTRO), stages)
    }

    @Test fun shortSongStillEndsAtAksum() {
        val stages = makedaPlan(song("V", "R", "V", "R")).map { it.stage }
        assertEquals(listOf(Stage.AKSOUM, Stage.OUTRO), stages.takeLast(2))
    }

    @Test fun silencesGetTheStoneOrTheThread() {
        val lines = listOf(LyricLine(0, "one line", endMs = 2_000), LyricLine(14_000, "after a long gap", endMs = 16_000),
            LyricLine(22_000, "after a short gap", endMs = 24_000))
        val parts = makedaPlan(lines)
        assertEquals(Stage.STELE, parts[makedaPartAt(parts, 5_000)].stage)
        assertEquals(Stage.THREAD, parts[makedaPartAt(parts, 18_000)].stage)
        assertEquals(Stage.DESERT, parts[makedaPartAt(parts, 22_500)].stage)
        assertTrue(parts.zipWithNext().all { (a, b) -> a.endMs == b.startMs })
    }

    @Test fun noLyricsStaysAtTheChest() {
        assertEquals(listOf(Stage.INTRO), makedaPlan(emptyList()).map { it.stage })
    }
}
