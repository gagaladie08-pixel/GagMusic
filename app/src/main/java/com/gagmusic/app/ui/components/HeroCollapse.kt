package com.gagmusic.app.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

class HeroCollapse(val connection: NestedScrollConnection, val collapse: Float, val heightTrim: Dp)

/** Same folding as the artist banner: folds with the gesture, reopens only at the top. */
@Composable
fun rememberHeroCollapse(key: Any, list: LazyListState): HeroCollapse {
    val density = LocalDensity.current
    val range = with(density) { (ArtistHeroHeight - ArtistPinnedHeight).toPx() }.coerceAtLeast(1f)
    val offset = remember(key) { mutableFloatStateOf(0f) }
    val connection = remember(key, range) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f) return Offset.Zero
                val previous = offset.floatValue
                val next = (previous + available.y).coerceIn(-range, 0f)
                offset.floatValue = next
                return Offset(0f, next - previous)
            }
        }
    }
    val atTop by remember(list) { derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 } }
    LaunchedEffect(atTop) { if (atTop) offset.floatValue = 0f }
    val trim = -offset.floatValue
    return HeroCollapse(connection, (trim / range).coerceIn(0f, 1f), with(density) { trim.toDp() })
}
