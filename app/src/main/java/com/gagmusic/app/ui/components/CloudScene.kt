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

private fun DrawScope.picture(image: ImageBitmap, x: Float, y: Float, width: Float, alpha: Float = 1f) {
    drawImage(image, dstOffset = IntOffset(x.toInt(), y.toInt()),
        dstSize = IntSize(width.toInt(), (width * image.height / image.width).toInt()), alpha = alpha.coerceIn(0f, 1f))
}

/** Cloud Nine: verses are written in a fluffy diary, the chorus happens above the clouds. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun CloudScene(title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val book = ImageBitmap.imageResource(R.drawable.cloud_book)
    val puff = ImageBitmap.imageResource(R.drawable.cloud_puff)
    val heart = ImageBitmap.imageResource(R.drawable.cloud_heart)
    val butterfly = ImageBitmap.imageResource(R.drawable.cloud_butterfly)
    val applicator = ImageBitmap.imageResource(R.drawable.cloud_applicator)
    val tube = ImageBitmap.imageResource(R.drawable.cloud_tube)
    val context = LocalContext.current
    val hand = remember { android.graphics.Typeface.createFromAsset(context.assets, "scene-fonts/pacifico.ttf") }
    val script = remember { GlossFont.parse(context.assets.open("scene-fonts/gloss-script.txt").bufferedReader().use { it.readLines() }) }
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val line = lines.getOrNull(active)
    val chorus = isChorus(lines, active)
    var first = active
    while (first > 0 && isChorus(lines, first - 1) == chorus) first--
    val section = if (effects) ((now - (lines.getOrNull(first)?.timeMs ?: 0L)) / 900f).coerceIn(0f, 1f) else 1f
    val turn = if (effects && line != null) ((now - line.timeMs) / 350f).coerceIn(0f, 1f) else 1f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    val width = LocalConfiguration.current.screenWidthDp
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val eased = 1f - (1f - section).pow(3)
            val sky = if (chorus) eased else 1f - eased
            drawRect(Brush.verticalGradient(listOf(Color(0xD9CDBBF7), Color(0xD9FFB3D3), Color(0xE6FFE1EE))))
            val drift = sin(time * .35f) * w * .05f
            picture(puff, -w * .5f + drift, h * .08f, w * 1.1f, .75f)
            picture(puff, w * .4f - drift, h * .02f, w * .9f, .6f)
            // In the verses the diary floats down; for the chorus it takes off.
            val bookWidth = w * .96f
            val lift = if (chorus) eased * h * 1.1f else (1f - eased) * h
            val top = h * .22f - lift + sin(time * 1.3f) * h * .006f
            picture(book, w * .02f, top, bookWidth)
            if (!chorus && turn < 1f) {
                val page = bookWidth * .74f * (1f - turn)
                val tall = bookWidth * book.height / book.width * .9f
                drawRect(Color(0xFFFBF0DA), Offset(w * .02f + bookWidth * .13f, top + tall * .06f), Size(page, tall))
                drawRect(Color(0x33000000), Offset(w * .02f + bookWidth * .13f + page, top + tall * .06f), Size(w * .02f, tall))
            }
            // Cloud floor, rising higher in the chorus.
            picture(puff, -w * .25f - drift, h * (.86f - .14f * sky), w * 1.5f)
            picture(puff, -w * .1f + drift * 1.5f, h * (.93f - .1f * sky), w * 1.35f)
            if (chorus) {
                val random = Random(8)
                repeat(9) {
                    val s = w * (.09f + random.nextFloat() * .13f) * (1f + energy * .25f)
                    val y = h * 1.1f - ((random.nextFloat() + time * (.05f + random.nextFloat() * .07f)) % 1f) * h * 1.2f
                    val x = (if (it % 2 == 0) -s * .4f else w - s * .6f) + random.nextFloat() * w * .06f * (if (it % 2 == 0) 1 else -1) + sin(time + it) * w * .03f
                    rotate(sin(time * 1.6f + it) * 14f, Offset(x + s / 2, y + s / 2)) { picture(heart, x, y, s, eased) }
                }
                repeat(5) {
                    val s = w * (.15f + .025f * it)
                    val cx = (if (it % 2 == 0) w * .12f else w * .88f) + cos(time * (.5f + it * .09f) + it * 1.3f) * w * .09f
                    val cy = h * (if (it < 3) .17f + .05f * it else .73f + .05f * (it - 3)) + sin(time * 1.4f + it) * h * .02f
                    // Both wings fold toward the body.
                    val beat = .35f + .65f * abs(cos(time * (6f + it) + it))
                    rotate(sin(time + it) * 18f, Offset(cx, cy)) {
                        scale(beat, 1f, Offset(cx, cy)) { picture(butterfly, cx - s / 2, cy - s / 3, s, eased) }
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp)
            .background(Color.White.copy(alpha = .85f), RoundedCornerShape(50)).padding(horizontal = 22.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Ink, maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Ink, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        val following = lines.getOrNull(active + 1)
        // A heart swells and bursts only when the song passes from verse to chorus or back.
        val swelling = if (effects && following != null && isChorus(lines, active + 1) != chorus) (1f - (following.timeMs - now) / 450f).coerceIn(0f, 1f) else 0f
        val burst = if (effects && line != null && active > 0 && first == active) ((now - line.timeMs) / 550f).coerceIn(0f, 1f) else 1f
        if (line == null || line.text.isBlank()) { HeartBurst(heart, swelling, 1f); return@Box }
        val words = Regex("\\S+").findAll(line.text).toList()
        val next = lines.getOrNull(active + 1)?.timeMs ?: line.endMs ?: (line.timeMs + 4000L)
        val span = ((next - line.timeMs) * .7f).coerceIn(300f, 4000f)
        val base = when { line.text.length <= 18 -> 50; line.text.length <= 32 -> 40; line.text.length <= 50 -> 33; else -> 27 }
        val timing = words.map { word ->
            val real = line.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
            val start = (real?.startMs ?: (line.timeMs + (span * word.range.first / line.text.length).toLong()))
                .coerceIn(line.timeMs, line.timeMs + span.toLong())
            start to (span * (word.value.length + 1) / line.text.length).coerceAtLeast(120f)
        }
        if (!chorus && script.supports(line.text)) {
            // Each word is traced in the time it is sung, and is finished before the next one starts.
            val traced = FloatArray(words.size) { i ->
                val (start, length) = timing[i]
                val room = timing.getOrNull(i + 1)?.let { (it.first - start).toFloat() } ?: length
                if (effects) ((now - start) / minOf(length, room).coerceAtLeast(1f)).coerceIn(0f, 1f) else 1f
            }
            val doneAt = timing.lastOrNull()?.let { it.first + it.second.toLong() } ?: line.timeMs
            val out = if (!effects) 0f else ((now - line.timeMs) / 220f).coerceIn(0f, 1f) * (1f - ((now - doneAt) / 320f).coerceIn(0f, 1f))
            // The applicator lifts and travels to the next word just before it is sung.
            val coming = timing.indexOfFirst { it.first > now }
            val hop = if (!effects || coming < 1) 0f else (1f - (timing[coming].first - now) / 160f).coerceIn(0f, 1f)
            val glint = if (effects) (now - doneAt) / 700f else -1f
            GlossTracing(script, line.text, traced, coming, hop, out, glint, 1f - (1f - section).pow(3), time, book, applicator, tube)
        } else if (!chorus) {
            // Characters written so far, following the voice word by word.
            var written = 0f
            words.forEachIndexed { i, word ->
                val t = if (effects) ((now - timing[i].first) / timing[i].second).coerceIn(0f, 1f) else 1f
                if (t > 0f) written = word.range.first + t * word.value.length
            }
            val last = timing.lastOrNull()
            val doneAt = if (last == null) line.timeMs else last.first + last.second.toLong()
            val out = if (!effects) 0f else ((now - line.timeMs) / 220f).coerceIn(0f, 1f) * (1f - ((now - doneAt) / 320f).coerceIn(0f, 1f))
            GlossWriting(line.text, written, out, 1f - (1f - section).pow(3), time, hand, book, applicator, tube)
        } else FlowRow(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = (width * .09f).dp).graphicsLayer {
            // The words spring out of the burst heart.
            val spring = burst + sin(burst * PI.toFloat()) * .18f
            scaleX = spring
            scaleY = spring
        }, horizontalArrangement = Arrangement.Center) {
            words.forEachIndexed { index, word ->
                val (start, length) = timing[index]
                val written = if (effects) ((now - start) / length).coerceIn(0f, 1f) else 1f
                val size = if (word.value.length > 7) base * 7 / word.value.length.coerceAtMost(15) else base
                val style = TextStyle(fontFamily = MaterialTheme.typography.titleLarge.fontFamily,
                    fontWeight = FontWeight.Black, fontSize = size.sp, lineHeight = (size * 1.5f).sp, textAlign = TextAlign.Center)
                    val shown = word.value.uppercase()
                    Box(Modifier.padding(horizontal = 5.dp).graphicsLayer {
                        alpha = if (written > 0f) 1f else .35f
                        val pop = 1f + sin((written * 2f).coerceAtMost(1f) * PI.toFloat()) * .25f + energy * .06f
                        scaleX = pop
                        scaleY = pop
                        translationY = sin(time * 2f + index) * 6f
                    }) {
                        Text(shown, style = style.copy(color = Ink, drawStyle = Stroke(14f, join = StrokeJoin.Round)))
                        Text(shown, style = style.copy(color = Color.White))
                    }
            }
        }
        HeartBurst(heart, swelling, burst)
    }
}

@Composable
private fun HeartBurst(heart: ImageBitmap, swelling: Float, burst: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val centre = Offset(size.width / 2, size.height / 2)
        fun at(p: Offset, s: Float, alpha: Float) = picture(heart, p.x - s / 2, p.y - s / 2, s, alpha)
        if (burst < 1f) {
            at(centre, size.width * (.6f + burst * .8f), (1f - burst * 3f).coerceAtLeast(0f))
            repeat(16) {
                val angle = it * 2f * PI.toFloat() / 16f + it % 3 * .2f
                val far = size.width * (.12f + burst * (.55f + (it % 4) * .09f))
                rotate(angle * 57f + 90f * burst, centre + Offset(cos(angle), sin(angle)) * far) {
                    at(centre + Offset(cos(angle), sin(angle)) * far, size.width * (.05f + (it % 3) * .025f), 1f - burst * burst)
                }
            }
        }
        if (swelling > 0f) at(centre, size.width * (.12f + .5f * swelling * swelling) * (1f + .05f * sin(swelling * 30f)), .95f)
    }
}

/** Cursive gloss traced stroke by stroke under the tip of the applicator, standing in relief on the page. */
@Composable
private fun GlossTracing(font: GlossFont, text: String, done: FloatArray, coming: Int, hop: Float, out: Float, glint: Float,
                         arrived: Float, time: Float, book: ImageBitmap, applicator: ImageBitmap, tube: ImageBitmap) {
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
        applicatorAndTube(origin + pen - Offset(0f, lift), out, top, bookHeight, applicator, tube)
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
