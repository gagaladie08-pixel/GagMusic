package com.gagmusic.app

import com.gagmusic.app.playback.queueRestoredOrder
import com.gagmusic.app.playback.queueShuffledOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class QueueShuffleTest {
    @Test fun currentRowStaysFirstAndNothingIsLost() {
        val order = queueShuffledOrder(20, 7)
        assertEquals(7, order.first())
        assertEquals((0 until 20).toList(), order.sorted())
    }

    @Test fun originalOrderComesBack() {
        val now = listOf("c", "a", "new", "b")
        assertEquals(listOf("a", "b", "c", "new"), queueRestoredOrder(now, listOf("a", "b", "c")).map { now[it] })
    }
}
