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

/** Verse 2: the cover spins as the label of a CD in the open player. */
@Composable
internal fun PinkDiscman(artwork: String, wide: Dp, tall: Dp, rise: Float, time: Float) {
    val player = ImageBitmap.imageResource(R.drawable.y2k_discman)
    val disc = ImageBitmap.imageResource(R.drawable.y2k_cd)
    val width = wide * .86f
    Box(Modifier.offset(x = (wide - width) / 2, y = tall * .17f + tall * (1f - rise)).size(width), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { pinkSticker(player, center, size.width) }
        Box(Modifier.size(width * .78f).graphicsLayer { rotationZ = (time * 120f) % 360f }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { pinkSticker(disc, center, size.width) }
            AsyncImage(artwork, null, Modifier.fillMaxSize(.42f).clip(CircleShape), contentScale = ContentScale.Crop)
            Box(Modifier.size(width * .07f).background(Color(0xFFE8E8EC), CircleShape))
        }
    }
}
