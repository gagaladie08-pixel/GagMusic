package com.gagmusic.app.ui.theme

import com.novastats.app.ui.theme.CustomThemeSpec
import com.novastats.app.ui.theme.NovaTheme
import com.novastats.app.ui.theme.NovaThemes
import com.novastats.app.ui.theme.IconStyle as NovaIconStyle

/**
 * GagMusic and the Stats tab (Nova) ship the same fifteen universes under different ids.
 * This table lets one choice drive both, so the whole app wears one theme.
 * A custom theme has no twin on the other side and is left alone.
 */
object ThemeLink {
    private val pairs = listOf(
        "cyber" to "cyber_nova", "disco" to "neon_disco", "villain" to "villain_era", "queen" to "slay_queen",
        "y2k" to "pink_y2k", "velvet" to "velvet_stage", "venom" to "pink_venom", "cloud" to "cloud_nine",
        "solara" to "solara", "chaos" to "chaos_born", "survivor" to "survivor", "rainbow" to "rainbow_pop",
        "revolution" to "pop_revolution", "african" to "african_confessions", "angel" to "bad_angel",
    )
    private val toNova = pairs.toMap()
    private val toGag = pairs.associate { (gag, nova) -> nova to gag }

    /** The Stats-tab theme matching a GagMusic theme, or null (custom or unknown). */
    fun novaIdFor(gagId: String): String? = toNova[gagId]

    /** The GagMusic theme matching a Stats-tab theme, or null (custom or unknown). */
    fun gagIdFor(novaId: String): String? = toGag[novaId]

    /**
     * The full Nova theme (colours, motion, signature effect, chart style) that matches a GagMusic theme.
     * A preset returns its twin; a custom theme becomes a Nova theme built from the same colours, fonts, corners,
     * icon style and transition, so every screen can read one description whichever engine draws it.
     */
    fun novaTheme(spec: ThemeSpec): NovaTheme {
        novaIdFor(spec.id)?.let { id -> NovaThemes.ALL.firstOrNull { it.id == id }?.let { return it } }
        val base = CustomThemeSpec(
            name = spec.name,
            cornerDp = spec.radius ?: 4,
            titleFont = novaFontName(spec.titleFont, "Orbitron"),
            bodyFont = novaFontName(spec.bodyFont, "Rajdhani"),
            transitionMs = spec.transitionMs ?: 280,
            icons = novaIcons(spec.icons, spec.radius == null),
        ).toTheme()
        return base.copy(
            primary = spec.primary, secondary = spec.secondary, glowSecondary = spec.glow, background = spec.background,
            surface = spec.surface, text = spec.text, textSecondary = spec.secondaryText, accent = spec.accent,
        )
    }

    /** GagMusic's icon styles under the names Nova gives them. Cut corners use Nova's spiky look. */
    fun novaIcons(style: IconStyle, cutCorners: Boolean = false): NovaIconStyle = when (style) {
        IconStyle.HUD -> NovaIconStyle.HUD
        IconStyle.ROUND -> NovaIconStyle.CHROME_ROUND
        IconStyle.SHARP -> if (cutCorners) NovaIconStyle.SPIKY else NovaIconStyle.RAW
        IconStyle.ROYAL -> NovaIconStyle.ROYAL
        IconStyle.BUBBLE -> NovaIconStyle.BUBBLE
        IconStyle.STAGE -> NovaIconStyle.STAGE
        IconStyle.SOLAR -> NovaIconStyle.SUN
        IconStyle.METAL -> NovaIconStyle.METAL
        IconStyle.PRISM -> NovaIconStyle.PRIDE
        IconStyle.CRYSTAL -> NovaIconStyle.CANDY
        IconStyle.FRAME -> NovaIconStyle.POLAROID
        IconStyle.GEOMETRIC -> NovaIconStyle.GEOMETRIC
        IconStyle.HALO -> NovaIconStyle.DUAL
    }

    /** GagMusic names a font `bebasneue`, Nova names it `Bebas Neue`. */
    fun novaFontName(gagFont: String, fallback: String): String {
        fun key(name: String) = name.lowercase().filter { it.isLetterOrDigit() }
        val names = NovaThemes.ALL.flatMap { listOf(it.titleFont, it.bodyFont) }.distinct()
        return names.firstOrNull { key(it) == key(gagFont) } ?: fallback
    }
}
