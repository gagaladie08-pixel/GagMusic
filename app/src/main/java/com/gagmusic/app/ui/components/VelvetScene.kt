package com.gagmusic.app.ui.components

import android.graphics.Paint
import android.graphics.PathMeasure
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.gagmusic.app.R
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*

private const val INTRO = 0
private const val LOGE = 1
private const val ROPES = 2
private const val CABARET = 3
private const val NIGHT = 4
private const val PIT = 5
private const val HALL = 6
private const val ROSES = 7
private const val BRIDGE = 8
private const val OUTRO = 9

private val VelvetGold = Color(0xFFFFD27A)
private val VelvetCream = Color(0xFFFFF4D6)
private val VelvetDark = Color(0xFF040002)

private fun soft(t: Float): Float { val x = t.coerceIn(0f, 1f); return x * x * (3f - 2f * x) }
private fun chance(i: Int) = (i * .6180339f + .137f) % 1f

/** One scene per part: verses, the last lines before a chorus, choruses and the bridge. */
private fun velvetWorlds(lines: List<LyricLine>): IntArray {
    val chorus = BooleanArray(lines.size) { lines[it].text.isNotBlank() && isChorus(lines, it) }
    val worlds = IntArray(lines.size)
    var refrains = 0
    var i = 0
    while (i < lines.size) {
        val sung = chorus[i]
        var end = i + 1
        // A blank line stays with the part before it.
        while (end < lines.size && (chorus[end] == sung || lines[end].text.isBlank())) end++
        val count = end - i
        val followed = end < lines.size
        if (sung) {
            refrains++
            worlds.fill(if (refrains == 1) CABARET else HALL, i, end)
        } else if (refrains < 2) {
            worlds.fill(if (refrains == 0) LOGE else NIGHT, i, end)
            if (followed && count >= 4) worlds.fill(if (refrains == 0) ROPES else PIT, end - minOf(4, count / 3 + 1), end)
        } else {
            worlds.fill(ROSES, i, end)
            if (followed) worlds.fill(BRIDGE, if (count > 8) i + count / 2 else i, end)
        }
        i = end
    }
    return worlds
}

private fun DrawScope.put(image: ImageBitmap, left: Float, top: Float, width: Float, height: Float, alpha: Float = 1f) {
    if (alpha <= .01f || width < 1f || height < 1f) return
    drawImage(image, dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
        dstSize = IntSize(width.roundToInt(), height.roundToInt()), alpha = alpha.coerceAtMost(1f))
}

/** Full-screen picture, centre-cropped; returns where it landed, to place things on its details. */
private fun DrawScope.backdrop(image: ImageBitmap, zoom: Float = 1f): Rect {
    val scale = maxOf(size.width / image.width, size.height / image.height) * zoom
    val w = image.width * scale
    val h = image.height * scale
    val box = Rect((size.width - w) / 2, (size.height - h) / 2, (size.width + w) / 2, (size.height + h) / 2)
    put(image, box.left, box.top, w, h)
    return box
}

private fun Rect.at(x: Float, y: Float) = Offset(left + x * width, top + y * height)

private fun shape(box: Rect, points: FloatArray) = Path().apply {
    for (i in points.indices step 2) {
        val p = box.at(points[i] / 1449f, points[i + 1] / 2576f)
        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}

private val MIRROR = floatArrayOf(392f, 668f, 430f, 642f, 475f, 625f, 505f, 590f, 565f, 565f, 635f, 556f, 710f, 565f, 768f, 590f,
    800f, 628f, 845f, 642f, 880f, 690f, 880f, 1440f, 860f, 1495f, 815f, 1520f, 455f, 1522f, 405f, 1500f, 392f, 1440f)
private val NIGHT_WALL = floatArrayOf(350f, 0f, 1100f, 0f, 1120f, 400f, 1165f, 700f, 1255f, 1150f, 1335f, 1320f, 1335f, 1735f,
    120f, 1735f, 115f, 1340f, 230f, 1050f, 310f, 700f)
private val IRON_WALL = floatArrayOf(330f, 470f, 720f, 520f, 1110f, 400f, 1150f, 800f, 1230f, 1100f, 1330f, 1350f, 1320f, 1720f,
    430f, 1665f, 240f, 1640f, 215f, 1350f, 300f, 1000f)
private val PIT_WALL = floatArrayOf(300f, 645f, 1230f, 645f, 1232f, 1245f, 335f, 1255f)
private val MIRROR_BULBS = floatArrayOf(553f, 490f, 672f, 487f, 785f, 518f, 873f, 610f, 957f, 722f, 957f, 858f, 957f, 992f, 957f, 1125f,
    957f, 1258f, 957f, 1390f, 355f, 1430f, 355f, 1278f, 355f, 1128f, 355f, 975f, 355f, 822f, 355f, 665f, 450f, 560f)

/** The square cover, cropped to fill [box]. */
private fun DrawScope.fillCover(image: ImageBitmap, box: Rect, alpha: Float = 1f) {
    val ratio = box.width / box.height
    val own = image.width.toFloat() / image.height
    val w = if (ratio < own) (image.height * ratio).toInt() else image.width
    val h = if (ratio < own) image.height else (image.width / ratio).toInt()
    drawImage(image, IntOffset((image.width - w) / 2, (image.height - h) / 2), IntSize(w.coerceAtLeast(1), h.coerceAtLeast(1)),
        IntOffset(box.left.roundToInt(), box.top.roundToInt()), IntSize(box.width.roundToInt(), box.height.roundToInt()), alpha)
}

/** The whole cover in a window of any shape: its blur fills what is left. */
private fun DrawScope.wholeCover(image: ImageBitmap, haze: ImageBitmap, box: Rect) {
    fillCover(haze, box)
    val side = minOf(box.width, box.height)
    put(image, box.center.x - side / 2, box.center.y - side / 2, side, side)
}

private fun DrawScope.glow(p: Offset, r: Float, alpha: Float, color: Color = VelvetGold) {
    if (r <= 1f || alpha <= .01f) return
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha.coerceAtMost(1f)), Color.Transparent), p, r), r, p,
        blendMode = BlendMode.Screen)
}

/** Everything is dark but a soft circle of light. */
private fun DrawScope.spotlight(p: Offset, r: Float, dark: Float) {
    if (dark <= .01f) return
    val reach = r.coerceAtLeast(2f) * 1.4f
    drawRect(Brush.radialGradient(0f to Color.Transparent, .65f to Color.Transparent,
        1f to VelvetDark.copy(alpha = dark.coerceAtMost(1f)), center = p, radius = reach))
}

/** A closed curtain covers the whole screen; 0 is wide open. */
private fun DrawScope.drapes(closed: Float) {
    if (closed <= .005f) return
    val half = size.width / 2 + 2f
    val wide = half * closed.coerceAtMost(1f)
    for (side in 0..1) {
        val left = if (side == 0) wide - half else size.width - wide
        val folds = 8
        for (i in 0 until folds) {
            val x = left + i * half / folds
            drawRect(Brush.horizontalGradient(listOf(Color(0xFF30020A), Color(0xFF9A0F22), Color(0xFF30020A)), x, x + half / folds),
                Offset(x, 0f), Size(half / folds + 1f, size.height))
        }
        val edge = if (side == 0) left + half - 3f else left + 3f
        drawLine(Color(0xFFD7AC55), Offset(edge, 0f), Offset(edge, size.height), 6f)
    }
}

private fun DrawScope.petals(time: Float, count: Int, color: Color, flat: Boolean) {
    for (i in 0 until count) {
        val x = chance(i * 7 + 1) * size.width + sin(time * 2f + i) * size.width * .04f
        val y = (chance(i * 13 + 5) + time * (.12f + .1f * chance(i))) % 1f * size.height
        val r = size.width * .006f * (1f + chance(i * 3))
        if (flat) drawOval(color, Offset(x - r * 2, y - r), Size(r * 4, r * 2)) else drawCircle(color, r * abs(sin(time * 5f + i)), Offset(x, y))
    }
}

/** Words of one line, wrapped and centred around [centreY]. */
private class VelvetWord(val text: String, val left: Float, val baseline: Float, val width: Float, val start: Long)

private fun arrange(line: LyricLine, next: Long, paint: Paint, width: Float, centreY: Float, biggest: Float, upper: Boolean): List<VelvetWord> {
    val found = Regex("\\S+").findAll(line.text).toList()
    if (found.isEmpty()) return emptyList()
    val shown = found.map { if (upper) it.value.uppercase() else it.value }
    var px = biggest
    var rows: List<List<Int>>
    while (true) {
        paint.textSize = px
        val gap = paint.measureText(" ")
        val out = mutableListOf(mutableListOf<Int>())
        var used = 0f
        shown.indices.forEach { i ->
            val w = paint.measureText(shown[i])
            if (out.last().isNotEmpty() && used + gap + w > width * .86f) { out.add(mutableListOf()); used = 0f }
            used += (if (out.last().isEmpty()) 0f else gap) + w
            out.last().add(i)
        }
        rows = out
        if ((out.size <= 4 && shown.all { paint.measureText(it) <= width * .9f }) || px <= biggest * .45f) break
        px *= .9f
    }
    val span = ((next - line.timeMs) * .7f).coerceIn(300f, 4000f)
    val gap = paint.measureText(" ")
    val words = mutableListOf<VelvetWord>()
    rows.forEachIndexed { r, row ->
        var x = (width - row.sumOf { paint.measureText(shown[it]).toDouble() }.toFloat() - gap * (row.size - 1)) / 2
        val y = centreY + (r - (rows.size - 1) / 2f) * px * 1.25f
        row.forEach { i ->
            val real = line.words.firstOrNull { found[i].range.first < it.endChar && found[i].range.last >= it.startChar }
            val start = real?.startMs ?: (line.timeMs + (span * found[i].range.first / line.text.length).toLong())
            val w = paint.measureText(shown[i])
            words.add(VelvetWord(shown[i], x, y, w, start.coerceIn(line.timeMs, line.timeMs + span.toLong())))
            x += w + gap
        }
    }
    return words
}

/** Points along the outlines of a word, where the stardust has to land. */
private fun outline(text: String, paint: Paint): List<Offset> {
    val path = android.graphics.Path()
    paint.getTextPath(text, 0, text.length, 0f, 0f, path)
    val measure = PathMeasure(path, false)
    val points = mutableListOf<Offset>()
    val at = FloatArray(2)
    do {
        var d = 0f
        while (d < measure.length) {
            measure.getPosTan(d, at, null)
            points.add(Offset(at[0], at[1]))
            d += paint.textSize * .14f
        }
    } while (measure.nextContour())
    return points
}

/** Velvet Stage, "le soir de la première": one theatre scene per part, the cover is the star. */
@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun VelvetScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val loge = ImageBitmap.imageResource(R.drawable.velvet_loge)
    val backstage = ImageBitmap.imageResource(R.drawable.velvet_backstage)
    val night = ImageBitmap.imageResource(R.drawable.velvet_night)
    val boards = ImageBitmap.imageResource(R.drawable.velvet_stage)
    val hall = ImageBitmap.imageResource(R.drawable.velvet_hall)
    val hallFront = ImageBitmap.imageResource(R.drawable.velvet_hall_front)
    val marquee = ImageBitmap.imageResource(R.drawable.velvet_frame)
    val fan = ImageBitmap.imageResource(R.drawable.velvet_fan)
    val candle = ImageBitmap.imageResource(R.drawable.velvet_candle)
    val rose = ImageBitmap.imageResource(R.drawable.velvet_rose)
    val pit = ImageBitmap.imageResource(R.drawable.velvet_pit)
    val audience = ImageBitmap.imageResource(R.drawable.velvet_audience)
    // In the outro, a tap puts the lamp out.
    var lampOff by remember(lines) { mutableStateOf(false) }
    val closing = lines.isNotEmpty() && active >= lines.lastIndex &&
        now > (lines.last().endMs ?: (lines.last().timeMs + 4_000L)) + 1_000L
    val lamp by androidx.compose.animation.core.animateFloatAsState(if (lampOff && closing) 1f else 0f,
        androidx.compose.animation.core.tween(700), label = "velvet_lamp")
    val context = LocalContext.current
    val loaded by produceState<ImageBitmap?>(null, artwork) {
        value = null
        if (artwork.isNotEmpty()) {
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(720).allowHardware(false).build())
            value = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
        }
    }
    // A wine-red square stands in until the cover is read.
    val blank = remember { ImageBitmap(64, 64).also { androidx.compose.ui.graphics.Canvas(it).drawRect(0f, 0f, 64f, 64f, androidx.compose.ui.graphics.Paint().apply { color = Color(0xFF4A0712) }) } }
    val cover = loaded ?: blank
    val haze = remember(cover) { android.graphics.Bitmap.createScaledBitmap(cover.asAndroidBitmap(), 16, 16, true).asImageBitmap() }
    val family = MaterialTheme.typography.titleLarge.fontFamily
    val resolver = LocalFontFamilyResolver.current
    val face = remember(family) { resolver.resolve(family).value as? Typeface ?: Typeface.DEFAULT_BOLD }
    val paint = remember(face) { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face } }
    val worlds = remember(lines) { velvetWorlds(lines) }
    val dust = remember(lines, face) { HashMap<String, List<Offset>>() }
    var touch by remember { mutableStateOf<Offset?>(null) }
    val effects = LocalEffects.current
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable {
            if (closing && !lampOff) lampOff = true else { lampOff = false; onReveal() }
        }
        // In the silences, hold then drag: the spotlight follows the finger.
        .holdThenDrag(onStart = { touch = it }, onDrag = { touch = it.position }, onEnd = { touch = null })) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val time = if (effects) now / 1000f else 0f
            val energy = if (effects) AudioTap.energy else 0f
            val firstAt = lines.firstOrNull()?.timeMs ?: 0L
            val finish = lines.lastOrNull()?.let { it.endMs ?: (it.timeMs + 4_000L) } ?: Long.MAX_VALUE
            val intro = lines.isNotEmpty() && now < firstAt
            val outro = lines.isNotEmpty() && active >= lines.lastIndex && now > finish + 1_000L
            val line = lines.getOrNull(active)
            val world = when { intro -> INTRO; outro -> OUTRO; else -> worlds.getOrNull(active) ?: LOGE }
            var first = active.coerceIn(0, maxOf(lines.lastIndex, 0))
            while (first > 0 && worlds.getOrNull(first - 1) == world) first--
            var last = first
            while (last < lines.lastIndex && worlds[last + 1] == world) last++
            val began = when { intro -> 0L; outro -> finish + 1_000L; else -> lines.getOrNull(first)?.timeMs ?: 0L }
            val until = when { intro -> firstAt; outro -> began + 9_000L; else -> lines.getOrNull(last + 1)?.timeMs ?: finish }
            val previous = when { intro -> INTRO; outro -> worlds.lastOrNull() ?: ROSES; first == 0 -> INTRO; else -> worlds[first - 1] }
            val coming = if (intro) worlds.firstOrNull() ?: LOGE else worlds.getOrNull(last + 1) ?: world
            val since = now - began
            val progress = (since.toFloat() / maxOf(until - began, 1L)).coerceIn(0f, 1f)
            // 0 until the last 800 ms of a part, 1 on the change.
            val leaving = if (effects && coming != world) soft(1f - (until - now) / 800f) else 0f
            val entering = if (effects) soft(since / 900f) else 1f
            val heart = Offset(w / 2, h * .38f)

            fun marqueeHall() {
                backdrop(hall, 1.06f)
                drawRect(VelvetDark.copy(alpha = .62f))
                val frameBox = Rect(w * .055f, h * .075f, w * .945f, h * .70f)
                val inner = Rect(w * .15f, h * .115f, w * .85f, h * .66f)
                wholeCover(cover, haze, inner)
                // Sequins turn over in diagonal waves across the cover.
                val step = inner.width / 20f
                val phase = (time * .55f) % 1f * 1.6f - .3f
                clipRect(inner.left, inner.top, inner.right, inner.bottom) {
                    var row = 0
                    while (row * step < inner.height) {
                        for (col in 0..20) {
                            val p = Offset(inner.left + col * step + if (row % 2 == 1) step / 2 else 0f, inner.top + row * step)
                            val q = 1f - abs(phase - (col / 20f + row * step / inner.height) / 2f) / .16f
                            if (q > 0f && effects) {
                                val flip = abs(cos(q * PI.toFloat() * 1.5f + col))
                                val rx = step * (.1f + .42f * flip)
                                drawOval(Color(1f, .75f + .24f * flip, .35f + .47f * flip, (q * 1.6f).coerceAtMost(if (col in 6..14 && row * step < inner.height * .4f) .25f else .85f)),
                                    Offset(p.x - rx, p.y - step * .52f), Size(rx * 2, step * 1.04f))
                            } else if ((col * 13 + row * 7 + (time * 8f).toInt()) % 97 == 0) {
                                drawLine(VelvetCream, p - Offset(step * .6f, 0f), p + Offset(step * .6f, 0f), 2f)
                                drawLine(VelvetCream, p - Offset(0f, step * .6f), p + Offset(0f, step * .6f), 2f)
                            }
                        }
                        row++
                    }
                }
                put(marquee, frameBox.left, frameBox.top, frameBox.width, frameBox.height)
                for (i in 0 until 12) if ((i + (time * 9f).toInt()) % 3 == 0)
                    glow(Offset(frameBox.left + frameBox.width * (.12f + i * .069f), frameBox.top + frameBox.height * .027f), w * .03f, .9f)
                val fanWide = w * (.54f + .04f * energy) * (.15f + .85f * entering)
                val fanTall = fanWide * fan.height / fan.width
                rotate(sin(time * 2f) * 3f, Offset(w / 2, h)) { put(fan, (w - fanWide) / 2, h - fanTall, fanWide, fanTall) }
            }

            fun scene(which: Int, part: Float, away: Float) {
                when (which) {
                    INTRO, ROSES, OUTRO -> {
                        val box = backdrop(boards)
                        if (which == ROSES) {
                            val side = w * .44f
                            val c = Offset(w / 2, h * .43f)
                            val wood = Color(0xFF8A5A2B)
                            drawLine(wood, Offset(c.x - side * .32f, c.y - side * .6f), Offset(c.x - side * .62f, h * .72f), w * .018f)
                            drawLine(wood, Offset(c.x + side * .32f, c.y - side * .6f), Offset(c.x + side * .62f, h * .72f), w * .018f)
                            drawLine(wood, Offset(c.x, c.y - side * .66f), Offset(c.x, h * .66f), w * .014f)
                            drawRect(Color(0xFFCDAA50), Offset(c.x - side / 2 - 8f, c.y - side / 2 - 8f), Size(side + 16f, side + 16f))
                            put(cover, c.x - side / 2, c.y - side / 2, side, side)
                            drawLine(wood, Offset(c.x - side * .62f, c.y + side / 2 + 14f), Offset(c.x + side * .62f, c.y + side / 2 + 14f), w * .024f)
                        } else clipPath(shape(box, IRON_WALL)) {
                            fillCover(cover, Rect(box.at(.0f, .13f), box.at(.985f, .69f)), if (which == INTRO) 1f else .92f)
                        }
                    }
                    LOGE -> {
                        val box = backdrop(loge)
                        val glass = shape(box, MIRROR)
                        clipPath(glass) {
                            wholeCover(cover, haze, glass.getBounds())
                            val x = box.left + box.width * ((time * .16f) % 1.6f - .2f)
                            drawLine(Color.White.copy(alpha = .12f), Offset(x + w * .1f, box.top), Offset(x - w * .2f, box.bottom), w * .06f)
                        }
                        val out = away * MIRROR_BULBS.size / 2
                        for (i in 0 until MIRROR_BULBS.size / 2) {
                            val p = box.at(MIRROR_BULBS[i * 2] / 1449f, MIRROR_BULBS[i * 2 + 1] / 2576f)
                            if (i < out) drawCircle(Color(0xE6230F05), box.width * .03f, p)
                            else glow(p, box.width * .045f, .3f + .2f * sin(time * 9f + i) + .2f * energy)
                        }
                        drawRect(VelvetDark.copy(alpha = .5f * away))
                    }
                    ROPES -> {
                        backdrop(backstage)
                        val side = w * .52f
                        val c = Offset(w / 2, h * (.66f - .3f * soft(part)) + sin(time * 4f) * h * .006f)
                        for (s in listOf(-1f, 1f)) drawLine(Color(0xFFBE9B69), Offset(w / 2 + s * w * .22f, 0f),
                            Offset(c.x + s * side * .4f, c.y - side / 2), w * .011f)
                        rotate(sin(time * 2.2f) * 3f, c) {
                            drawRect(Color(0xFFCDAA50), Offset(c.x - side / 2 - 8f, c.y - side / 2 - 8f), Size(side + 16f, side + 16f))
                            put(cover, c.x - side / 2, c.y - side / 2, side, side)
                        }
                        glow(c, w * .55f, .14f + .1f * energy)
                    }
                    CABARET -> marqueeHall()
                    PIT -> {
                        val box = backdrop(pit)
                        val step = (active - first).coerceAtLeast(0)
                        val own = if (effects) soft((now - (line?.timeMs ?: now)) / 500f) else 1f
                        val light = (.1f + .95f * (step + own) / (last - first + 1).coerceAtLeast(1)).coerceAtMost(1f)
                        clipPath(shape(box, PIT_WALL)) { fillCover(cover, Rect(box.at(.19f, .25f), box.at(.86f, .49f)), light) }
                        val trap = box.at(.51f, .57f)
                        glow(trap, w * (.2f + .35f * light), .2f + .45f * light)
                        for (i in 0 until 14) {
                            val rise = (chance(i) + time * .12f) % 1f
                            drawCircle(VelvetGold.copy(alpha = light * (1f - rise) * .8f), w * .006f,
                                trap + Offset((chance(i * 5) - .5f) * w * .24f, -rise * h * .2f))
                        }
                    }
                    NIGHT -> {
                        val box = backdrop(night)
                        clipPath(shape(box, NIGHT_WALL)) {
                            drawRect(Color(0xFF0E0B0E))
                            fillCover(cover, Rect(box.at(-.02f, .096f), box.at(1.02f, .69f)), .5f)
                        }
                            // A paper moon on its string; it comes down before the next part.
                            val moon = Offset(box.center.x, box.top + box.height * (.085f + .4f * away))
                            val r = w * .085f
                            val crescent = Path().apply {
                                op(Path().apply { addOval(Rect(moon, r)) },
                                    Path().apply { addOval(Rect(moon + Offset(r * .55f, -r * .25f), r * .85f)) }, PathOperation.Difference)
                            }
                            drawLine(Color(0xFFBEA06E), Offset(moon.x - r * .4f, 0f), Offset(moon.x - r * .4f, moon.y - r * .8f), 2f)
                            glow(moon, r * 2.6f, .25f + .5f * away)
                            drawPath(crescent, Brush.linearGradient(listOf(Color(0xFFFFE29A), Color(0xFFC9932F)), moon - Offset(r, r), moon + Offset(r, r)))
                    }
                    HALL -> {
                        val box = backdrop(hall)
                        fillCover(cover, Rect(box.at(-.09f, .108f), box.at(1.09f, .775f)))
                        put(hallFront, box.left, box.top, box.width, box.height)
                        glow(box.at(.5f, .09f), w * .25f, .3f + .3f * energy)
                        petals(time, 14, VelvetGold.copy(alpha = .7f), false)
                    }
                    BRIDGE -> {
                        // The candle paints the cover, from its flame upwards, with an ember edge.
                        drawRect(VelvetDark)
                        val flame = Offset(w / 2, h * .66f)
                        val flicker = .85f + .15f * sin(time * 23f)
                        glow(flame, w * (.5f + .3f * part), .28f * flicker)
                        val side = w * .82f
                        val art = Rect(Offset((w - side) / 2, h * .17f), Size(side, side))
                        val reveal = soft(part / .85f)
                        val radius = reveal * side * 1.5f
                        val origin = Offset(w / 2, art.bottom)
                        fillCover(cover, art, .1f)
                        if (radius > 1f) {
                            clipPath(Path().apply { addOval(Rect(origin, radius)) }) { fillCover(cover, art) }
                            if (reveal < 1f) clipRect(art.left, art.top, art.right, art.bottom) {
                                drawCircle(Color(0x66FF7A1A), radius, origin, style = Stroke(w * .05f))
                                drawCircle(Color(0xFFFFD27A), radius, origin, style = Stroke(w * .008f))
                            }
                        }
                        val tall = h * .24f
                        val wide = tall * candle.width / candle.height
                        put(candle, (w - wide) / 2, h * .64f, wide, tall)
                        glow(flame, w * .09f, .6f * flicker)
                    }
                }
                if (which == HALL || which == OUTRO) {
                    // The house stands up and claps on the last line.
                    val up = when {
                        which == OUTRO -> soft(part / .2f)
                        active >= last -> soft((now - (line?.timeMs ?: now)) / 600f)
                        else -> 0f
                    }
                    val clap = if (effects && up > 0f) (now / 110L % 6L).toInt() else 0
                    val tall = w * 190f / 640f
                    val top = h - tall * (.72f + .42f * up)
                    drawImage(audience, IntOffset(0, clap * audience.height / 6), IntSize(audience.width, audience.height / 6),
                        IntOffset(0, top.roundToInt()), IntSize(w.roundToInt(), tall.roundToInt()))
                    drawRect(Color(0xFF050001), Offset(0f, top + tall - 1f), Size(w, (h - top - tall + 2f).coerceAtLeast(0f)))
                }
                if (which == ROSES || which == OUTRO) {
                    // Roses thrown one by one onto the stage.
                    for (i in 0 until 5) {
                        val u = soft((part - i * .13f) / .2f)
                        if (u <= 0f) continue
                        val wide = w * .2f
                        val tall = wide * rose.height / rose.width
                        val rest = Offset(w * floatArrayOf(.18f, .8f, .4f, .86f, .14f)[i], h * floatArrayOf(.84f, .86f, .92f, .79f, .93f)[i])
                        val p = rest + Offset((1f - u) * w * if (i % 2 == 0) .4f else -.4f, -(1f - u) * h * .4f)
                        rotate(floatArrayOf(20f, -50f, 70f, 10f, -20f)[i] + (1f - u) * 200f, p) { put(rose, p.x - wide / 2, p.y - tall / 2, wide, tall) }
                    }
                }
            }

            // Where the cover stands in each scene: the follow spot never leaves it.
            fun lit(which: Int): Offset = Offset(w / 2, h * when (which) {
                LOGE -> .39f; ROPES -> .66f - .3f * soft(progress); CABARET -> .39f; NIGHT -> .39f
                PIT -> .37f; HALL -> .30f; ROSES -> .43f; else -> .40f })

            // Each change goes through the theatre machinery.
            fun now2() = scene(world, progress, leaving)
            fun rail(y: Float) = drawRect(Color(0xFF2A1A10), Offset(0f, y - h * .012f), Size(w, h * .012f))
            when {
                intro -> {
                    now2()
                    val t = if (effects) progress else 1f
                    drapes(1f - soft((t - .45f) / .45f))
                    drawRect(VelvetDark.copy(alpha = .8f * (1f - soft(t / .4f))))
                    for (i in 0 until 12) if (t > .2f + i * .02f) glow(Offset(w * (.04f + i * .084f), h * .93f), w * .05f, .9f)
                }
                entering >= 1f || previous == world -> now2()
                world == CABARET || world == HALL || world == OUTRO -> { now2(); drapes(1f - entering) }
                // Painted sets slide in from the wings.
                world == LOGE || world == NIGHT -> {
                    scene(previous, 1f, 0f)
                    val from = w * (1f - entering) * if (world == LOGE) 1f else -1f
                    translate(left = from) { now2() }
                    drawRect(Color(0xFF2A1A10), Offset(if (world == LOGE) from - w * .02f else from + w, 0f), Size(w * .02f, h))
                }
                // Flown in from the grid, or the iron curtain coming down.
                world == ROPES || world == ROSES -> {
                    scene(previous, 1f, 0f)
                    translate(top = -h * (1f - entering)) { now2() }
                    rail(h * entering + h * .012f)
                }
                // Through the trap: the old set sinks under the stage.
                else -> {
                    now2()
                    translate(top = h * entering) { scene(previous, 1f, 0f); rail(0f) }
                }
            }
            // The curtain closes completely before each chorus.
            if ((coming == CABARET || coming == HALL || coming == OUTRO) && world != coming) drapes(leaving)

            // The follow spot travels with the cover from one scene to the next.
            val silent = line?.text?.isBlank() == true && !intro && !outro
            if (world != BRIDGE && !silent) {
                val from = lit(previous)
                val to = lit(world)
                val p = from + (to - from) * entering
                val open = if (intro) soft((progress - .5f) / .45f) else 1f
                spotlight(p, w * (if (world == HALL) .82f else .16f + .44f * open), if (world == HALL) .4f else .62f)
                val cone = Path().apply {
                    moveTo(w * .47f, 0f); lineTo(w * .53f, 0f); lineTo(p.x + w * .3f, p.y + h * .08f); lineTo(p.x - w * .3f, p.y + h * .08f); close()
                }
                drawPath(cone, Brush.verticalGradient(listOf(VelvetGold.copy(alpha = .2f), Color.Transparent), 0f, p.y + h * .1f),
                    blendMode = BlendMode.Screen)
            }
            if (world == BRIDGE) drawRect(VelvetGold.copy(alpha = .85f * leaving * leaving))
            if (world == OUTRO) drawRect(VelvetDark.copy(alpha = lamp * .97f))

            if (intro || outro || line == null) return@Canvas
            if (line.text.isBlank()) {
                val p = touch ?: Offset(w / 2 + sin(time * .9f) * w * .28f, h * .4f + sin(time * 1.8f) * h * .08f)
                spotlight(p, w * .34f, .78f)
                return@Canvas
            }
            val centre = h * when (world) { CABARET -> .77f; NIGHT -> .55f; HALL -> .46f; BRIDGE -> .91f; ROSES -> .73f; else -> .80f }
            val big = w * when (world) { HALL -> .12f; CABARET, NIGHT -> .095f; BRIDGE -> .065f; else -> .08f }
            val next = lines.getOrNull(active + 1)?.timeMs ?: line.endMs ?: (line.timeMs + 4_000L)
            val words = arrange(line, next, paint, w, centre, big, world == CABARET || world == HALL)
            drawRect(Brush.radialGradient(listOf(VelvetDark.copy(alpha = .6f), Color.Transparent), Offset(w / 2, centre), w * .65f))
            val canvas = drawContext.canvas.nativeCanvas
            fun write(text: String, x: Float, y: Float, color: Color, alpha: Float) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = paint.textSize * .12f
                paint.color = Color(0xFF2A0308).copy(alpha = alpha).toArgb()
                canvas.drawText(text, x, y, paint)
                paint.style = Paint.Style.FILL
                paint.color = color.copy(alpha = alpha).toArgb()
                canvas.drawText(text, x, y, paint)
            }
            var letter = 0
            words.forEachIndexed { index, word ->
                val age = if (effects) (now - word.start).toFloat() else 5_000f
                val singing = effects && now >= word.start && (index == words.lastIndex || now < words[index + 1].start)
                val color = if (singing) VelvetGold else VelvetCream
                when {
                    !effects -> write(word.text, word.left, word.baseline, color, 1f)
                    // Stardust falls from the moon and draws each word.
                    world == NIGHT -> {
                        val t = soft(age / 700f)
                        if (age > 0f && t < 1f) dust.getOrPut("${word.text}/${paint.textSize.toInt()}") { outline(word.text, paint) }.forEachIndexed { i, p ->
                            val from = Offset(w / 2 + (chance(i) - .5f) * w * .2f, h * .1f + (chance(i * 3) - .5f) * h * .05f)
                            val to = Offset(word.left + p.x, word.baseline + p.y)
                            drawCircle(VelvetGold, w * .004f, from + (to - from) * t + Offset(sin(t * PI.toFloat()) * (chance(i * 7) - .5f) * w * .25f, 0f))
                        }
                        if (age > 450f) write(word.text, word.left, word.baseline, color, ((age - 450f) / 300f).coerceIn(0f, 1f))
                    }
                    // Golden letters fall spinning, burst into sparks, then a shine runs through.
                    world == HALL -> {
                        var x = word.left
                        word.text.forEach { c ->
                            val one = c.toString()
                            val wide = paint.measureText(one)
                            val t = ((age - (letter % 12) * 35f) / 300f).coerceIn(0f, 1f)
                            val pivot = Offset(x + wide / 2, word.baseline - paint.textSize * .3f)
                            if (t > 0f) {
                                val shine = abs(x / w - ((time * .7f) % 1.6f - .3f)) < .06f
                                canvas.save()
                                canvas.translate(0f, -(1f - soft(t)) * h * .05f)
                                canvas.scale(1f + 1.6f * (1f - soft(t)), 1f + 1.6f * (1f - soft(t)), pivot.x, pivot.y)
                                canvas.rotate((1f - soft(t)) * 60f, pivot.x, pivot.y)
                                write(one, x, word.baseline, if (shine) Color.White else VelvetGold, soft(t * 1.5f))
                                canvas.restore()
                                val spark = (age - (letter % 12) * 35f - 300f) / 250f
                                if (spark > 0f && spark < 1f) for (k in 0 until 4) {
                                    val angle = k * PI.toFloat() / 3f + letter
                                    val reach = paint.textSize * (.2f + .6f * spark)
                                    drawCircle(VelvetCream, w * .004f * (1f - spark), pivot + Offset(cos(angle) * reach, sin(angle) * reach))
                                }
                            }
                            x += wide
                            letter++
                        }
                    }
                    else -> {
                        val t = soft(age / 280f)
                        if (t > 0f) write(word.text, word.left, word.baseline + (1f - t) * paint.textSize * .7f,
                            if (world == LOGE && !singing) Color(0xFFFF6B7D) else color, t)
                    }
                }
            }
        }
        if (closing && !lampOff) Text("Touchez pour éteindre la lampe", color = VelvetCream,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp))
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 24.dp, end = 24.dp)
            .background(Color(0x991A0006), androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = VelvetCream, maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = VelvetGold, maxLines = 1)
        }
    }
}
