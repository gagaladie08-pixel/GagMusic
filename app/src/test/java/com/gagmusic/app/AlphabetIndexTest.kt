package com.gagmusic.app

import com.gagmusic.app.data.Track
import com.gagmusic.app.ui.components.AlphabetIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The alphabet rail is only useful if every track has exactly one reachable bucket and no
 * bucket is a dead end. These are the cases real tags produce: accents, lowercase,
 * numbers, emoji, a leading quote, an empty title.
 */
class AlphabetIndexTest {
    private fun track(id: String, title: String) =
        Track(id, title, "Artiste", "Album", 1, "Artiste", 180_000, 0, 2020, 1, "$id.flac", 1000, "audio/flac")

    @Test fun accentsAndCaseFoldToOneLetter() {
        assertEquals("E", AlphabetIndex.bucketOf("Élévation"))
        assertEquals("E", AlphabetIndex.bucketOf("eaux troubles"))
        // "Œuvre" is not "Euvre": a real ligature has no canonical decomposition, so it
        // falls into the # bucket like any other character the alphabet does not name.
        assertEquals("#", AlphabetIndex.bucketOf("Œuvre"))
        assertEquals("A", AlphabetIndex.bucketOf("  Aya Nakamura"))
    }

    @Test fun digitsAndPunctuationShareTheHashBucket() {
        assertEquals("#", AlphabetIndex.bucketOf("1989"))
        assertEquals("#", AlphabetIndex.bucketOf("\"Heroes\""))
        assertEquals("#", AlphabetIndex.bucketOf("...Baby"))
        assertEquals("#", AlphabetIndex.bucketOf("🎵 Intro"))
        assertEquals("#", AlphabetIndex.bucketOf(""))
    }

    @Test fun theRailOnlyOffersLettersThatHaveTracks() {
        val tracks = listOf(track("1", "Alpha"), track("2", "Bravo"), track("3", "Bravo bis"), track("4", "Élévation"))
        // D, C, Z are absent and must not appear: a rail full of dead letters is worse than none.
        // "Bravo" and "Bravo bis" share one bucket: the rail names a letter, not a row.
        assertEquals(listOf("A", "B", "E"), AlphabetIndex.buckets(tracks))
        // "Élévation" is still there, so E stays in the rail next to the new # bucket.
        assertEquals(listOf("#", "A", "B", "E"), AlphabetIndex.buckets(tracks + track("5", "1999")))
    }

    @Test fun aPositionIsNullWhenTheBucketIsEmptyInsteadOfZero() {
        val tracks = listOf(track("1", "Alpha"), track("2", "Bravo"))
        assertEquals(1, AlphabetIndex.positionOf(tracks, "B"))
        // Returning 0 here would silently send the list back to the top on a dead tap.
        assertNull(AlphabetIndex.positionOf(tracks, "Z"))
    }
}
