package com.gagmusic.app

import com.gagmusic.app.data.ClipKind
import com.gagmusic.app.data.ClipRules
import com.gagmusic.app.data.Video
import org.junit.Assert.assertEquals
import org.junit.Test

class ClipRulesTest {
    private val known = ClipRules.knownNames(listOf("Beyoncé"), listOf("Poker Face"))
    private fun video(name: String, folder: String = "Download", seconds: Long = 210) = Video(1, name, folder, seconds * 1000)

    @Test fun `a name from the music library is a clip, accents apart`() {
        assertEquals(ClipKind.CLIP, ClipRules.classify(video("beyonce_halo.mp4"), known))
        assertEquals(ClipKind.CLIP, ClipRules.classify(video("Poker Face.mp4"), known))
    }

    @Test fun `camera and messaging folders and unusual lengths are ignored`() {
        assertEquals(ClipKind.IGNORED, ClipRules.classify(video("Beyonce.mp4", "DCIM/Camera"), known))
        assertEquals(ClipKind.IGNORED, ClipRules.classify(video("Beyonce.mp4", "Android/media/com.whatsapp/WhatsApp"), known))
        assertEquals(ClipKind.IGNORED, ClipRules.classify(video("Beyonce.mp4", seconds = 20), known))
        assertEquals(ClipKind.IGNORED, ClipRules.classify(video("Beyonce.mp4", seconds = 3_600), known))
    }

    @Test fun `doubtful videos are left to the user, whose answer wins`() {
        assertEquals(ClipKind.TO_CHECK, ClipRules.classify(video("VID 0042.mp4"), known))
        assertEquals(ClipKind.CLIP, ClipRules.classify(video("VID 0042.mp4", "DCIM"), known, choice = true))
        assertEquals(ClipKind.IGNORED, ClipRules.classify(video("Poker Face.mp4"), known, choice = false))
    }

    @Test fun `decorations are removed from the shown name`() {
        assertEquals("Artiste - Titre", ClipRules.displayName("Artiste - Titre (Official Video).mp4"))
    }

    @Test fun `the version tells the type`() {
        assertEquals(com.gagmusic.app.data.ClipType.LIVE, com.gagmusic.app.data.clipType("Band LIVE"))
        assertEquals(com.gagmusic.app.data.ClipType.DANCE, com.gagmusic.app.data.clipType("Dance Practice"))
        assertEquals(com.gagmusic.app.data.ClipType.MV, com.gagmusic.app.data.clipType(""))
    }
}
