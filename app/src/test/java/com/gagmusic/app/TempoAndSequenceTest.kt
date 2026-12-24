package com.gagmusic.app

import com.gagmusic.app.playback.Tempo
import com.gagmusic.app.playback.TempoDetector
import com.gagmusic.app.ui.components.Mood
import com.gagmusic.app.ui.components.ShowSequencer
import com.gagmusic.app.ui.components.moodOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TempoAndSequenceTest {
    private val rate = 8000

    /** Twelve seconds of mono clicks at [bpm], fed in small buffers as a player would. */
    private fun heard(bpm: Int, volume: Int = 12000): Tempo {
        val detector = TempoDetector()
        val period = rate * 60 / bpm
        val buffer = ByteArray(1600)
        var sample = 0
        repeat(120) { n ->
            for (i in 0 until 800) {
                val v = if (sample % period < 400) (if (sample % 2 == 0) volume else -volume) else 0
                buffer[2 * i] = v.toByte(); buffer[2 * i + 1] = (v shr 8).toByte()
                sample++
            }
            detector.feed(buffer, buffer.size, rate, 1, n * 100L)
        }
        return detector.tempo
    }

    @Test fun findsTheTempoOfARegularBeat() {
        listOf(80, 120, 150).forEach { bpm ->
            val tempo = heard(bpm)
            assertEquals("$bpm", bpm.toFloat(), tempo.bpm, 4f)
            assertTrue("$bpm ${tempo.confidence}", tempo.confidence >= .3f)
        }
    }

    @Test fun noPulseWithoutARhythm() = assertEquals(0f, TempoDetector().pulse(1000L), 0f)

    @Test fun silenceHasNoTempo() = assertEquals(0f, heard(120, volume = 0).bpm, 0f)

    @Test fun moodFollowsTempoAndVolume() {
        assertEquals(Mood.CALM, moodOf(Tempo(80f, .6f, 0.0, .2f)))
        assertEquals(Mood.LIVELY, moodOf(Tempo(80f, .6f, 0.0, .6f)))
        assertEquals(Mood.FIERCE, moodOf(Tempo(128f, .6f, 0.0, .5f)))
        assertEquals(Mood.CALM, moodOf(Tempo(loudness = .1f)))
    }

    @Test fun aSongOpensWithTheThemeAndDoesNotRepeatWithinAFamily() {
        val sequence = ShowSequencer("villain")
        assertEquals("villain", sequence.current)
        val fierce = Tempo(130f, .8f, 0.0, .6f)
        val next = List(4) { sequence.next(fierce) }
        assertEquals(Mood.FIERCE.shows.toSet(), (next + "villain").toSet())
    }
}
