package com.gagmusic.app.ui.components

import android.graphics.*
import android.graphics.Canvas as Board
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.gagmusic.app.R
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*
import androidx.compose.ui.graphics.Color as Tone

private const val CROSS_MS = 900L
private const val COVER_SIDE = 512

/** Horizon of the palms picture, as a fraction of its height. */
private const val PALMS_HORIZON = .599f
/** How high the giant sun stands above that horizon, in radii. */
private const val FINALE_RISE = .5f
private const val WASH_MS = 700f
private const val PATH_STROKES = 26
/** The embroidery stays between the hems of the towel: fractions of the terrace picture and of the screen. */
private const val TOWEL_TOP = .695f
private const val TOWEL_BOTTOM = .89f
private const val TOWEL_WIDTH = .76f

private class SolaraFaces(val bold: Typeface, val script: Typeface)

/** Solara, « Un seul jour d'été » : the cover is the sun, and the sun writes the lyrics. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun SolaraScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long,
                         duration: Long, onReveal: () -> Unit) {
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val context = LocalContext.current
    val images by produceState<SolaraImages?>(null) { value = withContext(Dispatchers.Default) { solaraImages(context.resources) } }
    val sun = solaraCover(artwork)
    val faces = remember {
        SolaraFaces(ResourcesCompat.getFont(context, R.font.righteous) ?: Typeface.DEFAULT_BOLD,
            ResourcesCompat.getFont(context, R.font.pacifico) ?: Typeface.DEFAULT)
    }
    val plan = remember(lines, title) { solaraPlan(lines, title) }
    var drag by remember(artwork) { mutableStateOf(Offset.Zero) }
    val part = plan[plan.indexOfLast { now >= it.from }.coerceAtLeast(0)]
    val free = part.kind == SolaraKind.SILENCE || part.kind == SolaraKind.INTRO
    // The finger moves the sun, never the song; the sun goes home when the singing returns.
    LaunchedEffect(free) { if (!free) drag = Offset.Zero }
    val touch = if (!free) Modifier else Modifier.pointerInput(Unit) {
        detectDragGestures { change, amount -> change.consume(); drag += amount }
    }
    Box(Modifier.fillMaxSize().background(Tone(0xFF1A0A00)).testTag("immersive_lyrics").clickable(onClick = onReveal).then(touch)) {
        Canvas(Modifier.fillMaxSize()) {
            val energy = if (effects) AudioTap.energy else 0f
            val art = images ?: return@Canvas
            val cover = sun ?: return@Canvas
            drawIntoCanvas { drawing ->
                val stage = SolaraStage(drawing.nativeCanvas, art, cover, faces, plan, lines, duration, effects, energy,
                    PointF(drag.x, drag.y))
                stage.play(active, now)
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 16.dp, end = 16.dp)
            .background(Tone(0xD91A0A00), RoundedCornerShape(50)).padding(horizontal = 22.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Tone(0xFFFFF3E0), maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Tone(0xFFFFD700), maxLines = 1)
        }
    }
}

@Composable
private fun solaraCover(artwork: String): SolaraSun? {
    val context = LocalContext.current
    val sun by produceState<SolaraSun?>(null, artwork) {
        val request = ImageRequest.Builder(context).data(artwork).size(COVER_SIDE).allowHardware(false).build()
        val drawable = if (artwork.isEmpty()) null else (context.imageLoader.execute(request) as? SuccessResult)?.drawable
        value = withContext(Dispatchers.Default) { solaraSun((drawable as? BitmapDrawable)?.bitmap) }
    }
    return sun
}

/** Everything drawn on one frame. [u] is one 360th of the screen width. */
private class SolaraStage(
    val canvas: Board, val art: SolaraImages, val sun: SolaraSun, val faces: SolaraFaces,
    val plan: List<SolaraPart>, val lines: List<LyricLine>, val duration: Long, val effects: Boolean,
    val energy: Float, val drag: PointF,
) {
    val w = canvas.width.toFloat()
    val h = canvas.height.toFloat()
    val u = w / 360f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val cover = max(w / 810f, h / 1440f)

    private fun reset(alpha: Float = 1f): Paint = paint.apply {
        shader = null; xfermode = null; style = Paint.Style.FILL; clearShadowLayer(); textAlign = Paint.Align.LEFT
        color = Color.WHITE; this.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
    }

    /** Screen height of a point given as a fraction of a background picture. */
    private fun level(fraction: Float) = (h - 1440f * cover) / 2f + 1440f * cover * fraction

    private fun back(image: Bitmap, alpha: Float = 1f) {
        val left = (w - 810f * cover) / 2f
        canvas.drawBitmap(image, null, RectF(left, level(0f), left + 810f * cover, level(1f)), reset(alpha))
    }

    private fun lengthOf(part: SolaraPart): Long {
        val end = if (part.to != Long.MAX_VALUE) part.to else max(duration, part.from + 12_000L)
        return (end - part.from).coerceAtLeast(1L)
    }

    private fun progress(part: SolaraPart, now: Long) =
        if (effects) ((now - part.from).toFloat() / lengthOf(part)).coerceIn(0f, 1f) else .5f

    /** The sun's journey across the day. */
    private fun home(part: SolaraPart, p: Float): PointF = when (part.kind) {
        SolaraKind.INTRO -> PointF(w / 2, level(.62f) - venomEase(p * 1.25f) * h * .25f)
        SolaraKind.VERSE1 -> PointF(w * (.22f + .2f * p), h * .2f)
        SolaraKind.PRE1 -> PointF(w * (.75f - .25f * p), h * .18f)
        SolaraKind.CHORUS1 -> PointF(w / 2, h * (.24f - .04f * p))
        SolaraKind.VERSE2 -> PointF(w * (.5f + .25f * p), h * .21f)
        SolaraKind.PRE2 -> PointF(w * (.75f - .25f * p), h * .22f)
        SolaraKind.CHORUS2 -> PointF(w / 2, h * (.28f + .06f * p))
        SolaraKind.BRIDGE -> PointF(w / 2, h * .3f)
        SolaraKind.VERSE3 -> PointF(w * (.3f + .2f * p), h * .24f)
        SolaraKind.CHORUS3 -> PointF(w / 2, level(PALMS_HORIZON) - radius(part.kind) * FINALE_RISE)
        SolaraKind.SILENCE -> PointF(w * (.5f + .18f * sin(p * 2f * PI.toFloat())), h * .34f)
        SolaraKind.OUTRO -> PointF(w / 2, h * .36f + venomEase(p) * (level(.5625f) - h * .36f + w * .25f))
    }

    private fun radius(kind: SolaraKind) = w * when (kind) {
        SolaraKind.CHORUS3 -> .43f
        SolaraKind.INTRO, SolaraKind.SILENCE, SolaraKind.OUTRO, SolaraKind.BRIDGE -> .24f
        SolaraKind.CHORUS1, SolaraKind.CHORUS2 -> .22f
        else -> .15f
    }

    private fun spot(index: Int, now: Long): PointF {
        val part = plan[index]
        val target = home(part, progress(part, now))
        if (!effects || index == 0) return PointF(target.x + drag.x, target.y + drag.y)
        val before = home(plan[index - 1], 1f)
        val t = venomEase((now - part.from) / CROSS_MS.toFloat())
        return PointF(before.x + (target.x - before.x) * t + drag.x, before.y + (target.y - before.y) * t + drag.y)
    }

    private fun drawSun(at: PointF, r: Float, now: Long, alpha: Float = 1f) {
        val beat = if (effects) 1f + .06f * energy + .012f * sin(now / 600f) else 1f
        val size = r * beat
        reset().shader = RadialGradient(at.x, at.y, size * 2.1f, intArrayOf(0xB0FFD070.toInt(), 0x40FF8A30, 0),
            floatArrayOf(.3f, .6f, 1f), Shader.TileMode.CLAMP)
        paint.alpha = (alpha * 255).toInt()
        canvas.drawCircle(at.x, at.y, size * 2.1f, paint)
        canvas.drawBitmap(sun.disc, null, RectF(at.x - size, at.y - size, at.x + size, at.y + size), reset(alpha))
    }

    fun play(active: Int, now: Long) {
        val index = plan.indexOfLast { now >= it.from }.coerceAtLeast(0)
        val part = plan[index]
        val t = (now - part.from) / CROSS_MS.toFloat()
        if (!effects || index == 0 || t >= 1f) return scene(index, active, now)
        val then = part.from - 1L
        val spoken = lines.indexOfLast { it.timeMs <= then }
        solaraCross(canvas, solaraPassage(plan[index - 1].kind, part.kind), t.coerceAtLeast(0f), spot(index, now), art.wave,
            { scene(index - 1, spoken, then) }, { scene(index, active, now) })
    }

    private fun scene(index: Int, active: Int, now: Long) {
        val part = plan[index]
        val at = spot(index, now)
        when (part.kind) {
            SolaraKind.INTRO -> seaside(at, part.kind, now)
            SolaraKind.OUTRO -> outro(at, part, now)
            SolaraKind.VERSE1, SolaraKind.PRE1 -> ground(art.sand, at, part.kind, now)
            SolaraKind.VERSE2, SolaraKind.PRE2, SolaraKind.VERSE3 -> ground(art.terrace, at, part.kind, now)
            SolaraKind.CHORUS1 -> { back(art.noon); drawSun(at, radius(part.kind), now) }
            SolaraKind.CHORUS2 -> { back(art.palms); drawSun(at, radius(part.kind), now) }
            SolaraKind.CHORUS3 -> finale(at, now)
            SolaraKind.BRIDGE -> eclipse(at, progress(part, now), now)
            SolaraKind.SILENCE -> silence(at, part, now)
        }
        val line = lines.getOrNull(active)
        if (line != null && active in part.lines) write(part, line, active, now, at)
    }

    private fun ground(image: Bitmap, at: PointF, kind: SolaraKind, now: Long) {
        back(image)
        drawSun(at, radius(kind), now)
    }

    /** Dawn and dusk: the sun only exists above the sea, its reflection below. */
    private fun seaside(at: PointF, kind: SolaraKind, now: Long) {
        back(art.dusk)
        val horizon = level(.5625f)
        val r = radius(kind)
        canvas.save(); canvas.clipRect(0f, 0f, w, horizon); drawSun(at, r, now); canvas.restore()
        val high = (horizon - at.y).coerceAtLeast(-r)
        val strip = r / 7f
        repeat(14) { i ->
            val top = horizon + i * strip
            val shift = if (effects) sin(now / 260f + i) * (2f + i) * u else 0f
            canvas.save()
            canvas.clipRect(0f, top, w, top + strip * .65f)
            val mirrored = horizon + high * .7f
            canvas.drawBitmap(sun.disc, null, RectF(at.x - r + shift, mirrored - r, at.x + r + shift, mirrored + r), reset(.42f - i * .025f))
            canvas.restore()
        }
    }

    private fun outro(at: PointF, part: SolaraPart, now: Long) {
        seaside(at, part.kind, now)
        // The green ray, just as the sun goes under.
        val p = progress(part, now)
        val flash = if (effects) (1f - abs(p - .88f) / .07f).coerceIn(0f, 1f) else 0f
        if (flash <= 0f) return
        val y = level(.5625f)
        reset(flash).shader = RadialGradient(w / 2, y, w * .5f, 0xFF60FF90.toInt(), 0x0060FF90, Shader.TileMode.CLAMP)
        canvas.drawOval(w * .05f, y - 24f * u, w * .95f, y + 6f * u, paint)
    }

    private fun eclipse(at: PointF, p: Float, now: Long) {
        canvas.drawColor(0xFF07030A.toInt())
        val r = radius(SolaraKind.BRIDGE)
        val swell = r * (1.75f + .25f * energy)
        reset().shader = RadialGradient(at.x, at.y, swell, intArrayOf(0, 0xFFFFF0C0.toInt(), 0x60FF8020, 0),
            floatArrayOf(.52f, .58f, .75f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(at.x, at.y, swell, paint)
        drawSun(at, r, now, .9f)
        // The moon covers the cover, then lets a crescent of it come back.
        val moon = abs(p - .5f) * 2f
        reset().color = 0xFF07030A.toInt()
        canvas.drawCircle(at.x + r * 1.1f * moon * moon, at.y - r * .35f * moon * moon, r * .93f, paint)
    }

    /** The giant sun rests on the horizon: its foot melts into the sea and lays a golden path. */
    private fun finale(at: PointF, now: Long) {
        back(art.palms)
        val r = radius(SolaraKind.CHORUS3)
        val horizon = level(PALMS_HORIZON)
        val layer = canvas.saveLayer(0f, 0f, w, h, null)
        drawSun(at, r, now)
        reset().shader = LinearGradient(0f, horizon - r * .3f, 0f, horizon + r * .12f,
            Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        canvas.drawRect(0f, 0f, w, h, paint)
        canvas.restoreToCount(layer)
        goldenPath(horizon, r, now)
    }

    /** Broken strokes of light on the water, widening towards the viewer. */
    private fun goldenPath(horizon: Float, r: Float, now: Long) {
        val step = (h - horizon) / PATH_STROKES
        repeat(PATH_STROKES) { i ->
            val near = i / PATH_STROKES.toFloat()
            val half = r * (.7f + .5f * near) * (.75f + .25f * sin(i * 2.3f))
            val sway = if (effects) sin(now / 300f + i * 1.3f) * (3f + 9f * near) * u else 0f
            reset(.55f - .45f * near).color = 0xFFFFC85A.toInt()
            paint.alpha = ((.55f - .45f * near) * 255).toInt()
            val top = horizon + i * step
            canvas.drawOval(w / 2 - half + sway, top, w / 2 + half + sway, top + (1.5f + 2.5f * near) * u, paint)
        }
    }

    /** Heat trembles; in a loud solo, glitter redraws the cover. */
    private fun silence(at: PointF, part: SolaraPart, now: Long) {
        back(art.noon)
        val r = radius(part.kind)
        val solo = if (effects) ((energy - .12f) / .1f).coerceIn(0f, 1f) else 0f
        drawSun(at, r, now, 1f - solo * .7f)
        if (effects) repeat(18) { i ->
            val y = level(.578f) + i * 7f * u
            reset(.18f - i * .008f)
            canvas.drawRect(w * .1f + sin(now / 210f + i * 1.7f) * 24f * u, y, w * .9f + sin(now / 260f + i) * 24f * u, y + 2f * u, paint)
        }
        if (solo <= 0f) return
        val drawn = (progress(part, now) * 2.5f).coerceAtMost(1f)
        val big = r * 1.7f
        sun.grains.take((sun.grains.size * drawn).toInt()).forEachIndexed { i, grain ->
            reset(solo * (.65f + .35f * sin(now / 120f + i))).color = grain.color
            paint.alpha = (solo * 235).toInt()
            canvas.drawCircle(at.x + grain.x * big, at.y + grain.y * big, (2.4f + sin(now / 150f + i * 2.1f)) * u, paint)
        }
    }

    private fun words(line: LyricLine, index: Int, now: Long, box: SolaraBox): List<SolaraWord> {
        val until = lines.getOrNull(index + 1)?.timeMs ?: line.endMs ?: (line.timeMs + 4_000L)
        reset().typeface = box.face
        val left = (w - box.width) / 2f
        return solaraLayout(line, now, until, effects, paint, box)
            .map { SolaraWord(it.text, it.x + left, it.y, it.size, it.width, it.born) }
    }

    private fun boxFor(kind: SolaraKind): SolaraBox {
        if (kind == SolaraKind.VERSE3) {
            val top = level(TOWEL_TOP)
            val tall = min(level(TOWEL_BOTTOM), h) - top
            return SolaraBox(faces.bold, w * TOWEL_WIDTH, top + tall / 2, 44f * u, tall)
        }
        val centre = h * when (kind) {
            SolaraKind.CHORUS2, SolaraKind.CHORUS3 -> .72f
            SolaraKind.VERSE1, SolaraKind.PRE1, SolaraKind.VERSE2, SolaraKind.PRE2 -> .52f
            else -> .66f
        }
        val script = kind == SolaraKind.CHORUS2
        return SolaraBox(if (script) faces.script else faces.bold, w * .9f, centre, (if (script) 44f else 48f) * u)
    }

    private fun write(part: SolaraPart, line: LyricLine, active: Int, now: Long, at: PointF) {
        val box = boxFor(part.kind)
        val words = words(line, active, now, box)
        val pen = SolaraPen(canvas, paint, now / 1000f, u)
        reset().typeface = box.face
        when (part.kind) {
            SolaraKind.VERSE1 -> pen.sand(words)
            SolaraKind.PRE1 -> { pen.burn(words); spark(words, at, false) }
            SolaraKind.CHORUS1, SolaraKind.CHORUS3, SolaraKind.OUTRO -> pen.mirage(words, effects)
            SolaraKind.VERSE2 -> { steam(part, active, now, pen); pen.water(words) }
            SolaraKind.PRE2 -> { pen.thread(words); spark(words, at, true) }
            SolaraKind.CHORUS2 -> surf(part, words, active, now, pen)
            SolaraKind.BRIDGE -> pen.corona(words)
            SolaraKind.VERSE3 -> pen.embroidery(words)
            SolaraKind.INTRO, SolaraKind.SILENCE -> Unit
        }
    }

    /** Foam lyrics: a wave sweeps the previous line away, and the new one shows behind it. */
    private fun surf(part: SolaraPart, words: List<SolaraWord>, active: Int, now: Long, pen: SolaraPen) {
        val swept = (now - lines[active].timeMs) / WASH_MS
        if (!effects || active - 1 !in part.lines || swept >= 1f) return pen.foam(words)
        val front = w * swept.coerceAtLeast(0f)
        val box = boxFor(part.kind)
        val previous = words(lines[active - 1], active - 1, now, box)
        canvas.save(); canvas.clipRect(front, 0f, w, h); pen.foam(previous); canvas.restore()
        canvas.save(); canvas.clipRect(0f, 0f, front, h); pen.foam(words); canvas.restore()
        pen.crest(front, box.centre, box.tallest * 2.5f)
    }

    /** The previous water line evaporates while the new one lands. */
    private fun steam(part: SolaraPart, active: Int, now: Long, pen: SolaraPen) {
        if (!effects || active - 1 !in part.lines) return
        val gone = (now - lines[active].timeMs) / 900f
        if (gone >= 1f) return
        val box = boxFor(part.kind)
        val above = SolaraBox(box.face, box.width, box.centre - h * .14f, box.tallest)
        pen.water(words(lines[active - 1], active - 1, now, above), gone.coerceAtLeast(0f))
    }

    /** A small burning point of light runs under the word being sung; in the second pre-chorus a gold thread holds it. */
    private fun spark(words: List<SolaraWord>, at: PointF, golden: Boolean) {
        val index = words.indexOfLast { it.born > 0f }.coerceAtLeast(0)
        val word = words.getOrNull(index) ?: return
        val (x, y) = point(word, words.getOrNull(index - 1))
        if (golden) {
            val thread = Path().apply { moveTo(at.x, at.y); quadTo((at.x + x) / 2 + 40f * u, (at.y + y) / 2, x, y) }
            reset().apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * u; color = 0xFFFFD45A.toInt(); setShadowLayer(8f * u, 0f, 0f, 0xFFFFA020.toInt()) }
            canvas.drawPath(thread, paint)
        }
        val glow = 14f * u
        reset().shader = RadialGradient(x, y, glow, intArrayOf(-1, 0xC0FFB030.toInt(), 0x00FF6A00), floatArrayOf(.2f, .5f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(x, y, glow, paint)
    }

    private fun point(word: SolaraWord, previous: SolaraWord?): Pair<Float, Float> {
        val y = word.y + word.size * .22f
        if (!effects) return word.x + word.width * .5f to y
        val x = word.x + word.width * word.born
        if (previous == null) return x to y
        val glide = venomEase(word.born)
        val fromX = previous.x + previous.width
        val fromY = previous.y + previous.size * .22f
        return fromX + (x - fromX) * glide to fromY + (y - fromY) * glide
    }
}
