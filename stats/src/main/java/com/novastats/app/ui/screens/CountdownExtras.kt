package com.novastats.app.ui.screens

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.novastats.app.domain.Movement
import com.novastats.app.ui.theme.Nova
import kotlin.math.abs
import kotlin.math.sin

private fun prefs(c: Context) = c.getSharedPreferences("countdown_mode", Context.MODE_PRIVATE)
internal fun shortMode(c: Context) = prefs(c).getBoolean("short", false)
internal fun setShortMode(c: Context, v: Boolean) = prefs(c).edit().putBoolean("short", v).apply()

private fun p(ms: Int, from: Int, length: Int = 500) = ((ms - from) / length.toFloat()).coerceIn(0f, 1f)

/** Pochette floutée en la décodant en tout petit (marche aussi avant Android 12). */
@Composable
private fun Hidden(url: String?, modifier: Modifier) {
    val context = LocalContext.current
    val request = remember(url) { ImageRequest.Builder(context).data(url).size(10).precision(Precision.EXACT).build() }
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(Nova.theme.surface), Alignment.Center) {
        AsyncImage(request, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Text("?", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun Big(text: String, size: Int, color: Color, modifier: Modifier = Modifier) =
    Text(text, color = color, fontSize = size.sp, lineHeight = (size + 6).sp, fontWeight = FontWeight.Black,
        textAlign = TextAlign.Center, modifier = modifier)

/** Teasing du n°1 : pochette floutée qui tremble et roulement qui accélère. */
@Composable
internal fun Teasing(item: ChartItem, ms: Int) {
    val theme = Nova.theme
    val x = ms / 1000f
    Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Hidden(item.coverUrl, Modifier.fillMaxWidth(0.75f).aspectRatio(1f)
            .graphicsLayer { translationX = sin(x * 55) * 10.dp.toPx() * (x / 3f) })
        Spacer(Modifier.height(24.dp))
        Big("ET LE N°1 EST…", 30, theme.primary)
        Spacer(Modifier.height(24.dp))
        Row(Modifier.height(60.dp).fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.Bottom) {
            repeat(24) { i ->
                val h = 8 + abs(sin(i * 1.7f + x * (6 + x * 9))) * 50 * (0.25f + x / 3f).coerceAtMost(1f)
                Box(Modifier.width(7.dp).height(h.dp).background(if (i < x * 8) theme.secondary else theme.textSecondary))
            }
        }
    }
}

/** Duel des deux premiers, floutés ; l'ordre d'affichage ne dévoile rien. */
@Composable
internal fun Duel(a: ChartItem, b: ChartItem, ms: Int) {
    val theme = Nova.theme
    val (first, second) = if (a.entityId < b.entityId) a to b else b to a
    Column(Modifier.fillMaxSize().padding(16.dp), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
        Hidden(first.coverUrl, Modifier.weight(1f, false).aspectRatio(1f).graphicsLayer { translationX = (p(ms, 0, 700) - 1f) * 1200f })
        Big("VS", 44, theme.secondary, Modifier.alpha(p(ms, 600, 300)))
        Hidden(second.coverUrl, Modifier.weight(1f, false).aspectRatio(1f).graphicsLayer { translationX = (1f - p(ms, 0, 700)) * 1200f })
        Big("QUI SERA N°1 ?", 28, theme.primary, Modifier.alpha(p(ms, 1200)))
    }
}

/** La pochette glisse de l'ancien rang au nouveau. */
@Composable
internal fun Race(item: ChartItem, ms: Int) {
    val theme = Nova.theme
    val from = (item.previousPosition ?: return).coerceAtMost(11)
    val to = item.officialPosition
    val ink = if (theme.primary.luminance() > 0.4f) Color.Black else Color.White
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Big("${item.previousPosition} → $to", 30, theme.text)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val row = maxHeight / 11
            repeat(10) { i ->
                Row(Modifier.offset(y = row * i).height(row).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", color = theme.textSecondary, fontSize = 18.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(40.dp))
                    Box(Modifier.weight(1f).fillMaxHeight(0.8f).clip(RoundedCornerShape(10.dp)).background(theme.surface.copy(alpha = 0.6f)))
                }
            }
            val k = p(ms, 500, 1400)
            val at = from + (to - from) * k * k * (3 - 2 * k)
            Row(Modifier.offset(y = row * (at - 1f)).padding(start = 36.dp).height(row).fillMaxWidth()
                .clip(RoundedCornerShape(12.dp)).background(theme.primary), verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(item.coverUrl, null, Modifier.fillMaxHeight().aspectRatio(1f), contentScale = ContentScale.Crop)
                Text(item.name, color = ink, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp))
            }
        }
    }
}

/** Montée, entrée ou record de cette fiche, s'il y en a un. */
internal fun eventOf(item: ChartItem, top: List<ChartItem>, l: Labels): Pair<String, String>? {
    val climb = top.maxOfOrNull { (it.movement as? Movement.Up)?.places ?: 0 } ?: 0
    val entry = top.filter { it.movement == Movement.New }.minOfOrNull { it.officialPosition }
    val record = top.filter { it.peakPosition == 1 }.maxOfOrNull { it.timesAtPeak } ?: 0
    val move = item.movement
    return when {
        item.officialPosition == 1 && item.timesAtPeak > 1 && item.timesAtPeak >= record ->
            "RECORD AU N°1" to "${item.timesAtPeak} ${l.count} au sommet"
        move is Movement.Up && move.places == climb -> "PLUS FORTE MONTÉE" to "▲ $climb places"
        move == Movement.New && item.officialPosition == entry -> "MEILLEURE ENTRÉE" to "NEW · directement n°$entry"
        else -> null
    }
}

@Composable
internal fun EventBanner(title: String, detail: String, t: Int, duration: Int) {
    val theme = Nova.theme
    if (t < 3000 || t > duration - 300) return
    val ink = if (theme.accent.luminance() > 0.18f) Color.Black else Color.White
    val out = if (duration > 7000) p(t, 6000, 300) else 0f
    Box(Modifier.fillMaxSize(), BiasAlignment(0f, -0.2f)) {
        Column(Modifier.fillMaxWidth().graphicsLayer { translationX = (p(t, 3000, 450) - 1f + out) * size.width; rotationZ = -3f }
            .background(theme.accent).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Big(title, 26, ink); Big(detail, 16, ink)
        }
    }
}

/** Ceux qui quittent le Top 10. */
@Composable
internal fun Exits(items: List<ChartItem>, ms: Int) {
    val theme = Nova.theme
    Column(Modifier.fillMaxSize().padding(16.dp), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Big("ILS QUITTENT LE TOP 10", 24, theme.secondary)
        items.take(5).forEachIndexed { i, item ->
            Row(Modifier.fillMaxWidth().graphicsLayer { translationX = (1f - p(ms, 300 + i * 350)) * 1200f }
                .clip(RoundedCornerShape(16.dp)).background(theme.surface.copy(alpha = 0.8f)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(item.coverUrl, null, Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(item.name, color = theme.text, fontSize = 17.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("était n°${item.previousPosition} · maintenant n°${item.officialPosition}", color = theme.textSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}
