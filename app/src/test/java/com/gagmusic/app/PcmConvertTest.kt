package com.gagmusic.app

import com.gagmusic.app.playback.PcmConvert
import com.gagmusic.app.playback.dropOldGuestBacklog
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque

class PcmConvertTest {
    private fun shorts(bytes: ByteArray): ShortArray {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return ShortArray(bytes.size / 2) { buffer.getShort(it * 2) }
    }

    private fun floatBytes(vararg values: Float): ByteArray {
        val buffer = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        values.forEach { buffer.putFloat(it) }
        return buffer.array()
    }

    private fun rawBytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test fun floatSamplesBecomeClampedSixteenBit() {
        val input = floatBytes(0f, 0.25f, -0.25f, 1f, -1f, 2f, -2f)
        val converted = PcmConvert.floatTo16Bit(input, input.size)
        assertArrayEquals(shortArrayOf(0, 8192, -8192, 32767, -32767, 32767, -32767), shorts(converted))
    }

    @Test fun aCutOffFloatSampleIsIgnored() {
        val input = floatBytes(0.5f) + byteArrayOf(1, 2)
        val converted = PcmConvert.floatTo16Bit(input, input.size)
        assertEquals(2, converted.size)
    }

    @Test fun twentyFourBitSamplesKeepTheirHighBytes() {
        // 0x7FFFFF, -0x800000, 0x000100 written little-endian.
        val input = rawBytes(0xFF, 0xFF, 0x7F, 0x00, 0x00, 0x80, 0x00, 0x01, 0x00)
        val converted = PcmConvert.int24To16Bit(input, input.size)
        assertArrayEquals(shortArrayOf(32767, -32768, 256), shorts(converted))
    }

    @Test fun thirtyTwoBitSamplesKeepTheirHighBytes() {
        // 0x7FFF0000, -0x80000000, 0x00010000 written little-endian.
        val input = rawBytes(0x00, 0x00, 0xFF, 0x7F, 0x00, 0x00, 0x00, 0x80, 0x00, 0x00, 0x01, 0x00)
        val converted = PcmConvert.int32To16Bit(input, input.size)
        assertArrayEquals(shortArrayOf(32767, -32768, 256), shorts(converted))
    }

    @Test fun aBacklogUnderTheLimitKeepsEveryChunk() {
        val queue = ArrayDeque<ByteArray>()
        repeat(10) { queue.add(ByteArray(17_640)) } // 10 × 100 ms of 44.1 kHz stereo
        val dropped = dropOldGuestBacklog(queue, 176_400)
        assertEquals(0L, dropped)
        assertEquals(10, queue.size)
    }

    @Test fun aBacklogOverTheLimitDropsTheOldestSoundOnly() {
        val queue = ArrayDeque<ByteArray>()
        repeat(30) { queue.add(ByteArray(17_640)) } // 3 seconds queued
        val dropped = dropOldGuestBacklog(queue, 176_400)
        assertEquals(2_500L, dropped) // back down to the 500 ms we keep
        assertEquals(5, queue.size)
        assertTrue(queue.all { it.size == 17_640 })
    }
}
