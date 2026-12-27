package com.gagmusic.app

import com.gagmusic.app.filrouge.*
import org.junit.Assert.*
import org.junit.Test

class FilRougeTest {
    @Test fun unigramPicksTheBestSplit() {
        val vocab = listOf("<s>", "<pad>", "</s>", "<unk>", "\u2581am", "our", "\u2581", "a", "m", "o", "u", "r")
        val scores = floatArrayOf(0f, 0f, 0f, 0f, -1f, -1f, -3f, -3f, -3f, -3f, -3f, -3f)
        val tokenizer = UnigramTokenizer(vocab.withIndex().associate { it.value to it.index }, scores, 3, 0, 2)
        assertArrayEquals(longArrayOf(0, 4, 5, 2), tokenizer.encode("  amour "))
        assertArrayEquals(longArrayOf(0, 6, 3, 2), tokenizer.encode("zz"))
    }

    @Test fun bpeMergesByRankAndFallsBackToBytes() {
        val vocab = listOf("\u2581", "a", "b", "\u2581a", "\u2581ab", "<0xC3>", "<0xA9>").withIndex().associate { it.value to it.index }
        val ranks = mapOf("\u2581 a" to 0, "\u2581a b" to 1)
        val tokenizer = BpeTokenizer(vocab, ranks, 99, 100, 101)
        assertArrayEquals(longArrayOf(100, 4, 101), tokenizer.encode("\u2581ab"))
        assertArrayEquals(longArrayOf(100, 5, 6, 101), tokenizer.encode("é"))
    }

    @Test fun lyricsAreCutIntoVersesWithoutTimeTags() {
        val verses = passagesOf("[00:01.00]Première ligne ici\nSeconde ligne ici\n\n[Chorus]\nUn refrain assez long")
        assertEquals(listOf("Première ligne ici\nSeconde ligne ici", "Un refrain assez long"), verses)
        assertEquals("Première ligne ici / Seconde ligne ici", excerptOf(verses[0]))
        assertTrue(passagesOf("").isEmpty())
    }

    @Test fun theSeedComesFirstAndFarSongsAreDropped() {
        val rows = listOf(ThreadTrack("a", "", .90f), ThreadTrack("b", "", .88f), ThreadTrack("c", "", .50f), ThreadTrack("s", "", .60f))
        assertEquals(listOf("a", "b"), selectResults(rows, .04f).map { it.trackId })
        assertEquals(listOf("s", "a", "b"), selectResults(rows, .04f, "s").map { it.trackId })
    }

    @Test fun aClearThemeIsNotAsked() {
        val scores = THEMES.take(3).mapIndexed { i, theme -> theme to .5f - i * .001f }
        assertEquals(3, chooseThemes(scores, .02f).size)
        assertEquals(1, chooseThemes(listOf(THEMES[0] to .9f, THEMES[1] to .5f), .02f).size)
    }

    @Test fun onlyUnkeptThreadsExpire() {
        val thread = FilThread("1", "n", "t", EmbedModel.E5_SMALL, emptyList(), 0, 0, false)
        assertTrue(thread.expired(THREAD_LIFETIME_MS + 1))
        assertFalse(thread.expired(THREAD_LIFETIME_MS))
        assertFalse(thread.copy(kept = true).expired(THREAD_LIFETIME_MS + 1))
    }
}
