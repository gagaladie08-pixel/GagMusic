package com.gagmusic.app

import com.gagmusic.app.playback.PcmMeter
import org.junit.Assert.assertEquals
import org.junit.Test

class PcmMeterTest {
    /** Two little-endian 16-bit samples per call, as the player hands them over. */
    private fun pcm(vararg samples: Int): ByteArray {
        val bytes = ByteArray(samples.size * 2)
        samples.forEachIndexed { index, sample ->
            bytes[index * 2] = (sample and 0xFF).toByte()
            bytes[index * 2 + 1] = ((sample shr 8) and 0xFF).toByte()
        }
        return bytes
    }

    @Test fun silenceHasNoPeak() {
        val meter = PcmMeter()
        val data = pcm(0, 0, 0, 0)
        meter.feed(data, data.size)
        assertEquals(0f, meter.poll(1000).peak, 0f)
    }

    @Test fun thePeakIsTheLoudestSampleWhateverItsSign() {
        val meter = PcmMeter()
        val data = pcm(1000, -16384, 300)
        meter.feed(data, data.size)
        assertEquals(0.5f, meter.poll(1000).peak, 0.001f)
    }

    @Test fun fullScaleNegativeReadsAsOne() {
        val meter = PcmMeter()
        val data = pcm(-32768)
        meter.feed(data, data.size)
        assertEquals(1f, meter.poll(1000).peak, 0f)
    }

    @Test fun thePeakStartsOverAfterEachReading() {
        val meter = PcmMeter()
        val loud = pcm(32767)
        meter.feed(loud, loud.size)
        meter.poll(500)
        assertEquals(0f, meter.poll(1000).peak, 0f)
    }

    @Test fun theRateCountsBytesPerSecondBetweenTwoReadings() {
        val meter = PcmMeter()
        meter.poll(0) // starting point
        val oneSecondOfCdSound = ByteArray(44100 * 2 * 2)
        meter.feed(oneSecondOfCdSound, oneSecondOfCdSound.size)
        assertEquals(176400, meter.poll(1000).bytesPerSecond)
    }

    @Test fun theRateScalesWithTheTimeBetweenReadings() {
        val meter = PcmMeter()
        meter.poll(0)
        val data = ByteArray(88200)
        meter.feed(data, data.size)
        assertEquals(176400, meter.poll(500).bytesPerSecond)
    }

    @Test fun aPausedPlayerReadsZero() {
        val meter = PcmMeter()
        meter.poll(0)
        val data = ByteArray(1000)
        meter.feed(data, data.size)
        meter.poll(500)
        assertEquals(0, meter.poll(1000).bytesPerSecond)
    }

    @Test fun onlyTheBytesGivenAreMeasured() {
        val meter = PcmMeter()
        val data = pcm(32767, 100) // the second sample is beyond the declared size
        meter.feed(data, 2)
        assertEquals(1f, meter.poll(1000).peak, 0.001f)
        meter.feed(data, 0)
        assertEquals(2L, meter.poll(2000).totalBytes)
    }
}
