package com.gagmusic.app

import com.gagmusic.app.playback.AdtsHeader
import com.gagmusic.app.playback.AdtsInfo
import com.gagmusic.app.playback.TapFormat
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdtsHeaderTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test fun aCdQualityStereoFrameHasTheExpectedHeader() {
        // 44100 Hz, 2 channels, 100 bytes of sound -> a 107-byte frame.
        assertArrayEquals(bytes(0xFF, 0xF1, 0x50, 0x80, 0x0D, 0x7F, 0xFC), AdtsHeader.build(100, 44100, 2))
    }

    @Test fun theHeaderReadsBackWhatWasWritten() {
        for (rate in listOf(48000, 44100, 32000, 22050, 16000, 8000)) {
            for (channels in 1..2) {
                for (payload in listOf(1, 100, 700, 5000)) {
                    val parsed = AdtsHeader.parse(AdtsHeader.build(payload, rate, channels))
                    assertEquals(AdtsInfo(rate, channels, payload + AdtsHeader.SIZE), parsed)
                }
            }
        }
    }

    @Test fun onlyMonoAndStereoAtKnownRatesAreSupported() {
        assertTrue(AdtsHeader.supports(TapFormat(44100, 2)))
        assertTrue(AdtsHeader.supports(TapFormat(48000, 1)))
        assertFalse(AdtsHeader.supports(TapFormat(44100, 6)))
        assertFalse(AdtsHeader.supports(TapFormat(12345, 2)))
    }

    @Test fun bytesThatAreNotAnAdtsHeaderAreRefused() {
        assertNull(AdtsHeader.parse(ByteArray(10)))
        assertNull(AdtsHeader.parse(bytes(0xFF, 0xF1, 0x50)))                       // too short
        assertNull(AdtsHeader.parse(bytes(0xFF, 0xF3, 0x50, 0x80, 0x0D, 0x7F, 0xFC))) // layer bits not 00
        assertNull(AdtsHeader.parse(bytes(0xFF, 0xF1, 0x7C, 0x80, 0x0D, 0x7F, 0xFC))) // sample-rate index 15
    }

    @Test fun aBatchIsCutIntoWholeFrames() {
        val a = AdtsHeader.wrap(ByteArray(40) { 1 }, 44100, 2)
        val b = AdtsHeader.wrap(ByteArray(10) { 2 }, 44100, 2)
        val c = AdtsHeader.wrap(ByteArray(25) { 3 }, 44100, 2)
        val frames = AdtsHeader.split(a + b + c)
        assertEquals(3, frames.size)
        assertArrayEquals(a, frames[0])
        assertArrayEquals(b, frames[1])
        assertArrayEquals(c, frames[2])
    }

    @Test fun aCutOffLastFrameIsDroppedNotPlayed() {
        val a = AdtsHeader.wrap(ByteArray(40) { 1 }, 44100, 2)
        val b = AdtsHeader.wrap(ByteArray(40) { 2 }, 44100, 2)
        val frames = AdtsHeader.split(a + b.copyOf(b.size - 5))
        assertEquals(1, frames.size)
        assertArrayEquals(a, frames[0])
    }

    @Test fun garbageProducesNoFrames() {
        assertTrue(AdtsHeader.split(ByteArray(50) { 7 }).isEmpty())
        assertTrue(AdtsHeader.split(ByteArray(0)).isEmpty())
    }

    @Test(expected = IllegalArgumentException::class) fun anUnsupportedRateCannotBeBuilt() {
        AdtsHeader.build(10, 12345, 2)
    }

    @Test fun theAudioSpecificConfigMatchesWhatMediaExtractorHandsDecoders() {
        // AAC-LC: object type 2, then the rate index, then the channel count.
        assertArrayEquals(bytes(0x12, 0x10), AdtsHeader.audioSpecificConfig(44100, 2))
        assertArrayEquals(bytes(0x11, 0x90), AdtsHeader.audioSpecificConfig(48000, 2))
        assertArrayEquals(bytes(0x12, 0x08), AdtsHeader.audioSpecificConfig(44100, 1))
        assertArrayEquals(bytes(0x13, 0x90), AdtsHeader.audioSpecificConfig(22050, 2))
    }

    @Test(expected = IllegalArgumentException::class) fun anUnsupportedRateHasNoAudioSpecificConfig() {
        AdtsHeader.audioSpecificConfig(12345, 2)
    }
}
