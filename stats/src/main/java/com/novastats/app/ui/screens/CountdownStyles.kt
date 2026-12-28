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
    val stats = "${l.last} ${item.previousPosition ?: "–"}  ·  MEILLEUR ${item.peakPosition}  ·  ${item.periodsInChart} ${l.count}"
    @Composable fun cover(m: Modifier) = AsyncImage(item.coverUrl, item.name, m, contentScale = ContentScale.Crop)
    @Composable fun line(text: String, size: Int, color: Color = theme.text) =
        Text(text, color = color, fontSize = size.sp, lineHeight = (size + 4).sp, fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center, maxLines = 2)
    @Composable fun infos(ink: Color = theme.text) {
        line(item.name, 26, ink); line(item.secondary.orEmpty(), 16, ink); line(stats, 11, ink); line(badge, 18, theme.primary)
    }
    Box(modifier.fillMaxSize().padding(16.dp), Alignment.Center) {
        when (style) {
            1 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                line("N°$rank", 64, theme.primary)
                Box(Modifier.fillMaxWidth().height(260.dp)) {
                    Box(Modifier.align(Alignment.CenterStart).offset(x = (110 * p).dp).size(220.dp).rotate(t / 8f)
                        .clip(CircleShape).background(Color.Black).border(24.dp, Color.DarkGray, CircleShape), Alignment.Center) {
                        cover(Modifier.size(90.dp).clip(CircleShape))
                    }
                    cover(Modifier.align(Alignment.CenterStart).size(230.dp).clip(RoundedCornerShape(8.dp)))
                }
                infos()
            }
            2 -> Column(Modifier.graphicsLayer { translationY = (p - 1f) * 1500f }.clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFF4ECD8)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                cover(Modifier.fillMaxWidth().height(230.dp))
                line("N°$rank", 56, Color.Black)
                infos(Color.Black)
                line("- - - - - - - - - - - - - - - -", 16, Color.Black)
                line("▌▌│▌│▌▌▌│▌▌│▌│▌▌", 28, Color.Black)
            }
            3 -> Box(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))) {
                cover(Modifier.fillMaxSize().scale(1.15f - 0.15f * p + 0.02f * sin(t / 600f)))
                Text("NOVA", color = Color.White, fontSize = 72.sp, letterSpacing = 12.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp))
                Text(rank, color = theme.primary, fontSize = 130.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 80.dp, end = 12.dp).scale(2f - p))
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.65f)).padding(12.dp)) {
                    infos(Color.White)
                }
            }
            4 -> Column(Modifier.graphicsLayer { rotationY = (1f - p) * 180f + sin(t / 700f) * 10f; cameraDistance = 16 * density }
                .clip(RoundedCornerShape(20.dp)).background(theme.surface).border(6.dp, Color(0xFFFFD45A), RoundedCornerShape(20.dp))
                .padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                cover(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)))
                line("#$rank", 52, Color(0xFFFFD45A))
                infos()
            }
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                cover(Modifier.size(180.dp).clip(CircleShape))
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
                line(stats, 12)
            }
        }
    }
}
