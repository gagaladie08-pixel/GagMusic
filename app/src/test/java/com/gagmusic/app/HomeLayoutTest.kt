package com.gagmusic.app

import com.gagmusic.app.ui.HomeLayout
import com.gagmusic.app.ui.HomeSection
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLayoutTest {
    @Test fun defaultOrderStartsWithResume() {
        assertEquals(HomeSection.RESUME, HomeLayout.decode(null, null).visible().first())
    }

    @Test fun choicesSurviveEncodingAndNewSectionsAreAppended() {
        val chosen = HomeLayout().move(HomeSection.MIXES, -1).toggle(HomeSection.ARTIST)
        assertEquals(chosen, HomeLayout.decode(chosen.encodedOrder(), chosen.encodedHidden()))
        val old = HomeLayout.decode("MIXES,UNKNOWN", "")
        assertEquals(HomeSection.MIXES, old.order.first())
        assertEquals(HomeSection.entries.size, old.order.size)
    }

    @Test fun movingPastAnEdgeChangesNothing() {
        assertEquals(HomeLayout(), HomeLayout().move(HomeSection.RESUME, -1))
    }
}
