package com.novastats.app.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.novastats.app.ui.theme.Nova
import kotlin.math.sin

/** Styles 1 à 5 : vinyle, billet, magazine, carte à collectionner, panneau à volets. */
@Composable
internal fun Styled(style: Int, item: ChartItem, l: Labels, t: Int, badge: String, modifier: Modifier) {
    val theme = Nova.theme
    val p = (t / 900f).coerceIn(0f, 1f)
    val rank = "${item.officialPosition}"
    fun a(from: Int) = Modifier.alpha(((t - from) / 500f).coerceIn(0f, 1f))
    @Composable fun cover(m: Modifier) = AsyncImage(item.coverUrl, item.name, m, contentScale = ContentScale.Crop)
    @Composable fun line(text: String, size: Int, color: Color = theme.text, m: Modifier = Modifier) =
        Text(text, color = color, fontSize = size.sp, lineHeight = (size + 4).sp, fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center, maxLines = 2, modifier = m)
    @Composable fun infos(ink: Color = theme.text) {
        line(item.name, 26, ink, a(1000)); line(item.secondary.orEmpty(), 16, ink, a(1000)); Stats(item, l, ink, a(2600)); line(if (badge == "=") "STABLE" else badge, 18, theme.primary, a(1800))
    }
    BoxWithConstraints(modifier.fillMaxSize().padding(16.dp), Alignment.Center) {
        // Pochette carrée, entière, adaptée à la hauteur de l'écran.
        val side = minOf(maxWidth - 40.dp, maxHeight * 0.43f)
        when (style) {
            1 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                line("N°$rank", 56, theme.primary)
                val disc = side * 0.8f
                Box(Modifier.width(side * 0.8f + disc * 0.5f).height(side * 0.8f)) {
                    Box(Modifier.align(Alignment.CenterEnd).size(disc).rotate(t / 8f).clip(CircleShape).background(Color(0xFF0B0B0B))
                        .drawBehind {
                            for (i in 5..19) drawCircle(Color.White.copy(alpha = if (i % 4 == 0) 0.22f else 0.08f),
                                size.minDimension * i / 40f, style = Stroke(1.dp.toPx()))
                        }, Alignment.Center) {
                        cover(Modifier.size(disc * 0.38f).clip(CircleShape))
                    }
                    cover(Modifier.align(Alignment.CenterStart).size(side * 0.8f).clip(RoundedCornerShape(8.dp)))
                }
                Spacer(Modifier.height(16.dp))
                line(item.name, 28, m = a(1000)); line(item.secondary.orEmpty(), 18, m = a(1000)); Stats(item, l, theme.text, a(2600)); line(if (badge == "=") "STABLE" else badge, 22, theme.primary, a(1800))
            }
            2 -> Column(Modifier.graphicsLayer { translationY = (p - 1f) * 1500f }.clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFF4ECD8)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                cover(Modifier.size(side * 0.85f))
                line("N°$rank", 56, Color.Black)
                infos(Color.Black)
                line("- - - - - - - - - - - - - - - -", 16, Color.Black)
                line("▌▌│▌│▌▌▌│▌▌│▌│▌▌", 28, Color.Black)
            }
            3 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("NOVA", color = theme.text, fontSize = 64.sp, letterSpacing = 12.sp, fontWeight = FontWeight.Black)
                Box {
                    cover(Modifier.size(side).scale(2f - p))
                    Text(rank, color = theme.primary, fontSize = 96.sp, fontWeight = FontWeight.Black,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp))
                }
                infos()
            }
            4 -> Column(Modifier.graphicsLayer { rotationY = (1f - p) * 180f + sin(t / 700f) * 10f; cameraDistance = 16 * density }
                .clip(RoundedCornerShape(20.dp)).background(theme.surface).border(6.dp, Color(0xFFFFD45A), RoundedCornerShape(20.dp))
                .padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                cover(Modifier.size(side * 0.85f).clip(RoundedCornerShape(10.dp)))
                line("#$rank", 52, Color(0xFFFFD45A))
                infos()
            }
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                cover(Modifier.size(side * 0.6f).clip(RoundedCornerShape(12.dp)))
                Spacer(Modifier.height(16.dp))
                var from = 0
                listOf("NUMÉRO $rank", item.name, item.secondary.orEmpty(), badge).forEach { word ->
                    Row(Modifier.padding(2.dp)) {
                        word.uppercase().take(16).forEach { c ->
                            val delay = from++ * 30
                            Box(Modifier.padding(1.dp).size(19.dp, 30.dp)
                                .graphicsLayer { rotationX = 90f * (1f - ((t - delay) / 300f).coerceIn(0f, 1f)) }
                                .background(Color(0xFF222222), RoundedCornerShape(3.dp)), Alignment.Center) {
                                Text("$c", color = Color(0xFFFFE14D), fontSize = 15.sp, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                }
                Stats(item, l, theme.text, a(2600))
            }
        }
    }
}
