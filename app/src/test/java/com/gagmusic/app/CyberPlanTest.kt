package com.gagmusic.app

import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.ui.components.Nova
import com.gagmusic.app.ui.components.cyberPlan
import org.junit.Assert.assertEquals
import org.junit.Test

class CyberPlanTest {
    /** v = verse line, c = refrain line, _ = empty line; one line every four seconds. */
    private fun plan(song: String) = cyberPlan(
        song.mapIndexed { i, c -> LyricLine(i * 4000L, if (c == '_') "" else "ligne $i") },
        BooleanArray(song.length) { song[it] == 'c' },
    ).toList()

    private fun refrains(song: String) = plan(song).filterIndexed { i, _ -> song[i] == 'c' }.distinct()

    @Test fun threeRefrainsGiveThreeWorlds() = assertEquals(listOf(Nova.CORE, Nova.CIRCUIT, Nova.STAR), refrains("vvccvvccvvcc"))
    @Test fun twoRefrainsEndOnTheStar() = assertEquals(listOf(Nova.CORE, Nova.STAR), refrains("vvccvvcc"))
    @Test fun oneRefrainIsCutInTwo() = assertEquals(listOf(Nova.CORE, Nova.STAR), refrains("vvcccc"))
    @Test fun noRefrainStillHasAStar() = assertEquals(Nova.STAR, plan("vvvvvvvv").last())
    @Test fun versesAlternate() = assertEquals(listOf(Nova.VERSE, Nova.DRONE), plan("vvvvvvvvvvvv").take(8).distinct())
    @Test fun longSilenceIsAPause() = assertEquals(Nova.PAUSE, plan("vv_vv")[2])
}
