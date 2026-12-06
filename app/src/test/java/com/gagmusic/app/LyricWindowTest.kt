package com.gagmusic.app

import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.ui.components.lyricWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricWindowTest {
    private val lines = listOf(
        LyricLine(0, "Première ligne"),
        LyricLine(1000, "Deuxième ligne"),
        LyricLine(2000, "Troisième ligne"),
        LyricLine(3000, "Quatrième ligne"),
    )

    @Test fun theWindowHoldsTheLineBeforeAtAndAfter() {
        val window = lyricWindow(lines, 1)
        assertEquals("Première ligne", window.previous)
        assertEquals("Deuxième ligne", window.current)
        assertEquals("Troisième ligne", window.next)
    }

    @Test fun theFirstLineHasNoPreviousButKeepsTheNext() {
        val window = lyricWindow(lines, 0)
        assertNull(window.previous)
        assertEquals("Première ligne", window.current)
        assertEquals("Deuxième ligne", window.next)
    }

    @Test fun theLastLineHasNoNextButKeepsThePrevious() {
        val window = lyricWindow(lines, lines.lastIndex)
        assertEquals("Troisième ligne", window.previous)
        assertEquals("Quatrième ligne", window.current)
        assertNull(window.next)
    }

    @Test fun blankLinesAreSkippedInsteadOfRenderingEmptyRows() {
        val withGap = listOf(
            LyricLine(0, "A"),
            LyricLine(1000, "   "),
            LyricLine(2000, "B"),
            LyricLine(3000, ""),
            LyricLine(4000, "C"),
        )
        val window = lyricWindow(withGap, 2)
        assertEquals("A", window.previous)     // skips the blank line in between
        assertEquals("B", window.current)
        assertEquals("C", window.next)
    }

    @Test fun aBlankCurrentLineStillYieldsAWindow() {
        val withGap = listOf(LyricLine(0, "A"), LyricLine(1000, ""), LyricLine(2000, "B"))
        val window = lyricWindow(withGap, 1)
        assertNull(window.current)
        assertEquals("A", window.previous)
        assertEquals("B", window.next)
    }

    @Test fun emptyLyricsProduceAnEmptyWindowAndNoCrash() {
        listOf(emptyList<LyricLine>(), listOf(LyricLine(0, "")), listOf(LyricLine(0, "  "))).forEach { value ->
            assertTrue(lyricWindow(value, 0).isEmpty)
        }
    }

    @Test fun outOfRangeIndicesNeverThrow() {
        listOf(-5, 99, 1000).forEach { index ->
            assertTrue("index $index", lyricWindow(lines, index).isEmpty)
        }
    }
}
