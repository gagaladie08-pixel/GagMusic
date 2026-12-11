package com.gagmusic.app

import com.gagmusic.app.ambient.AmbientAutoState
import com.gagmusic.app.ambient.shouldOpenOnScreenOff
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A screen that lights up in the dark is a promise the app must keep, or not make.
 *
 * Every case below is one way that promise could be broken: opening when the user turned it
 * off, when Android never granted the permission, when nothing plays, when the words are not
 * synchronised, or when the screen is already there.
 */
class AmbientAutoTest {

    private val everything = AmbientAutoState(
        enabled = true,
        canUseFullScreenIntent = true,
        playing = true,
        timedLyrics = true,
        alreadyOpen = false,
    )

    @Test
    fun `tout est reuni, l ecran s ouvre`() {
        assertTrue(shouldOpenOnScreenOff(everything))
    }

    @Test
    fun `le reglage eteint interdit toute ouverture`() {
        assertFalse(shouldOpenOnScreenOff(everything.copy(enabled = false)))
    }

    @Test
    fun `sans l autorisation Android rien ne s allume`() {
        // The case Android 14+ creates for every app that is not a dialer or an alarm. Opening
        // anyway would fail silently and look like a broken phone.
        assertFalse(shouldOpenOnScreenOff(everything.copy(canUseFullScreenIntent = false)))
    }

    @Test
    fun `le silence ne reveille pas l ecran`() {
        assertFalse(shouldOpenOnScreenOff(everything.copy(playing = false)))
    }

    @Test
    fun `un texte sans horodatage n ouvre pas la veille`() {
        assertFalse(shouldOpenOnScreenOff(everything.copy(timedLyrics = false)))
    }

    @Test
    fun `un ecran deja ouvert n est pas rouvert`() {
        assertFalse(shouldOpenOnScreenOff(everything.copy(alreadyOpen = true)))
    }

    @Test
    fun `le reglage est eteint par defaut`() {
        // Lighting a panel without being asked at that moment is the one thing this app must
        // never do by surprise, so the switch starts off.
        assertFalse(com.gagmusic.app.ambient.AmbientPreferences().autoOpen)
    }

    @Test
    fun `une seule condition manquante suffit a refuser`() {
        listOf(
            everything.copy(enabled = false),
            everything.copy(canUseFullScreenIntent = false),
            everything.copy(playing = false),
            everything.copy(timedLyrics = false),
            everything.copy(alreadyOpen = true),
        ).forEach { assertFalse(it.toString(), shouldOpenOnScreenOff(it)) }
    }
}
