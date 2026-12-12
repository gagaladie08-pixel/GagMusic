package com.gagmusic.app

import com.gagmusic.app.data.ArtistCredit
import com.gagmusic.app.data.ArtistCredits
import com.gagmusic.app.data.ArtistSplit
import com.gagmusic.app.data.CatalogChoices
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.artistGroups
import com.gagmusic.app.playback.repeatTimesChoices
import com.gagmusic.app.ui.screens.plural
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bug seen on screen: "Rihanna, Drake", "Eminem, Rihanna, Kanye…" and "Shakira, Rihanna"
 * appeared as five separate cards next to a correctly split "Rihanna". Cause: credits read
 * from the file tags were used verbatim, so only the hand-written artist string was split.
 * These tests pin both paths down.
 */
class ArtistCreditSplitTest {
    private fun track(id: String, artist: String, credits: List<ArtistCredit> = emptyList()) = Track(
        id = id, title = "Titre $id", artist = artist, album = "Album", albumId = 1, albumArtist = artist,
        durationMs = 200_000, dateAdded = 0, year = 2020, number = 1, fileName = "$id.mp3",
        size = 1_000, mimeType = "audio/mpeg", credits = credits,
    )

    private fun names(tracks: List<Track>, split: ArtistSplit = ArtistSplit.SMART) =
        artistGroups(tracks, CatalogChoices(), split).map { it.name }.sorted()

    /** Compares contents, never the concrete List class (JUnit fails on Arrays$ArrayList vs ArrayList). */
    private fun assertSame(expected: List<*>, actual: List<*>) =
        assertEquals(expected.joinToString(" | "), actual.joinToString(" | "))

    // -- The actual regression --

    @Test fun aTagHoldingTwoPeopleIsSplitIntoSeparateArtists() {
        // Tags usually store "Rihanna, Drake" in one ARTISTS value.
        val tagged = track("1", "Rihanna, Drake", listOf(ArtistCredit("Rihanna, Drake")))
        assertSame(listOf("Drake", "Rihanna"), names(listOf(tagged)))
    }

    @Test fun aThreeNameTagDoesNotProduceOneCombinedCard() {
        val tagged = track("1", "Eminem, Rihanna, Kanye West", listOf(ArtistCredit("Eminem, Rihanna, Kanye West")))
        val result = names(listOf(tagged))
        assertSame(listOf("Eminem", "Kanye West", "Rihanna"), result)
        assertTrue("no combined card", result.none { it.contains(",") })
    }

    @Test fun severalTracksShareTheSameArtistCardsInsteadOfDuplicatingThem() {
        val tracks = listOf(
            track("1", "Rihanna, Drake", listOf(ArtistCredit("Rihanna, Drake"))),
            track("2", "Rihanna, Mikky Ekko", listOf(ArtistCredit("Rihanna, Mikky Ekko"))),
            track("3", "Shakira, Rihanna", listOf(ArtistCredit("Shakira, Rihanna"))),
        )
        val groups = artistGroups(tracks, CatalogChoices(), ArtistSplit.SMART)
        val rihanna = groups.single { it.name == "Rihanna" }
        assertEquals("all three tracks belong to one Rihanna card", 3, rihanna.tracks.size)
        assertSame(listOf("Drake", "Mikky Ekko", "Rihanna", "Shakira"), groups.map { it.name }.sorted())
    }

    @Test fun aSingleArtistTagStaysIntact() {
        val tagged = track("1", "Rihanna", listOf(ArtistCredit("Rihanna")))
        assertSame(listOf("Rihanna"), names(listOf(tagged)))
    }

    @Test fun anAccentedPairIsSplitWithoutLosingDiacritics() {
        val tagged = track("1", "Beyoncé, J Balvin", listOf(ArtistCredit("Beyoncé, J Balvin")))
        assertSame(listOf("Beyoncé", "J Balvin"), names(listOf(tagged)))
    }

    @Test fun protectedNamesAreNeverCutEvenWhenTheyContainASeparator() {
        val tagged = track("1", "Earth, Wind & Fire", listOf(ArtistCredit("Earth, Wind & Fire")))
        assertSame(listOf("Earth, Wind & Fire"), names(listOf(tagged)))
    }

    @Test fun aMusicBrainzIdIsKeptOnlyWhenTheCreditIsNotSplit() {
        val single = ArtistCredits.forTrack(track("1", "Rihanna", listOf(ArtistCredit("Rihanna", "abc-123"))))
        assertSame(listOf(ArtistCredit("Rihanna", "abc-123")), single)
        // A single id cannot describe two people: the split drops it instead of duplicating it.
        val pair = ArtistCredits.forTrack(track("2", "Rihanna, Drake", listOf(ArtistCredit("Rihanna, Drake", "abc-123"))))
        assertSame(listOf("Rihanna", "Drake"), pair.map { it.name })
        assertTrue(pair.all { it.mbid.isBlank() })
    }

    @Test fun aManualChoiceAlwaysWins() {
        val chosen = CatalogChoices(artists = mapOf("1" to listOf(ArtistCredit("Rihanna"), ArtistCredit("Drake"))))
        assertSame(listOf("Drake", "Rihanna"),
            ArtistCredits.forTrack(track("1", "Rihanna, Drake"), chosen).map { it.name }.sorted())
    }

    // -- The user's own setting --

    @Test fun keepingTheTagWholeProducesOneCardPerWrittenArtist() {
        val tagged = track("1", "Rihanna, Drake", listOf(ArtistCredit("Rihanna, Drake")))
        assertSame(listOf("Rihanna, Drake"), names(listOf(tagged), ArtistSplit.TAG))
    }

    // -- Small format details seen in the screenshot --

    @Test fun frenchPluralsNeverSayOneTitres() {
        assertEquals("0 titre", plural(0, "titre"))
        assertEquals("1 titre", plural(1, "titre"))
        assertEquals("2 titres", plural(2, "titre"))
        assertEquals("16 sorties", plural(16, "sortie"))
    }

    @Test fun theSuggestedRepeatCountsAreStillShortcuts() {
        assertSame(listOf(2, 3, 5, 10), repeatTimesChoices)
    }
}
