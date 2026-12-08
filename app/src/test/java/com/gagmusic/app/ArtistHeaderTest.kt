package com.gagmusic.app

import androidx.compose.ui.graphics.toArgb
import com.gagmusic.app.ui.components.artistStats
import com.gagmusic.app.ui.components.artistYears
import com.gagmusic.app.ui.components.fitFontSize
import com.gagmusic.app.ui.components.dominantColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The artist header's two computations that are easy to get wrong and impossible to see
 * in a screenshot: the plural in the stat line, and the colour taken from the artwork.
 */
class ArtistHeaderTest {

    @Test fun theStatsLineUsesFrenchPluralsAndCarriesTheTotalTime() {
        // 53 tracks and 21 releases, 2 h 29 min of music: the time it would take to hear it all.
        assertEquals(listOf("53 titres", "21 sorties", "2 h 29 min"), artistStats(53, 21, 8_940_000))
        assertEquals(listOf("1 titre", "1 sortie", "3 min"), artistStats(1, 1, 180_000))
        assertEquals(listOf("0 titres", "0 sorties"), artistStats(0, 0, 0))
        // A track whose file never gave a duration counts as zero rather than inventing time.
        assertEquals(listOf("4 titres", "2 sorties"), artistStats(4, 2, 0))
    }

    @Test fun theYearsLeaveTheHeaderButAreNotLost() {
        assertEquals("2016—2024", artistYears(2016, 2024))
        assertEquals("2020", artistYears(2020, 2020))
        assertEquals("depuis 2019", artistYears(2019, null))
        assertEquals("jusqu’en 2019", artistYears(null, 2019))
        // A year outside 1000..2999 is a bad tag, not a date: it is dropped silently.
        assertEquals(null, artistYears(0, 9999))
        assertEquals(null, artistYears(null, null))
    }

    @Test fun aNameTooLongForTheBarIsMeasuredDownAndNeverUnderTheFloor() {
        // The rule receives the measurement, so it can be proven without a renderer: a name
        // that needs 40 dp per point can only be set at 5 dp, below the floor, and must stop
        // at the floor instead of vanishing.
        assertEquals(17f, fitFontSize(start = 23f, floor = 12f) { it <= 17f })
        assertEquals(12f, fitFontSize(start = 23f, floor = 12f) { false })
        assertEquals(23f, fitFontSize(start = 23f, floor = 12f) { true })
        // Half-point steps: the first size that fits wins, not the first one rounded down.
        assertEquals(18.5f, fitFontSize(start = 20f, floor = 12f) { it <= 18.5f })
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
