package com.gagmusic.app

import com.gagmusic.app.ui.components.CloudPhase.*
import com.gagmusic.app.ui.components.cloudPhases
import org.junit.Assert.assertEquals
import org.junit.Test

class CloudPhasesTest {
    @Test fun aWholeSongFollowsTheBalloon() {
        fun block(chorus: Boolean, size: Int) = List(size) { chorus }
        val song = block(false, 4) + block(true, 2) + block(false, 4) + block(true, 2) + block(false, 4)
        assertEquals(listOf(Verse1, Verse1, Pre1, Pre1, Chorus1, Chorus1, Verse2, Verse2, Pre2, Pre2,
            Chorus2, Chorus2, Verse3, Verse3, Bridge, Bridge), cloudPhases(song))
    }
}
