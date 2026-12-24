package com.gagmusic.app.ui.components

import com.gagmusic.app.playback.Tempo

internal enum class Mood(val shows: List<String>) {
    CALM(listOf("angel", "cloud", "velvet", "y2k", "rainbow")),
    LIVELY(listOf("queen", "african", "survivor", "disco", "venom")),
    FIERCE(listOf("villain", "chaos", "solara", "revolution", "cyber")),
}

/** Tempo and loudness together; loudness alone while no clear rhythm is heard. */
internal fun moodOf(tempo: Tempo): Mood {
    val loud = tempo.loudness
    return if (tempo.confidence >= .3f && tempo.bpm > 0f) when {
        tempo.bpm >= 115f && loud >= .25f -> Mood.FIERCE
        tempo.bpm < 95f && loud < .4f -> Mood.CALM
        else -> Mood.LIVELY
    } else when {
        loud < .2f -> Mood.CALM
        loud < .45f -> Mood.LIVELY
        else -> Mood.FIERCE
    }
}

/** A song opens with the theme's own show, then follows the music without repeating within a family. */
internal class ShowSequencer(first: String) {
    private val played = mutableSetOf(first)
    var current = first
        private set

    fun next(tempo: Tempo): String {
        val family = moodOf(tempo).shows
        var left = family.filter { it !in played }
        if (left.isEmpty()) {
            played.removeAll(family.toSet())
            left = family.filter { it != current }
        }
        current = left.first()
        played += current
        return current
    }
}
