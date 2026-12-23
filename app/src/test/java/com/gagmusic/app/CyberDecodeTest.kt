package com.gagmusic.app

import com.gagmusic.app.ui.components.decodeWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CyberDecodeTest {
    @Test fun finishedWordIsUntouched() = assertEquals("lumière,", decodeWord("lumière,", 1f, 3))

    @Test fun noiseKeepsLengthAndPunctuation() {
        val noise = decodeWord("l'amour!", 0f, 3)
        assertEquals(8, noise.length)
        assertEquals('\'', noise[1])
        assertEquals('!', noise[7])
        assertFalse(noise.contains("amour"))
    }

    @Test fun lettersAppearFromTheLeft() = assertEquals("sup", decodeWord("supernova", .34f, 9).take(3))
}
