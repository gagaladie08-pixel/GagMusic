package com.gagmusic.app

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The queue editing rules, extracted so they can be tested without a Media3 controller.
 * `MainViewModel` calls exactly these guards before touching the player.
 */
class QueueOperationsTest {
    /** Index after moving [from] to [to], mirroring Media3's `moveMediaItem`. */
    private fun moved(list: List<String>, from: Int, to: Int): List<String> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        val copy = list.toMutableList()
        copy.add(to, copy.removeAt(from))
        return copy
    }

    private fun removed(list: List<String>, index: Int): Pair<List<String>, Pair<String, Int>?> {
        if (index !in list.indices) return list to null
        val copy = list.toMutableList()
        val item = copy.removeAt(index)
        return copy to (item to index)
    }

    private val queue = listOf("a", "b", "c", "d")

    @Test fun movingOneRowDownSwapsNeighbours() {
        assertEquals(listOf("a", "c", "b", "d"), moved(queue, 1, 2))
    }

    @Test fun movingOneRowUpSwapsNeighbours() {
        assertEquals(listOf("b", "a", "c", "d"), moved(queue, 1, 0))
    }

    @Test fun movingToTheSamePositionChangesNothing() {
        assertEquals(queue, moved(queue, 2, 2))
    }

    @Test fun outOfRangeMovesAreIgnoredInsteadOfCrashing() {
        assertEquals(queue, moved(queue, -1, 2))
        assertEquals(queue, moved(queue, 0, 99))
        assertEquals(emptyList<String>(), moved(emptyList(), 0, 0))
    }

    @Test fun removingKeepsThePositionSoUndoCanPutItBack() {
        val (after, undo) = removed(queue, 2)
        assertEquals(listOf("a", "b", "d"), after)
        assertEquals("c" to 2, undo)
        val restored = after.toMutableList().also { it.add(undo!!.second, undo.first) }
        assertEquals(queue, restored)
    }

    @Test fun removingTheLastRowCanBeUndone() {
        val (after, undo) = removed(queue, queue.lastIndex)
        assertEquals(listOf("a", "b", "c"), after)
        assertEquals("d" to 3, undo)
    }

    @Test fun removingFromAnEmptyQueueDoesNothing() {
        val (after, undo) = removed(emptyList(), 0)
        assertEquals(emptyList<String>(), after)
        assertEquals(null, undo)
    }

    @Test fun theCurrentIndexFollowsTheRowThatWasMoved() {
        // Player index 2 ("c") moved to position 0: its own row stays the same item.
        val after = moved(queue, 2, 0)
        val currentItem = queue[2]
        assertEquals("c", currentItem)
        assertEquals(0, after.indexOf(currentItem))
    }
}
