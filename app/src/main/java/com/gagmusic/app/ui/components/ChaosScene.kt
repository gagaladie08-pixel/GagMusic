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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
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
import android.graphics.Typeface
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.core.content.res.ResourcesCompat
import kotlin.random.Random

private val Silver = Color(0xFFC0C0C0)
private val Void = Color(0xFF050505)
private const val Hold = 30f

/** A laid out lyric: the letters as one path, so that each world can write them its own way. */
private class Writing(val path: Path, val native: android.graphics.Path, val bounds: Rect, val rows: List<Rect>)

private fun writing(text: String, font: Typeface, width: Float, middle: Float, largest: Float, fill: Float = .9f): Writing {
    val paint = android.graphics.Paint().apply { typeface = font; textSize = largest }
    var rows: List<String>
    while (true) {
        rows = text.split(Regex("\\s+")).fold(mutableListOf<String>()) { done, word ->
            val joined = if (done.isEmpty()) word else done.last() + " " + word
            if (done.isNotEmpty() && paint.measureText(joined) <= width * fill) done[done.lastIndex] = joined else done.add(word)
            done
        }
        if (paint.textSize <= largest * .4f || (rows.size <= 3 && rows.all { paint.measureText(it) <= width * fill })) break
        paint.textSize *= .92f
    }
    val all = android.graphics.Path()
    val step = paint.fontSpacing.coerceAtMost(paint.textSize * 1.5f)
    val lineBounds = mutableListOf<Rect>()
    rows.forEachIndexed { i, row ->
        val part = android.graphics.Path()
        paint.getTextPath(row, 0, row.length, (width - paint.measureText(row)) / 2, middle + step * (i - (rows.size - 1) / 2f), part)
        all.addPath(part)
        val r = android.graphics.RectF().also { part.computeBounds(it, true) }
        lineBounds.add(Rect(r.left, r.top, r.right, r.bottom))
    }
    val box = android.graphics.RectF().also { all.computeBounds(it, true) }
    return Writing(all.asComposePath(), all, Rect(box.left, box.top, box.right, box.bottom), lineBounds)
}

/**
 * Chaos Born, "La Métamorphose", in an abandoned chrome greenhouse: one way of writing per part of
 * the song, and one transition between each.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun ChaosScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val greenhouse = ImageBitmap.imageResource(R.drawable.chaos_greenhouse)
    val frame = ImageBitmap.imageResource(R.drawable.chaos_frame)
    val chrysalis = ImageBitmap.imageResource(R.drawable.chaos_chrysalis)
    val leg = ImageBitmap.imageResource(R.drawable.chaos_leg)
    val wingImages = listOf(R.drawable.chaos_wing_0, R.drawable.chaos_wing_1, R.drawable.chaos_wing_2).map { ImageBitmap.imageResource(it) }
    val bodyImage = ImageBitmap.imageResource(R.drawable.chaos_body)
    val crownImage = ImageBitmap.imageResource(R.drawable.chaos_crown)
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val context = LocalContext.current
    val skins by produceState<ChaosSkins?>(null, artwork) {
        value = null
        val cover = if (artwork.isEmpty()) null else {
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(900).allowHardware(false).build())
            ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
        }
        value = withContext(Dispatchers.Default) {
            chaosSkins(cover?.copy(android.graphics.Bitmap.Config.ARGB_8888, false), wingImages.map { it.asAndroidBitmap() },
                bodyImage.asAndroidBitmap(), crownImage.asAndroidBitmap())
        }
    }
    val fonts = remember {
        listOf(R.font.chaos_silk, R.font.anton, R.font.chaos_drip, R.font.pacifico, R.font.chaos_ornate, R.font.chaos_gothic)
            .map { ResourcesCompat.getFont(context, it) ?: Typeface.DEFAULT_BOLD }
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
    val previous = if (world == Meta.CROWN) plan.lastOrNull() ?: Meta.INTRO else plan.getOrNull(first - 1) ?: Meta.INTRO
    val since = if (effects) ((now - began) / 1000f).coerceAtLeast(0f) else Hold
    val next = lines.getOrNull(active + 1)?.timeMs ?: line?.endMs ?: ((line?.timeMs ?: 0L) + 4000L)
    val written = if (effects && line != null) ((now - line.timeMs) / ((next - line.timeMs) * .6f).coerceIn(300f, 2500f)).coerceIn(0f, 1f) else 1f
    val leaving = if (effects) (1f - (next - now) / 350f).coerceIn(0f, 1f) else 0f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    val text = if (world == Meta.INTRO || world == Meta.CROWN) "" else line?.text.orEmpty().trim()
    BoxWithConstraints(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        val screenWidth = constraints.maxWidth.toFloat()
        val screenHeight = constraints.maxHeight.toFloat()
        val lyric = remember(text, world, screenWidth, screenHeight) {
            val style = when (world) { Meta.BIRTH -> 1; Meta.SILVER -> 2; Meta.LIQUID -> 3; Meta.SWARM -> 4; else -> 0 }
            val size = floatArrayOf(.15f, .17f, .12f, .13f, .12f)[style]
            val shown = if (style == 0 || style == 3) text else text.uppercase()
            if (text.isEmpty()) null else writing(shown, fonts[style], screenWidth, screenHeight * if (style == 0) .61f else .72f, screenWidth * size,
                if (style == 0) .74f else .9f)
        }
        val engraved = remember(title, screenWidth, screenHeight) {
            writing(title, fonts[5], screenWidth * .86f, 0f, screenWidth * .13f)
        }
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val centre = Offset(w / 2, h * .46f)
            val water = h * .66f
            val skin = skins

            fun greenery(zoom: Float, dim: Float) {
                val fit = max(w / greenhouse.width, h / greenhouse.height) * zoom
                val wide = greenhouse.width * fit
                val tall = greenhouse.height * fit
                drawRect(Void)
                drawImage(greenhouse, dstOffset = IntOffset(((w - wide) / 2).toInt(), ((h - tall) * .6f).toInt()),
                    dstSize = IntSize(wide.toInt(), tall.toInt()), alpha = dim)
            }

            fun flight(at: Offset, width: Float, flap: Float, stage: Int, colour: Float, mirrored: Boolean = true) {
                if (skin == null) return
                fun both(where: Offset, alpha: Float) {
                    butterfly(skin.silver[stage], skin.body, where, width, flap, alpha)
                    if (colour > 0f) butterfly(skin.covered, skin.body, where, width, flap, alpha * colour * .65f)
                }
                if (mirrored) {
                    val canvas = drawContext.canvas
                    canvas.saveLayer(Rect(0f, water, w, h), Paint().apply { this.alpha = .22f })
                    clipRect(top = water) { scale(1f, -1f, Offset(at.x, water)) { both(at, 1f) } }
                    canvas.restore()
                }
                both(at, 1f)
            }

            fun small(at: Offset, width: Float, flap: Float, alpha: Float = 1f) {
                if (skin == null || alpha <= 0f) return
                val wide = width * (.3f + .7f * flap.coerceIn(0f, 1f))
                piece(skin.mini, at.x - wide / 2, at.y - width * .375f, wide, alpha, width * .75f)
            }

            /** The nuée draws the crown's outline, holds it, then becomes the crown. */
            fun crowning(s: Float) {
                greenery(1.2f, .4f)
                val crown = skin ?: return
                val wide = w * .9f
                val tall = wide * crown.crown.height / crown.crown.width
                val corner = Offset((w - wide) / 2, centre.y - tall / 2)
                val appear = smooth(3.2f, 4.2f, s)
                if (appear < 1f) crown.crownShape.forEachIndexed { i, p ->
                    val turn = i * 2.39f + (1f - smooth(0f, 2f, s)) * 7f
                    val radius = w * (.18f + .4f * ((i * 37) % 97) / 97f)
                    val from = centre + Offset(cos(turn) * radius, sin(turn) * radius * .9f)
                    val u = smooth(.6f + ((i * 13) % 31) / 100f, 2.2f, s)
                    val at = from + (corner + Offset(p.x * wide, p.y * tall) - from) * u
                    small(at, w * if (i < 110) .055f else .04f, if (u < 1f) abs(cos(time * 7f + i)) else 1f,
                        (if (i < 110) 1f else .5f) * (1f - appear))
                }
                piece(crown.crownColor, corner.x, corner.y, wide, appear, tall)
            }

            /** One world, [s] seconds after it began. */
            fun scene(which: Meta, s: Float) {
                val beat = 1f - .5f * sin(time * 3.9f).pow(2) - .1f * energy
                when (which) {
                    Meta.INTRO, Meta.CHRYSALIS -> {
                        // The camera creeps towards the shell; legs pierce it before the birth.
                        val near = if (which == Meta.INTRO) 0f else smooth(0f, 12f, s)
                        greenery(1f + .18f * near, .65f)
                        val width = w * (.24f + .08f * near)
                        val tall = width * chrysalis.height / chrysalis.width
                        val top = h * .3f - tall / 2
                        val sung = if (which == Meta.INTRO) 0 else (first..active).count { lines.getOrNull(it)?.text?.isNotBlank() == true }
                        val shake = if (which == Meta.INTRO) 0f else sin(time * 40f) * w * .008f * (1f - written)
                        rotate(sin(time * 1.5f) * 1.5f, Offset(w / 2, 0f)) {
                            drawLine(Silver, Offset(w / 2, 0f), Offset(w / 2 + shake, top), 1.dp.toPx())
                            if (sung > 4) for (side in listOf(1f, -1f)) scale(side, 1f, Offset(w / 2, top + tall * .55f)) {
                                val reach = width * .45f * smooth(4f, 8f, sung.toFloat())
                                piece(leg, w / 2 - width * .2f - reach, top + tall * .35f, width * .32f)
                            }
                            piece(chrysalis, w / 2 - width / 2 + shake, top, width)
                            for (i in 0 until sung.coerceAtMost(cracks.size)) crack(cracks[i], Offset(w / 2 - width / 2, top), width, 1f, 0f)
                        }
                    }
                    Meta.BIRTH -> {
                        greenery(1.08f, .6f)
                        val open = smooth(.1f, 2.2f, s)
                        flight(centre, w * .36f, if (s < 2.2f) .25f + .75f * open else beat,
                            if (s < .8f) 0 else if (s < 1.6f) 1 else 2, smooth(1.6f, 3f, s))
                    }
                    Meta.SILVER -> {
                        greenery(1.15f, .75f)
                        flight(centre, w * .34f, .85f + .1f * sin(time * 2f), 2, 1f - smooth(0f, 1.8f, s))
                    }
                    Meta.LIQUID -> {
                        greenery(1.4f, .9f)
                        flight(centre + Offset(0f, sin(time * 1.6f) * h * .012f), w * .31f, beat, 2, smooth(.2f, 1.2f, s))
                    }
                    Meta.SWARM -> {
                        greenery(1f, .75f)
                        val flyers = swarm(s, centre, w, h)
                        flyers.forEach { small(it.at, it.width, it.flap) }
                    }
                    Meta.CROWN -> crowning(s)
                }
            }

            // A transition plays over the first moments of each new world.
            val length = 1.4f
            val t = since / length
            if (t >= 1f || world == Meta.CROWN || world == previous) scene(world, since) else when (world) {
                Meta.BIRTH -> {
                    // Frozen splinters, crossed by the camera.
                    scene(world, since)
                    shards(chrysalis, w * .34f, h * .18f, w * .32f, since)
                    val random = Random(7)
                    for (i in 0 until 60) {
                        val from = Offset(random.nextFloat() * w, random.nextFloat() * h)
                        val zoom = 1f + smooth(.3f, 1f, t).pow(2) * (2f + random.nextFloat() * 6f)
                        val at = centre + (from - centre) * zoom
                        val r = w * .05f * zoom
                        val glass = Path().apply {
                            moveTo(at.x, at.y - r); lineTo(at.x + r * .7f, at.y + r * .5f); lineTo(at.x - r * .6f, at.y + r * .3f); close()
                        }
                        drawPath(glass, Silver.copy(alpha = .28f * (1f - t)))
                        drawPath(glass, Color.White.copy(alpha = .9f * (1f - t)), style = Stroke(1.dp.toPx()))
                    }
                }
                Meta.SILVER -> {
                    // Into a vein of the wing, which becomes an arch.
                    val vein = centre - Offset(w * .17f, h * .02f)
                    if (t < .65f) scale(1f + smooth(0f, .65f, t) * 11f, vein) { scene(previous, Hold) }
                    else scene(world, since)
                    val canvas = drawContext.canvas
                    val arch = if (t < .65f) smooth(.45f, .65f, t) else 1f - smooth(.65f, 1f, t)
                    canvas.saveLayer(Rect(0f, 0f, w, h), Paint().apply { alpha = arch })
                    greenery(2.4f - 1.25f * smooth(.45f, 1f, t), .8f)
                    canvas.restore()
                }
                Meta.LIQUID -> {
                    // A drop falls and flips the screen into its reflection.
                    if (t < .35f) {
                        scene(previous, Hold)
                        drawOval(Silver, Offset(w * .48f, h * .1f + (water - h * .1f) * (t / .35f).pow(2)), Size(w * .04f, w * .06f))
                    } else {
                        val u = smooth(.35f, 1f, t)
                        drawRect(Void)
                        scale(1f, abs(cos(u * PI.toFloat())).coerceAtLeast(.02f), center) {
                            if (u < .5f) scale(1f, if (u < .25f) 1f else -1f, center) { scene(previous, Hold) } else scene(world, since)
                        }
                        val r = w * 1.4f * u
                        drawOval(Color.White.copy(alpha = 1f - u), Offset(w / 2 - r, water - r * .3f), Size(r * 2, r * .6f),
                            style = Stroke(3.dp.toPx()))
                    }
                }
                Meta.SWARM -> {
                    // The glass roof breaks and its splinters become butterflies.
                    if (t < .4f) {
                        scene(previous, Hold)
                        val random = Random(11)
                        for (i in 0 until 12) {
                            var from = Offset(w / 2, h * .16f)
                            repeat(5) { k ->
                                val angle = i * .52f + (random.nextFloat() - .5f) * .5f
                                val to = from + Offset(cos(angle), sin(angle)) * (w * .1f * (t / .4f))
                                drawLine(Color.White, from, to, 1.dp.toPx())
                                from = to
                            }
                        }
                    } else {
                        greenery(1f, .75f)
                        val u = (t - .4f) / .6f
                        val random = Random(11)
                        for (i in 0 until 46) {
                            val at = Offset(random.nextFloat() * w + (random.nextFloat() - .5f) * w * u,
                                h * (.05f + .25f * random.nextFloat()) + h * (.9f * min(u, .45f).pow(2) * 2 - .4f * max(0f, u - .45f)))
                            val r = w * (.025f + .035f * random.nextFloat())
                            if (u < .45f) drawPath(Path().apply {
                                moveTo(at.x, at.y - r); lineTo(at.x + r, at.y + r * .6f); lineTo(at.x - r * .8f, at.y + r * .4f); close()
                            }, Silver.copy(alpha = .6f))
                            else small(at, r * 3f, abs(cos(u * 30f + i)))
                        }
                    }
                }
                else -> scene(world, since)
            }

            if (world == Meta.CHRYSALIS || world == Meta.INTRO) piece(frame, 0f, 0f, w, 1f, h)

            // ---------- the writings ----------
            fun letters(which: Writing, cover: Boolean, alpha: Float = 1f) {
                val box = which.bounds
                val ink = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                if (alpha >= .5f) {
                    // Dark shadow, silver rim, thin dark line: readable whatever the cover is.
                    ink.style = android.graphics.Paint.Style.STROKE
                    ink.strokeJoin = android.graphics.Paint.Join.ROUND
                    val rims = if (cover) listOf(9f to 0x99000000.toInt(), 4.5f to 0xFFF0F0F5.toInt(), 2f to 0xCC000000.toInt())
                        else listOf(3f to 0xFF000000.toInt())
                    rims.forEach { (width, colour) ->
                        ink.strokeWidth = width.dp.toPx()
                        ink.color = colour
                        ink.alpha = (android.graphics.Color.alpha(colour) * alpha.coerceAtMost(1f)).toInt()
                        drawContext.canvas.nativeCanvas.drawPath(which.native, ink)
                    }
                    ink.style = android.graphics.Paint.Style.FILL
                }
                val art = if (cover) skin?.cover else null
                ink.shader = if (art != null) android.graphics.BitmapShader(art, android.graphics.Shader.TileMode.MIRROR,
                    android.graphics.Shader.TileMode.MIRROR).apply {
                    setLocalMatrix(android.graphics.Matrix().apply {
                        setScale(w / art.width, w / art.width); postTranslate(0f, box.center.y - w / 2)
                    })
                } else android.graphics.LinearGradient(0f, box.top, 0f,
                    box.top + w * .1f, intArrayOf(-1, 0xFF9A9A9A.toInt(), -1, 0xFFB0B0B0.toInt()), null,
                    android.graphics.Shader.TileMode.MIRROR)
                // Lifts the darkest covers without washing out their colours.
                if (art != null) ink.colorFilter = android.graphics.LightingColorFilter(0xA0A0A0, 0x5F5F64)
                ink.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
                drawContext.canvas.nativeCanvas.drawPath(which.native, ink)
            }

            if (lyric != null && (t >= 1f || world == previous || world == Meta.CHRYSALIS)) {
                val box = lyric.bounds.inflate(6.dp.toPx())
                if (world == Meta.BIRTH || world == Meta.LIQUID || world == Meta.SWARM) {
                    val radius = max(box.width, box.height * 2f) * .7f
                    scale(1f, ((box.height * 1.3f) / radius).coerceAtMost(1f), box.center) {
                        drawCircle(Brush.radialGradient(0f to Void.copy(alpha = .85f), .6f to Void.copy(alpha = .7f),
                            1f to Color.Transparent, center = box.center, radius = radius), radius, box.center,
                            alpha = 1f - leaving)
                    }
                }
                when (world) {
                    // One thread of light leaves the crack, and its tip writes the words.
                    Meta.CHRYSALIS, Meta.INTRO -> {
                        val shell = w * (.24f + .08f * if (world == Meta.INTRO) 0f else smooth(0f, 12f, since))
                        val hole = Offset(w / 2 + shell * .07f, h * .3f + shell * chrysalis.height / chrysalis.width * .12f)
                        var done = written * lyric.rows.sumOf { it.width.toDouble() }.toFloat()
                        var tip: Offset? = null
                        val pad = 6.dp.toPx()
                        lyric.rows.forEach { row ->
                            val u = (done / row.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            done -= row.width
                            if (u > 0f) {
                                val x = row.left + row.width * u
                                clipRect(row.left - pad, row.top - pad, x + if (u >= 1f) pad else 0f, row.bottom + pad) {
                                    drawPath(lyric.path, Color(0xFFFFEEC8).copy(alpha = .3f * (1f - leaving)), style = Stroke(6.dp.toPx()))
                                    letters(lyric, false, 1f - leaving)
                                }
                                if (u < 1f) tip = Offset(x, row.center.y + sin(x * .05f) * row.height * .25f)
                            }
                        }
                        fun light(at: Offset, radius: Float) = drawCircle(Brush.radialGradient(
                            listOf(Color(0xFFFFF0CD), Color.Transparent), center = at, radius = radius), radius, at)
                        light(hole, w * (.08f + .02f * sin(time * 12f)))
                        tip?.let { end ->
                            val bend = Offset(hole.x, (hole.y + end.y) / 2 + h * .05f)
                            val thread = Path().apply { moveTo(hole.x, hole.y); quadraticBezierTo(bend.x, bend.y, end.x, end.y) }
                            drawPath(thread, Color(0xFFFFE4AA), style = Stroke(3.dp.toPx()))
                            drawPath(thread, Color.White, style = Stroke(1.dp.toPx()))
                            val p = (time * 2.5f) % 1f
                            light(hole * ((1 - p) * (1 - p)) + bend * (2 * (1 - p) * p) + end * (p * p), w * .025f)
                            light(end, w * .045f)
                        }
                    }
                    // Splinters carrying the cover fly in and assemble.
                    Meta.BIRTH -> {
                        val random = Random(active * 31 + 3)
                        val columns = 7
                        for (i in 0 until columns) for (j in 0 until 2) for (half in 0..1) {
                            val x = box.left + box.width * i / columns
                            val y = box.top + box.height * j / 2
                            val cw = box.width / columns
                            val ch = box.height / 2
                            val tri = Path().apply {
                                if (half == 0) { moveTo(x, y); lineTo(x + cw, y); lineTo(x, y + ch) }
                                else { moveTo(x + cw, y); lineTo(x + cw, y + ch); lineTo(x, y + ch) }
                                close()
                            }
                            val k = (1f - smooth(random.nextFloat() * .3f, .9f, written)).coerceAtLeast(leaving)
                            translate((random.nextFloat() - .5f) * w * k, (random.nextFloat() - .7f) * h * .5f * k) {
                                rotate((random.nextFloat() - .5f) * 300f * k, Offset(x + cw / 2, y + ch / 2)) {
                                    clipPath(tri) { letters(lyric, true) }
                                }
                            }
                        }
                    }
                    // Chrome drops form the letters, which then fall into the water.
                    Meta.SILVER -> {
                        for (i in 0 until 14) {
                            val u = written * 2.2f - ((i * 7) % 14) / 14f
                            if (u > 0f && u < 1f) drawOval(Silver, Offset(box.left + box.width * (i + .5f) / 14,
                                h * .15f + (box.top - h * .15f) * u * u), Size(w * .014f, w * .028f))
                        }
                        for (i in 0 until 12) {
                            val left = box.left + box.width * i / 12
                            val fall = (leaving * 1.6f - ((i * 5) % 12) / 20f).coerceIn(0f, 1f)
                            translate(top = (h * .92f - box.top) * fall * fall) {
                                clipRect(left, box.top, left + box.width / 12, box.top + box.height * smooth(.25f, .95f, written)) {
                                    letters(lyric, false, 1f - fall * .8f)
                                }
                            }
                            if (fall > .6f) {
                                val r = w * .12f * (fall - .6f) / .4f
                                drawOval(Silver.copy(alpha = 1f - fall), Offset(left - r, h * .92f - r * .25f), Size(r * 2, r * .5f),
                                    style = Stroke(1.dp.toPx()))
                            }
                        }
                    }
                    // Liquid letters rise out of the mirror lake, with their reflection.
                    Meta.LIQUID -> {
                        val rise = (1f - smooth(0f, .8f, written)).coerceAtLeast(leaving)
                        val surface = box.bottom + 4.dp.toPx()
                        val strips = 12
                        for (i in 0 until strips) {
                            val top = box.top + (surface - box.top) * i / strips
                            val bottom = box.top + (surface - box.top) * (i + 1) / strips
                            val ripple = sin(i * .9f + time * 4f) * w * (.004f + .025f * rise)
                            clipRect(0f, top, w, bottom) { translate(ripple, (surface - box.top) * rise) { letters(lyric, true) } }
                            val low = 2 * surface - bottom
                            clipRect(0f, low, w, low + (bottom - top)) {
                                scale(1f, -1f, Offset(w / 2, surface)) { translate(ripple * 2, 0f) { letters(lyric, true, .3f * (1f - rise)) } }
                            }
                        }
                        for (k in 0..2) {
                            val phase = (time * .6f + k / 3f) % 1f
                            val r = w * .55f * phase
                            drawOval(Silver.copy(alpha = .5f * (1 - phase)), Offset(w / 2 - r, surface - r * .14f), Size(r * 2, r * .28f),
                                style = Stroke(1.dp.toPx()))
                        }
                    }
                    // The swarm settles into words, then flies off.
                    Meta.SWARM -> {
                        val solid = smooth(.6f, 1f, written) * (1f - smooth(0f, .3f, leaving))
                        letters(lyric, true, solid * .999f)
                        val measure = android.graphics.PathMeasure(lyric.native, false)
                        val targets = ArrayList<Offset>()
                        val position = FloatArray(2)
                        do {
                            var d = 0f
                            while (d < measure.length && targets.size < 600) {
                                measure.getPosTan(d, position, null)
                                targets.add(Offset(position[0], position[1]))
                                d += w * .025f
                            }
                        } while (measure.nextContour())
                        val random = Random(active * 17 + 5)
                        val count = min(100, targets.size)
                        for (i in 0 until count) {
                            val to = targets[i * targets.size / count]
                            val from = Offset(random.nextFloat() * w * 1.6f - w * .3f, random.nextFloat() * h)
                            val off = Offset((to.x - w / 2) * 2f, -h * (.4f + .4f * random.nextFloat()))
                            val at = from + (to - from) * smooth(0f, .7f, written) + off * (leaving * leaving)
                            small(at, w * .035f, abs(cos(time * 9f + i)), 1f - solid)
                        }
                    }
                    Meta.CROWN -> Unit
                }
            }

            // The title is engraved under the crown by a point of light.
            if (world == Meta.CROWN) {
                val carve = if (effects) smooth(4.2f, 6.2f, since) else 1f
                val box = engraved.bounds
                translate((w - w * .86f) / 2, h * .74f) {
                    drawRoundRect(Color(0xFF2D2D32), Offset(box.left - 24.dp.toPx(), box.top - 16.dp.toPx()),
                        Size(box.width + 48.dp.toPx(), box.height + 32.dp.toPx()),
                        androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()), alpha = smooth(3.8f, 4.2f, since))
                    val x = box.left + box.width * carve
                    clipRect(box.left - 4f, box.top - 4f, x, box.bottom + 4f) { letters(engraved, false) }
                    if (carve > 0f && carve < 1f) {
                        drawCircle(Color.White, 4.dp.toPx(), Offset(x, box.center.y))
                        val random = Random((now / 40).toInt())
                        repeat(12) {
                            drawLine(Color(0xFFFFF0C8), Offset(x, box.center.y),
                                Offset(x - random.nextFloat() * w * .07f, box.center.y + (random.nextFloat() - .5f) * w * .16f), 1.dp.toPx())
                        }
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
