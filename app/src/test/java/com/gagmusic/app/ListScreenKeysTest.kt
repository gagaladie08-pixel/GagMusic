package com.gagmusic.app

import com.gagmusic.app.ui.ListScreenKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every track list shares one component; what must not be shared is the remembered
 * scroll position. These are the keys that make the difference, and a collision between
 * two of them would silently reintroduce the bug.
 */
class ListScreenKeysTest {
    private val constants = listOf(
        ListScreenKeys.LIBRARY, ListScreenKeys.FAVORITES, ListScreenKeys.HISTORY,
        ListScreenKeys.HIDDEN, ListScreenKeys.ALBUM, ListScreenKeys.PLAYLIST, ListScreenKeys.ARTIST,
    )

    @Test fun noTwoScreensShareTheSameRememberedPosition() {
        assertEquals(constants.size, constants.toSet().size)
    }

    @Test fun twoPlaylistsKeepTwoPositionsAndRenamingOneChangesNothing() {
        val first = ListScreenKeys.playlist("pl-1")
        val second = ListScreenKeys.playlist("pl-2")
        assertNotEquals(first, second)
        assertTrue(first.startsWith(ListScreenKeys.PLAYLIST))
        // The key is built from the id, so a rename cannot move it.
        assertEquals(first, ListScreenKeys.playlist("pl-1"))
    }

    @Test fun twoArtistsAreTwoScreensAndNeverCollideWithAPlaylist() {
        assertNotEquals(ListScreenKeys.artist("aya"), ListScreenKeys.artist("beyonce"))
        assertNotEquals(ListScreenKeys.artist("same"), ListScreenKeys.playlist("same"))
        assertNotEquals(ListScreenKeys.LIBRARY, ListScreenKeys.HIDDEN)
    }
}
