package com.gagmusic.app.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class SoundSettingsTest {
    @Test fun storedSettingsComeBack() {
        val sound = SoundSettings().slide(2, 4f).choose("Rock").copy(bass = .5f, wet = .3f)
        assertEquals(sound, SoundSettings.decode(sound.encode()))
        assertEquals(4f, sound.choose(SoundSettings.CUSTOM).bands[2], 0f)
    }

    @Test fun gainsAreReadBetweenSlidersAndStayInRange() {
        val sound = SoundSettings().slide(0, 12f).copy(bass = 1f)
        assertEquals(12f, sound.gains()[0], 0f)
        assertEquals(sound.gains()[1], sound.gainAt(63f), .001f)
        assertEquals(sound.gains().last(), sound.gainAt(20_000f), 0f)
    }
}
