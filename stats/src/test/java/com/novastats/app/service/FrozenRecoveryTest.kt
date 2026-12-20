package com.novastats.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ♻️ Récupération du temps écouté pendant un gel du process.
 * Toutes les décisions sont pures : aucun Android requis.
 */
class FrozenRecoveryTest {

    private val mark = FrozenRecovery.Mark(
        atElapsed = 1_000L,
        title = "Hush",
        artist = "XLOV",
        sourceApp = "com.msob7y.namida",
        positionMs = 10_000L,
        startedAt = 900L
    )

    private fun evaluate(
        positionMs: Long?,
        gapMs: Long = 60_000L,
        durationMs: Long? = 200_000L,
        title: String = "Hush",
        artist: String? = "XLOV",
        sourceApp: String = "com.msob7y.namida"
    ) = FrozenRecovery.evaluate(
        mark = mark,
        title = title,
        artist = artist,
        sourceApp = sourceApp,
        positionMs = positionMs,
        durationMs = durationMs,
        nowElapsed = mark.atElapsed + gapMs
    )

    @Test
    fun `sans repere rien n_est recupere`() {
        val d = FrozenRecovery.evaluate(
            mark = null, title = "Hush", artist = "XLOV", sourceApp = "app",
            positionMs = 50_000L, durationMs = 200_000L, nowElapsed = 100_000L
        )
        assertEquals(0L, d.creditMs)
        assertFalse(d.recovered)
    }

    @Test
    fun `position avancee pendant le gel - tout est recupere`() {
        val d = evaluate(positionMs = 70_000L)
        assertTrue(d.recovered)
        assertEquals(60_000L, d.creditMs)
        assertEquals(60_000L, d.gapMs)
    }

    @Test
    fun `titre different - rien n_est recupere`() {
        val d = evaluate(positionMs = 70_000L, title = "Autre titre")
        assertEquals(0L, d.creditMs)
        assertTrue(d.reason.contains("titre"))
    }

    @Test
    fun `lecteur different - rien n_est recupere`() {
        val d = evaluate(positionMs = 70_000L, sourceApp = "com.spotify.music")
        assertEquals(0L, d.creditMs)
    }

    @Test
    fun `position immobile - rien n_est recupere`() {
        val d = evaluate(positionMs = 10_000L)
        assertEquals(0L, d.creditMs)
    }

    @Test
    fun `lecteur muet - rien n_est recupere`() {
        val d = evaluate(positionMs = null)
        assertEquals(0L, d.creditMs)
    }

    @Test
    fun `position insuffisante - le lecteur a saute des titres`() {
        // 10 s d'avancee seulement pour 60 s de trou : on ne peut pas affirmer que le titre a joué.
        val d = evaluate(positionMs = 20_000L)
        assertEquals(0L, d.creditMs)
        assertTrue(d.reason.contains("sauté"))
    }

    @Test
    fun `trou trop long - rien n_est recupere`() {
        val d = evaluate(positionMs = 70_000L, gapMs = 16 * 60_000L)
        assertEquals(0L, d.creditMs)
    }

    @Test
    fun `credit plafonne par la fin du morceau`() {
        // Le morceau se termine 5 s après le repère : on ne crédite pas au-delà.
        val d = evaluate(positionMs = 85_000L, durationMs = 15_000L)
        assertEquals(5_000L, d.creditMs)
    }

    @Test
    fun `petit trou ignore`() {
        val d = evaluate(positionMs = 13_000L, gapMs = 3_000L)
        assertEquals(0L, d.creditMs)
    }
}
