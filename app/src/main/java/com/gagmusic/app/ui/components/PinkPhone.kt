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

/** The open flip phone and what its screen shows: texts, typing dots or a draft on a dying battery. */
@Composable
internal fun PinkPhone(
    stage: PinkStage, artwork: String, lines: List<LyricLine>, active: Int, typed: Int,
    wide: Dp, tall: Dp, rise: Float, time: Float,
) {
    val phone = ImageBitmap.imageResource(R.drawable.y2k_phone)
    val phoneWidth = wide * .76f
    val phoneHeight = phoneWidth * (phone.height.toFloat() / phone.width)
    val top = tall * .135f + tall * (1f - rise)
    val line = lines.getOrNull(active)
    val draft = stage == PinkStage.BRIDGE
    val typing = stage == PinkStage.TYPING
    Canvas(Modifier.fillMaxSize()) {
        val w = phoneWidth.toPx()
        pinkSticker(phone, Offset(size.width / 2, top.toPx() + phoneHeight.toPx() / 2), w)
        if (!typing && line != null && typed < line.text.length) {
            // A key lights up under each thumb tap.
            val key = ((time * 9).toInt() * 5) % 12
            val at = Offset((size.width - w) / 2 + w * listOf(.24f, .5f, .77f)[key % 3], top.toPx() + phoneHeight.toPx() * (.717f + .05f * (key / 3)))
            drawCircle(Brush.radialGradient(listOf(Color.White, Color(0x99FF9ED0), Color.Transparent), at, w * .14f), w * .14f, at)
        }
    }
    Box(Modifier.offset(x = wide * .228f, y = top + phoneHeight * .092f).size(wide * .545f, phoneHeight * .33f)
        .clip(RoundedCornerShape(4.dp)).background(PinkPlum)) {
        AsyncImage(artwork, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (draft) .7f else .3f)))
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().background(PinkPlum).padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text("▂▄▆", fontSize = 10.sp, color = Color.White)
                Text(if (draft) "✎ Brouillon" else "✉ Messages", fontSize = 10.sp, color = Color.White, maxLines = 1)
                Text(if (!draft) "▮▮▯" else if ((time * 2).toInt() % 2 == 0) "▮▯▯" else "▯▯▯", fontSize = 10.sp,
                    color = if (draft) Color(0xFFFF5252) else Color.White)
            }
            Column(Modifier.weight(1f).fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.Bottom) {
                if (!draft) lines.take((if (typing) active + 1 else active).coerceAtLeast(0)).filter { it.text.isNotBlank() }.takeLast(2).forEach {
                    Text(it.text, fontSize = 12.sp, lineHeight = 15.sp, color = PinkPlum, maxLines = 2, modifier = Modifier
                        .padding(bottom = 6.dp).background(Color.White.copy(alpha = .9f), RoundedCornerShape(12.dp, 12.dp, 12.dp, 2.dp))
                        .padding(horizontal = 9.dp, vertical = 5.dp))
                }
                if (typing) Text(".".repeat(1 + (time * 3).toInt() % 3) + " en train d’écrire", fontSize = 13.sp, color = PinkPlum,
                    modifier = Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 6.dp))
                else if (line != null && typed > 0) {
                    val size = if (line.text.length <= 40) 20 else 16
                    Text(line.text.take(typed) + if (draft) "▏" else "", fontFamily = MaterialTheme.typography.titleLarge.fontFamily,
                        fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = (size * 1.25f).sp, color = Color.White,
                        modifier = Modifier.align(Alignment.End).background(if (draft) Color(0xFF6B5566) else PinkHot,
                            RoundedCornerShape(14.dp, 14.dp, 2.dp, 14.dp)).padding(horizontal = 11.dp, vertical = 8.dp))
                }
            }
        }
    }
}

/** The closed clapet: it buzzes during the intro and receives the cover sticker at the end. */
@Composable
internal fun PinkClosedPhone(artwork: String, wide: Dp, tall: Dp, rise: Float, buzz: Float, stuck: Float) {
    val closed = ImageBitmap.imageResource(R.drawable.y2k_phone_closed)
    val width = wide * .66f
    val height = width * (closed.height.toFloat() / closed.width)
    val top = tall * .2f + tall * (1f - rise)
    Box(Modifier.offset(x = (wide - width) / 2, y = top).size(width, height).graphicsLayer { rotationZ = buzz }) {
        Canvas(Modifier.fillMaxSize()) { pinkSticker(closed, center, size.width) }
        if (stuck > 0f) AsyncImage(artwork, null, Modifier.align(BiasAlignment(0f, .12f)).size(width * .56f)
            .graphicsLayer { scaleX = 1.8f - .8f * stuck; scaleY = scaleX; rotationZ = -8f * stuck; alpha = stuck }
            .background(Color.White, CircleShape).padding(6.dp).clip(CircleShape), contentScale = ContentScale.Crop)
    }
}
