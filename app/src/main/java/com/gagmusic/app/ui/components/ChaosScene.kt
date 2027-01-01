@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gagmusic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.R
import android.graphics.drawable.BitmapDrawable
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*
import kotlin.random.Random

private val Silver = Color(0xFFC0C0C0)
private val Steel = Color(0xFF1A1A1A)
private val Void = Color(0xFF050505)
private val Chrome = listOf(Color.White, Color(0xFF8A8A8A), Color(0xFFF0F0F0), Color(0xFFB0B0B0))

/**
 * Chaos Born, "La Métamorphose": a chrysalis cracks, the cover is born on the wings of a butterfly,
 * which bursts into a swarm that ends as a chrome crown.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun ChaosScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val chrysalis = ImageBitmap.imageResource(R.drawable.chaos_chrysalis)
    val wing = ImageBitmap.imageResource(R.drawable.chaos_wing)
    val crown = ImageBitmap.imageResource(R.drawable.chaos_crown)
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val context = LocalContext.current
    val skins by produceState<ChaosSkins?>(null, artwork) {
        value = null
        val cover = if (artwork.isEmpty()) null else {
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(900).allowHardware(false).build())
            ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
        }
        value = withContext(Dispatchers.Default) {
            chaosSkins(cover?.copy(android.graphics.Bitmap.Config.ARGB_8888, false), wing.asAndroidBitmap(), crown.asAndroidBitmap())
        }
    }
    val effects = LocalEffects.current
    val cracks = remember { chaosCracks() }
    val chorusFlags = remember(lines) { BooleanArray(lines.size) { isChorus(lines, it) } }
    val plan = remember(lines) { chaosPlan(lines, chorusFlags) }
    val line = lines.getOrNull(active)
    val lastSung = lines.lastOrNull { it.text.isNotBlank() }
    val finish = lastSung?.let { it.endMs ?: (it.timeMs + 5000L) } ?: Long.MAX_VALUE
    val world = if (now > finish) Meta.CROWN else plan.getOrNull(active) ?: Meta.INTRO
    var first = active.coerceAtLeast(0)
    while (first > 0 && plan.getOrNull(first - 1) == world) first--
    val began = when (world) { Meta.INTRO -> 0L; Meta.CROWN -> finish; else -> lines.getOrNull(first)?.timeMs ?: 0L }
    // Seconds spent in this world. Without effects every world is shown in its settled state.
    val since = if (effects) ((now - began) / 1000f).coerceAtLeast(0f) else 30f
    val text = if (world == Meta.INTRO || world == Meta.CROWN) "" else line?.text.orEmpty()
    val words = Regex("\\S+").findAll(text).toList()
    val chorus = world == Meta.BIRTH || world == Meta.LIQUID || world == Meta.SWARM
    val next = lines.getOrNull(active + 1)?.timeMs ?: line?.endMs ?: ((line?.timeMs ?: 0L) + 4000L)
    val span = ((next - (line?.timeMs ?: 0L)) * .7f).coerceIn(300f, 4000f)
    val leaving = if (effects) (1f - (next - now) / 200f).coerceIn(0f, 1f) else 0f
    val starts = words.map { word ->
        val l = line ?: return@map 0L
        val real = l.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
        real?.startMs ?: (l.timeMs + (span * word.range.first / text.length).toLong())
    }
    // The two seconds before the first birth: the shell shakes and overflows with light.
    val birthAt = if (world == Meta.CHRYSALIS) lines.indices.firstOrNull { plan[it] == Meta.BIRTH }?.let { lines[it].timeMs } else null
    val tension = if (effects && birthAt != null) (1f - (birthAt - now) / 2000f).coerceIn(0f, 1f) else 0f
    val lineAge = if (effects && line != null) ((now - line.timeMs) / 1000f).coerceAtLeast(0f) else 10f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    val introEnd = lines.firstOrNull { it.text.isNotBlank() }?.timeMs ?: Long.MAX_VALUE
    val font = MaterialTheme.typography.titleLarge.fontFamily
    BoxWithConstraints(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        val wide = maxWidth
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val centre = Offset(w / 2, h * .42f)
            val span2 = w * .96f
            val width = min(w * .44f, h * .2f)
            val height = width * chrysalis.height / chrysalis.width
            val top = centre.y - height * .5f
            val left = centre.x - width / 2
            drawRect(Void)
            val halo = (if (world == Meta.INTRO) .06f else .16f) + energy * .14f
            drawRect(Brush.radialGradient(listOf(Silver.copy(alpha = halo), Color.Transparent), centre, w * .9f))
            val skin = skins
            fun flash(amount: Float) { if (amount > .02f) drawRect(Color.White, alpha = amount.coerceAtMost(1f)) }
            fun thread(x: Float, alpha: Float) = drawLine(Silver.copy(alpha = alpha), Offset(centre.x, h * .14f),
                Offset(x, top + height * .02f), 1.dp.toPx())
            fun reflection(alpha: Float) = scale(1f, -1f, Offset(centre.x, top + height * 1.02f)) {
                piece(chrysalis, left, top, width, alpha)
            }
            when (world) {
                Meta.INTRO -> {
                    // The preview timeline lasts nine seconds; shorter intros are played faster.
                    val length = if (introEnd == Long.MAX_VALUE) 9000L else introEnd.coerceIn(1500L, 9000L)
                    val u = if (effects) now * 9f / length else 9f
                    val pool = top + height * 1.08f
                    if (u < 1f) drawCircle(Color.White, w * .014f, Offset(centre.x, pool * u * u))
                    else for (k in 0..3) {
                        val r = (u - 1f - k * .28f) / 2.2f
                        if (r > 0f && r < 1f) drawOval(Silver.copy(alpha = .8f * (1 - r)), Offset(centre.x - w * .6f * r, pool - w * .13f * r),
                            Size(w * 1.2f * r, w * .26f * r), style = Stroke(2.dp.toPx()))
                    }
                    val shown = smooth(2f, 5.2f, u)
                    val swing = 2.2f * sin(time * 1.5f) * smooth(2f, 4f, u)
                    val beat = if (u > 5.8f) exp(-((u - 5.8f) % 1.35f) * 7f) else 0f
                    if (shown > 0f) rotate(swing, Offset(centre.x, h * .14f)) {
                        thread(centre.x, smooth(2f, 3f, u))
                        // A diagonal sweep of light uncovers the shell.
                        val canvas = drawContext.canvas
                        canvas.saveLayer(androidx.compose.ui.geometry.Rect(0f, 0f, w, h), Paint())
                        piece(chrysalis, left, top, width * (1f + beat * .025f))
                        val edge = shown * 1.6f - .1f
                        if (shown < 1f) drawRect(Brush.linearGradient(0f to Color.Black, (edge - .25f).coerceIn(0f, 1f) to Color.Black,
                            edge.coerceIn(.001f, 1f) to Color.Transparent, start = Offset(left, top),
                            end = Offset(left + width, top + height)), blendMode = BlendMode.DstIn)
                        canvas.restore()
                        reflection(.16f * shown)
                    }
                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .5f * beat), Color.Transparent),
                        centre, width), width, centre)
                    // The last beat opens the first crack.
                    crack(cracks[0], Offset(left, top), width, smooth(8.3f, 9f, u), 0f)
                }
                Meta.CHRYSALIS -> {
                    val sung = (first..active).count { lines.getOrNull(it)?.text?.isNotBlank() == true }
                    val shake = sin(time * 55f) * w * (.012f * max(0f, 1f - lineAge / .45f) + .025f * tension * tension)
                    rotate(sin(time * 1.5f) * 2f * (1 - tension), Offset(centre.x, h * .14f)) {
                        if (tension < .8f) thread(centre.x + shake, 1f)
                        reflection(.07f)
                        translate(shake, height * .06f * smooth(.8f, 1f, tension)) {
                            val beat = 1f + .03f * exp(-lineAge * 7f) + energy * .02f
                            piece(chrysalis, centre.x - width * beat / 2, top, width * beat)
                            // One more crack with every line; they stay.
                            val count = if (tension > 0f) cracks.size else sung.coerceIn(1, cracks.size)
                            val heat = max(tension, ((sung - cracks.size) / 6f).coerceIn(0f, .6f))
                            for (i in 0 until count) {
                                val grow = if (i == count - 1 && tension == 0f) smooth(0f, .6f, lineAge) else 1f
                                crack(cracks[i], Offset(left, top), width, grow, heat)
                            }
                            if (tension > 0f) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .7f * tension),
                                Color.Transparent), centre, width * (.6f + tension)), width * (.6f + tension), centre)
                        }
                    }
                }
                Meta.BIRTH -> {
                    val open = smooth(.1f, 1.6f, since)
                    val beat = 1f - .14f * sin(time * 3.9f).pow(2) * smooth(1.6f, 2f, since) - .06f * energy
                    skin?.let {
                        wings(it.silver, centre, span2, open * beat)
                        wings(it.spread, centre, span2, open * beat, smooth(.6f, 2.2f, since))
                    }
                    shards(chrysalis, left, top, width, since)
                    flash(.9f * (1f - since / .5f))
                }
                Meta.SILVER -> {
                    val sung = (first..active).count { lines.getOrNull(it)?.text?.isNotBlank() == true }
                    val shiver = exp(-lineAge * 4f)
                    val open = 1f - .75f * smooth(0f, 1.8f, since) + min(sung * .13f, .5f) * smooth(0f, 1.2f, lineAge) + .012f * sin(time * 2.5f)
                    skin?.let {
                        val beat = open + .03f * shiver * sin(time * 40f)
                        // The colours flow down and leave the wings silver.
                        val edge = centre.y - span2 / 2 + span2 * smooth(.2f, 1.6f, since)
                        clipRect(top = edge) { wings(it.spread, centre, span2, beat) }
                        clipRect(bottom = edge) { wings(it.silver, centre, span2, beat, angle = 2.5f * shiver * sin(time * 33f)) }
                        if (since < 1.6f) drawLine(Color.White.copy(alpha = .6f), Offset(w * .08f, edge), Offset(w * .92f, edge), 2.dp.toPx())
                    }
                }
                Meta.LIQUID -> {
                    val beat = 1f - .12f * sin(time * 3.9f).pow(2) - .06f * energy
                    skin?.let {
                        // The colour comes back as a wave from the heart.
                        val radius = w * .8f * smooth(0f, .9f, since)
                        val wave = Path().apply { addOval(androidx.compose.ui.geometry.Rect(centre, radius.coerceAtLeast(1f))) }
                        if (since < .9f) wings(it.silver, centre, span2, beat)
                        clipPath(wave) { liquid(it.mirrored, centre, span2, beat, time, smooth(0f, .8f, since - .8f)) }
                        if (since < .9f) drawCircle(Color.White.copy(alpha = 1f - since), radius, centre, style = Stroke(3.dp.toPx()))
                    }
                }
                Meta.SWARM -> skin?.let {
                    if (since < 2.2f) {
                        val beat = 1f - .12f * sin(time * 4f).pow(2)
                        wings(it.mirrored, centre, span2, beat)
                        // It cracks like the shell did, then bursts.
                        val unit = span2 * .45f
                        for (i in 0..3) crack(cracks[i], centre - Offset(unit * .5f, unit), unit, smooth(.6f, 2.1f, since), .5f)
                    } else swarm(since - 2.2f, centre, w, h).forEach { f ->
                        wings(it.mirrored, f.at, f.width, f.flap, angle = f.angle)
                    }
                    flash(if (since >= 2.2f) .8f * (1f - (since - 2.2f) / .4f) else 0f)
                }
                Meta.CROWN -> skin?.let {
                    val box = w * .94f
                    val tall = box * it.crown.height / it.crown.width
                    val corner = Offset(centre.x - box / 2, centre.y - tall / 2)
                    // The swarm draws the outline, then turns into the crown.
                    val gather = smooth(0f, 2.4f, since)
                    val fading = 1f - smooth(2.7f, 3.9f, since)
                    val appear = smooth(2.4f, 3.7f, since)
                    if (appear > 0f) {
                        val zoom = 1f + .015f * sin(time * 2.4f)
                        val canvas = drawContext.canvas
                        canvas.saveLayer(androidx.compose.ui.geometry.Rect(0f, 0f, w, h), Paint())
                        wings(it.crown, centre, box * zoom, 1f, appear)
                        wings(it.crownColor, centre, box * zoom, 1f, appear * smooth(3.8f, 5.6f, since))
                        if (since > 5.6f) {
                            val x = -w * .4f + ((since - 5.6f) % 4f) * w * .7f
                            drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = .6f), Color.Transparent),
                                Offset(x, 0f), Offset(x + w * .16f, w * .07f)), blendMode = BlendMode.SrcAtop)
                        }
                        canvas.restore()
                    }
                    if (fading > 0f) {
                        val flyers = swarm(8f, centre, w, h).sortedBy { f -> atan2(f.at.y - centre.y, f.at.x - centre.x) }
                        val targets = flyers.indices.map { i -> crownPoint(i / flyers.size.toFloat()) }
                            .map { p -> corner + Offset(p.x * box, p.y * tall) }
                            .sortedBy { p -> atan2(p.y - centre.y, p.x - centre.x) }
                        flyers.forEachIndexed { i, f ->
                            val at = f.at + (targets[i] - f.at) * gather
                            val flap = .3f + .7f * abs(cos(time * 7f + i))
                            wings(it.mirrored, at, f.width + (w * .085f - f.width) * gather, flap, fading, f.angle * (1 - gather))
                        }
                    }
                    flash(.45f * exp(-((since - 3.1f) / .22f).pow(2)))
                }
            }
        }
        if (words.isNotEmpty()) {
            val longest = words.maxOf { it.value.length }
            val base = if (chorus) 46f else 30f
            val fitted = if (text.length <= 45) base else base * .75f
            val size = minOf(fitted, (wide.value - 80f) / (longest * .85f))
            val style = TextStyle(fontFamily = font, fontWeight = FontWeight.Black, fontSize = size.sp,
                lineHeight = (size * 1.25f).sp, textAlign = TextAlign.Center)
            FlowRow(Modifier.align(BiasAlignment(0f, if (chorus) .55f else .62f)).fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.Center, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                words.forEachIndexed { i, word ->
                    val random = Random(active * 131 + i)
                    // Each word snaps in after its own irregular 100 to 400 ms, in three jerks.
                    val duration = 100f + random.nextInt(300)
                    val t = if (effects) ((now - starts[i]) / duration).coerceIn(0f, 1f) else 1f
                    val step = ceil(t * 3f) / 3f
                    val side = if (random.nextBoolean()) 1f else -1f
                    val shown = word.value.uppercase()
                    Box(Modifier.padding(horizontal = 4.dp).graphicsLayer {
                        alpha = if (t > 0f) 1f - leaving * .7f else 0f
                        translationX = (1f - step) * side * 120f
                        rotationZ = (1f - step) * side * 9f
                        scaleX = 1f + (1f - step) * if (chorus) .8f else .25f
                        scaleY = scaleX
                    }.drawWithContent {
                        // At the end of the line the word breaks into shifted slices.
                        if (leaving <= 0f) drawContent() else repeat(3) { slice ->
                            val shift = (if (slice % 2 == 0) side else -side) * leaving * 60f
                            translate(left = shift) {
                                clipRect(top = this@drawWithContent.size.height * slice / 3f,
                                    bottom = this@drawWithContent.size.height * (slice + 1) / 3f) { this@drawWithContent.drawContent() }
                            }
                        }
                    }.then(if (world != Meta.CHRYSALIS) Modifier else Modifier.drawBehind {
                        // Riveted metal plate with cut corners.
                        val cut = 8.dp.toPx()
                        val w = this.size.width
                        val h = this.size.height
                        val plate = Path().apply {
                            moveTo(cut, 0f); lineTo(w - cut, 0f); lineTo(w, cut); lineTo(w, h - cut)
                            lineTo(w - cut, h); lineTo(cut, h); lineTo(0f, h - cut); lineTo(0f, cut); close()
                        }
                        drawPath(plate, Brush.linearGradient(listOf(Color(0xFF4A4A4A), Steel, Color(0xFF333333))))
                        drawPath(plate, Silver, style = Stroke(1.5.dp.toPx()))
                        for (x in listOf(cut, w - cut)) for (y in listOf(cut, h - cut)) drawCircle(Silver, 2.dp.toPx(), Offset(x, y))
                    }).padding(horizontal = 14.dp, vertical = 6.dp)) {
                        if (chorus) Text(shown, style = style.copy(color = Void, drawStyle = Stroke(14f, join = StrokeJoin.Miter)))
                        Text(shown, style = style.copy(brush = Brush.verticalGradient(Chrome)))
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 24.dp, end = 24.dp)
            .background(Void.copy(alpha = .85f), CutCornerShape(8.dp)).border(1.dp, Silver, CutCornerShape(8.dp))
            .padding(horizontal = 18.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Silver, maxLines = 1)
        }
    }
}
