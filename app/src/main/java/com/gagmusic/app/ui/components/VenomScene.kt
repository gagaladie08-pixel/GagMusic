package com.gagmusic.app.ui.components

import android.content.res.Resources
import android.graphics.*
import android.graphics.Canvas as Board
import android.graphics.drawable.BitmapDrawable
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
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
import kotlin.random.Random
import android.graphics.Color as Paints
import androidx.compose.ui.graphics.Color as Tone

private const val PINK = 0xFFFF0080.toInt()
private const val SIDE = 512

private class VenomImages(
    val dark: Bitmap, val pink: Bitmap, val frontDark: Bitmap, val frontPink: Bitmap, val tunnel: Bitmap, val veil: Bitmap,
    val scales: Bitmap, val net: Bitmap, val jawTop: Bitmap, val jawBottom: Bitmap, val veins: Bitmap, val eyes: Bitmap,
    val drop: Bitmap, val splash: Bitmap, val drips: Bitmap, val claws: Bitmap, val brush: Bitmap, val papers: List<Bitmap>,
)

private class VenomCover(val poster: Bitmap, val soft: Bitmap, val mosaic: Bitmap)

private fun decode(resources: Resources): VenomImages {
    fun bitmap(id: Int): Bitmap = BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })
        .also { it.prepareToDraw() }
    return VenomImages(
        bitmap(R.drawable.venom_wall_dark), bitmap(R.drawable.venom_wall_pink), bitmap(R.drawable.venom_front_dark),
        bitmap(R.drawable.venom_front_pink), bitmap(R.drawable.venom_tunnel), bitmap(R.drawable.venom_veil),
        bitmap(R.drawable.venom_scales), bitmap(R.drawable.venom_net), bitmap(R.drawable.venom_jaw_top),
        bitmap(R.drawable.venom_jaw_bottom), bitmap(R.drawable.venom_veins), bitmap(R.drawable.venom_eyes),
        bitmap(R.drawable.venom_drop), bitmap(R.drawable.venom_splash), bitmap(R.drawable.venom_drips),
        bitmap(R.drawable.venom_claws), bitmap(R.drawable.venom_brush),
        listOf(bitmap(R.drawable.venom_paper_white), bitmap(R.drawable.venom_paper_black), bitmap(R.drawable.venom_paper_pink)),
    )
}

/** The cover seen through the skin, built once: drawing it then costs a single picture. */
private fun mosaicOf(cover: Bitmap, net: Bitmap): Bitmap {
    val out = Bitmap.createBitmap(600, 1300, Bitmap.Config.ARGB_8888)
    val canvas = Board(out)
    // The cover is wider than the skin's middle; the clamped edges fill what it does not reach.
    val shader = BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    val scale = 800f / cover.width
    shader.setLocalMatrix(Matrix().apply { setScale(scale, scale); postTranslate(-100f, 125f) })
    canvas.drawRect(0f, 0f, 600f, 1300f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
        this.shader = shader
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(1.25f, 1.25f, 1.25f, 1f) })
    })
    canvas.drawBitmap(net, null, Rect(0, 0, 600, 1300), Paint(Paint.FILTER_BITMAP_FLAG))
    out.prepareToDraw()
    return out
}

/** When each hollow lights up, from the face outwards. */
private val VenomDelays: FloatArray by lazy {
    val random = Random(2)
    FloatArray(VenomCells.size / 2) { hypot(VenomCells[it * 2] - 325f, VenomCells[it * 2 + 1] - 325f) / 1000f * 2f + random.nextFloat() * .5f }
}

/** The square cover and its printed versions; a plain dark square stands in until it is read. */
@Composable
private fun venomCover(artwork: String, art: VenomImages?): VenomCover? {
    val context = LocalContext.current
    val cover by produceState<VenomCover?>(null, artwork, art) {
        if (art == null) return@produceState
        val drawable = if (artwork.isEmpty()) null else
            (context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(SIDE).allowHardware(false).build()) as? SuccessResult)?.drawable
        value = withContext(Dispatchers.Default) {
            val plain = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
            val canvas = Board(plain)
            canvas.drawColor(0xFF3C001C.toInt())
            val source = (drawable as? BitmapDrawable)?.bitmap
            if (source != null) {
                val crop = min(source.width, source.height)
                val left = (source.width - crop) / 2
                val top = (source.height - crop) / 2
                canvas.drawBitmap(source, Rect(left, top, left + crop, top + crop), Rect(0, 0, SIDE, SIDE), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            VenomCover(venomPoster(plain, art.dark), venomSoft(plain), mosaicOf(plain, art.net))
        }
    }
    return cover
}

/** Everything drawn on one frame. [w] and [h] are the screen, [u] one 360th of its width. */
private class VenomPainter(
    val canvas: Board, val art: VenomImages, val cover: VenomCover?, val face: Typeface,
    val w: Float, val h: Float, val time: Float, val energy: Float,
) {
    val u = w / 360f
    private val k = max(w / 810f, h / 1440f)
    private val ox = (w - 810f * k) / 2f
    private val oy = (h - 1440f * k) / 2f
    val poster = RectF(ox + 150f * k, oy + 461f * k, ox + 659f * k, oy + 970f * k)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val wallRect = RectF(ox, oy, ox + 810f * k, oy + 1440f * k)

    private fun reset(alpha: Float = 1f): Paint = paint.apply {
        shader = null; colorFilter = null; maskFilter = null; style = Paint.Style.FILL
        color = Paints.BLACK; this.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
    }

    private fun tint(bright: Float, saturation: Float = 1f) = ColorMatrixColorFilter(ColorMatrix().apply {
        setSaturation(saturation)
        postConcat(ColorMatrix().apply { setScale(bright, bright, bright, 1f) })
    })

    fun fill(color: Int, alpha: Float) {
        if (alpha <= 0f) return
        canvas.drawRect(-w * .1f, -h * .1f, w * 1.1f, h * 1.1f, reset().apply { this.color = color; this.alpha = (alpha.coerceAtMost(1f) * 255).toInt() })
    }

    /** Brightness of the last wall drawn: the torn posters put back over the cover must match it. */
    private var wallBright = 1f

    /** A soft dark band that keeps the words readable. */
    fun shade(y: Float, half: Float) {
        canvas.save()
        canvas.scale(1f, half / (w * .62f), w / 2, y)
        val soft = RadialGradient(w / 2, y, w * .62f, intArrayOf(0x8C0A0006.toInt(), 0x780A0006, 0), floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(w / 2, y, w * .62f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = soft })
        canvas.restore()
    }

    fun image(bitmap: Bitmap, box: RectF, alpha: Float = 1f, angle: Float = 0f, bright: Float = 1f, saturation: Float = 1f) {
        if (alpha <= 0f) return
        canvas.save()
        canvas.rotate(angle, box.centerX(), box.centerY())
        canvas.drawBitmap(bitmap, null, box, reset(alpha).apply { if (bright != 1f || saturation != 1f) colorFilter = tint(bright, saturation) })
        canvas.restore()
    }

    /** A sprite of the given width, keeping its proportions, centred on (x, y). */
    fun sprite(bitmap: Bitmap, x: Float, y: Float, width: Float, alpha: Float = 1f, angle: Float = 0f, squash: Float = 1f) {
        val height = width * bitmap.height / bitmap.width * squash
        image(bitmap, RectF(x - width / 2, y - height / 2, x + width / 2, y + height / 2), alpha, angle)
    }

    fun wall(pink: Boolean, bright: Float = 1f) {
        wallBright = bright
        image(if (pink) art.pink else art.dark, wallRect, bright = bright)
    }

    /** The cover pasted in the wall, with the older torn posters back over its edges. */
    fun pasted(pink: Boolean, saturation: Float, bright: Float = 1f, reveal: Float = 1f, box: RectF = poster) {
        val print = cover?.poster ?: return
        canvas.save()
        canvas.clipRect(box.left, box.top, box.right, box.top + box.height() * reveal)
        image(print, box, bright = bright, saturation = saturation)
        if (box == poster) image(if (pink) art.frontPink else art.frontDark, wallRect, bright = wallBright)
        canvas.restore()
    }

    fun small(x: Float, y: Float, size: Float, saturation: Float, angle: Float) {
        val print = cover?.poster ?: return
        image(print, RectF(x - size / 2, y - size / 2, x + size / 2, y + size / 2), angle = angle, saturation = saturation, bright = .92f)
    }

    /** Veins creeping out from behind a poster: [reach] is in cover widths. Always drawn before the poster. */
    fun veins(x: Float, y: Float, side: Float, reach: Float, alpha: Float = 1f) {
        if (reach <= .5f || alpha <= 0f) return
        val width = side * 2.25f
        canvas.save()
        canvas.clipPath(Path().apply { addCircle(x, y, side * reach, Path.Direction.CW) })
        sprite(art.veins, x, y, width, alpha)
        canvas.restore()
    }

    /** [closed] goes from 0 (off screen) to 1 (biting); the fangs stop at the edges of the poster. */
    fun jaws(closed: Float, shake: Float = 0f) {
        if (closed <= 0f) return
        val width = w * .945f
        val off = (1f - closed) * h * .4f
        val topHeight = width * art.jawTop.height / art.jawTop.width
        val bottomHeight = width * art.jawBottom.height / art.jawBottom.width
        val top = poster.top - topHeight * .84f - off
        val bottom = poster.bottom - 6f * u + off
        val left = (w - width) / 2 + shake
        if (top > 0f) canvas.drawRect(0f, 0f, w, top + 8f * u, reset().apply { color = 0xFF0C0207.toInt() })
        image(art.jawTop, RectF(left, top, left + width, top + topHeight))
        image(art.jawBottom, RectF(left - 2 * shake, bottom, left - 2 * shake + width, bottom + bottomHeight))
        if (bottom + bottomHeight < h) canvas.drawRect(0f, bottom + bottomHeight - 6f * u, w, h, reset().apply { color = 0xFF0C0207.toInt() })
    }

    private val venom = art.drips.getPixel(art.drips.width / 2, 2) or Paints.BLACK
    private val dripHeight = w * 1.1f * art.drips.height / art.drips.width

    /** Venom pouring from the top; [tip] is where the longest drop ends. From h + drip height on, the screen is full. */
    fun curtain(tip: Float) {
        val top = tip - dripHeight
        image(art.drips, RectF(-.05f * w, top, 1.05f * w, tip))
        if (top <= -h * .1f) return
        canvas.drawRect(-.1f * w, -h * .1f, 1.1f * w, top + 1f, reset().apply { color = venom })
        // Melts the flat colour into the glossy edge of the picture.
        val melt = Paint().apply { shader = LinearGradient(0f, top, 0f, top + dripHeight * .2f, venom, venom and 0x00FFFFFF, Shader.TileMode.CLAMP) }
        canvas.drawRect(-.1f * w, top, 1.1f * w, top + dripHeight * .2f, melt)
    }

    /** The venom runs off downwards and uncovers the next scene from the top. */
    fun drain(progress: Float) {
        val top = -dripHeight + (h * 1.05f + dripHeight) * progress
        canvas.save()
        canvas.scale(1f, -1f, w / 2, top + dripHeight / 2)
        image(art.drips, RectF(-.05f * w, top, 1.05f * w, top + dripHeight))
        canvas.restore()
        canvas.drawRect(-.1f * w, top + dripHeight - 2f, 1.1f * w, h * 1.2f + dripHeight, reset().apply { color = venom })
    }

    fun tipToFill() = h + dripHeight + 4f * u

    /** A split in the paper: pale torn lips, a dark gap and a thread of venom. */
    fun crack(points: List<PointF>) {
        val lips = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
            shader = BitmapShader(art.papers[0], Shader.TileMode.MIRROR, Shader.TileMode.MIRROR)
        }
        val gap = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = 0xFF12040B.toInt() }
        val thread = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = PINK; strokeWidth = 1.2f * u }
        for (layer in listOf(lips, gap, thread)) for (i in 1 until points.size) {
            val taper = 1f - (i - 1f) / points.size
            if (layer === lips) layer.strokeWidth = (3f + 9f * taper) * u
            if (layer === gap) layer.strokeWidth = (1f + 5f * taper) * u
            canvas.drawLine(points[i - 1].x, points[i - 1].y, points[i].x, points[i].y, layer)
        }
    }

    /** A jagged torn edge of paper running down the screen. */
    fun tear(x: Float) {
        val edge = Path().apply {
            moveTo(x, 0f)
            var y = 0f
            var side = 1f
            while (y < h) { y += 30f * u; lineTo(x + 7f * u * side, y); side = -side }
        }
        canvas.drawPath(edge, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 14f * u; color = 0xFFE8E4DA.toInt() })
    }

    private fun lettering(text: String, size: Float, limit: Float): Float {
        reset().apply { typeface = face; textSize = size; textAlign = Paint.Align.CENTER }
        val wide = paint.measureText(text)
        return if (wide > limit) size * limit / wide else size
    }

    /** A strip of torn paper carrying one row of words; only the [visible] characters are inked yet. */
    fun strip(text: String, visible: Int, y: Float, style: Int, age: Float) {
        if (age < 0f) return
        val zoom = 1f + .45f * (1f - venomEase(age / .2f))
        canvas.save()
        canvas.rotate(floatArrayOf(2.5f, -2f, 1.5f)[style], w / 2, y)
        canvas.scale(zoom, zoom, w / 2, y)
        val fade = (age / .1f).coerceIn(0f, 1f)
        image(art.papers[style], RectF(w / 2 - 165f * u, y - 33f * u, w / 2 + 165f * u, y + 33f * u), fade)
        val size = lettering(text, 36f * u, 285f * u)
        paint.apply { textSize = size; textAlign = Paint.Align.LEFT }
        val x = w / 2 - paint.measureText(text) / 2
        paint.color = if (style == 0) 0xFF0A0808.toInt() else Paints.WHITE
        paint.alpha = (fade * 255).toInt()
        canvas.drawText(text, 0, visible.coerceIn(0, text.length), x, y + size * .36f, paint)
        canvas.restore()
    }

    /** Large outlined words that hit the screen. */
    fun shout(text: String, visible: Int, y: Float, size: Float, color: Int, age: Float) {
        if (age < 0f || visible <= 0) return
        val fitted = lettering(text, size * u, 320f * u)
        val zoom = 1f + .7f * (1f - venomEase(age / .2f)) + energy * .03f
        canvas.save()
        canvas.scale(zoom, zoom, w / 2, y)
        paint.apply { textSize = fitted; textAlign = Paint.Align.LEFT }
        val x = w / 2 - paint.measureText(text) / 2
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 8f * u; paint.strokeJoin = Paint.Join.ROUND; paint.color = 0xFF1E0010.toInt()
        canvas.drawText(text, 0, visible.coerceAtMost(text.length), x, y + fitted * .36f, paint)
        paint.style = Paint.Style.FILL; paint.color = color
        canvas.drawText(text, 0, visible.coerceAtMost(text.length), x, y + fitted * .36f, paint)
        canvas.restore()
    }

    /** Drops fall and gather into the letters of the row. */
    fun gather(text: String, y: Float, age: Float) {
        if (age < 0f) return
        val size = lettering(text, 46f * u, 320f * u)
        paint.textSize = size
        val outline = Path()
        paint.getTextPath(text, 0, text.length, w / 2, y, outline)
        val measure = PathMeasure(outline, false)
        val t = venomEase(age / 1.1f)
        val random = Random(text.length)
        val point = FloatArray(2)
        val dots = FloatArray(600)
        var count = 0
        do {
            var at = 0f
            while (at < measure.length && count < dots.size) {
                measure.getPosTan(at, point, null)
                val fromX = point[0] + (random.nextFloat() - .5f) * 120f * u
                val fromY = point[1] - (120f + random.nextFloat() * 210f) * u
                dots[count++] = fromX + (point[0] - fromX) * t
                dots[count++] = fromY + (point[1] - fromY) * t
                at += 8f * u
            }
        } while (measure.nextContour())
        canvas.drawPoints(dots, 0, count, reset().apply { color = 0xFFFF96CD.toInt(); strokeWidth = 4f * u; strokeCap = Paint.Cap.ROUND })
        if (t > .8f) canvas.drawPath(outline, reset().apply { color = 0xFFFFD7EB.toInt(); alpha = (((t - .8f) * 5f).coerceIn(0f, 1f) * 255).toInt() })
    }

    /** Snake skin where every hollow holds its own piece of the cover, lighting up from the face outwards. */
    fun scales(since: Float) {
        val s = max(w / 600f, h / 1300f)
        val left = (w - 600f * s) / 2
        val top = (h - 1300f * s) / 2
        val box = RectF(left, top, left + 600f * s, top + 1300f * s)
        val mosaic = cover?.mosaic
        if (mosaic != null && since > 3.2f) {
            image(mosaic, box)
            return
        }
        image(art.scales, box, bright = .8f)
        if (mosaic == null) return
        val source = Rect()
        val target = RectF()
        val flash = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FF2896.toInt() }
        for (n in VenomDelays.indices) {
            val age = since - VenomDelays[n]
            if (age <= 0f) continue
            val x = VenomCells[n * 2]
            val y = VenomCells[n * 2 + 1]
            val half = (24f * (age / .35f).coerceAtMost(1f)).toInt()
            if (half > 0) {
                source.set(x - half, y - half, x + half, y + half)
                target.set(left + source.left * s, top + source.top * s, left + source.right * s, top + source.bottom * s)
                canvas.drawBitmap(mosaic, source, target, reset())
            }
            if (age < .3f) canvas.drawCircle(left + x * s, top + y * s, 15f * s, flash)
        }
    }

    fun tunnel(since: Float, beat: Float, saturation: Float) {
        val zoom = 1f + .025f * beat + .012f * since.coerceAtMost(12f)
        val cx = ox + 405f * k
        val cy = oy + 724f * k
        canvas.save()
        canvas.scale(zoom, zoom, cx, cy)
        image(art.tunnel, wallRect, bright = 1f + .18f * beat)
        canvas.restore()
        val soft = cover?.soft
        if (soft != null) {
            val side = (90f + 260f * venomEase(since / 3.2f)) * u * (1f + .03f * beat)
            val box = RectF(cx - side * .5f, cy - side * .42f, cx + side * .5f, cy + side * .58f)
            image(soft, box, bright = .3f + .7f * (since / 1.6f).coerceIn(0f, 1f), saturation = saturation)
        }
        canvas.save()
        canvas.scale(zoom, zoom, cx, cy)
        image(art.veil, wallRect)
        canvas.restore()
    }
}

/** One row of a sung line: its text, how many characters are already sung and when it appeared. */
private class VenomRow(val text: String, val visible: Int, val age: Float)

private fun rowsOf(lines: List<LyricLine>, index: Int, now: Long, effects: Boolean, limit: Int = 17): List<VenomRow> {
    val line = lines.getOrNull(index) ?: return emptyList()
    val text = line.text.trim()
    val words = Regex("\\S+").findAll(text).toList()
    if (words.isEmpty()) return emptyList()
    val next = lines.getOrNull(index + 1)?.timeMs ?: line.endMs ?: (line.timeMs + 4000L)
    val span = ((next - line.timeMs) * .7f).coerceIn(300f, 4000f)
    val offset = line.text.indexOf(text)
    val starts = words.map { word ->
        line.words.firstOrNull { word.range.first + offset < it.endChar && word.range.last + offset >= it.startChar }?.startMs
            ?: (line.timeMs + (span * word.range.first / text.length).toLong())
    }
    val rows = mutableListOf<MutableList<Int>>()
    var used = 0
    words.indices.forEach { i ->
        val length = words[i].value.length
        if (rows.isEmpty() || used + length > limit) { rows.add(mutableListOf()); used = 0 }
        rows.last().add(i)
        used += length + 1
    }
    return rows.map { row ->
        val sung = row.count { !effects || now >= starts[it] }
        VenomRow(row.joinToString(" ") { words[it].value }.uppercase(),
            row.take(sung).joinToString(" ") { words[it].value }.uppercase().length,
            if (effects) (now - starts[row.first()]) / 1000f else 9f)
    }
}

/** Verses stay nearly black and white, so that each chorus brings the colour back with a bang. */
private fun saturation(kind: VenomKind, progress: Float) = when (kind) {
    VenomKind.INTRO -> 0f
    VenomKind.VERSE1 -> .05f * progress
    VenomKind.PRE1 -> .05f + .1f * progress
    VenomKind.CHORUS1 -> 1f
    VenomKind.INTERLUDE, VenomKind.VERSE2 -> .12f
    VenomKind.PRE2 -> .12f + .18f * progress
    VenomKind.CHORUS2 -> 1.25f
    VenomKind.VERSE3 -> .2f
    VenomKind.BRIDGE -> .35f + .75f * progress
    VenomKind.OUTRO -> 1.15f
}

/** Pink Venom, "the contamination": a poster gets bitten and the venom gives it back its colour. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun VenomScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long,
                        duration: Long, onReveal: () -> Unit) {
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val context = LocalContext.current
    val art by produceState<VenomImages?>(null) { value = withContext(Dispatchers.Default) { decode(context.resources) } }
    val cover = venomCover(artwork, art)
    val face = remember { ResourcesCompat.getFont(context, R.font.anton) ?: Typeface.DEFAULT_BOLD }
    val plan = remember(lines) { venomPlan(lines) }
    Box(Modifier.fillMaxSize().background(Tone.Black).testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            val energy = if (effects) AudioTap.energy else 0f
            val time = if (effects) now / 1000f else 0f
            val images = art ?: return@Canvas
            drawIntoCanvas { drawing ->
                val painter = VenomPainter(drawing.nativeCanvas, images, cover, face, size.width, size.height, time, energy)
                painter.venomFrame(plan, lines, active, now, duration, effects)
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
            .background(Tone.Black, CutCornerShape(12.dp)).border(2.dp, Tone(PINK), CutCornerShape(12.dp))
            .padding(horizontal = 22.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Tone.White, maxLines = 1, modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Tone(PINK), maxLines = 1)
        }
    }
}

private fun VenomPainter.venomFrame(plan: List<VenomPart>, lines: List<LyricLine>, active: Int, now: Long, duration: Long, effects: Boolean) {
    val index = plan.indexOfLast { now >= it.from }.coerceAtLeast(0)
    val part = plan[index]
    val since = if (effects) (now - part.from) / 1000f else 9f
    val left = if (effects && part.to != Long.MAX_VALUE) (part.to - now) / 1000f else 99f
    val progress = if (part.to == Long.MAX_VALUE) 1f else ((now - part.from).toFloat() / (part.to - part.from).coerceAtLeast(1L)).coerceIn(0f, 1f)
    val colour = saturation(part.kind, progress)
    val beat = if (effects) energy.coerceIn(0f, 1f) else 0f
    // Position of the current line inside the part, and its rows while it is being sung.
    val place = part.lines.indexOf(active)
    val step = if (place >= 0) place else part.lines.count { lines[it].timeMs <= now } - 1
    val rows = if (place >= 0) rowsOf(lines, active, now, effects) else emptyList()
    val line = lines.getOrNull(active)
    val lineAge = if (effects && line != null) (now - line.timeMs) / 1000f else 9f
    val stepped = if (step < 0) 0f else step + venomEase(lineAge / .7f)
    val bites = plan.getOrNull(index + 1)?.kind.let { it == VenomKind.CHORUS1 || it == VenomKind.CHORUS2 }

    val jolt = when {
        !effects -> 0f
        part.kind == VenomKind.CHORUS1 || part.kind == VenomKind.CHORUS2 -> (1f - since / .5f).coerceIn(0f, 1f)
        else -> 0f
    }
    val before = plan.getOrNull(index - 1)?.kind
    // Lyrics are drawn last, over the venom.
    var words: () -> Unit = {}

    canvas.save()
    canvas.translate(sin(now * .09f) * 9f * u * jolt, cos(now * .07f) * 7f * u * jolt)
    val cx = poster.centerX()
    val cy = poster.centerY()
    val side = poster.width()

    fun paperRows(first: Int) {
        // The line before stays above the current one.
        if (step > 0 && place >= 0) {
            val earlier = rowsOf(lines, part.lines[step - 1], now, false, 24)
            earlier.lastOrNull()?.let { strip(it.text, it.text.length, h * .69f, (first + step - 1) % 2, 9f) }
        }
        rows.takeLast(2).forEachIndexed { r, row ->
            strip(row.text, row.visible, h * (.775f + r * .072f) - if (rows.size > 1) h * .03f else 0f, (first + step + r) % 3, row.age)
        }
    }

    fun shouts(tip: Float) = rows.take(3).forEachIndexed { r, row ->
        val y = h * (.72f + r * .065f)
        // Pink words would vanish once the venom has reached them.
        shout(row.text, row.visible, y, if (r == 1) 54f else 46f, if (r == 1 && tip < y - 30f * u) PINK else Paints.WHITE, row.age)
    }

    when (part.kind) {
        VenomKind.INTRO -> {
            // Stretched or squeezed so that the drop lands on the first sung word.
            val whole = if (part.to == Long.MAX_VALUE) 99f else (part.to - part.from) / 1000f
            val t = when {
                !effects -> 4.5f
                whole < 5.9f -> since * 5.9f / whole.coerceAtLeast(.5f)
                else -> since
            }
            val hit = if (whole < 5.9f) 5.9f else whole
            val glance = t - 3.7f
            val dim = 1f - .7f * (glance / .3f).coerceIn(0f, 1f) * ((4.9f - t) / .4f).coerceIn(0f, 1f)
            if (part.to == Long.MAX_VALUE && since > 5f) {
                // No synced lyrics: the contamination follows the song itself, and the music.
                val song = (now.toFloat() / (if (duration > 0L) duration else 210_000L)).coerceIn(0f, 1f)
                wall(false)
                veins(cx, cy, side, .5f + .6f * song + .03f * beat, .85f + .15f * beat)
                pasted(false, 1.15f * song)
                sprite(art.splash, poster.left + 70f * u, poster.top + 3f * u, (30f + 8f * beat) * u, squash = .6f)
                if (song > .4f) sprite(art.splash, poster.right - 70f * u, poster.top + 3f * u, (30f + 8f * beat) * u, squash = .6f)
                fill(PINK, .2f * song + .06f * beat * song)
                val drop = since % 1.8f / .7f
                if (effects && drop < 1f) sprite(art.drop, (40f + (since / 1.8f).toInt() * 97 % 280) * u, h * drop * drop, 20f * u)
                val cycle = since % 32f
                if (effects && cycle > 30f) jaws(sin((cycle - 30f) / 2f * 3.1416f))
            } else {
            wall(false, dim)
            if (t > 2.4f) {
                val reveal = venomEase((t - 2.4f) / .8f)
                pasted(false, 0f, dim, reveal)
                if (t < 3.45f) sprite(art.brush, w / 2, poster.top + poster.height() * reveal - 40f * u, w * .9f, min((t - 2.4f) / .12f, (3.45f - t) / .2f))
            }
            if (t < 2.4f && part.to != Long.MAX_VALUE) {
                val beam = ((t - .6f) / 1.8f).coerceIn(0f, 1f)
                val x = w * (.5f + sin(beam * 6.283f) * .4f * (1f - beam * .3f))
                val dark = Paint().apply {
                    shader = RadialGradient(x, h * .42f, w * (.35f + beam * .6f), intArrayOf(0, 0x66000000, 0xFA000000.toInt()),
                        floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
                }
                canvas.drawRect(0f, 0f, w, h, dark)
                fill(Paints.BLACK, 1f - (t - .6f) / .4f)
            }
            val watching = min(glance / .25f, (4.9f - t) / .2f)
            if (watching > 0f) sprite(art.eyes, w / 2, h * .15f, w * .52f, watching, squash = if (t in 4.3f..4.45f) .12f else 1f)
            val fall = ((t - (hit - .9f)) / .9f).coerceIn(0f, 1f)
            if (fall > 0f && fall < 1f && part.to != Long.MAX_VALUE)
                sprite(art.drop, poster.left + 70f * u, -40f * u + (poster.top + 40f * u) * fall * fall, 26f * u)
            }
        }
        VenomKind.VERSE1, VenomKind.PRE1 -> {
            val pre = part.kind == VenomKind.PRE1
            wall(false, .8f)
            val pulse = if (pre) beat else 0f
            val reach = if (pre) .75f + .1f * progress else .5f + .07f * stepped.coerceAtMost(4f)
            veins(cx, cy, side, reach, .9f + .1f * pulse)
            pasted(false, colour)
            // Two punctures on the torn edge of the print, never on the picture itself.
            sprite(art.splash, poster.left + 70f * u, poster.top + 3f * u, 34f * u, squash = .6f)
            if (step > 0 || pre) sprite(art.splash, poster.right - 70f * u, poster.top + 3f * u, 34f * u, squash = .6f)
            if (pre) {
                var closed = (.3f + .2f * stepped).coerceAtMost(.74f)
                if (bites && left < .2f) closed = .74f + .26f * (1f - left / .2f)
                jaws(closed, if (left < 1.2f) sin(now * .047f) * 2f * u else 0f)
            }
            words = { paperRows(0) }
        }
        VenomKind.CHORUS1 -> {
            wall(true, .82f)
            veins(cx, cy, side, .55f + .65f * venomEase(since / 1.5f))
            pasted(true, colour, 1.05f + beat * .08f)
            if (since < .7f) sprite(art.splash, w / 2, poster.top, w * .8f, 1f - since / .7f, squash = .7f)
            if (since < .6f) jaws(1f - venomEase(since / .6f))
            // The venom is the clock of the chorus: it fills the screen exactly when the part ends.
            val whole = ((part.to - part.from) / 1000f).coerceAtLeast(1f)
            val half = whole * .5f
            val rush = min(2f, whole * .35f)
            val tip = when {
                !effects || part.to == Long.MAX_VALUE -> h * .22f
                since < half -> h * (.18f + .18f * since / half)
                left > rush -> h * (.36f + .39f * ((since - half) / (whole - rush - half).coerceAtLeast(.1f)).coerceIn(0f, 1f))
                else -> h * .75f + (tipToFill() - h * .75f) * (1f - left / rush).coerceIn(0f, 1f).pow(2)
            }
            curtain(tip)
            words = { shouts(tip) }
        }
        VenomKind.INTERLUDE -> {
            wall(false, .75f)
            val zoom = 1f + .14f * venomEase(since / 6f)
            canvas.save()
            canvas.scale(zoom, zoom, cx, cy)
            listOf(Triple(30f, .17f, -9f), Triple(335f, .2f, 8f), Triple(22f, .72f, 7f), Triple(340f, .75f, -6f)).forEachIndexed { i, (x, y, angle) ->
                val spread = ((since - .8f - i * .8f)).coerceIn(0f, 1f)
                veins(x * u, y * h, 150f * u, .15f + .7f * spread, spread)
                small(x * u, y * h, 150f * u, .5f * spread, angle)
            }
            veins(cx, cy, side, .55f + .5f * venomEase(since / 4.5f))
            pasted(false, colour)
            canvas.restore()
            val drip = since % .8f / .55f
            if (drip < 1f) sprite(art.drop, floatArrayOf(60f, 300f, 110f, 250f, 40f, 320f)[(since / .8f).toInt() % 6] * u, h * drip * drip, 18f * u)
            if (left < .9f) {
                val x = w * (1f - venomEase((.9f - left) / .9f))
                canvas.save()
                canvas.clipRect(x, 0f, w, h)
                wall(false, .75f)
                canvas.restore()
                tear(x)
            }
        }
        VenomKind.VERSE2 -> {
            wall(false, .75f)
            val gather = venomEase((.9f - left) / .9f)
            val spots = listOf(Triple(95f, .19f, -6f), Triple(265f, .24f, 5f), Triple(100f, .47f, 4f), Triple(262f, .52f, -5f))
            spots.forEachIndexed { i, (x, y, angle) ->
                val caught = if (i < step) 1f else if (i == step) venomEase(lineAge / .8f) else 0f
                val px = x * u + (cx - x * u) * gather
                val py = y * h + (cy - y * h) * gather
                val size = (150f + 50f * gather) * u
                veins(px, py, size, .2f + .6f * caught, caught)
                small(px, py, size, colour * caught, angle * (1f - gather) + (i * 3 - 4) * gather)
            }
            words = { paperRows(0) }
        }
        VenomKind.PRE2 -> {
            wall(false, .65f)
            veins(cx, cy, side, .68f + .35f * progress, .7f + .3f * beat)
            pasted(false, colour)
            // The wall cracks.
            val random = Random(3)
            repeat(7) {
                var x = if (random.nextBoolean()) 4f * u else 356f * u
                var y = h * (.08f + random.nextFloat() * .75f)
                val points = mutableListOf(PointF(x, y))
                repeat((9 * progress).toInt()) {
                    x += (if (points.first().x < w / 2) 1 else -1) * (5 + random.nextInt(11)) * u
                    y += (random.nextInt(41) - 20) * u
                    points.add(PointF(x, y))
                }
                crack(points)
            }
            val closed = if (bites && left < .2f) .8f + .2f * (1f - left / .2f) else .55f + .25f * venomEase(progress)
            jaws(closed, if (effects) sin(now * .049f) * (2f + 2f * progress) * u else 0f)
            words = { paperRows(1) }
        }
        VenomKind.CHORUS2 -> {
            val again = plan.take(index + 1).count { it.kind == VenomKind.CHORUS2 } > 1
            if (again) {
                // From the third chorus on, the skin is already lit, breathes closer and the mouth closes around it.
                canvas.save()
                val zoom = 1f + .1f * progress + .025f * beat
                canvas.scale(zoom, zoom, w / 2, h * .25f)
                scales(since + 10f)
                canvas.restore()
                jaws(.46f + .1f * beat)
            } else scales(since)
            // The wall of the pre-chorus gives way.
            if (effects && before == VenomKind.PRE2 && since < .9f) {
                val fall = (since / .9f).pow(2)
                for (q in 0 until 4) {
                    val toX = if (q % 2 == 0) -1f else 1f
                    val toY = if (q < 2) -.6f else 1f
                    canvas.save()
                    canvas.translate(toX * fall * w * .9f, toY * fall * h * .7f)
                    canvas.rotate(16f * fall * toX * toY, w * (.25f + .5f * (q % 2)), h * (.25f + .5f * (q / 2)))
                    canvas.clipRect(w / 2 * (q % 2), h / 2 * (q / 2), w / 2 * (q % 2 + 1), h / 2 * (q / 2 + 1))
                    wall(false, .65f)
                    pasted(false, .3f)
                    canvas.restore()
                }
            }
            words = {
                if (rows.isNotEmpty()) shade(h * .495f, h * .17f)
                rows.take(3).forEachIndexed { r, row ->
                    shout(row.text, row.visible, h * (.45f + r * .08f), if (r == 1) 66f else 56f, if (r == 1) PINK else Paints.WHITE, row.age)
                }
            }
            fill(Paints.BLACK, .45f * (1f - left / .8f))
        }
        VenomKind.VERSE3 -> {
            wall(false, .42f)
            veins(cx, cy, side, .78f, .8f)
            pasted(false, colour, .42f + .08f * sin(time * 1.9f))
            fill(0xFF280046.toInt(), .42f)
            rows.take(2).forEachIndexed { r, row -> gather(row.text, h * (.76f + r * .075f), row.age) }
            fill(Paints.BLACK, .9f * (1f - left / .9f))
        }
        VenomKind.BRIDGE -> {
            if (since < .45f) {
                // Push into the puncture.
                val zoom = 1f + 5f * (since / .9f).pow(2)
                canvas.save()
                canvas.scale(zoom, zoom, poster.left + 70f * u, poster.top + 8f * u)
                wall(false, .6f)
                pasted(false, colour)
                sprite(art.splash, poster.left + 70f * u, poster.top + 3f * u, 34f * u, squash = .6f)
                canvas.restore()
            } else {
                tunnel(since, beat, colour)
                if (since < 1.1f) {
                    val veil = 1f - (since - .45f) / .65f
                    fill(0xFF3C001C.toInt(), veil * .8f)
                }
                rows.take(2).forEachIndexed { r, row ->
                    shout(row.text, row.visible, h * if (r == 0) .17f else .78f, 58f, if (r == 0) Paints.WHITE else 0xFFFFBEDC.toInt(), row.age)
                }
            }
            if (left < .3f) fill(PINK, .6f * (1f - left / .3f))
        }
        VenomKind.OUTRO -> {
            wall(true, .55f * (1f - .8f * venomEase((since - 3.9f) / .9f)))
            val random = Random(5)
            val fallen = since - 1.8f
            // Claws are drawn on the wall, under the posters.
            if (since in .5f..2f) listOf(121f to .23f, 239f to .58f, 121f to .74f).forEach { (x, y) -> sprite(art.claws, x * u, y * h, 40f * u) }
            val columns = floatArrayOf(62f, 180f, 298f)
            var kept = 0f to 0f
            for (i in 0 until 15) {
                val angle = random.nextFloat() * 14f - 7f
                val order = random.nextFloat()
                val x = columns[i % 3] * u
                val y = h * (.14f + .173f * (i / 3))
                if (i == 7) { kept = x to y; continue }
                val drop = if (effects) ((fallen - order * 1.6f) / .9f).coerceIn(0f, 1f) else 1f
                if (drop < 1f) small(x, y + h * 1.2f * drop * drop, 124f * u, 1f, angle + 40f * drop * if (i % 2 == 0) -1 else 1)
            }
            val alone = venomEase((since - 3.9f) / .9f)
            if (alone < 1f) {
                val x = kept.first + (cx - kept.first) * alone
                val y = kept.second + (cy - kept.second) * alone
                val size = 124f * u + (side - 124f * u) * alone
                small(x, y, size, 1f, 0f)
            } else small(cx, cy, side, 1f, 0f)
        }
    }
    if (effects && before == VenomKind.CHORUS1 && since < .9f) drain((since / .9f).pow(1.5f))
    words()
    canvas.restore()
    // Pink flash of the bite and of the bridge's way out.
    if (effects && (part.kind == VenomKind.CHORUS1 || part.kind == VenomKind.CHORUS2 || part.kind == VenomKind.OUTRO) && since < .45f &&
        before != VenomKind.CHORUS1)
        fill(PINK, .55f * (1f - since / .45f))
}
