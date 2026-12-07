package com.gagmusic.app

import com.gagmusic.app.data.ArtistCredit
import com.gagmusic.app.data.ArtistSplit
import com.gagmusic.app.data.CatalogChoices
import com.gagmusic.app.data.NameDefect
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.artistNameKey
import com.gagmusic.app.data.artistGroups
import com.gagmusic.app.data.isInvisible
import com.gagmusic.app.data.reportName
import com.gagmusic.app.data.swappedPersonName
import com.gagmusic.app.data.withoutInvisible
import com.gagmusic.app.ui.screens.diagnosticReport
import com.gagmusic.app.ui.screens.diagnosticRows
import com.gagmusic.app.ui.screens.revealInvisible
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The second round of duplicates, after the name-keyed cards of 0.5.3 were already shipped.
 *
 * The screenshots showed "Aya Nakamura" twice while one card displayed the initials "AN" and
 * the other "N", and "Beyoncé" twice while one card displayed no initial at all. Initials come
 * from `title.split(' ').take(2)`, so the two cards could not hold the same string: the stored
 * names contained characters that occupy a position but draw nothing. `String.trim()` stops at
 * code point U+0020 and leaves all of them.
 */
class InvisibleNameTest {
    private fun track(id: String, artist: String) = Track(
        id = id, title = "Titre $id", artist = artist, album = "Album", albumId = 1, albumArtist = artist,
        durationMs = 200_000, dateAdded = 0, year = 2020, number = 1, fileName = "$id.mp3",
        size = 1_000, mimeType = "audio/mpeg", credits = listOf(ArtistCredit(artist)),
    )

    private fun cards(vararg names: String) =
        artistGroups(names.mapIndexed { index, name -> track("$index", name) }, CatalogChoices(), ArtistSplit.SMART)

    private fun assertSame(expected: List<*>, actual: List<*>) =
        assertEquals(expected.joinToString(" | "), actual.joinToString(" | "))

    // -- The characters themselves --

    @Test fun aByteOrderMarkIsRemovedAndCountsAsInvisible() {
        assertTrue('\uFEFF'.isInvisible())
        assertTrue('\u200B'.isInvisible())
        assertTrue('\u00A0'.isInvisible())
        assertFalse('B'.isInvisible())
        assertEquals("Beyoncé", "\uFEFFBeyoncé".withoutInvisible())
        assertEquals("Beyoncé", "Beyoncé\u200B".withoutInvisible())
    }

    @Test fun aRunOfInvisibleCharactersNeverLeavesADoubleSpace() {
        // The first version produced "Aya  Nakamura" here: two separators, two spaces, two keys.
        assertEquals("Aya Nakamura", "Aya\u200B Nakamura".withoutInvisible())
        assertEquals("Aya Nakamura", "Aya \u200B Nakamura".withoutInvisible())
        assertEquals("Aya Nakamura", "Aya\u00A0Nakamura".withoutInvisible())
        assertEquals("Aya Nakamura", "  Aya\u200B  Nakamura  ".withoutInvisible())
    }

    @Test fun accentsArePreservedBecauseTheyAreVisible() {
        assertEquals("Beyoncé", "Beyoncé".withoutInvisible())
        assertEquals("Aya Nakamura", "Aya Nakamura".withoutInvisible())
    }

    // -- What the screenshots showed --

    @Test fun aByteOrderMarkDoesNotCreateASecondCard() {
        val groups = cards("Beyoncé", "\uFEFFBeyoncé")
        assertSame(listOf("Beyoncé"), groups.map { it.name })
        assertEquals("both files on one card", 2, groups.single().tracks.size)
    }

    @Test fun aZeroWidthSpaceDoesNotCreateASecondCard() {
        val groups = cards("Yoncé", "Yoncé\u200B", "\u200BYoncé")
        assertSame(listOf("Yoncé"), groups.map { it.name })
        assertEquals(3, groups.single().tracks.size)
    }

    @Test fun theDisplayedNameNoLongerStartsWithAnInvisibleCharacter() {
        // A leading invisible character made Artwork draw no initial at all.
        val group = cards("\uFEFFBeyoncé").single()
        assertEquals("B", group.name.take(1))
        assertEquals("B", group.name.split(' ').first().first().toString())
    }

    // -- Reversed "Last, First" --

    @Test fun aReversedNameJoinsTheNaturalSpellingWhenItExists() {
        val groups = cards("Aya Nakamura", "\uFEFFAya Nakamura", "Nakamura, Aya")
        assertSame(listOf("Aya Nakamura"), groups.map { it.name })
        assertEquals(3, groups.single().tracks.size)
    }

    @Test fun aBandsNameIsNeverReversed() {
        assertNull(swappedPersonName("Tyler, The Creator"))
        assertNull(swappedPersonName("Earth, Wind & Fire"))
        assertNull(swappedPersonName("Crosby, Stills, Nash & Young"))
        assertEquals("Aya Nakamura", swappedPersonName("Nakamura, Aya"))
        // A single letter is an initial, not a name to move.
        assertNull(swappedPersonName("R, Aya"))
    }

    @Test fun twoGenuinelyDifferentArtistsAreStillTwoCards() {
        assertSame(listOf("Rihanna", "Rihanna Fenty"), cards("Rihanna", "Rihanna Fenty").map { it.name })
    }

    // -- The diagnostic screen --

    @Test fun theDiagnosticFlagsOnlyTheFragileNames() {
        // "Beyoncé" is clean; the BOM spelling is the fragile one. The card is now single and
        // its displayed name clean, so the evidence has to come from the raw spellings.
        val groups = cards("Beyoncé", "\uFEFFBeyoncé ", "Taylor Swift")
        val rows = diagnosticRows(groups, groups.map { it.name.artistNameKey() }.toSet())
        assertEquals(1, rows.size)
        assertTrue(rows.single().defects.contains(NameDefect.INVISIBLE))
        assertTrue(rows.single().defects.contains(NameDefect.OUTER_SPACE))
        assertTrue("the raw spelling is what is reported", rows.single().raw.contains('\uFEFF'))
    }

    @Test fun aCleanLibrarySaysSoInsteadOfShowingAnEmptyList() {
        val groups = cards("Rihanna", "Taylor Swift")
        assertEquals(0, diagnosticRows(groups, groups.map { it.name.artistNameKey() }.toSet()).size)
    }

    @Test fun theReportRevealsTheCodePointInsteadOfHidingIt() {
        assertEquals("<U+FEFF>Beyoncé", revealInvisible("\uFEFFBeyoncé"))
        assertEquals("Aya<U+200B> Nakamura", revealInvisible("Aya\u200B Nakamura"))
        val groups = cards("\uFEFFBeyoncé")
        val text = diagnosticReport(diagnosticRows(groups, setOf("beyoncé")))
        assertTrue("the invisible code point appears literally", text.contains("<U+FEFF>Beyoncé"))
        assertTrue("the cause is named", text.contains("caractère invisible"))
    }

    @Test fun aNormalSpaceAtTheEdgesIsAlsoReported() {
        val report = reportName("  Rihanna ")
        assertTrue(report.defects.contains(NameDefect.OUTER_SPACE))
        assertEquals("Rihanna", report.cleaned)
        assertTrue(report.fragile)
    }
}
