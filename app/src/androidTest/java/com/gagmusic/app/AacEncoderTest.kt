package com.gagmusic.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gagmusic.app.playback.AacEncoder
import com.gagmusic.app.playback.AdtsHeader
import com.gagmusic.app.playback.TapFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import kotlin.math.PI
import kotlin.math.sin

/** Runs the real Android AAC encoder: it needs a device or emulator, so it is not part of the JVM tests. */
@RunWith(AndroidJUnit4::class)
class AacEncoderTest {
    @Test fun twoSecondsOfStereoSoundBecomeValidAdtsFrames() {
        val format = TapFormat(44100, 2)
        val frames = Collections.synchronizedList(mutableListOf<ByteArray>())
        val encoder = AacEncoder(256_000) { frames += it }
        encoder.onFormat(format)
        // start() reads the player's format, which is empty here: the format is set by hand just after.
        encoder.start()
        encoder.onFormat(format)
        val samples = 44100 * 2
        val pcm = ByteArray(samples * 2 * 2)
        for (i in 0 until samples) {
            val value = (sin(2 * PI * 440 * i / 44100) * 12000).toInt()
            for (channel in 0..1) {
                pcm[(i * 2 + channel) * 2] = (value and 0xFF).toByte()
                pcm[(i * 2 + channel) * 2 + 1] = ((value shr 8) and 0xFF).toByte()
            }
        }
        var offset = 0
        while (offset < pcm.size) {
            val size = minOf(8192, pcm.size - offset)
            encoder.onPcm(pcm.copyOfRange(offset, offset + size), size)
            offset += size
            Thread.sleep(5)
        }
        Thread.sleep(1500)
        encoder.stop()

        // 2 s at 44.1 kHz is about 86 frames of 1024 samples; allow for the encoder's start-up delay.
        assertTrue("frames: ${frames.size}", frames.size in 70..95)
        for (frame in frames) {
            val info = AdtsHeader.parse(frame)
            assertEquals(44100, info?.sampleRate)
            assertEquals(2, info?.channelCount)
            assertEquals(frame.size, info?.frameLength)
        }
        val bitrate = frames.sumOf { it.size } * 8 / 2
        assertTrue("débit ≈ $bitrate bit/s", bitrate in 150_000..300_000)
    }
}
