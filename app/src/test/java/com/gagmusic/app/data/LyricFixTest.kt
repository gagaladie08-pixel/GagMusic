package com.gagmusic.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricFixTest {
    private val lines = listOf(LyricLine(10_000, "a"), LyricLine(20_000, "b"), LyricLine(110_000, "c"))
    private val empty = LyricFix.of("text", "")

    @Test fun twoFarTapsGiveShiftAndPace() {
        val (first, delay) = empty.calibrate(lines, 0, 12_000)
        assertEquals(2_000L, delay)
        val (second, newDelay) = first.calibrate(lines, 2, 114_000)
        assertEquals(1.02, second.scale, 1e-9)
        assertEquals(114_000L, second.apply(lines)[2].timeMs + newDelay)
        assertEquals(12_000L, second.apply(lines)[0].timeMs + newDelay)
    }

    @Test fun nudgeMovesOneLineAndKeepsOrder() {
        val moved = empty.nudge(lines, 1, -500).apply(lines)
        assertEquals(listOf(10_000L, 19_500L, 110_000L), moved.map { it.timeMs })
        assertEquals(10_050L, empty.nudge(lines, 1, -60_000).apply(lines)[1].timeMs)
    }

    @Test fun storedCorrectionIsDroppedWithAnotherText() {
        val fix = empty.nudge(lines, 0, 500)
        assertEquals(fix, LyricFix.of("text", fix.encode()))
        assertEquals(emptyMap<Int, Long>(), LyricFix.of("other", fix.encode()).offsets)
    }
}
