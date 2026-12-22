package com.gagmusic.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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
fun PeriodChips(selected: PlayPeriod, onSelect: (PlayPeriod) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlayPeriod.entries.forEach { period ->
            FilterChip(selected == period, { onSelect(period) }, { Text(period.label) }, Modifier.testTag("period_${period.name}"))
        }
    }
}
