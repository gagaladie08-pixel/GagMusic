package com.gagmusic.app

import com.gagmusic.app.data.ArtistCredit
import com.gagmusic.app.data.ArtistCredits
import com.gagmusic.app.data.ArtistSplit
import com.gagmusic.app.data.CatalogChoices
import com.gagmusic.app.data.LocalData
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.artistGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bug seen on screen: two cards both labelled "Aya Nakamura" (48 and 5 tracks), and
 * "Rihanna" twice (34 and 6 tracks). The card was keyed by `mbid:<uuid>` whenever a tag
 * carried an id, so two ids for one spelling produced two cards with the same name.
 *
 * The rule now: the name is the identity, an id is an annotation. These tests fix the two
 * halves of that rule, plus the guest-list splitting that produced "DJ Khaled, Rihanna, …".
 */
class ArtistIdentityTest {
    private val aya2016 = "11111111-1111-1111-1111-111111111111"
    private val aya2024 = "22222222-2222-2222-2222-222222222222"

    private fun track(id: String, artist: String, credits: List<ArtistCredit> = emptyList()) = Track(
        id = id, title = "Titre $id", artist = artist, album = "Album", albumId = 1, albumArtist = artist,
        durationMs = 200_000, dateAdded = 0, year = 2020, number = 1, fileName = "$id.mp3",
        size = 1_000, mimeType = "audio/mpeg", credits = credits,
    )

    private fun names(tracks: List<Track>, split: ArtistSplit = ArtistSplit.SMART) =
        artistGroups(tracks, CatalogChoices(), split).map { it.name }.sorted()

    private fun assertSame(expected: List<*>, actual: List<*>) =
        assertEquals(expected.joinToString(" | "), actual.joinToString(" | "))

    // -- One name, one card, whatever the tags say --

    @Test fun twoMusicBrainzIdsForOneSpellingGiveOneCard() {
        val tracks = listOf(
            track("1", "Aya Nakamura", listOf(ArtistCredit("Aya Nakamura", aya2016))),
            track("2", "Aya Nakamura", listOf(ArtistCredit("Aya Nakamura", aya2016))),
            track("3", "Aya Nakamura", listOf(ArtistCredit("Aya Nakamura", aya2024))),
        )
        val groups = artistGroups(tracks, CatalogChoices(), ArtistSplit.SMART)
        assertSame(listOf("Aya Nakamura"), groups.map { it.name })
        assertEquals("all three files on one card", 3, groups.single().tracks.size)
    }

    @Test fun theMostFrequentIdBecomesTheCardIdentity() {
        // Two files carry the old id, one carries the new one: the majority must win.
        val groups = artistGroups(listOf(
            track("1", "Aya Nakamura", listOf(ArtistCredit("Aya Nakamura", aya2016))),
            track("2", "Aya Nakamura", listOf(ArtistCredit("Aya Nakamura", aya2016))),
            track("3", "Aya Nakamura", listOf(ArtistCredit("Aya Nakamura", aya2024))),
        ), CatalogChoices(), ArtistSplit.SMART)
        val group = groups.single()
        assertEquals(aya2016, group.mbid)
        assertTrue("ambiguity is flagged, not hidden", group.ambiguousMbid)
        assertSame(listOf(aya2016, aya2024), group.ids)
    }

    @Test fun aSingleIdStaysTheIdentityWithoutAmbiguity() {
        val group = artistGroups(listOf(
            track("1", "Rihanna", listOf(ArtistCredit("Rihanna", aya2016))),
            track("2", "Rihanna", listOf(ArtistCredit("Rihanna", aya2016))),
        ), CatalogChoices(), ArtistSplit.SMART).single()
        assertEquals(aya2016, group.mbid)
        assertFalse(group.ambiguousMbid)
        assertEquals(1, group.ids.size)
    }

    @Test fun aMergedCardKeepsTheBiographySavedUnderItsName() {
        // Existing users have a biography saved under "aya nakamura". Merging two cards that
        // both carry that name must not lose it — that is the whole point of keying by name.
        val data = LocalData(artists = mapOf("aya nakamura" to com.gagmusic.app.data.ArtistNote(biography = "Bio locale")))
        val group = artistGroups(listOf(
            track("1", "Aya Nakamura", listOf(ArtistCredit("Aya Nakamura", aya2016))),
            track("2", "Aya Nakamura", listOf(ArtistCredit("Aya Nakamura", aya2016))),
        ), CatalogChoices(), ArtistSplit.SMART).single()
        assertEquals("aya nakamura", group.id)
        assertTrue("a single id may reuse the name profile", group.inheritLegacy)
        assertEquals("Bio locale", com.gagmusic.app.data.artistNote(group, data).biography)
    }

    @Test fun twoDifferentSpellingsStayTwoCards() {
        // The opposite mistake would be worse: merging different people because they look close.
        val groups = artistGroups(listOf(
            track("1", "Rihanna", listOf(ArtistCredit("Rihanna", aya2016))),
            track("2", "Rihanna Fenty", listOf(ArtistCredit("Rihanna Fenty", aya2024))),
        ), CatalogChoices(), ArtistSplit.SMART)
        assertSame(listOf("Rihanna", "Rihanna Fenty"), groups.map { it.name })
        assertTrue("a space is never a separator", groups.all { !it.name.contains(",") })
    }

    // -- Guest lists that used to fail every separator --

    @Test fun aNineNameGuestListIsSplitInsteadOfAggregated() {
        val nine = listOf("DJ Khaled", "Rihanna", "Bryson Tiller", "Big Sean", "Jeremih",
            "Wale", "Meek Mill", "Rick Ross", "Lil Wayne")
        val group = artistGroups(listOf(
            track("1", nine.joinToString(", "), listOf(ArtistCredit(nine.joinToString(", ")))),
        ), CatalogChoices(), ArtistSplit.SMART)
        assertSame(nine.sorted(), group.map { it.name }.sorted())
    }

    @Test fun aMixedSeparatorLineIsCutOnTheReadingWithMostPeople() {
        // "A, B & C" used to split on `&` first and produce the card "A, B" next to "C".
        val groups = artistGroups(listOf(
            track("1", "Calvin Harris, Dua Lipa & Young Thug",
                listOf(ArtistCredit("Calvin Harris, Dua Lipa & Young Thug"))),
        ), CatalogChoices(), ArtistSplit.SMART)
        assertSame(listOf("Calvin Harris", "Dua Lipa", "Young Thug"), groups.map { it.name }.sorted())
        assertTrue("no aggregated card", groups.none { it.name.contains(",") })
    }

    @Test fun aSingleLetterOnlySplitsWhenEveryParticipantIsAKnownArtist() {
        // The protection from before must survive: `A` alone could be an initial, so the
        // whole string stays unless EVERY one-letter piece is already an indexed artist.
        assertSame(listOf("A, B"), ArtistCredits.parse("A, B").map { it.name })
        assertSame(listOf("A, B"), ArtistCredits.parse("A, B", setOf("a")).map { it.name })
        assertSame(listOf("A", "B"), ArtistCredits.parse("A, B", setOf("a", "b")).map { it.name })
    }

    @Test fun aSixteenNameCreditIsAcceptedAndASeventeenthIsRefused() {
        val sixteen = (1..16).map { "Artiste Numéro $it" }
        assertSame(sixteen, ArtistCredits.parse(sixteen.joinToString(", ")).map { it.name })
        // Beyond the shared ceiling nothing is invented: the string stays whole.
        val seventeen = (1..17).map { "Artiste Numéro $it" }
        assertSame(listOf(seventeen.joinToString(", ")), ArtistCredits.parse(seventeen.joinToString(", ")).map { it.name })
    }

    @Test fun splittingNeverInventsEmptyOrDuplicatePeople() {
        val parsed = ArtistCredits.parse("Rihanna, , Rihanna, Drake ,, Drake")
        assertSame(listOf("Rihanna", "Drake"), parsed.map { it.name })
    }
}
