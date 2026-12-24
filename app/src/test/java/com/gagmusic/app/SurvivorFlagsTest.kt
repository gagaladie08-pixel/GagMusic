package com.gagmusic.app

import com.gagmusic.app.ui.components.ZineCut
import com.gagmusic.app.ui.components.prideLetters
import com.gagmusic.app.ui.components.zineCut
import org.junit.Assert.assertEquals
import org.junit.Test

class SurvivorFlagsTest {
    @Test fun placardsSpellTheAcronymInOrder() = assertEquals("LGBTQ+", prideLetters.joinToString(""))

    @Test fun eachPassageHasItsOwnTransition() {
        // verse, chorus, chorus, verse, chorus (the last one)
        val chorus = booleanArrayOf(false, true, true, false, true)
        assertEquals(
            listOf(ZineCut.NONE, ZineCut.TEAR, ZineCut.NONE, ZineCut.SHEET, ZineCut.CRUMPLE),
            chorus.indices.map { zineCut(chorus, it) })
    }
}
