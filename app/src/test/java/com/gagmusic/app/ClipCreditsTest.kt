package com.gagmusic.app

import com.gagmusic.app.data.ClipCredits
import org.junit.Assert.assertEquals
import org.junit.Test

class ClipCreditsTest {
    private val whole = setOf("ac dc", "simon garfunkel")
    private fun split(credit: String) = ClipCredits.split(credit, whole) { it == "zara larsson" }

    @Test fun `list separators always cut`() {
        assertEquals("NMK, Zara Larsson", split("NMK/Zara Larsson"))
        assertEquals("A1, B2, C3, D4", split("A1; B2 • C3 feat. D4"))
    }

    @Test fun `names holding a separator stay whole`() {
        assertEquals("AC/DC", split("AC/DC"))
        assertEquals("Simon & Garfunkel", split("Simon & Garfunkel"))
        assertEquals("Mumford & Sons", split("Mumford & Sons"))
    }

    @Test fun `joining words cut beside a known artist`() {
        assertEquals("NMK, Zara Larsson", split("NMK & Zara Larsson"))
        assertEquals("Zara Larsson, NMK", split("Zara Larsson x NMK"))
    }
}
