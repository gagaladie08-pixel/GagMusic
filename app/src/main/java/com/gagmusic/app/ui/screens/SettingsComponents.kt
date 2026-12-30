package com.gagmusic.app.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gagmusic.app.ui.components.GagIcon
import com.gagmusic.app.ui.components.PageTitle
import com.gagmusic.app.ui.theme.LocalUniverse

private val CARD_SHAPE = RoundedCornerShape(20.dp)
private val BADGE_SHAPE = RoundedCornerShape(12.dp)
private val SEGMENT_HEIGHT = 48.dp
private const val CARD_FILL_ALPHA = 0.45f
private const val CARD_BORDER_ALPHA = 0.3f
private const val TINT_ALPHA = 0.18f
private const val HERO_ALPHA = 0.24f

/** A rounded, lightly lit block that follows the colours of the active universe. */
@Composable
internal fun SettingsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = CARD_SHAPE,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = CARD_FILL_ALPHA),
        border = BorderStroke(1.dp, LocalUniverse.current.primary.copy(alpha = CARD_BORDER_ALPHA)),
    ) { Column(content = content) }
}

@Composable
internal fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(top = 20.dp)) {
        Text(
            title,
            Modifier.padding(start = 20.dp, bottom = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = LocalUniverse.current.accent,
        )
        SettingsCard(content = content)
    }
}

@Composable
private fun IconBadge(icon: ImageVector) {
    val accent = LocalUniverse.current.accent
    Box(Modifier.size(40.dp).clip(BADGE_SHAPE).background(accent.copy(alpha = TINT_ALPHA)), Alignment.Center) {
        GagIcon(icon, modifier = Modifier.size(22.dp), tint = accent)
    }
}

internal data class RowLabel(val title: String, val subtitle: String, val icon: ImageVector)

@Composable
internal fun SettingsRowLayout(label: RowLabel, modifier: Modifier = Modifier, trailing: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBadge(label.icon)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label.title, style = MaterialTheme.typography.titleSmall)
            Text(label.subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(8.dp))
        trailing()
    }
}

@Composable
internal fun SettingRow(label: RowLabel, state: String = "", onClick: () -> Unit) {
    SettingsRowLayout(label, Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.isNotEmpty()) Text(state, style = MaterialTheme.typography.labelLarge)
            Icon(Icons.Outlined.ChevronRight, null)
        }
    }
}

/** The centrepiece of the screen: the active universe and its three main colours. */
@Composable
internal fun UniverseCard(onClick: () -> Unit) {
    val universe = LocalUniverse.current
    val colors = listOf(universe.primary, universe.secondary, universe.glow)
    SettingsCard(Modifier.padding(top = 4.dp)) {
        Column(Modifier.background(Brush.linearGradient(colors.map { it.copy(alpha = HERO_ALPHA) })).clickable(onClick = onClick).padding(20.dp)) {
            Text("Votre univers", style = MaterialTheme.typography.bodyMedium)
            Text(universe.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                colors.forEach { ColorDot(it) }
                Spacer(Modifier.weight(1f))
                Text("Changer", style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Outlined.ChevronRight, null)
            }
        }
    }
}

@Composable
private fun ColorDot(color: Color) = Box(Modifier.size(24.dp).clip(CircleShape).background(color))

/** One bar with a sliding cursor, instead of four separate chips. */
@Composable
internal fun ThresholdSelector(choices: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    if (choices.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    BoxWithConstraints(Modifier.fillMaxWidth().clip(BADGE_SHAPE).background(MaterialTheme.colorScheme.background)) {
        val segment = maxWidth / choices.size
        val offset by animateDpAsState(segment * choices.indexOf(selected).coerceAtLeast(0), label = "threshold")
        Box(Modifier.offset(x = offset).width(segment).height(SEGMENT_HEIGHT).padding(4.dp)
            .clip(BADGE_SHAPE).background(LocalUniverse.current.primary.copy(alpha = HERO_ALPHA * 2)))
        Row {
            choices.forEach { seconds ->
                val choose = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onSelect(seconds) }
                Box(Modifier.weight(1f).height(SEGMENT_HEIGHT).clickable(onClick = choose).testTag("listen_threshold_$seconds"), Alignment.Center) {
                    Text("$seconds s", style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** Page title with the back arrow on the left, shared by the settings pages. */
@Composable
internal fun SettingsHeader(title: String, subtitle: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack, Modifier.padding(start = 4.dp)) { Icon(Icons.Outlined.ArrowBack, "Retour") }
        PageTitle(title, subtitle, Modifier.weight(1f))
    }
}
