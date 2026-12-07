package com.gagmusic.app

import android.app.Application
import com.gagmusic.app.playback.RepeatProgress
import com.gagmusic.app.playback.RepeatTimesCounter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The "3/7" written on the playing row comes from this, and it must never lie. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28], application = Application::class)
class RepeatProgressTest {
    private val preferences by lazy {
        RuntimeEnvironment.getApplication().getSharedPreferences("repeat_progress_test", android.content.Context.MODE_PRIVATE)
    }

    @Test fun theLabelIsOnlyReadForTheTrackItWasWrittenFor() {
        RepeatProgress.write(preferences, "content://track/1", 3, 7)
        assertEquals("3/7", RepeatProgress.label(preferences, "content://track/1"))
        assertNull(RepeatProgress.label(preferences, "content://track/2"))
        assertNull(RepeatProgress.label(preferences, null))
    }

    @org.junit.Before fun clearStoredProgress() { preferences.edit().clear().apply() }

    @Test fun clearingRemovesTheLabelInsteadOfLeavingAStaleCount() {
        RepeatProgress.write(preferences, "track", 2, 5)
        RepeatProgress.write(preferences, null, 0, 0)
        assertNull(RepeatProgress.label(preferences, "track"))
    }

    @Test fun nonsenseStoredValuesAreIgnoredInsteadOfCrashingTheQueue() {
        preferences.edit().putString(RepeatProgress.KEY, "track|8|7").apply()
        assertNull(RepeatProgress.label(preferences, "track"))
        preferences.edit().putString(RepeatProgress.KEY, "broken").apply()
        assertNull(RepeatProgress.label(preferences, "track"))
        preferences.edit().putString(RepeatProgress.KEY, "track|1|1").apply()
        assertNull(RepeatProgress.label(preferences, "track"))
    }

    @Test fun theCounterAndThePersistedLabelAgree() {
        val counter = RepeatTimesCounter(4)
        counter.onTrackEnded()
        counter.onTrackEnded()
        // Two replays granted: the third play of four is the one audible now.
        assertEquals(2, counter.replays)
        assertEquals(4, counter.plays)
        assertEquals(3, counter.currentPlay)
        RepeatProgress.write(preferences, "track", counter.currentPlay, counter.plays)
        assertEquals("3/4", RepeatProgress.label(preferences, "track"))
    }
}
