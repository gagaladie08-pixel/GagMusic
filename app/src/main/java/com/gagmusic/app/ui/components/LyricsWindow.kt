package com.gagmusic.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.ui.theme.LocalUniverse

/**
 * Three lyric lines around the one being sung: the previous, the current, the next.
 *
 * The window is a plain value so it can be unit-tested without Compose; the player only
 * renders it. Keeping the concept here (instead of inline in the screen) is what makes
 * "the line above and below are dimmed, the middle one is not" a rule rather than a style.
 */
data class LyricWindow(val previous: String?, val current: String?, val next: String?) {
    val isEmpty: Boolean get() = previous == null && current == null && next == null
}

/**
 * Extracts the line before, at and after [active]. Blank lines are skipped so a gap in
 * the lyrics never leaves an empty row on screen, and out-of-range indices simply yield
 * nulls instead of throwing.
 */
fun lyricWindow(lines: List<LyricLine>, active: Int): LyricWindow {
    if (lines.isEmpty()) return LyricWindow(null, null, null)
    if (active !in lines.indices) return LyricWindow(null, null, null)
    fun textAt(index: Int): String? = lines.getOrNull(index)?.text?.takeIf { it.isNotBlank() }
    var before = active - 1
    while (before >= 0 && textAt(before) == null) before--
    var after = active + 1
    while (after <= lines.lastIndex && textAt(after) == null) after++
    return LyricWindow(textAt(before), textAt(active), textAt(after))
}

/**
 * How much room the cover may take when the lyric window owns the middle of the screen.
 *
 * The three lines used to sit *below* the artwork, which anchored them near the bottom: on a
 * tall phone the "current" line landed around 70 % of the height, never in the middle. The
 * window is now the visual centre of the free area, and the cover is sized from the height
 * that remains once its fixed 132 dp are taken away, so it can no longer push the lyrics
 * down. A small screen keeps a small cover instead of squeezing the window out.
 */
fun centeredCoverFraction(freeHeightDp: Float, lyricWindowDp: Float = 132f): Float {
    val remaining = freeHeightDp - lyricWindowDp
    return when {
        remaining <= 0f -> 0f
        remaining < 320f -> 0.55f
        remaining < 520f -> 0.62f
        else -> 0.68f
    }
}

/**
 * Renders [window]: the middle line full strength, the two neighbours at 45 % opacity.
 * Height is fixed on purpose — a taller current line must not push the transport controls.
 */
@Composable
fun LyricsWindowView(window: LyricWindow, loading: Boolean, modifier: Modifier = Modifier) {
    val t = LocalUniverse.current
    val dim = t.text.copy(alpha = .45f)
    val emptyLabel = when {
        loading -> "Chargement des paroles…"
        window.isEmpty -> "Touchez pour ouvrir les paroles"
        else -> null
    }
    Column(modifier.height(132.dp).testTag("lyrics_window"), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        if (emptyLabel != null) {
            Text(emptyLabel, style = MaterialTheme.typography.bodyMedium, color = dim, textAlign = TextAlign.Center)
            return@Column
        }
        Text(window.previous.orEmpty(), Modifier.fillMaxWidth().padding(horizontal = 12.dp).testTag("lyrics_previous"),
            style = MaterialTheme.typography.bodyLarge, color = dim, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        AnimatedContent(
            targetState = window.current.orEmpty(),
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "lyric_line",
        ) { line ->
            Text(line, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).testTag("lyrics_current"),
                style = MaterialTheme.typography.titleLarge, color = t.text, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(window.next.orEmpty(), Modifier.fillMaxWidth().padding(horizontal = 12.dp).testTag("lyrics_next"),
            style = MaterialTheme.typography.bodyLarge, color = dim, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
