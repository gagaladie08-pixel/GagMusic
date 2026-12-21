package com.gagmusic.app

import com.gagmusic.app.ui.theme.ThemeLink
import com.gagmusic.app.ui.theme.themeCatalog
import com.novastats.app.ui.theme.NovaThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ThemeLinkTest {
    @Test fun everyGagThemeHasAStatsTwin() {
        themeCatalog.forEach { assertNotNull("pas de jumeau pour ${it.id}", ThemeLink.novaIdFor(it.id)) }
    }

    @Test fun everyStatsThemeHasAGagTwin() {
        NovaThemes.ALL.forEach { assertNotNull("pas de jumeau pour ${it.id}", ThemeLink.gagIdFor(it.id)) }
    }

    @Test fun twinsPointAtRealThemesAndBackAgain() {
        themeCatalog.forEach { gag ->
            val nova = ThemeLink.novaIdFor(gag.id)!!
            assertEquals(nova, NovaThemes.ALL.single { it.id == nova }.id)
            assertEquals(gag.id, ThemeLink.gagIdFor(nova))
        }
    }

    @Test fun twinsShareTheirMainColours() {
        themeCatalog.forEach { gag ->
            val nova = NovaThemes.ALL.single { it.id == ThemeLink.novaIdFor(gag.id) }
            val gagRgb = gag.palette[0].removePrefix("#").toLong(16).toInt()
            val novaRgb = (nova.primary.red * 255f + .5f).toInt() shl 16 or ((nova.primary.green * 255f + .5f).toInt() shl 8) or (nova.primary.blue * 255f + .5f).toInt()
            assertEquals("couleur principale de ${gag.id}", gagRgb, novaRgb)
        }
    }

    @Test fun customThemesAreLeftAlone() {
        assertNull(ThemeLink.novaIdFor("custom"))
        assertNull(ThemeLink.gagIdFor("custom"))
        assertNull(ThemeLink.novaIdFor("inconnu"))
    }
}
