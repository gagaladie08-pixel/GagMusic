@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.gagmusic.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.gagmusic.app.data.PlayPeriod
import com.gagmusic.app.data.StatsInsights

/** What the Stats tab knows, offered to GagMusic's screens. Null until it has been read. */
val LocalStatsInsights = compositionLocalOf<StatsInsights?> { null }

@Composable
fun PeriodChips(selected: PlayPeriod, onSelect: (PlayPeriod) -> Unit, modifier: Modifier = Modifier, fill: Boolean = false) {
    if (fill) {
        // Four equal buttons across the whole width, shaped and coloured by the theme.
        val t = com.gagmusic.app.ui.theme.LocalUniverse.current
        val shape = controlShape(t.id)
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayPeriod.entries.forEach { period ->
                val on = selected == period
                androidx.compose.material3.Surface(
                    selected = on,
                    onClick = { onSelect(period) },
                    modifier = Modifier.weight(1f).testTag("period_${period.name}"),
                    shape = shape,
                    color = if (on) t.primary else t.surface.copy(alpha = .6f),
                    contentColor = if (on) t.background else t.text,
                    border = androidx.compose.foundation.BorderStroke(1.dp, t.accent.copy(alpha = if (on) 1f else .5f)),
                ) {
                    Text(period.label, Modifier.padding(vertical = 8.dp), maxLines = 1,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        return
    }
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlayPeriod.entries.forEach { period ->
            FilterChip(selected == period, { onSelect(period) }, { Text(period.label) }, Modifier.testTag("period_${period.name}"))
        }
    }
}
