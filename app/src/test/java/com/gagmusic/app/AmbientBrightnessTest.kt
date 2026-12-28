package com.gagmusic.app

import com.gagmusic.app.ambient.ambientBrightness
import org.junit.Assert.assertEquals
import org.junit.Test

class AmbientBrightnessTest {
    @Test fun `chaque tranche horaire a sa luminosite`() {
        val expected = mapOf(5 to .15f, 6 to .30f, 11 to .30f, 12 to .40f, 17 to .40f, 18 to .20f, 21 to .20f, 22 to .15f, 0 to .15f)
        expected.forEach { (hour, value) -> assertEquals("heure $hour", value, ambientBrightness(hour), 0f) }
    }
}
