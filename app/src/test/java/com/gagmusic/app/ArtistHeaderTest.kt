package com.gagmusic.app

import androidx.compose.ui.graphics.toArgb
import com.gagmusic.app.data.ArtistGroup
import com.gagmusic.app.data.CatalogSort
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.sortArtists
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

    @Test fun thePlaysSortPutsListenedArtistsFirstAndkeepsTheRestAlphabetical() {
        fun track(id: String, artist: String) = Track(
            id = id, title = "Titre $id", artist = artist, album = "Album", albumId = 1,
            albumArtist = artist, durationMs = 180_000, dateAdded = 0, year = 2020, number = 1,
            fileName = "$id.flac", size = 1_000, mimeType = "audio/flac",
        )
        val groups = listOf(
            ArtistGroup("zoe", "Zoé", listOf(track("z1", "Zoé"))),
            ArtistGroup("aya", "Aya", listOf(track("a1", "Aya"), track("a2", "Aya"))),
            ArtistGroup("bea", "Bea", listOf(track("b1", "Bea"))),
        )
        val counts = mapOf("a1" to 4, "a2" to 1, "z1" to 9)
        // Zoé has the most plays, Aya is next, Bea has none: played artists before unplayed ones.
        assertEquals(listOf("Zoé", "Aya", "Bea"), sortArtists(groups, CatalogSort.MOST_PLAYS, counts).map { it.name })
        // Without any history, the order is the alphabetical one rather than an arbitrary one.
        assertEquals(listOf("Aya", "Bea", "Zoé"), sortArtists(groups, CatalogSort.MOST_PLAYS, emptyMap()).map { it.name })
    }

    @Test fun theViewSwitchLoopsRowsTwoThreeFourAndBack() {
        var columns = 0
        val seen = mutableListOf(columns)
        repeat(4) { columns = com.gagmusic.app.data.GridView.next(columns); seen += columns }
        assertEquals(listOf(0, 2, 3, 4, 0), seen)
        // A stored value that is not a step (an old preference, a hand-edited file) returns to
        // the rows rather than freezing the button on a state the screen cannot draw. Note
        // that asking from the rows themselves moves to two columns: the loop must advance.
        assertEquals(0, com.gagmusic.app.data.GridView.next(7))
        assertEquals(2, com.gagmusic.app.data.GridView.next(0))
    }

    @Test fun aBadgeAbbreviatesOnlyWhenItWouldNotFit() {
        assertEquals("0", com.gagmusic.app.data.compactCount(0))
        assertEquals("82", com.gagmusic.app.data.compactCount(82))
        assertEquals("999", com.gagmusic.app.data.compactCount(999))
        // French puts a comma before the decimals; a round thousand keeps its ".0" trimmed
        // to " k", which is why the locale has to be explicit in the implementation.
        assertEquals("1 k", com.gagmusic.app.data.compactCount(1000))
        assertEquals("1,3 k", com.gagmusic.app.data.compactCount(1284))
    }
}
