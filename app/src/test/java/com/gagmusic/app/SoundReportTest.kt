package com.gagmusic.app

import com.gagmusic.app.playback.SoundReport
import com.gagmusic.app.playback.SoundSnapshot
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundReportTest {
    private fun host(s: SoundSnapshot) = SoundReport.describe(true, s)
    private fun guest(s: SoundSnapshot) = SoundReport.describe(false, s)

    @Test fun theHostIsToldWhereTheSoundStops() {
        assertTrue(host(SoundSnapshot()).startsWith("Le son n'est pas encore capté"))
        assertTrue(host(SoundSnapshot(framesEncoded = 40)).startsWith("Le son est encodé mais rien"))
        assertTrue(host(SoundSnapshot(framesEncoded = 40, packetsSent = 4)).startsWith("Le son est envoyé"))
    }

    @Test fun theGuestIsToldWhereTheSoundStops() {
        assertTrue(guest(SoundSnapshot()).startsWith("Aucun son reçu"))
        assertTrue(guest(SoundSnapshot(packetsReceived = 3)).startsWith("Du son arrive mais il n'est pas décodé"))
        assertTrue(guest(SoundSnapshot(packetsReceived = 3, framesDecoded = 30)).startsWith("Le son est prêt"))
        val playing = guest(SoundSnapshot(packetsReceived = 3, framesDecoded = 30, bytesPlayed = 176_400, sampleRate = 44_100, channels = 2))
        assertTrue(playing.startsWith("Lecture en cours"))
        assertTrue("joué 1 s" in playing)
        assertTrue("44100 Hz stéréo" in playing)
    }

    @Test fun anErrorComesFirstOnBothSides() {
        val broken = SoundSnapshot(packetsReceived = 9, error = "encodeur AAC à 128 kbit/s — CodecException")
        assertTrue(guest(broken).startsWith("Problème : encodeur AAC"))
        assertTrue(host(broken).startsWith("Problème : encodeur AAC"))
    }

    @Test fun aFailureIsKeptShortAndNamed() {
        SoundReport.reset()
        SoundReport.fail("lecture", IllegalStateException("x".repeat(500)))
        val error = SoundReport.snapshot().error.orEmpty()
        assertTrue(error.startsWith("lecture — IllegalStateException"))
        assertTrue(error.length <= 180)
        SoundReport.reset()
    }
}
