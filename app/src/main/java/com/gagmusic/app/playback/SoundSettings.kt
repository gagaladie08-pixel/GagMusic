package com.gagmusic.app.playback

import kotlin.math.ln

/** Everything the equalizer screen sets. Gains are in decibels, the rest from 0 to 1. */
data class SoundSettings(
    val on: Boolean = false,
    val preset: String = CUSTOM,
    val bands: List<Float> = FLAT,
    val custom: List<Float> = FLAT,
    val bass: Float = 0f,
    val treble: Float = 0f,
    val delay: Float = 0f,
    val size: Float = 0f,
    val wet: Float = 0f,
    val damping: Float = 0f,
) {
    /** The ten gains actually sent to the phone: the sliders plus the two boosts. */
    fun gains(): List<Float> = bands.mapIndexed { i, gain ->
        (gain + bass * BASS[i] + treble * BASS[9 - i]).coerceIn(-MAX, MAX)
    }

    /** For phones with their own bands: the gain at [hz], read between our ten sliders. */
    fun gainAt(hz: Float): Float {
        val gains = gains()
        if (hz <= FREQUENCIES.first()) return gains.first()
        if (hz >= FREQUENCIES.last()) return gains.last()
        val next = FREQUENCIES.indexOfFirst { it >= hz }
        val low = FREQUENCIES[next - 1].toFloat()
        val part = ln(hz / low) / ln(FREQUENCIES[next] / low)
        return gains[next - 1] + (gains[next] - gains[next - 1]) * part
    }

    fun choose(name: String) = copy(on = true, preset = name, bands = if (name == CUSTOM) custom else PRESETS.getValue(name))
    fun slide(index: Int, gain: Float): SoundSettings {
        val next = bands.toMutableList().also { it[index] = gain.coerceIn(-MAX, MAX) }
        return copy(on = true, preset = CUSTOM, bands = next, custom = next)
    }

    fun encode(): String = listOf(on, preset, bands.joinToString(","), custom.joinToString(","), bass, treble, delay, size, wet, damping).joinToString(";")

    companion object {
        const val MAX = 12f
        const val CUSTOM = "Personnalisé"
        val FREQUENCIES = listOf(31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
        private val FLAT = List(10) { 0f }
        private val BASS = listOf(8f, 7f, 5f, 3f, 1f, 0f, 0f, 0f, 0f, 0f)
        private fun p(vararg gains: Int) = gains.map { it.toFloat() }
        val PRESETS: Map<String, List<Float>> = linkedMapOf(
            CUSTOM to FLAT, "Normal" to p(3, 2, 0, 0, 0, 0, 0, 1, 2, 3), "Plat" to FLAT,
            "Basse" to p(8, 7, 5, 3, 1, 0, 0, 0, 0, 0), "Aigus" to p(0, 0, 0, 0, 0, 1, 3, 5, 7, 8),
            "Pop" to p(-2, 0, 2, 4, 5, 4, 2, 0, -1, -2), "Rock" to p(6, 5, 3, 0, -2, -1, 2, 4, 5, 6),
            "Jazz" to p(4, 3, 1, 2, -2, -2, 0, 1, 3, 4), "Blues" to p(3, 4, 2, 0, -1, 0, 1, 3, 2, 1),
            "Classique" to p(5, 4, 3, 2, -1, -1, 0, 2, 3, 4), "Dance" to p(6, 5, 2, 0, 0, -2, 0, 4, 4, 2),
            "Hip-hop" to p(6, 6, 3, 2, -1, -1, 1, 0, 2, 3), "Folk" to p(2, 2, 0, 0, 2, 3, 2, 1, 1, 0),
            "Campagne" to p(2, 1, 0, 1, 3, 3, 2, 2, 1, 1), "Heavy metal" to p(7, 5, 0, 3, 4, 2, 0, 3, 6, 6),
            "Doux" to p(2, 1, 0, 0, 1, 0, -1, -2, -3, -4),
        )

        fun decode(stored: String): SoundSettings = runCatching {
            val v = stored.split(";")
            fun list(text: String) = text.split(",").map { it.toFloat() }.also { require(it.size == 10) }
            SoundSettings(v[0].toBoolean(), v[1], list(v[2]), list(v[3]), v[4].toFloat(), v[5].toFloat(), v[6].toFloat(), v[7].toFloat(), v[8].toFloat(), v[9].toFloat())
        }.getOrDefault(SoundSettings())
    }
}
