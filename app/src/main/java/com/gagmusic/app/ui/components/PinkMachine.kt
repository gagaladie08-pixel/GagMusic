@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gagmusic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.R
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*
import kotlin.random.Random
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.Dp

/** Each word of the chorus drops out of the chute as a gumball and pops into place. */
@Composable
internal fun BoxScope.PinkGumballs(line: LyricLine, now: Long, effects: Boolean, wide: Dp, startOf: (Int) -> Long) {
    val words = Regex("\\S+").findAll(line.text).toList()
    val font = MaterialTheme.typography.titleLarge.fontFamily
    // Where each word sits, so its gumball knows where to fly.
    val places = remember(line) { mutableStateMapOf<Int, Offset>() }
        run {
            val longest = words.maxOfOrNull { it.value.length } ?: 1
            val size = minOf(36f, (wide.value - 60f) / (longest * .72f))
            val style = TextStyle(fontFamily = font, fontWeight = FontWeight.Black, fontSize = size.sp,
                lineHeight = (size * 1.6f).sp, textAlign = TextAlign.Center)
            FlowRow(Modifier.align(BiasAlignment(0f, -.05f)).fillMaxWidth().padding(horizontal = 30.dp),
                horizontalArrangement = Arrangement.Center) {
                words.forEachIndexed { i, word ->
                    Box(Modifier.padding(horizontal = 6.dp)
                        .onGloballyPositioned { places[i] = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f) }
                        .graphicsLayer {
                            val t = if (effects) ((now - startOf(i) - 260) / 220f).coerceIn(0f, 1f) else 1f
                            alpha = if (t > 0f) 1f else 0f
                            scaleX = .4f + .6f * t + sin(t * PI.toFloat()) * .2f
                            scaleY = scaleX
                        }) {
                        Text(word.value.uppercase(), style = style.copy(color = PinkHot, drawStyle = Stroke(15f, join = StrokeJoin.Round)))
                        Text(word.value.uppercase(), style = style.copy(color = Color.White))
                    }
                }
            }
            if (effects) Canvas(Modifier.fillMaxSize()) {
                val height = this.size.height * .34f
                val mouth = Offset(this.size.width / 2, this.size.height - height * .18f)
                val radius = this.size.width * .055f
                words.indices.forEach { i ->
                    val to = places[i] ?: return@forEach
                    val age = (now - startOf(i)).toFloat()
                    val colour = listOf(Color(0xFFFF2F92), Color(0xFF5FB8FF), Color(0xFFFF8CC6))[i % 3]
                    if (age >= 0f && age < 260f) {
                        // The gumball leaves the chute and arcs up to its word.
                        val p = age / 260f
                        val at = mouth + (to - mouth) * p + Offset(sin(p * PI.toFloat()) * this.size.width * .18f * if (i % 2 == 0) 1 else -1, 0f)
                        val r = radius * (.6f + .4f * p)
                        drawCircle(Brush.radialGradient(listOf(Color.White, colour, lerp(colour, Color.Black, .35f)),
                            at - Offset(r * .35f, r * .35f), r * 1.5f), r, at)
                    } else if (age >= 260f && age < 560f) {
                        val p = (age - 260f) / 300f
                        drawCircle(colour, radius * (1f + p * 1.6f), to, alpha = 1f - p, style = Stroke(radius * .3f * (1f - p)))
                        repeat(9) {
                            val angle = it * 2f * PI.toFloat() / 9f
                            drawCircle(colour, radius * .3f * (1f - p), to + Offset(cos(angle), sin(angle)) * (radius * (1f + p * 2.2f)), alpha = 1f - p)
                        }
                    }
                }
            }
        }
}
