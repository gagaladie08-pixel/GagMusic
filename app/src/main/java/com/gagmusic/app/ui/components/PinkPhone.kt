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
import androidx.compose.ui.geometry.Size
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

/** The open flip phone and what its screen shows: texts, typing dots or a draft on a dying battery. */
@Composable
internal fun PinkPhone(
    stage: PinkStage, artwork: String, title: String, lines: List<LyricLine>, active: Int, typed: Int,
    wide: Dp, tall: Dp, rise: Float, time: Float, beat: Float,
) {
    val phone = ImageBitmap.imageResource(R.drawable.y2k_phone)
    val phoneWidth = wide * .62f
    val phoneHeight = phoneWidth * (phone.height.toFloat() / phone.width)
    val top = tall * .12f + tall * (1f - rise)
    val line = lines.getOrNull(active)
    val draft = stage == PinkStage.BRIDGE
    val typing = stage == PinkStage.TYPING
    Canvas(Modifier.fillMaxSize()) {
        val w = phoneWidth.toPx()
        pinkSticker(phone, Offset(size.width / 2, top.toPx() + phoneHeight.toPx() / 2), w)
        if (!typing && line != null && typed in 1 until line.text.length) {
            // The key of the letter being typed sinks under the thumb.
            val key = pinkKey(line.text[typed - 1])
            val at = Offset((size.width - w) / 2 + w * listOf(.24f, .5f, .77f)[key % 3], top.toPx() + phoneHeight.toPx() * (.717f + .05f * (key / 3)))
            drawCircle(PinkPlum.copy(alpha = .45f), w * .075f, at)
            drawCircle(Brush.radialGradient(listOf(Color.White, Color(0x99FF9ED0), Color.Transparent), at, w * .13f), w * .13f, at)
        }
    }
    Box(Modifier.offset(x = (wide - phoneWidth) / 2 + phoneWidth * .143f, y = top + phoneHeight * .0913f)
        .size(phoneWidth * .706f, phoneHeight * .337f).clip(RoundedCornerShape(4.dp)).background(PinkPlum)) {
        AsyncImage(artwork, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (draft) .7f else .3f)))
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().background(PinkPlum).padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("▂▄▆", fontSize = 9.sp, color = Color.White)
                Text(title, fontFamily = PinkPixel, fontSize = 11.sp, color = Color.White, maxLines = 1, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(horizontal = 5.dp).titleMarquee())
                Canvas(Modifier.size(18.dp, 9.dp)) {
                    val color = if (draft) Color(0xFFFF5252) else Color.White
                    val body = size.width * .88f
                    drawRect(color, size = Size(body, size.height), style = Stroke(1.dp.toPx()))
                    drawRect(color, Offset(body, size.height * .3f), Size(size.width - body, size.height * .4f))
                    val charge = if (!draft) .66f else if ((time * 2).toInt() % 2 == 0) .2f else 0f
                    drawRect(color, Offset(2.dp.toPx(), 2.dp.toPx()), Size((body - 4.dp.toPx()) * charge, size.height - 4.dp.toPx()))
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().padding(6.dp), verticalArrangement = Arrangement.Bottom) {
                if (!draft) lines.take((if (typing) active + 1 else active).coerceAtLeast(0)).filter { it.text.isNotBlank() }.takeLast(2).forEach {
                    Text(it.text, fontFamily = PinkPixel, fontSize = 11.sp, lineHeight = 14.sp, color = PinkPlum, maxLines = 2, modifier = Modifier
                        .padding(bottom = 5.dp).background(Color.White.copy(alpha = .9f), RoundedCornerShape(10.dp, 10.dp, 10.dp, 2.dp))
                        .padding(horizontal = 7.dp, vertical = 4.dp))
                }
                if (typing) Row(Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(horizontal = 8.dp, vertical = 5.dp)) {
                    repeat(3) {
                        Text("♥", fontSize = 14.sp, color = PinkHot, modifier = Modifier.padding(horizontal = 1.dp)
                            .graphicsLayer { translationY = -abs(sin(time * 5f - it * .7f)) * 5.dp.toPx() })
                    }
                    Text(" en train d’écrire", fontFamily = PinkPixel, fontSize = 12.sp, color = PinkPlum)
                } else if (line != null && typed > 0) {
                    val size = if (line.text.length <= 40) 17 else 14
                    Text(pinkTyped(line.text, typed, draft, time) + if (draft) "▏" else "", fontFamily = PinkPixel,
                        fontSize = size.sp, lineHeight = (size * 1.2f).sp, color = Color.White,
                        modifier = Modifier.align(Alignment.End).background(if (draft) Color(0xFF6B5566) else PinkHot,
                            RoundedCornerShape(12.dp, 12.dp, 2.dp, 12.dp)).padding(horizontal = 8.dp, vertical = 6.dp))
                }
            }
        }
    }
    PinkCharms(artwork, (wide + phoneWidth) / 2 - 8.dp, top + phoneHeight * .58f, time, beat)
}

/** The closed clapet: it buzzes during the intro and receives the cover sticker at the end. */
@Composable
internal fun PinkClosedPhone(artwork: String, wide: Dp, tall: Dp, rise: Float, buzz: Float, stuck: Float, time: Float, beat: Float) {
    val closed = ImageBitmap.imageResource(R.drawable.y2k_phone_closed)
    val width = wide * .66f
    val height = width * (closed.height.toFloat() / closed.width)
    val top = tall * .23f + tall * (1f - rise)
    Box(Modifier.offset(x = (wide - width) / 2, y = top).size(width, height).graphicsLayer { rotationZ = buzz }) {
        Canvas(Modifier.fillMaxSize()) { pinkSticker(closed, center, size.width) }
        // The cover fills the whole pink panel, inside the rhinestones.
        if (stuck > 0f) AsyncImage(artwork, null, Modifier.offset(width * .11f, height * .199f).size(width * .78f, height * .657f)
            .graphicsLayer { scaleX = 1.5f - .5f * stuck; scaleY = scaleX; rotationZ = -8f * (1f - stuck); alpha = stuck }
            .clip(RoundedCornerShape(18)), contentScale = ContentScale.Crop)
    }
    PinkCharms(artwork, (wide + width) / 2 - 12.dp, top + height * .14f, time, beat)
}
