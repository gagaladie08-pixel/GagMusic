package com.gagmusic.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PuzzleShowsTest {
    private val w = 1000f
    private val h = 2000f

    @Test fun everyShowStartsAndEndsWithTheWholePictureInPlace() {
        showThemes.forEach { id ->
            val pieces = showPieces(id, w, h)
            assertTrue(id, pieces.isNotEmpty())
            pieces.forEach { piece ->
                listOf(0f, .2f, .95f, .999f).forEach { assertEquals(id, Pose(), showPose(id, it, piece, pieces.size, w, h)) }
            }
        }
    }

    @Test fun piecesNeverTeleportExceptInTheDigitalFault() {
        (showThemes - "cyber").forEach { id ->
            val pieces = showPieces(id, w, h)
            pieces.forEach { piece ->
                var previous = showPose(id, 0f, piece, pieces.size, w, h).move
                for (step in 1..1000) {
                    val now = showPose(id, step / 1000f, piece, pieces.size, w, h).move
                    assertTrue("$id at $step", (now - previous).getDistance() < h * .06f)
                    previous = now
                }
            }
        }
    }

    @Test fun allFifteenThemesHaveTheirOwnShow() {
        assertEquals(15, showThemes.size)
    }

    @Test fun theGreatHeartSwellsOnTheBeat() {
        val pieces = showPieces("survivor", w, h)
        val piece = pieces.first()
        val quiet = showPose("survivor", .62f, piece, pieces.size, w, h, 0f)
        val beat = showPose("survivor", .62f, piece, pieces.size, w, h, 1f)
        assertTrue(beat.scale > quiet.scale)
        assertEquals(Pose(), showPose("survivor", 0f, piece, pieces.size, w, h, 1f))
    }
}
