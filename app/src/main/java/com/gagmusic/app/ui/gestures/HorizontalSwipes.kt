package com.gagmusic.app.ui.gestures

import kotlin.math.abs

/** Physical directions (not layout-direction dependent): within an open lyric page, right returns to artwork. */
fun lyricsPageAfterSwipe(showingLyrics: Boolean, dx: Float, dy: Float, threshold: Float): Boolean {
    if (!dx.isFinite() || !dy.isFinite() || threshold <= 0 || !threshold.isFinite() ||
        abs(dx) <= threshold || abs(dx) <= abs(dy)) return showingLyrics
    return dx < 0
}

enum class PlayerLyricsVersion { ORIGINAL, FRENCH }

/** From the cover, left selects the VO and right selects the saved French version. */
fun lyricsVersionFromCoverSwipe(dx: Float, dy: Float, threshold: Float): PlayerLyricsVersion? {
    if (!dx.isFinite() || !dy.isFinite() || !threshold.isFinite() || threshold <= 0 ||
        abs(dx) <= threshold || abs(dx) <= abs(dy)) return null
    return if (dx < 0) PlayerLyricsVersion.ORIGINAL else PlayerLyricsVersion.FRENCH
}

enum class LibrarySwipeAction { PLAY_NEXT, INFORMATION }

/** Inversion requested for library rows/cards: left queues next; right opens information. */
fun librarySwipeAction(dx: Float, threshold: Float): LibrarySwipeAction? = when {
    !dx.isFinite() || !threshold.isFinite() || threshold <= 0 -> null
    dx < -threshold -> LibrarySwipeAction.PLAY_NEXT
    dx > threshold -> LibrarySwipeAction.INFORMATION
    else -> null
}
