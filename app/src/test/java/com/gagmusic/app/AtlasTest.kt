package com.gagmusic.app

import com.gagmusic.app.data.ListenEvent
import com.gagmusic.app.data.atlasExplored
import org.junit.Assert.assertEquals
import org.junit.Test

class AtlasTest {
    @Test fun onlyOldHistoryAndHalfListensCount() {
        fun event(id: String, at: Long) = ListenEvent(0, id, at, "UTC", "2026-12-29", 0)
        val explored = atlasExplored(listOf(event("old", 1), event("new", 20)), setOf("half"), 10)
        assertEquals(setOf("old", "half"), explored)
    }
}
