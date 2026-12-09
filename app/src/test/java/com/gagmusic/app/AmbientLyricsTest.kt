package com.gagmusic.app

import com.gagmusic.app.ambient.AmbientLyricKind
import com.gagmusic.app.ambient.activeLineIndex
import com.gagmusic.app.ambient.ambientScene
import com.gagmusic.app.ambient.lineProgress
import com.gagmusic.app.ambient.untimedFocus
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.data.LyricTiming
import com.gagmusic.app.data.SavedLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The night screen must never show the wrong verse.
 *
 * These rules decide, from what the library actually holds, whether a line can be followed,
 * where we are in it, and when a translation must be dropped instead of shifted.
 */
class AmbientLyricsTest {

    private val lrc = """
        [00:00.00]Intro
        [00:04.50]Premier vers
        [00:09.00]Deuxième vers
        [00:13.00]Dernier vers
    """.trimIndent()

    private fun lyrics(original: String, french: String = "", timing: String = "") =
        SavedLyrics(original = original, french = french, originalTiming = timing)

    @Test
    fun `une ligne datee donne un texte suivi`() {
        val scene = ambientScene(lyrics(lrc), durationMs = 180_000)
        assertEquals(AmbientLyricKind.TIMED, scene.kind)
        assertEquals(4, scene.lines.size)
        assertTrue(scene.timed)
    }

    @Test
    fun `la ligne courante suit la position exacte`() {
        val lines = ambientScene(lyrics(lrc)).lines
        assertEquals(0, activeLineIndex(lines, 0))
        assertEquals(0, activeLineIndex(lines, 4_499))
        assertEquals(1, activeLineIndex(lines, 4_500))
        assertEquals(3, activeLineIndex(lines, 900_000))
    }

    @Test
    fun `le premier instant de la piste ne saute pas la premiere ligne`() {
        val lines = listOf(LyricLine(0, "Premier"), LyricLine(5_000, "Second"))
        assertEquals(0, activeLineIndex(lines, 0))
        assertEquals(0, activeLineIndex(lines, 4_999))
        assertEquals(1, activeLineIndex(lines, 5_000))
    }

    @Test
    fun `avant le premier vers il n y a rien a chanter`() {
        // A file whose first stamp is at 4 s must show a rest for the first four seconds,
        // not the opening line: otherwise the screen announces words that are not sung yet.
        val lines = listOf(LyricLine(4_000, "Premier"), LyricLine(8_000, "Second"))
        assertEquals(-1, activeLineIndex(lines, 0))
        assertEquals(-1, activeLineIndex(lines, 3_999))
        assertEquals(0, activeLineIndex(lines, 4_000))
    }

    @Test
    fun `le progrès d une ligne sans fin connue s arrête à la suivante`() {
        val lines = listOf(LyricLine(0, "Un"), LyricLine(4_000, "Deux"))
        assertEquals(.5f, lineProgress(lines, 0, 2_000, 200_000), .001f)
        assertEquals(1f, lineProgress(lines, 0, 4_000, 200_000), .001f)
        // The last line counts as complete when nothing else is known: it must not freeze at 0.
        assertEquals(1f, lineProgress(lines, 1, 4_000, 0), .001f)
    }

    @Test
    fun `le progrès au mot est utilisé quand le fournisseur l a donné`() {
        val timed = LyricTiming.line(0, "bonjour le monde", listOf(
            com.gagmusic.app.data.TimedToken("bonjour", 0, 1_000),
            com.gagmusic.app.data.TimedToken("le monde", 1_000, 3_000),
        ))
        val lines = listOf(timed)
        // At the first instant of the line the bar is empty, not full: progress measures what
        // has been sung, and nothing has been sung yet.
        assertEquals(0f, lineProgress(lines, 0, 0, 10_000), .001f)
        assertEquals(.5f, lineProgress(lines, 0, 2_000, 10_000), .001f)
        assertEquals(1f, lineProgress(lines, 0, 3_000, 10_000), .001f)
    }

    @Test
    fun `un texte sans horodatage défile au rythme de la piste`() {
        val plain = "Un\nDeux\nTrois\nQuatre"
        val (rows, first) = untimedFocus(plain, 0, 40_000)
        assertEquals(4, rows.size)
        assertEquals(0, first)
        assertEquals(0, untimedFocus(plain, 9_999, 40_000).second)
        assertEquals(1, untimedFocus(plain, 10_000, 40_000).second)
        assertEquals(3, untimedFocus(plain, 39_999, 40_000).second)
        assertEquals(3, untimedFocus(plain, 400_000, 40_000).second)
    }

    @Test
    fun `une traduction decalee est ecartee plutot que posee sous le mauvais vers`() {
        val shifted = "[00:00.00]Un seul\n[00:03.00]vers français"
        val scene = ambientScene(lyrics(lrc, french = shifted))
        assertTrue("la traduction ne doit pas être alignée de force", scene.translation.isEmpty())

        val aligned = "[00:00.00]Intro\n[00:04.50]First\n[00:09.00]Second\n[00:13.00]Last"
        assertEquals(4, ambientScene(lyrics(lrc, french = aligned)).translation.size)
    }

    @Test
    fun `aucune parole donne l etat vide et non un ecran blanc`() {
        val scene = ambientScene(null)
        assertEquals(AmbientLyricKind.NONE, scene.kind)
        assertTrue(!scene.hasLyrics)

        val blank = ambientScene(SavedLyrics(original = "   "))
        assertEquals(AmbientLyricKind.NONE, blank.kind)
    }

    @Test
    fun `un texte present mais sans horodatage reste une lecture et non un silence`() {
        val scene = ambientScene(lyrics("Des mots\nsans heures"), durationMs = 120_000)
        assertEquals(AmbientLyricKind.UNTIMED, scene.kind)
        assertTrue(scene.hasLyrics)
        assertTrue(!scene.timed)
    }

    @Test
    fun `le texte reste la source et non une copie figee`() {
        // Recomputing the scene from the same lyrics must give the same lines: no hidden state.
        val first = ambientScene(lyrics(lrc))
        val second = ambientScene(lyrics(lrc))
        assertEquals(first.lines, second.lines)
    }
}
