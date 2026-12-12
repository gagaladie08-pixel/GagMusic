package com.gagmusic.app

import com.gagmusic.app.playback.queueDuplicateIndices
import com.gagmusic.app.playback.queueEntries
import com.gagmusic.app.playback.queueMove
import com.gagmusic.app.playback.queueStartTimes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The queue's pure rules: keys that survive a move, arrival estimates and duplicate
 * detection. These are the parts that are easy to get subtly wrong and impossible to
 * check by eye for a library of a thousand tracks.
 */
class QueuePlanningTest {

    @Test fun aKeySurvivesTheMoveThatChangesTheIndex() {
        val queue = listOf("a", "b", "c", "d")
        val before = queueEntries(queue).map { it.token }
        val after = queueEntries(queueMove(queue, 1, 3)).map { it.token }
        assertEquals(before.toSet(), after.toSet())
        // "b" was second and is now fourth: same row, no re-composition.
        assertEquals(before[1], after[3])
        assertNotEquals("b", before[1])
    }

    @Test fun theSameTrackTwiceGetsTwoDistinctTokens() {
        val entries = queueEntries(listOf("x", "y", "x"))
        assertEquals(listOf("x#0", "y#0", "x#1"), entries.map { it.token })
        assertEquals(entries.size, entries.map { it.token }.distinct().size)
    }

    @Test fun arrivalTimesCountDownFromTheCurrentPosition() {
        val durations = listOf(300_000L, 200_000L, 100_000L)
        val now = 1_000_000L
        // Half of the first track is left: the second one starts in 150 s, the third 350 s.
        val starts = queueStartTimes(durations, 0, 150_000L, now)
        assertEquals(listOf<Long?>(null, now + 150_000, now + 350_000), starts)
    }

    @Test fun playedRowsAndThePlayingRowHaveNoArrivalTime() {
        val durations = listOf(100_000L, 100_000L, 100_000L, 100_000L)
        val starts = queueStartTimes(durations, 2, 40_000L, 0L)
        assertNull(starts[0])
        assertNull(starts[1])
        // The row playing right now has started already; only what follows has a time.
        assertNull(starts[2])
        assertEquals(60_000L, starts[3])
    }

    @Test fun anUnknownDurationsQueueDoesNotProduceNaNOrNegativeTimes() {
        val starts = queueStartTimes(listOf(0L, 0L), -1, 10_000L, 5_000L)
        assertTrue(starts.all { it == null })
        val later = queueStartTimes(listOf(-5L, 0L), 0, 99_000L, 1_000L)
        assertEquals(1_000L, later[1])
    }

    @Test fun duplicatesAreEveryRepeatedRowExceptTheOnePlaying() {
        // "b" is playing at index 3 and appears once earlier: the earlier copy goes.
        val ids = listOf("a", "b", "c", "b", "c")
        val duplicates = queueDuplicateIndices(ids, 3)
        assertEquals(listOf(1, 4), duplicates)
    }

    @Test fun thePlayingTrackIsNeverRemovedAsADuplicate() {
        val ids = listOf("a", "b", "c")
        assertTrue(queueDuplicateIndices(ids, 1).isEmpty())
        assertTrue(queueDuplicateIndices(emptyList(), 0).isEmpty())
        // The playing row survives even when it is neither the first nor the last copy:
        // its slot is reserved before the scan, so both other copies are the duplicates.
        assertEquals(listOf(0, 2), queueDuplicateIndices(listOf("a", "a", "a"), 1))
    }
}
