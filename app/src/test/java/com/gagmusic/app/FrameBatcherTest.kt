package com.gagmusic.app

import com.gagmusic.app.playback.FrameBatcher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameBatcherTest {
    @Test fun framesWaitUntilTheDelayIsReached() {
        val batcher = FrameBatcher(maxDelayMs = 100)
        assertNull(batcher.add(byteArrayOf(1), 0))
        assertNull(batcher.add(byteArrayOf(2), 40))
        assertNull(batcher.add(byteArrayOf(3), 90))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), batcher.add(byteArrayOf(4), 100))
    }

    @Test fun theDelayCountsFromTheFirstFrameOfEachPacket() {
        val batcher = FrameBatcher(maxDelayMs = 100)
        batcher.add(byteArrayOf(1), 0)
        batcher.add(byteArrayOf(2), 100)           // sends the first packet
        assertNull(batcher.add(byteArrayOf(3), 150)) // a new packet starts here
        assertArrayEquals(byteArrayOf(3, 4), batcher.add(byteArrayOf(4), 250))
    }

    @Test fun aPacketIsSentEarlyWhenItGetsBig() {
        val batcher = FrameBatcher(maxDelayMs = 10_000, maxBytes = 8)
        assertNull(batcher.add(ByteArray(5), 0))
        assertEquals(10, batcher.add(ByteArray(5), 1)?.size)
    }

    @Test fun flushHandsOverWhatIsWaitingOnce() {
        val batcher = FrameBatcher()
        assertNull(batcher.flush())
        batcher.add(byteArrayOf(9), 0)
        assertArrayEquals(byteArrayOf(9), batcher.flush())
        assertNull(batcher.flush())
    }
}
