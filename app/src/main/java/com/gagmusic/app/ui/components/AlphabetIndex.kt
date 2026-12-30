package com.gagmusic.app.ui.components

import com.gagmusic.app.data.Track
import com.gagmusic.app.data.normalized

/**
 * The alphabet rail of a long list.
 *
 * Three rules that make the difference between a gadget and something usable:
 *  - only letters that actually have entries appear (a rail full of dead ends is worse
 *    than no rail at all);
 *  - a title that starts with neither a letter nor a digit (an emoji, a quote, a
 *    parenthesis) goes to an explicit `#` bucket instead of disappearing;
 *  - accents are folded, so "Élévation" lives under E and the rail never shows a letter
 *    that looks empty but is not.
 *
 * Kept pure so the bucketing can be tested without composing a list.
 */
object AlphabetIndex {
    /** Bucket of a title: a single uppercase letter, a digit, or [#] for everything else. */
    fun bucketOf(title: String): String {
        val first = title.trim().firstOrNull() ?: return "#"
        // Normalising the whole first character folds É, Œ and the like to their base.
        val folded = first.toString().normalized()
        val letter = folded.firstOrNull() ?: return "#"
        return when {
            letter.isDigit() -> "#"          // "1989" and "…" share the same entry point
            letter in 'a'..'z' -> letter.uppercase()
            else -> "#"
        }
    }

    /** Buckets present in [tracks], in display order: digits/punctuation first, then A→Z. */
    fun buckets(tracks: List<Track>, key: (Track) -> String = { it.title }): List<String> =
        tracks.map { bucketOf(key(it)) }.distinct()
            .sortedWith(compareBy({ it != "#" }, { it }))

    /**
     * Position of the first track of [bucket], or null when the bucket is empty.
     * Used by the rail to scroll; returning null instead of 0 prevents a tap on a dead
     * letter from silently sending the list back to the top.
     */
    fun positionOf(tracks: List<Track>, bucket: String, key: (Track) -> String = { it.title }): Int? =
        tracks.indexOfFirst { bucketOf(key(it)) == bucket }.takeIf { it >= 0 }
}
