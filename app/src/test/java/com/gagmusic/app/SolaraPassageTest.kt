package com.gagmusic.app

import com.gagmusic.app.ui.components.SolaraKind
import com.gagmusic.app.ui.components.SolaraPassage
import com.gagmusic.app.ui.components.solaraPassage
import org.junit.Assert.assertEquals
import org.junit.Test

class SolaraPassageTest {
    @Test fun theGoldThreadRunsOnIntoTheSecondChorus() =
        assertEquals(SolaraPassage.THREAD, solaraPassage(SolaraKind.PRE2, SolaraKind.CHORUS2))

    @Test fun theFirstPreChorusStillEndsInAGlare() =
        assertEquals(SolaraPassage.GLARE, solaraPassage(SolaraKind.PRE1, SolaraKind.CHORUS1))
}
