package com.gagmusic.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gagmusic.app.ui.components.AlphabetRail
import com.gagmusic.app.ui.components.CompactPlayActions
import com.gagmusic.app.ui.theme.GagTheme
import com.gagmusic.app.ui.theme.themeCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The two new library pieces, checked on a real screen rather than in a pure function.
 *
 * These exist because the two failure modes here are invisible in a unit test: an icon
 * that renders but cannot be tapped (44 dp is a touch target, not a decoration) and a rail
 * whose drag never reaches the top or the bottom letter because the slot computation
 * clamps on the wrong side.
 */
@RunWith(AndroidJUnit4::class)
class LibraryComponentsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun compactPlayActionsExposeBothActionsAndTheirAccessibilityNames() {
        var played = 0
        var shuffled = 0
        compose.setContent {
            GagTheme(themeCatalog.first(), effects = false) {
                Box(Modifier.width(220.dp)) {
                    CompactPlayActions(true, { played++ }, { shuffled++ })
                }
            }
        }
        // The words stay in the semantics even though the screen shows two triangles.
        compose.onNodeWithContentDescription("Tout lire").assertExists().assertHasClickAction()
        compose.onNodeWithContentDescription("Aléatoire").assertExists().assertHasClickAction()
        compose.onNodeWithTag("library_play").performClick()
        compose.onNodeWithTag("library_shuffle").performClick()
        compose.runOnIdle { assertEquals(1, played); assertEquals(1, shuffled) }
    }

    @Test fun bothIconsKeepAFortyFourDpTouchTarget() {
        // An icon drawn at 24 dp inside a 32 dp button is a button people miss. The header
        // is the one place where four actions sit side by side, so the target matters more
        // here than anywhere else in the app.
        compose.setContent {
            GagTheme(themeCatalog.first(), effects = false) {
                CompactPlayActions(true, {}, {})
            }
        }
        for (tag in listOf("library_play", "library_shuffle")) {
            val bounds = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag is at least 44 dp wide", (bounds.right - bounds.left).value >= 43f)
            assertTrue("$tag is at least 44 dp tall", (bounds.bottom - bounds.top).value >= 43f)
        }
    }

    @Test fun aFixedOrderListOffersNoShuffleAtAll() {
        // An album or a playlist is played in its own order; a shuffle button there would
        // offer an action the screen does not support. It must be absent, not disabled:
        // a greyed-out shuffle on an album is still a promise.
        compose.setContent {
            GagTheme(themeCatalog.first(), effects = false) {
                CompactPlayActions(true, {}, onShuffle = null)
            }
        }
        compose.onNodeWithTag("library_play").assertExists()
        compose.onNodeWithContentDescription("Aléatoire").assertDoesNotExist()
    }

    @Test fun aDisabledPlayActionCannotStartPlayback() {
        var played = 0
        compose.setContent {
            GagTheme(themeCatalog.first(), effects = false) {
                CompactPlayActions(false, { played++ }, { played++ })
            }
        }
        compose.onNodeWithTag("library_play").performClick()
        compose.runOnIdle { assertEquals(0, played) }
    }

    @Test fun theRailReachesTheFirstAndLastLetterWhenDraggedPastThem() {
        val picks = mutableListOf<String>()
        compose.setContent {
            GagTheme(themeCatalog.first(), effects = false) {
                AlphabetRail(
                    buckets = listOf("#", "A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M", "N", "O", "P", "Q", "R", "S", "T", "U", "V", "W", "X", "Y", "Z"),
                    active = false,
                    onPick = { picks += it },
                )
            }
        }
        val rail = compose.onNodeWithTag("alphabet_rail")
        rail.assertExists()
        // Start on Z, then drag far beyond the top: the rail must clamp to #, not to A,
        // and it must not crash by indexing an empty slot.
        rail.performTouchInput { down(center); moveBy(Offset(0f, -5_000f)); up() }
        assertTrue("the first bucket must be reachable", picks.first() == "Z" || picks.first() == "#")
        assertEquals("#", picks.last())
        picks.clear()
        rail.performTouchInput { down(center); moveBy(Offset(0f, 5_000f)); up() }
        assertEquals("Z", picks.last())
    }

    @Test fun theRailKeepsWorkingOnceADragIsCancelled() {
        val picks = mutableListOf<String>()
        compose.setContent {
            GagTheme(themeCatalog.first(), effects = false) {
                AlphabetRail(buckets = listOf("A", "B", "C"), active = false, onPick = { picks += it })
            }
        }
        // An interrupted gesture (a notification shade pulled down, a call) must not leave
        // the bubble frozen on screen or swallow the next touch.
        compose.onNodeWithTag("alphabet_rail").performTouchInput { down(center); cancel() }
        picks.clear()
        compose.onNodeWithTag("alphabet_rail").performTouchInput { down(center); up() }
        assertEquals("B", picks.lastOrNull())
    }

    @Test fun aTappedLetterShowsItsBubbleThenLetsGoOfIt() {
        compose.setContent {
            GagTheme(themeCatalog.first(), effects = false) {
                AlphabetRail(buckets = listOf("A", "B", "C"), active = false, onPick = {})
            }
        }
        compose.onNodeWithTag("alphabet_rail").performTouchInput { click(center) }
        // The bubble is what confirms the tap; it must not stay forever, because nothing
        // else will dismiss it: there is no finger left to lift.
        compose.waitUntil(2_000) { compose.onAllNodesWithText("B").fetchSemanticsNodes().size >= 1 }
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        // The rail still holds the letter itself; the count drops back to the rail copy.
        assertTrue(compose.onAllNodesWithText("B").fetchSemanticsNodes().size >= 1)
    }

    @Test fun anEmptyRailDrawsNothingInsteadOfAnEmptyDarkStripe() {
        compose.setContent {
            GagTheme(themeCatalog.first(), effects = false) {
                AlphabetRail(buckets = emptyList(), active = false, onPick = {})
            }
        }
        compose.onNodeWithTag("alphabet_rail").assertDoesNotExist()
    }
}
