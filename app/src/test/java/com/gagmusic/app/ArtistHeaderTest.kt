package com.gagmusic.app

import androidx.compose.ui.graphics.toArgb
import com.gagmusic.app.ui.components.artistFacts
import com.gagmusic.app.ui.components.dominantColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The artist header's two computations that are easy to get wrong and impossible to see
 * in a screenshot: the plural in the stat line, and the colour taken from the artwork.
 */
class ArtistHeaderTest {

    @Test fun theFactsLineUsesFrenchPluralsAndNeverSays1Albums() {
        assertEquals(listOf("1 titre", "1 sortie", "2020"), artistFacts(1, 1, 2020, 2020))
        assertEquals(listOf("63 titres", "9 sorties", "2016—2024"), artistFacts(63, 9, 2016, 2024))
        assertEquals(listOf("0 titres", "0 sorties"), artistFacts(0, 0, null, null))
    }

    @Test fun theYearRangeFallsBackToAnOpenEndedSentence() {
        assertEquals(listOf("4 titres", "2 sorties", "depuis 2019"), artistFacts(4, 2, 2019, null))
        assertEquals(listOf("4 titres", "2 sorties", "jusqu’en 2019"), artistFacts(4, 2, null, 2019))
        // A year outside 1000..2999 is a bad tag, not a date: it is dropped silently.
        assertEquals(listOf("4 titres", "2 sorties"), artistFacts(4, 2, 0, 9999))
    }

    @Test fun aRedCoverGivesARedAccentAndAGreyOneFallsBack() {
        val red = IntArray(64) { 0xFFE02020.toInt() }
        val accent = dominantColors(red)
        assertTrue("red must stay dominant", accent.red > accent.green && accent.red > accent.blue)

        val green = IntArray(64) { 0xFF20C040.toInt() }
        val greenAccent = dominantColors(green)
        assertTrue("green must stay dominant", greenAccent.green > greenAccent.red)

        // Uniform grey carries no hue at all; the fallback must not be black or invisible.
        val grey = dominantColors(IntArray(64) { 0xFF808080.toInt() })
        assertEquals(0xFF888888.toInt(), grey.toArgb())
    }

    @Test fun transparencyAndGarbagePixelsAreIgnored() {
        val pixels = IntArray(10) { 0x00000000 }
        assertEquals(0xFF888888.toInt(), dominantColors(pixels).toArgb())
        assertEquals(0xFF888888.toInt(), dominantColors(IntArray(0)).toArgb())
    }
}
