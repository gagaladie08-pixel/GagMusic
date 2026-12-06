package com.gagmusic.app

import androidx.media3.common.Player
import com.gagmusic.app.playback.RepeatCycle
import com.gagmusic.app.playback.RepeatMode
import com.gagmusic.app.playback.RepeatTimesCounter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RepeatModeTest {
    @Test fun theCycleReachesShuffleAndWrapsBackToOff() {
        // Five states: the old three-state cycle never reached shuffle at all.
        val seen = generateSequence(RepeatMode.OFF) { it.next() }.take(6).toList()
        assertEquals(
            listOf(RepeatMode.OFF, RepeatMode.ALL, RepeatMode.SHUFFLE, RepeatMode.ONE, RepeatMode.TIMES, RepeatMode.OFF),
            seen,
        )
    }

    @Test fun everyModeIsReachableInOneFullCycle() {
        val visited = mutableSetOf<RepeatMode>()
        var mode = RepeatMode.OFF
        repeat(RepeatMode.entries.size) {
            visited += mode
            mode = mode.next()
        }
        assertEquals(RepeatMode.entries.toSet(), visited)
        assertEquals(RepeatMode.OFF, mode)
    }

    @Test fun onlyShuffleEnablesShuffle() {
        assertEquals(listOf(RepeatMode.SHUFFLE), RepeatMode.entries.filter { it.shuffles })
    }

    @Test fun repeatingNTimesStopsAfterTheRequestedCount() {
        val counter = RepeatTimesCounter(3)
        assertTrue(counter.onTrackEnded())   // 1st replay
        assertEquals(2, counter.remaining)
        assertTrue(counter.onTrackEnded())   // 2nd replay
        assertEquals(1, counter.remaining)
        assertFalse(counter.onTrackEnded())  // budget spent: move to the next track
        assertTrue(counter.finished)
        assertEquals(0, counter.remaining)
        assertFalse(counter.onTrackEnded())  // stays finished, never loops forever
    }

    @Test fun aTwoTimeRepeatPlaysTheTrackTwice() {
        val counter = RepeatTimesCounter(2)
        assertTrue(counter.onTrackEnded())
        assertFalse(counter.onTrackEnded())
    }

    @Test fun resetStartsTheBudgetAgain() {
        val counter = RepeatTimesCounter(2)
        counter.onTrackEnded()
        counter.reset()
        assertEquals(2, counter.remaining)
        assertTrue(counter.onTrackEnded())
    }

    @Test fun labelsAreReadableInFrench() {
        assertEquals("Répéter la file", RepeatMode.ALL.label)
        assertEquals("Répéter N fois", RepeatMode.TIMES.label)
        assertEquals("Répéter 5 fois", com.gagmusic.app.playback.repeatTimesLabel(5))
    }

    // -- Translation to Media3 flags --

    @Test fun shuffleModeReallyEnablesShuffleOnThePlayer() {
        val state = RepeatCycle.toPlayer(RepeatMode.SHUFFLE)
        assertTrue(state.shuffle)
        assertEquals(Player.REPEAT_MODE_ALL, state.mediaRepeatMode)
    }

    @Test fun everyOtherModeDisablesShuffle() {
        RepeatMode.entries.filter { it != RepeatMode.SHUFFLE }.forEach { mode ->
            assertFalse("shuffle must stay off in $mode", RepeatCycle.toPlayer(mode).shuffle)
        }
    }

    @Test fun repeatOneAndRepeatTimesBothReplayTheTrack() {
        assertEquals(
            setOf(RepeatMode.ONE, RepeatMode.TIMES),
            RepeatMode.entries.filter { RepeatCycle.shouldReplay(it) }.toSet(),
        )
    }

    @Test fun theTransportButtonIsHighlightedInEveryActiveMode() {
        assertEquals(listOf(RepeatMode.OFF), RepeatMode.entries.filterNot { RepeatCycle.isActive(it) })
    }

    @Test fun offIsTheOnlyModeThatLetsTheQueueEnd() {
        val state = RepeatCycle.toPlayer(RepeatMode.OFF)
        assertEquals(Player.REPEAT_MODE_OFF, state.mediaRepeatMode)
        assertFalse(state.shuffle)
    }

}
