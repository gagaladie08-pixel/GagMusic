package com.gagmusic.app

import com.gagmusic.app.ui.components.COVER_PIECES
import com.gagmusic.app.ui.components.repairPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SurvivorFlagsTest {
    private val starts = LongArray(10) { it * 3_000L }
    private val chorus = booleanArrayOf(false, false, false, true, true, false, false, false, true, true)
    private val plan = repairPlan(starts, chorus, 31_000L)

    @Test fun everyChorusFindsTheCoverComplete() {
        for (time in listOf(starts[3], starts[8])) plan.forEach { moves -> assertTrue(moves.last { it.time <= time }.home) }
    }

    @Test fun movesFollowTheSongInOrder() {
        assertEquals(COVER_PIECES, plan.size)
        plan.forEach { moves -> assertEquals(moves.map { it.time }.sorted(), moves.map { it.time }) }
    }

    @Test fun noTwoPiecesLandTogether() {
        val landings = plan.flatten().filter { it.home }.map { it.time }.sorted()
        landings.zipWithNext().forEach { (a, b) -> assertTrue(b - a >= 800L) }
    }
}
