package com.gagmusic.app.ui.theme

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
}
