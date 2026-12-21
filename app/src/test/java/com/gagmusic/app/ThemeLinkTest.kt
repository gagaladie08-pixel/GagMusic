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

    private fun key(name: String) = name.lowercase().filter { it.isLetterOrDigit() }
    private fun rgb(c: androidx.compose.ui.graphics.Color) =
        ((c.red * 255f + .5f).toInt() shl 16) or ((c.green * 255f + .5f).toInt() shl 8) or (c.blue * 255f + .5f).toInt()

    @Test fun twinsAreTheSameUniverseOnEveryColourFontAndCorner() {
        themeCatalog.forEach { gag ->
            val nova = ThemeLink.novaTheme(gag)
            val gagColours = listOf(gag.primary, gag.secondary, gag.glow, gag.background, gag.surface, gag.text, gag.secondaryText, gag.accent)
            val novaColours = listOf(nova.primary, nova.secondary, nova.glowSecondary, nova.background, nova.surface, nova.text, nova.textSecondary, nova.accent)
            assertEquals("couleurs de ${gag.id}", gagColours.map(::rgb), novaColours.map(::rgb))
            assertEquals("police des titres de ${gag.id}", key(gag.titleFont), key(nova.titleFont))
            assertEquals("police du corps de ${gag.id}", key(gag.bodyFont), key(nova.bodyFont))
            if (gag.radius != null) assertEquals("rayon de ${gag.id}", gag.radius, nova.cornerDp)
            if (gag.transitionMs != null) assertEquals("durée de ${gag.id}", gag.transitionMs, nova.transitionMs)
            // Cloud Nine is the one preset whose GagMusic icons (bubbles) are drawn as clouds by Nova.
            val expectedIcons = if (gag.id == "cloud") com.novastats.app.ui.theme.IconStyle.CLOUD else ThemeLink.novaIcons(gag.icons, gag.radius == null)
            assertEquals("icônes de ${gag.id}", expectedIcons, nova.icons)
        }
    }

    @Test fun aCustomThemeBecomesANovaThemeWithItsOwnColours() {
        val custom = themeCatalog.first().copy(id = "custom", name = "Mon univers", titleFont = "anton", bodyFont = "inter", radius = null)
        val nova = ThemeLink.novaTheme(custom)
        assertEquals("custom", nova.id)
        assertEquals("Mon univers", nova.name)
        assertEquals(rgb(custom.primary), rgb(nova.primary))
        assertEquals("Anton", nova.titleFont)
        assertEquals("Inter", nova.bodyFont)
        assertEquals(com.novastats.app.ui.theme.IconStyle.HUD, nova.icons)
    }

    @Test fun anUnknownFontFallsBackInsteadOfBreaking() {
        assertEquals("Orbitron", ThemeLink.novaFontName("policeinconnue", "Orbitron"))
    }
}
