@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gagmusic.app.ui.components

import android.graphics.Bitmap
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.BitmapDrawable
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import androidx.compose.ui.BiasAlignment
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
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

private val Ink = Color(0xFF8E1650)
// The gold frame on the closed diary, as fractions of its picture.
private const val FRAME_X = 0.3391f
private const val FRAME_Y = 0.2403f
private const val FRAME_W = 0.3173f
private const val FRAME_H = 0.2007f

private fun DrawScope.picture(image: ImageBitmap, x: Float, y: Float, width: Float, alpha: Float = 1f) {
    drawImage(image, dstOffset = IntOffset(x.toInt(), y.toInt()),
        dstSize = IntSize(width.toInt(), (width * image.height / image.width).toInt()), alpha = alpha.coerceIn(0f, 1f))
}

internal enum class CloudPhase { Intro, Verse1, Pre1, Chorus1, Verse2, Pre2, Chorus2, Verse3, Bridge, Outro }

/** Where each line belongs, read from the repeated (chorus) lines alone. */
internal fun cloudPhases(chorus: List<Boolean>): List<CloudPhase> {
    val result = MutableList(chorus.size) { CloudPhase.Verse1 }
    var sung = 0
    var from = 0
    while (from < chorus.size) {
        var end = from
        while (end < chorus.size && chorus[end] == chorus[from]) end++
        if (chorus[from]) {
            sung++
            for (i in from until end) result[i] = if (sung == 1) CloudPhase.Chorus1 else CloudPhase.Chorus2
        } else {
            val length = end - from
            // The last lines before a chorus lift towards it.
            val pre = if (end < chorus.size && sung < 2 && length >= 4) 2 else 0
            for (i in from until end) result[i] = when {
                sung == 0 -> if (i >= end - pre) CloudPhase.Pre1 else CloudPhase.Verse1
                sung == 1 -> if (i >= end - pre) CloudPhase.Pre2 else CloudPhase.Verse2
                length >= 4 && i >= from + length / 2 -> CloudPhase.Bridge
                else -> CloudPhase.Verse3
            }
        }
        from = end
    }
    return result
}

/** Balloon centre and width as fractions of the screen. */
private fun pose(phase: CloudPhase) = when (phase) {
    CloudPhase.Intro, CloudPhase.Outro -> Triple(.5f, .5f, 0f)
    CloudPhase.Verse1 -> Triple(.5f, .17f, .24f)
    CloudPhase.Pre1 -> Triple(.52f, .3f, .5f)
    CloudPhase.Chorus1 -> Triple(.5f, .28f, .66f)
    CloudPhase.Verse2 -> Triple(.5f, .16f, .3f)
    CloudPhase.Pre2 -> Triple(.5f, .28f, .46f)
    CloudPhase.Chorus2 -> Triple(.5f, .27f, .7f)
    CloudPhase.Verse3 -> Triple(.78f, .17f, .26f)
    CloudPhase.Bridge -> Triple(.5f, .68f, .36f)
}

private fun backdrop(phase: CloudPhase) = when (phase) {
    CloudPhase.Intro, CloudPhase.Verse1, CloudPhase.Pre1, CloudPhase.Outro -> R.drawable.cloud_room
    CloudPhase.Chorus1 -> R.drawable.cloud_castle
    CloudPhase.Verse2 -> R.drawable.cloud_afternoon
    CloudPhase.Chorus2 -> R.drawable.cloud_sunset
    CloudPhase.Pre2, CloudPhase.Verse3 -> R.drawable.cloud_night
    CloudPhase.Bridge -> R.drawable.cloud_fog
}

/** The sleeve printed on the foil heart, keeping its folds and shine. */
private fun sleeveBalloon(balloon: Bitmap, cover: Bitmap?): Bitmap {
    val out = balloon.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = android.graphics.Canvas(out)
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    val all = android.graphics.Rect(0, 0, out.width, out.height)
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
    if (cover == null) {
        paint.color = 0xFFFF78AA.toInt()
        canvas.drawRect(all, paint)
    } else {
        canvas.drawBitmap(cover, null, android.graphics.Rect(0, 0, out.width, (out.height * .9f).toInt()), paint)
        paint.color = 0xFFFF78AA.toInt()
        canvas.drawRect(0f, out.height * .9f, out.width.toFloat(), out.height.toFloat(), paint)
    }
    // Multiply also paints the transparent corners: cut back to the balloon.
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    canvas.drawBitmap(balloon, 0f, 0f, paint)
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    paint.alpha = 40
    canvas.drawBitmap(balloon, 0f, 0f, paint)
    return out
}

/** Fills [width] x [height] from the top-left corner without stretching. */
private fun DrawScope.fill(image: ImageBitmap, topLeft: Offset, width: Float, height: Float, alpha: Float = 1f) {
    val scale = maxOf(width / image.width, height / image.height)
    val w = (width / scale).toInt()
    val h = (height / scale).toInt()
    drawImage(image, IntOffset((image.width - w) / 2, (image.height - h) / 2), IntSize(w, h),
        IntOffset(topLeft.x.toInt(), topLeft.y.toInt()), IntSize(width.toInt(), height.toInt()), alpha.coerceIn(0f, 1f))
}

/** Cloud Nine, "the heart balloon": the sleeve leaves the diary, climbs to the stars and comes home. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun CloudScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long,
                        onReveal: () -> Unit) {
    val book = ImageBitmap.imageResource(R.drawable.cloud_book)
    val diary = ImageBitmap.imageResource(R.drawable.cloud_diary_closed)
    val foil = ImageBitmap.imageResource(R.drawable.cloud_balloon_heart)
    val swing = ImageBitmap.imageResource(R.drawable.cloud_swing)
    val moon = ImageBitmap.imageResource(R.drawable.cloud_moon)
    val puff = ImageBitmap.imageResource(R.drawable.cloud_puff)
    val butterfly = ImageBitmap.imageResource(R.drawable.cloud_butterfly)
    val applicator = ImageBitmap.imageResource(R.drawable.cloud_applicator)
    val tube = ImageBitmap.imageResource(R.drawable.cloud_tube)
    val context = LocalContext.current
    val hand = remember { android.graphics.Typeface.createFromAsset(context.assets, "scene-fonts/pacifico.ttf") }
    val script = remember { GlossFont.parse(context.assets.open("scene-fonts/gloss-script.txt").bufferedReader().use { it.readLines() }) }
    val cover by produceState<Bitmap?>(null, artwork) {
        value = null
        if (artwork.isNotEmpty()) {
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(700).allowHardware(false).build())
            value = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
        }
    }
    val balloon = remember(foil, cover) { sleeveBalloon(foil.asAndroidBitmap(), cover).asImageBitmap() }
    val sleeve = remember(cover) { cover?.asImageBitmap() }
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val line = lines.getOrNull(active)
    val phases = remember(lines) { cloudPhases(List(lines.size) { isChorus(lines, it) }) }
    val songEnd = lines.lastOrNull()?.let { it.endMs ?: (it.timeMs + 4000L) } ?: 0L
    val outro = lines.isNotEmpty() && now > songEnd + 600L
    val phase = if (outro) CloudPhase.Outro else phases.getOrNull(active) ?: CloudPhase.Intro
    var first = active.coerceAtLeast(0)
    while (first > 0 && first < phases.size && phases[first - 1] == phases[first]) first--
    val started = when (phase) {
        CloudPhase.Intro -> 0L
        CloudPhase.Outro -> songEnd + 600L
        else -> lines.getOrNull(first)?.timeMs ?: 0L
    }
    val previous = when (phase) {
        CloudPhase.Intro -> CloudPhase.Intro
        CloudPhase.Outro -> phases.lastOrNull() ?: CloudPhase.Intro
        else -> phases.getOrNull(first - 1) ?: CloudPhase.Intro
    }
    val section = if (effects) ((now - started) / 900f).coerceIn(0f, 1f) else 1f
    val eased = 1f - (1f - section).pow(3)
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    val width = LocalConfiguration.current.screenWidthDp
    val chorus = phase == CloudPhase.Chorus1 || phase == CloudPhase.Chorus2
    val verse = phase == CloudPhase.Verse1 || phase == CloudPhase.Verse2 || phase == CloudPhase.Verse3
    val silent = line == null || line.text.isBlank()
    val back = ImageBitmap.imageResource(backdrop(phase))
    val before = ImageBitmap.imageResource(backdrop(previous))
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            fun scenery(image: ImageBitmap, of: CloudPhase, alpha: Float) {
                if (of == CloudPhase.Chorus1) {
                    // The castle is wide: it floats at the bottom of a pastel sky.
                    drawRect(Brush.verticalGradient(listOf(Color(0xFFD5CBEF), Color(0xFFF8D8E6))), alpha = alpha)
                    val tall = w * 1.15f * image.height / image.width
                    picture(image, -w * .075f, h - tall, w * 1.15f, alpha)
                } else fill(image, Offset.Zero, w, h, alpha)
            }
            scenery(before, previous, 1f)
            scenery(back, phase, eased)
            if (phase == CloudPhase.Pre2) drawRect(Color(0x558C6AD8))

            // Intro and outro: the closed diary holds the whole sleeve.
            if (phase == CloudPhase.Intro || phase == CloudPhase.Outro) {
                val dw = w * .74f
                val dh = dw * diary.height / diary.width
                val at = Offset((w - dw) / 2, h * .34f + sin(time * 1.3f) * h * .006f)
                picture(diary, at.x, at.y, dw)
                sleeve?.let { fill(it, at + Offset(dw * FRAME_X, dh * FRAME_Y), dw * FRAME_W, dh * FRAME_H) }
            }

            if (phase == CloudPhase.Verse2) {
                val sw = w * 1.08f
                val tall = sw * swing.height / swing.width
                rotate(sin(time * 1.1f) * 1.2f, Offset(w / 2, 0f)) { picture(swing, -w * .04f, h * .93f - tall * .8f, sw) }
            }
            if (phase == CloudPhase.Verse3) picture(moon, -w * .05f, h * .66f, w * 1.1f, eased)

            // The diary floats under the first two verses and leaves with the balloon.
            val diaryShown = phase == CloudPhase.Verse1 || phase == CloudPhase.Verse2
            if (diaryShown) picture(book, w * .02f, h * .22f - (1f - eased) * h * .5f + sin(time * 1.3f) * h * .006f, w * .96f)

            val from = pose(previous)
            val to = pose(phase)
            fun mix(a: Float, b: Float) = a + (b - a) * eased
            var wide = mix(from.third, to.third) * w * (1f + energy * .05f)
            var y = mix(from.second, to.second) * h + sin(time * 1.7f) * h * .008f
            var x = mix(from.first, to.first) * w
            var squash = 1f
            if (phase == CloudPhase.Bridge) {
                // It sinks, deflated, until the butterflies carry it back up.
                var last = first
                while (last + 1 < phases.size && phases[last + 1] == CloudPhase.Bridge) last++
                val until = lines.getOrNull(last + 1)?.timeMs ?: songEnd
                val done = ((now - started).toFloat() / (until - started).coerceAtLeast(1L)).coerceIn(0f, 1f)
                val rescue = ((done - .6f) / .4f).coerceIn(0f, 1f)
                y -= rescue * h * .42f
                squash = .72f + .28f * rescue
                wide *= .85f + .35f * rescue
            }
            fun heart(cx: Float, cy: Float, s: Float) {
                if (s < 1f) return
                val tall = s * balloon.height / balloon.width * squash
                val ribbon = Path().apply {
                    moveTo(cx, cy + tall / 2)
                    cubicTo(cx - s * .12f, cy + tall * .8f, cx + s * .12f + sin(time * 2f) * s * .06f, cy + tall,
                        cx, cy + tall * 1.25f)
                }
                drawPath(ribbon, Color(0xFFFF78AA), style = Stroke(w * .006f, cap = StrokeCap.Round))
                fill(balloon, Offset(cx - s / 2, cy - tall / 2), s, tall)
            }
            if (phase == CloudPhase.Chorus2) repeat(6) {
                val small = w * (.09f + (it % 3) * .025f)
                val rise = 1.1f - ((it * .173f + time * .025f) % 1f) * 1.2f
                heart(w * (if (it % 2 == 0) .09f + it * .02f else .91f - it * .02f), h * rise, small)
            }
            heart(x, y, wide)

            if (phase == CloudPhase.Pre2) repeat((active - first + 1).coerceIn(0, 6)) {
                val spot = Offset(w * (.12f + (it * .37f) % .8f), h * (.1f + (it * .23f) % .3f))
                drawCircle(Color(0x55FFF4C2), w * .025f, spot)
                drawCircle(Color.White, w * .007f * (1f + abs(sin(time * 3f + it))), spot)
            }
            fun wings(cx: Float, cy: Float, s: Float, index: Int) {
                scale(.35f + .65f * abs(cos(time * (6f + index % 4) + index)), 1f, Offset(cx, cy)) {
                    picture(butterfly, cx - s / 2, cy - s / 3, s)
                }
            }
            if (chorus || phase == CloudPhase.Bridge) repeat(5) {
                val near = phase == CloudPhase.Bridge
                val cx = (if (near) x else w / 2) + cos(time * (.5f + it * .09f) + it * 1.3f) * w * (if (near) .24f else .4f)
                val cy = (if (near) y else h * (.14f + .17f * it)) + sin(time * 1.4f + it) * h * .025f
                wings(cx, cy, w * .14f, it)
            }
            // Long wordless passage: the butterflies draw a heart around the balloon.
            if (silent && chorus) repeat(14) {
                val a = it * 2f * PI.toFloat() / 14f + time * .2f
                val hx = 16f * sin(a).pow(3)
                val hy = -(13f * cos(a) - 5f * cos(2 * a) - 2f * cos(3 * a) - cos(4 * a))
                wings(w / 2 + hx * w * .027f, h * .42f + hy * w * .027f, w * .09f, it)
            }
            // A silent verse is filled with little doodles in the margin.
            if (silent && verse) repeat(7) {
                val s = w * (.018f + (it % 3) * .006f) * (1f + .2f * sin(time * 3f + it))
                val cx = w * (.27f + (it * .29f) % .55f)
                val cy = h * (.3f + (it * .17f) % .3f)
                drawCircle(Color(0xFFF02680), s, Offset(cx - s * .8f, cy))
                drawCircle(Color(0xFFF02680), s, Offset(cx + s * .8f, cy))
                drawPath(Path().apply { moveTo(cx - s * 1.75f, cy + s * .35f); lineTo(cx, cy + s * 2.2f); lineTo(cx + s * 1.75f, cy + s * .35f); close() },
                    Color(0xFFF02680))
            }
            // A cloud sweeps across between two worlds.
            if (section < 1f && backdrop(previous) != backdrop(phase)) {
                val cw = w * 2.2f
                picture(puff, w - section * (w + cw), h * .35f, cw, sin(section * PI.toFloat()))
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp)
            .background(Color.White.copy(alpha = .85f), RoundedCornerShape(50)).padding(horizontal = 22.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Ink, maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Ink, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        if (phase == CloudPhase.Outro && script.supports(title)) {
            // The gloss signs the last page.
            val written = FloatArray(Regex("\\S+").findAll(title).count()) { if (effects) ((now - started - it * 450L) / 450f).coerceIn(0f, 1f) else 1f }
            if (written.isNotEmpty()) Box(Modifier.fillMaxSize().graphicsLayer { translationY = -size.height * .28f }) {
                GlossTracing(script, title, written, -1, 0f, 0f, -1f, 1f, time, book, applicator, tube, tools = false)
            }
        }
        if (silent || outro) return@Box
        val words = Regex("\\S+").findAll(line!!.text).toList()
        val next = lines.getOrNull(active + 1)?.timeMs ?: line.endMs ?: (line.timeMs + 4000L)
        val span = ((next - line.timeMs) * .7f).coerceIn(300f, 4000f)
        val timing = words.map { word ->
            val real = line.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
            val start = (real?.startMs ?: (line.timeMs + (span * word.range.first / line.text.length).toLong()))
                .coerceIn(line.timeMs, line.timeMs + span.toLong())
            start to (span * (word.value.length + 1) / line.text.length).coerceAtLeast(120f)
        }
        if (verse && script.supports(line.text)) {
            // Each word is traced in the time it is sung, and is finished before the next one starts.
            val traced = FloatArray(words.size) { i ->
                val (start, length) = timing[i]
                val room = timing.getOrNull(i + 1)?.let { (it.first - start).toFloat() } ?: length
                if (effects) ((now - start) / minOf(length, room).coerceAtLeast(1f)).coerceIn(0f, 1f) else 1f
            }
            val doneAt = timing.lastOrNull()?.let { it.first + it.second.toLong() } ?: line.timeMs
            val out = if (!effects) 0f else ((now - line.timeMs) / 220f).coerceIn(0f, 1f) * (1f - ((now - doneAt) / 320f).coerceIn(0f, 1f))
            val coming = timing.indexOfFirst { it.first > now }
            val hop = if (!effects || coming < 1) 0f else (1f - (timing[coming].first - now) / 160f).coerceIn(0f, 1f)
            val glint = if (effects) (now - doneAt) / 700f else -1f
            GlossTracing(script, line.text, traced, coming, hop, out, glint, eased, time, book, applicator, tube)
        } else if (verse) {
            var written = 0f
            words.forEachIndexed { i, word ->
                val t = if (effects) ((now - timing[i].first) / timing[i].second).coerceIn(0f, 1f) else 1f
                if (t > 0f) written = word.range.first + t * word.value.length
            }
            val doneAt = timing.lastOrNull()?.let { it.first + it.second.toLong() } ?: line.timeMs
            val out = if (!effects) 0f else ((now - line.timeMs) / 220f).coerceIn(0f, 1f) * (1f - ((now - doneAt) / 320f).coerceIn(0f, 1f))
            GlossWriting(line.text, written, out, eased, time, hand, book, applicator, tube)
        } else {
            // Puffy cloud words above the sky, bubbles before the chorus, misted glass on the bridge.
            val base = when { line.text.length <= 18 -> 46; line.text.length <= 32 -> 38; line.text.length <= 50 -> 31; else -> 26 }
            val bridge = phase == CloudPhase.Bridge
            val bubble = phase == CloudPhase.Pre1 || phase == CloudPhase.Pre2
            FlowRow(Modifier.align(if (bridge) Alignment.Center else BiasAlignment(0f, .4f)).fillMaxWidth()
                .padding(horizontal = (width * .07f).dp), horizontalArrangement = Arrangement.Center) {
                words.forEachIndexed { index, word ->
                    val (start, length) = timing[index]
                    val written = if (effects) ((now - start) / length).coerceIn(0f, 1f) else 1f
                    val size = if (word.value.length > 7) base * 7 / word.value.length.coerceAtMost(15) else base
                    val style = TextStyle(fontFamily = MaterialTheme.typography.titleLarge.fontFamily,
                        fontWeight = FontWeight.Black, fontSize = size.sp, lineHeight = (size * 1.5f).sp, textAlign = TextAlign.Center)
                    Box(Modifier.padding(horizontal = 4.dp, vertical = 2.dp).graphicsLayer {
                        alpha = if (written > 0f) 1f else .35f
                        val pop = 1f + sin((written * 2f).coerceAtMost(1f) * PI.toFloat()) * .2f
                        scaleX = pop
                        scaleY = pop
                        translationY = sin(time * 2f + index) * 6f
                    }.then(if (bubble) Modifier.background(Color.White.copy(alpha = .55f), RoundedCornerShape(50)).padding(horizontal = 10.dp) else Modifier)) {
                        val shown = word.value.uppercase()
                        val edge = if (phase == CloudPhase.Chorus2) Color(0xFFC98A1E) else Ink
                        Text(shown, style = style.copy(color = edge, drawStyle = Stroke(14f, join = StrokeJoin.Round)))
                        Text(shown, style = style.copy(color = if (bridge) Color(0xFFF1ECF6) else Color.White))
                    }
                }
            }
        }
    }
}

/** Cursive gloss traced stroke by stroke under the tip of the applicator, standing in relief on the page. */
@Composable
private fun GlossTracing(font: GlossFont, text: String, done: FloatArray, coming: Int, hop: Float, out: Float, glint: Float,
                         arrived: Float, time: Float, book: ImageBitmap, applicator: ImageBitmap, tube: ImageBitmap, tools: Boolean = true) {
    val layouts = remember(text) { HashMap<Float, GlossLayout>() }
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val bookWidth = w * .96f
        val bookHeight = bookWidth * book.height / book.width
        // Same placement as the diary picture, including its floating movement.
        val top = h * .22f - (1f - arrived) * h + sin(time * 1.3f) * h * .006f
        val ruled = bookWidth * 48.35f / 994f
        val page = layouts.getOrPut(w) { font.layout(text, bookWidth * .66f, ruled, 22) }
        val origin = Offset(w * .02f + bookWidth * .53f, top + bookHeight * 139f / 1301f)
        val thick = page.unit * 2.2f

        // What is already on the page, and where the pen stands.
        val drop = android.graphics.Path()
        val dots = mutableListOf<Offset>()
        var pen = page.words.firstOrNull()?.strokes?.firstOrNull()?.let { Offset(it.points[0], it.points[1]) } ?: Offset.Zero
        page.words.forEachIndexed { index, word ->
            var left = word.length * done.getOrElse(index) { 0f }
            for (stroke in word.strokes) {
                if (left <= 0f) break
                val points = traced(stroke, left)
                left -= stroke.length
                drop.moveTo(points[0], points[1])
                for (i in 0 until points.size / 2) {
                    drop.lineTo(points[i * 2], points[i * 2 + 1])
                    if (i % 4 == 1) dots += Offset(points[i * 2], points[i * 2 + 1])
                }
                pen = Offset(points[points.size - 2], points[points.size - 1])
            }
        }
        var lift = 0f
        page.words.getOrNull(coming)?.strokes?.firstOrNull()?.let {
            if (hop > 0f) {
                pen += (Offset(it.points[0], it.points[1]) - pen) * hop
                lift = sin(hop * PI.toFloat()) * ruled * .8f
            }
        }

        drawIntoCanvas { holder ->
            val canvas = holder.nativeCanvas
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeCap = android.graphics.Paint.Cap.ROUND
                strokeJoin = android.graphics.Paint.Join.ROUND
            }
            fun layer(color: Long, width: Float, dx: Float = 0f, dy: Float = 0f) {
                paint.color = color.toInt()
                paint.strokeWidth = thick * width
                canvas.save()
                canvas.translate(origin.x + thick * dx, origin.y + thick * dy)
                canvas.drawPath(drop, paint)
                canvas.restore()
            }
            // Shadow, dark edge, pink body, light inside, then the wet reflection.
            layer(0x22781E3C, 1.35f, .28f, .5f)
            layer(0x44781E3C, 1f, .22f, .4f)
            layer(0xFF9E0048, 1f)
            layer(0xFFF02680, .78f, -.03f, -.05f)
            layer(0xFFFF5AA6, .46f, -.08f, -.12f)
            paint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(thick * 2.2f, thick * .7f, thick * .4f, thick * 1.1f), 0f)
            layer(0xD9FFF0F8, .15f, -.17f, -.22f)
            paint.pathEffect = null
            if (glint in 0f..1f) {
                val x = -bookWidth * .5f + bookWidth * glint
                paint.shader = android.graphics.LinearGradient(x - thick * 4, 0f, x + thick * 4, thick * 3,
                    intArrayOf(0x00FFFFFF, 0xCCFFFFFF.toInt(), 0x00FFFFFF), null, android.graphics.Shader.TileMode.CLAMP)
                layer(0xFFFFFFFF, .8f)
                paint.shader = null
            }
            paint.style = android.graphics.Paint.Style.FILL
            val random = Random(5)
            dots.forEachIndexed { i, dot ->
                val twinkle = abs(sin(time * 4f + i * 1.7f))
                paint.color = android.graphics.Color.argb((60 + 190 * twinkle * twinkle).toInt(), 255, 220, 240)
                canvas.drawCircle(origin.x + dot.x + (random.nextFloat() - .5f) * thick * .5f,
                    origin.y + dot.y + (random.nextFloat() - .5f) * thick * .5f, thick * .06f, paint)
            }
            // The fresh bead under the tip.
            if (out >= 1f && lift == 0f && dots.isNotEmpty()) {
                paint.color = 0xFFF02680.toInt()
                canvas.drawCircle(origin.x + pen.x, origin.y + pen.y, thick * .66f, paint)
                paint.color = 0xE6FFF0F8.toInt()
                canvas.drawCircle(origin.x + pen.x - thick * .2f, origin.y + pen.y - thick * .22f, thick * .16f, paint)
            }
        }
        if (tools) applicatorAndTube(origin + pen - Offset(0f, lift), out, top, bookHeight, applicator, tube)
    }
}

/** The tube stays open in the corner; at rest the applicator closes it again. */
private fun DrawScope.applicatorAndTube(writing: Offset, out: Float, top: Float, bookHeight: Float,
                                        applicator: ImageBitmap, tube: ImageBitmap) {
    val w = size.width
    val tubeHeight = size.height * .16f
    val tubeWidth = tubeHeight * tube.width / tube.height
    val neck = Offset(w * .84f, top + bookHeight * .99f - tubeHeight)
    val length = tubeHeight * 1.4f
    val penWidth = length * applicator.width / applicator.height
    val rest = neck + Offset(0f, length * .64f)
    // Lift clear of the tube first, then travel to the page.
    val lifted = Offset(rest.x, neck.y - length * .05f)
    val tip = if (out < .3f) rest + (lifted - rest) * (out / .3f) else lifted + (writing - lifted) * ((out - .3f) / .7f)
    fun applicatorAt() = rotate(38f * ((out - .3f) / .7f).coerceIn(0f, 1f), tip) {
        picture(applicator, tip.x - penWidth / 2, tip.y - length * .98f, penWidth)
    }
    if (out < .3f) applicatorAt()
    picture(tube, neck.x - tubeWidth / 2, neck.y, tubeWidth, if (out < .15f) .88f else 1f)
    if (out >= .3f) applicatorAt()
}

/** Fallback for letters the gloss script cannot trace: the handwriting font, uncovered from the left. */
@Composable
private fun GlossWriting(text: String, written: Float, out: Float, arrived: Float, time: Float, hand: android.graphics.Typeface,
                         book: ImageBitmap, applicator: ImageBitmap, tube: ImageBitmap) {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val bookWidth = w * .96f
        val bookHeight = bookWidth * book.height / book.width
        // Same placement as the diary picture, including its floating movement.
        val top = h * .22f - (1f - arrived) * h + sin(time * 1.3f) * h * .006f
        val left = w * .02f + bookWidth * .185f
        val right = w * .02f + bookWidth * .875f
        val ruled = bookWidth * 48.35f / 994f
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = hand }
        var every = 3
        var rows: List<IntRange> = emptyList()
        while (true) {
            paint.textSize = ruled * every * .68f
            val result = mutableListOf<IntRange>()
            var from = 0
            var end = 0
            Regex("\\S+").findAll(text).forEach {
                if (end > from && paint.measureText(text, from, it.range.last + 1) > right - left) {
                    result += from until end
                    from = it.range.first
                }
                end = it.range.last + 1
            }
            result += from until end
            rows = result
            if (every <= 2 || rows.size <= 5) break
            every = 2
        }
        // Rows sit on the printed lines, centred on the page.
        val first = ((21 - (rows.size - 1) * every) / 2).coerceAtLeast(1)
        var pen = Offset(left, top + bookHeight * (139f + 48.35f * first) / 1301f)
        drawIntoCanvas { holder ->
            val canvas = holder.nativeCanvas
            rows.forEachIndexed { row, range ->
                val base = top + bookHeight * (139f + 48.35f * (first + row * every)) / 1301f
                val count = (written - range.first).coerceIn(0f, (range.last + 1 - range.first).toFloat())
                if (count <= 0f) return@forEachIndexed
                val whole = count.toInt()
                var shown = paint.measureText(text, range.first, range.first + whole)
                if (range.first + whole <= range.last) shown += paint.measureText(text, range.first + whole, range.first + whole + 1) * (count - whole)
                pen = Offset(left + shown, base - paint.textSize * .25f)
                val word = text.substring(range.first, range.last + 1)
                canvas.save()
                canvas.clipRect(left - paint.textSize, base - paint.textSize * 1.3f, left + shown, base + paint.textSize * .6f)
                // Raised drop: shadow, wet white rim, then the pink body.
                paint.shader = null
                paint.color = 0xFFB0004E.toInt()
                canvas.drawText(word, left + 3f, base + 5f, paint)
                paint.color = 0xFFFFD9EA.toInt()
                canvas.drawText(word, left - 2f, base - 3f, paint)
                paint.shader = android.graphics.LinearGradient(0f, base - paint.textSize, 0f, base + paint.textSize * .2f,
                    intArrayOf(0xFFFF5FA8.toInt(), 0xFFE2106C.toInt(), 0xFFFF3D92.toInt()), null, android.graphics.Shader.TileMode.CLAMP)
                canvas.drawText(word, left, base, paint)
                // Glitter trapped inside the letters.
                val letters = android.graphics.Path()
                paint.getTextPath(word, 0, word.length, left, base, letters)
                canvas.clipPath(letters)
                paint.shader = null
                val random = Random(row + 4)
                repeat(word.length * 7) {
                    paint.color = 0xFFFFFFFF.toInt()
                    paint.alpha = (90 + 160 * abs(sin(time * 4f + it))).toInt().coerceAtMost(255)
                    canvas.drawCircle(left + random.nextFloat() * shown, base - random.nextFloat() * paint.textSize * .9f, 2.2f, paint)
                }
                paint.alpha = 255
                canvas.restore()
            }
        }
        val writing = pen + Offset(0f, if (out >= 1f) sin(time * 15f) * ruled * .45f else 0f)
        applicatorAndTube(writing, out, top, bookHeight, applicator, tube)
    }
}
