package com.gagmusic.app

import com.gagmusic.app.ui.components.prideLetters
import org.junit.Assert.assertEquals
import org.junit.Test

class SurvivorFlagsTest {
    @Test fun crowdFlagsSpellTheAcronymInOrder() = assertEquals("LGBTQ+", prideLetters.joinToString(""))
}
