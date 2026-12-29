package com.gagmusic.app.ui.components

import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Canvas as Board
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.gagmusic.app.ui.theme.LocalEffects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

private const val INK = 0xFF261208.toInt()
private const val OCHRE = 0xFFD49617.toInt()
private const val GOLD = 0xFFFFD66E.toInt()
private const val TRANSITION = 900f

private fun ease(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
private fun seg(t: Float, from: Float, to: Float) = ease((t - from) / (to - from))

/** African Confessions, « La Route de Makeda »: the cover is the queen's treasure, carried to Aksum. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun AfricanScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val context = LocalContext.current
    val art by produceState<MakedaArt?>(null, artwork) {
        val drawable = if (artwork.isEmpty()) null else
            (context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(600).allowHardware(false).build()) as? SuccessResult)?.drawable
        value = withContext(Dispatchers.Default) { MakedaArt(context.resources, (drawable as? BitmapDrawable)?.bitmap) }
    }
    val parts = remember(lines) { makedaPlan(lines) }
    val pen = remember {
        MakedaPen(ResourcesCompat.getFont(context, R.font.makeda_uncial) ?: Typeface.SERIF)
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF2A160A)).testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            val ready = art ?: return@Canvas
            val road = MakedaRoad(ready, pen, lines, parts, active, now, effects, title, size.width, size.height)
            drawIntoCanvas { road.draw(it.nativeCanvas) }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 40.dp, end = 40.dp)
            .background(Color(INK), RoundedCornerShape(8.dp)).border(1.5.dp, Color(OCHRE), RoundedCornerShape(8.dp))
            .padding(horizontal = 18.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color(0xFFFFF3E0), maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Color(OCHRE), maxLines = 1)
        }
    }
}

/** Paints and the sail's writing, kept from one frame to the next. */
internal class MakedaPen(val uncial: Typeface) {
    val bitmap = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val shape = Paint(Paint.ANTI_ALIAS_FLAG)
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
    private var sailText: String? = null
    private val sail: Bitmap = Bitmap.createBitmap(700, 350, Bitmap.Config.ARGB_8888)

    /** Slanted satin stitches, alternating light and deep gold thread. */
    val satin = LinearGradient(0f, 0f, 2.2f, 1.4f,
        intArrayOf(0xFFFFF0B8.toInt(), 0xFFF2C14E.toInt(), 0xFFC98A1C.toInt()), null, Shader.TileMode.MIRROR)

    /** [full] sets where each row stands, so the writing does not slide while [shown] grows. */
    fun sail(full: List<String>, shown: List<String>): Bitmap {
        val key = full.joinToString("\n") + "|" + shown.joinToString("\n")
        if (key != sailText) {
            sailText = key
            sail.eraseColor(0)
            val c = Board(sail)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT; typeface = uncial; textSize = 96f }
            val widest = full.maxOfOrNull { p.measureText(it) } ?: 1f
            p.textSize *= min(1f, min(660f / widest.coerceAtLeast(1f), 310f / (full.size.coerceAtLeast(1) * p.textSize * 1.1f)))
            full.forEachIndexed { i, row ->
                val x = 350f - p.measureText(row) / 2f
                val y = 175f + (i - (full.size - 1) / 2f) * p.textSize * 1.1f + p.textSize * .35f
                p.style = Paint.Style.STROKE; p.strokeWidth = p.textSize * .12f; p.color = 0xCCFFF6DC.toInt()
                c.drawText(shown[i], x, y, p)
                p.style = Paint.Style.FILL; p.color = 0xFF7A1E0A.toInt()
                c.drawText(shown[i], x, y, p)
            }
        }
        return sail
    }
}

/** One frame of the road. Everything is laid out on a 360 × 640 page. */
private class MakedaRoad(
    val art: MakedaArt, val pen: MakedaPen, val lines: List<LyricLine>, val parts: List<Part>, val active: Int,
    val now: Long, val effects: Boolean, val title: String, val width: Float, val height: Float,
) {
    /** Loops follow the song; with effects off everything holds still. */
    val time = if (effects) now / 1000f else 0f

    fun draw(c: Board) {
        val index = makedaPartAt(parts, now)
        val part = parts[index]
        val since = if (effects) (now - part.startMs).coerceAtLeast(0L).toFloat() else 60_000f
        val previous = parts.getOrNull(index - 1)
        if (previous == null || since >= TRANSITION || previous.stage == part.stage) scene(c, part, since / 1000f)
        else transition(c, previous, part, since / TRANSITION)
    }

    // ---- the two ways of laying the page on the screen

    /** Fills the screen: skies, doors, the stele. */
    private fun full(c: Board, block: () -> Unit) {
        val s = max(width / 360f, height / 640f)
        c.save(); c.translate((width - 360f * s) / 2f, (height - 640f * s) / 2f); c.scale(s, s); block(); c.restore()
    }

    /** Keeps the whole action visible on narrow phones. */
    private fun page(c: Board, block: () -> Unit) {
        val s = min(width / 330f, height / 640f)
        c.save(); c.translate((width - 360f * s) / 2f, height - 640f * s); c.scale(s, s); block(); c.restore()
    }

    private fun image(c: Board, bitmap: Bitmap, cx: Float, cy: Float, w: Float, angle: Float = 0f, alpha: Float = 1f) {
        if (alpha <= 0f || w < 1f) return
        val h = w * bitmap.height / bitmap.width
        pen.bitmap.alpha = (alpha.coerceAtMost(1f) * 255).toInt()
        c.save(); c.rotate(angle, cx, cy)
        c.drawBitmap(bitmap, null, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), pen.bitmap)
        c.restore()
        pen.bitmap.alpha = 255
    }

    private fun backdrop(c: Board, bitmap: Bitmap, dark: Int = 0) = full(c) {
        c.drawBitmap(bitmap, null, RectF(0f, 0f, 360f, 640f), pen.bitmap)
        if (dark != 0) c.drawColor(dark)
    }

    private fun dot(c: Board, x: Float, y: Float, r: Float, color: Int) { pen.shape.color = color; c.drawCircle(x, y, r, pen.shape) }

    private fun stars(c: Board) = full(c) {
        repeat(70) { i ->
            val x = scatter(i, 12.9898f) * 360f
            val y = scatter(i, 78.233f) * 380f
            dot(c, x, y, (1f + i % 3 * .5f) * (.8f + .3f * sin(time * 3f + i)), 0xFFFFE296.toInt())
        }
    }

    private fun scatter(i: Int, seed: Float) = abs(sin((i + 1) * seed) * 43758.547f) % 1f

    /** Gold dust falling slowly. */
    private fun rain(c: Board) = full(c) {
        repeat(60) { i ->
            val y = (scatter(i, 78.233f) * 640f + time * (60f + i % 5 * 12f)) % 640f
            val x = scatter(i, 12.9898f) * 360f + 5f * sin(time * 2f + i)
            dot(c, x, y, .8f + i % 3 * .5f, 0xCCFFD66E.toInt())
        }
    }

    // ---- words

    private val line get() = lines.getOrNull(active)

    private fun lineProgress(): Float {
        val l = line ?: return 0f
        if (!effects) return 1f
        val next = lines.getOrNull(active + 1)?.timeMs ?: l.endMs ?: (l.timeMs + 4_000L)
        val span = ((next - l.timeMs) * .7f).coerceIn(300f, 4_000f)
        return ((now - l.timeMs) / span).coerceIn(0f, 1f)
    }

    /** The current line up to the word being sung: real word times when the song has them. */
    private fun shown(): Int {
        val l = line ?: return 0
        if (!effects) return l.text.length
        if (l.words.isNotEmpty()) return l.words.lastOrNull { it.startMs <= now }?.endChar?.coerceIn(0, l.text.length) ?: 0
        return (l.text.length * lineProgress()).roundToInt()
    }

    private fun wrap(text: String, paint: Paint, max: Float): List<String> {
        val rows = mutableListOf<String>()
        text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { word ->
            val joined = if (rows.isEmpty()) word else rows.last() + " " + word
            if (rows.isNotEmpty() && paint.measureText(joined) <= max) rows[rows.lastIndex] = joined else rows.add(word)
        }
        return rows
    }

    /** Wrapped rows that fit [max] wide in at most [count] rows, shrinking the letters if needed. */
    private fun fitted(text: String, paint: Paint, size: Float, max: Float, count: Int): List<String> {
        paint.textSize = size
        var rows = wrap(text, paint, max)
        while ((rows.size > count || rows.any { paint.measureText(it) > max }) && paint.textSize > 9f) {
            paint.textSize *= .9f
            rows = wrap(text, paint, max)
        }
        return rows
    }

    private fun goldWords(c: Board, bottom: Float) {
        val l = line ?: return
        val visible = l.text.take(shown()).trim()
        if (l.text.isBlank() || visible.isEmpty()) return
        val p = pen.text
        p.shader = null
        p.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        val rows = fitted(l.text, p, 30f, 280f, 3)
        var left = visible.length
        rows.forEachIndexed { i, row ->
            val part = row.take(left)
            left -= row.length + 1
            if (part.isNotEmpty()) {
                val x = 180f - p.measureText(row) / 2f
                val y = bottom - (rows.lastIndex - i) * p.textSize * 1.15f
                p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.color = INK
                c.drawText(part, x, y, p)
                p.style = Paint.Style.FILL; p.color = GOLD
                c.drawText(part, x, y, p)
            }
            if (left < 0) left = 0
        }
    }

    /** Gold-thread lettering on the cloth, with the needle at the last stitch. */
    private fun embroidery(c: Board, centre: Float) {
        val l = line ?: return
        if (l.text.isBlank()) return
        val p = pen.text
        p.shader = null
        p.typeface = pen.uncial
        var rows = fitted(l.text, p, 27f, 228f, 3)
        // The red field of the cloth is 112 high: shrink until every row is inside it.
        while (rows.size * p.textSize * 1.2f > 108f && p.textSize > 9f) rows = fitted(l.text, p, p.textSize * .92f, 228f, 3)
        var left = shown()
        var tipX = 0f
        var tipY = 0f
        var writing = false
        rows.forEachIndexed { i, row ->
            val part = row.take(left.coerceAtLeast(0))
            val x = 180f - p.measureText(row) / 2f
            val y = centre + (i - (rows.size - 1) / 2f) * p.textSize * 1.2f + p.textSize * .35f
            if (part.isNotEmpty()) {
                p.shader = null; p.style = Paint.Style.FILL; p.color = 0x99320C04.toInt()
                c.drawText(part, x + 1f, y + 1.8f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f; p.color = 0xFF5A2406.toInt()
                c.drawText(part, x, y, p)
                p.style = Paint.Style.FILL; p.color = -1
                p.shader = pen.satin
                c.drawText(part, x, y, p)
                p.shader = null
                if (part.length < row.length) { tipX = x + p.measureText(part); tipY = y - p.textSize * .35f; writing = true }
            }
            left -= row.length + 1
        }
        if (writing && effects) {
            val y = tipY + 8f * sin(time * 18f)
            c.drawBitmap(art.needle, null, RectF(tipX - 16f, y - 65f, tipX + 64f, y + 15f), pen.bitmap)
        }
    }

    // ---- the stops

    private fun scene(c: Board, part: Part, s: Float) = when (part.stage) {
        Stage.INTRO -> intro(c, part, s)
        Stage.DESERT -> desert(c, s)
        Stage.WIND -> wind(c, s)
        Stage.PARASOL -> parasolRefrain(c, s)
        Stage.SEA -> sea(c, s)
        Stage.WAVES -> waves(c, part, s)
        Stage.DOORS -> doorsRefrain(c, s)
        Stage.PALACE -> palace(c, part, s)
        Stage.AKSOUM -> aksoum(c, s)
        Stage.OUTRO -> outro(c, s)
        Stage.STELE -> engraving(c, part, s)
        Stage.THREAD -> thread(c, s)
    }

    private fun intro(c: Board, part: Part, s: Float) {
        backdrop(c, art.dunes, 0x9E080514.toInt())
        stars(c)
        val length = ((part.endMs - part.startMs) / 1000f).coerceIn(1.5f, 8f)
        page(c) { chest(c, if (effects) (s / length).coerceIn(0f, 1f) else 1f) }
    }

    /** One drawing of a chest whose lid turns on its hinge, then the cover rises out of it. */
    private fun chest(c: Board, t: Float) {
        val angle = Math.toRadians(102.0).toFloat() * seg(t, .15f, .55f)
        val open = Math.toRadians(102.0).toFloat()
        fun corner(hx: Float, hy: Float, fx: Float, fy: Float, tx: Float, ty: Float): Pair<Float, Float> {
            val ux = (tx - hx - cos(open) * (fx - hx)) / sin(open)
            val uy = (ty - hy - cos(open) * (fy - hy)) / sin(open)
            return (hx + cos(angle) * (fx - hx) + sin(angle) * ux) to (hy + cos(angle) * (fy - hy) + sin(angle) * uy)
        }
        val (lx, ly) = corner(160f, 278.5f, 42.5f, 336f, 124f, 100f)
        val (rx, ry) = corner(436f, 316f, 345f, 389f, 432.5f, 110f)
        val inside = (436f - 160f) * (ly - 278.5f) - (316f - 278.5f) * (lx - 160f) < 0f
        fun lid(bitmap: Bitmap, to: FloatArray) {
            val w = bitmap.width.toFloat()
            val h = bitmap.height.toFloat()
            val m = Matrix()
            m.setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, to, 0, 4)
            c.drawBitmap(bitmap, m, pen.bitmap)
        }
        c.save()
        c.translate(10f, 215f)
        c.scale(340f / 480f, 340f / 480f)
        c.drawBitmap(art.chestBase, 0f, 0f, pen.bitmap)
        val rise = seg(t, .5f, .95f)
        if (inside) lid(art.lidIn, floatArrayOf(lx, ly, rx, ry, 436f, 316f, 160f, 278.5f))
        if (rise > 0f) {
            val side = 165f * (.65f + .35f * rise)
            val cy = 370f - 260f * rise
            repeat(4) { dot(c, 237.5f, cy, side * (.62f + it * .12f), 0x22FFCD5A) }
            pen.shape.color = GOLD
            c.drawRect(237.5f - side / 2 - 4, cy - side / 2 - 4, 237.5f + side / 2 + 4, cy + side / 2 + 4, pen.shape)
            c.drawBitmap(art.cover, null, RectF(237.5f - side / 2, cy - side / 2, 237.5f + side / 2, cy + side / 2), pen.bitmap)
            c.drawBitmap(art.chestFront, 0f, 0f, pen.bitmap)
        }
        if (!inside) lid(art.lidOut, floatArrayOf(160f, 278.5f, 436f, 316f, rx, ry, lx, ly))
        c.restore()
    }

    /** A camel drawn through a mesh so that its legs swing. */
    private fun camel(c: Board, x: Float, y: Float, w: Float, phase: Float) {
        val columns = 20
        val rows = 24
        val bw = art.camel.width.toFloat()
        val bh = art.camel.height.toFloat()
        val mesh = FloatArray((columns + 1) * (rows + 1) * 2)
        var i = 0
        for (r in 0..rows) for (col in 0..columns) {
            val px = bw * col / columns
            val py = bh * r / rows
            val bend = ((py - 348f) / 136f).coerceIn(0f, 1f)
            val leg = when { px < 80f -> 0f; px < 232f -> 3.14f; px < 348f -> 1.57f; else -> 4.71f }
            mesh[i++] = x + (px + if (effects) 22f * sin(phase + leg) * bend else 0f) * w / bw
            mesh[i++] = y + py * w / bw
        }
        c.drawBitmapMesh(art.camel, columns, rows, mesh, 0, null, 0, pen.bitmap)
    }

    private fun caravan(c: Board, y: Float, w: Float) {
        val step = w * 1.03f
        repeat(3) { i ->
            val x = (i * step + time * 40f) % (step * 3) - step
            camel(c, x, y + abs(sin(time * 5f + i)) * 3f, w, time * 6f + i * 2f)
        }
    }

    private fun cloth(c: Board, cx: Float, cy: Float, w: Float) {
        val columns = 24
        val h = w * art.cloth.height / art.cloth.width * 1.9f
        val mesh = FloatArray((columns + 1) * 4)
        for (row in 0..1) for (col in 0..columns) {
            val i = (row * (columns + 1) + col) * 2
            mesh[i] = cx - w / 2 + w * col / columns
            mesh[i + 1] = cy - h / 2 + h * row + 4f * sin(time * 4f + col * .45f)
        }
        c.drawBitmapMesh(art.cloth, columns, 1, mesh, 0, null, 0, pen.bitmap)
    }

    private fun desert(c: Board, s: Float) {
        backdrop(c, art.dunes)
        page(c) {
            caravan(c, 380f, 290f)
            val unroll = if (effects) seg(s, 0f, .8f) else 1f
            c.save()
            c.clipRect(8f, 70f, 8f + 344f * unroll, 340f)
            cloth(c, 180f, 205f, 330f)
            c.restore()
            if (unroll < 1f) {
                pen.shape.color = 0xFFBE822D.toInt()
                c.drawRoundRect(8f + 344f * unroll - 8f, 135f, 8f + 344f * unroll + 8f, 275f, 8f, 8f, pen.shape)
            }
            if (unroll > .7f) embroidery(c, 205f)
        }
    }

    private fun sky(c: Board) = backdrop(c, art.dunes)

    private fun porters(c: Board, speed: Float) {
        val w = 756f
        val h = w * art.porters.height / art.porters.width
        val travel = w - 360f
        // Back and forth, so the procession never jumps.
        val at = travel * (.5f - .5f * cos(time * speed))
        c.drawBitmap(art.porters, null, RectF(-at, 640f - h, w - at, 640f), pen.bitmap)
    }

    private fun parasol(c: Board, cx: Float, cy: Float, w: Float, angle: Float) {
        image(c, art.fringe, cx, cy, w, angle)
        image(c, art.canopy, cx, cy, w)
        image(c, art.ribs, cx, cy, w, angle)
    }

    private fun wind(c: Board, s: Float) {
        sky(c)
        page(c) {
            pen.shape.color = 0xFFFFE8BE.toInt()
            pen.shape.strokeWidth = 1.5f
            repeat(40) { i ->
                val x = 360f - (i * 137f + time * (220f + s * 30f)) % 420f
                val y = 120f + (i * 53f) % 330f
                c.drawLine(x, y, x + 26f, y - 3f, pen.shape)
            }
            porters(c, .8f)
            repeat(5) { dot(c, 180f, 172f, 120f + it * 8f, ((min(s / 8f, 1f) * 22).toInt() shl 24) or 0xFFC850) }
            parasol(c, 180f, 172f, 240f, time * (30f + 12f * min(s, 8f)))
            goldWords(c, 448f)
        }
    }

    private fun parasolRefrain(c: Board, s: Float) {
        sky(c)
        page(c) {
            val beat = abs(sin(time * 4.2f))
            parasol(c, 180f, 182f, 224f + 12f * beat, time * 45f)
            porters(c, .6f)
            goldWords(c, 462f)
        }
    }

    private fun water(c: Board, from: Float) {
        pen.shape.color = 0xFF5A3A1E.toInt()
        c.drawRect(-60f, from, 420f, 700f, pen.shape)
        val colors = intArrayOf(0xFF7A4A22.toInt(), 0xFF34584A.toInt(), 0xFF82502A.toInt(), 0xFF2A3E3C.toInt())
        colors.forEachIndexed { k, color ->
            val path = Path()
            val top = from + 26f + k * 30f
            path.moveTo(-60f, 700f)
            var x = -60f
            while (x <= 420f) { path.lineTo(x, top + sin(x * .04f + time * 2.4f + k * 1.7f) * 9f); x += 8f }
            path.lineTo(420f, 700f); path.close()
            pen.shape.style = Paint.Style.FILL; pen.shape.color = color
            c.drawPath(path, pen.shape)
            pen.shape.style = Paint.Style.STROKE; pen.shape.strokeWidth = 2f; pen.shape.color = 0xFFE8B950.toInt()
            c.drawPath(path, pen.shape)
            pen.shape.style = Paint.Style.FILL
        }
    }

    private fun sea(c: Board, s: Float) {
        sky(c)
        page(c) {
            val w = 360f
            val h = w * art.ship.height / art.ship.width
            val bob = 3f * sin(time * 2f)
            val top = 95f + bob
            val bottom = top + h - 8f
            water(c, bottom - 22f)
            // Reflection: the lower ship upside down, broken by the swell.
            val slice = 6
            var row = 0
            while (row < 190) {
                val sy = art.ship.height - 12 - row - slice
                val dx = sin(row * .11f + time * 4f) * (2f + row * .03f)
                pen.bitmap.alpha = (150 * (1f - row / 200f)).toInt()
                c.drawBitmap(art.ship, android.graphics.Rect(0, sy, art.ship.width, sy + slice),
                    RectF(dx, bottom - 6f + row / 2f, w + dx, bottom - 6f + row / 2f + slice / 2f + .5f), pen.bitmap)
                row += slice
            }
            pen.bitmap.alpha = 255
            c.drawBitmap(art.ship, null, RectF(0f, top, w, top + h), pen.bitmap)
            sailWords(c, top, w / art.ship.width)
        }
    }

    /** The words are printed into the sail: same bulge, one slope, in front of the ropes. */
    private fun sailWords(c: Board, top: Float, scale: Float) {
        val l = line ?: return
        val visible = l.text.take(shown()).trim()
        if (visible.isEmpty()) return
        pen.text.typeface = pen.uncial
        val rows = fitted(l.text, pen.text, 96f, 660f, 3)
        var left = visible.length
        val part = rows.map { row -> row.take(left.coerceAtLeast(0)).also { left -= row.length + 1 } }
        val writing = pen.sail(rows, part)
        val n = 16
        val mesh = FloatArray((n + 1) * (n + 1) * 2)
        var i = 0
        for (r in 0..n) for (col in 0..n) {
            val u = col.toFloat() / n
            val v = r.toFloat() / n
            // One even slope, so no letter is squeezed: (262,222) (562,306) (562,456) (262,372).
            val x = 262f + 300f * u + 8f * sin(3.1416f * v)
            val y = 222f + 84f * u + 150f * v - 6f * sin(3.1416f * u)
            mesh[i++] = x * scale
            mesh[i++] = top + y * scale
        }
        c.drawBitmap(art.rigging, null, RectF(0f, top, art.rigging.width * scale, top + art.rigging.height * scale), pen.bitmap)
        c.drawBitmapMesh(writing, n, n, mesh, 0, null, 0, pen.bitmap)
    }

    private fun doorHalves(c: Board, x: Float, y: Float, w: Float, h: Float, open: Float) {
        val half = w / 2 * (1f - open)
        if (half < 1f) return
        c.drawBitmap(art.doors, android.graphics.Rect(0, 0, 360, 1280), RectF(x, y, x + half, y + h), pen.bitmap)
        c.drawBitmap(art.doors, android.graphics.Rect(360, 0, 720, 1280), RectF(x + w - half, y, x + w, y + h), pen.bitmap)
    }

    /** The gates rise from the horizon until they fill the whole screen. */
    private fun waves(c: Board, part: Part, s: Float) {
        backdrop(c, art.night)
        stars(c)
        val length = ((part.endMs - part.startMs) / 1000f).coerceIn(2f, 30f)
        val k = if (effects) seg(s / length, 0f, .85f) else 1f
        if (k < 1f) full(c) { water(c, 500f - 110f * sin(3.14f * k)) }
        val w = width * (.11f + .89f * k)
        val h = height * (.11f + .89f * k)
        val cy = height * (.66f - .16f * k)
        doorHalves(c, (width - w) / 2, cy - h / 2, w, h, 0f)
        page(c) { goldWords(c, 610f) }
    }

    private fun angels(c: Board, s: Float) {
        repeat(6) { i ->
            val open = if (effects) seg(s, .7f + i * .45f, 1f + i * .45f) else 1f
            val x = 37f + 57f * i
            image(c, art.angelClosed, x, 128f, 62f, alpha = 1f - open)
            image(c, art.angelOpen, x, 128f, 62f, alpha = open)
        }
    }

    private fun doorsRefrain(c: Board, s: Float) {
        sky(c)
        page(c) {
            parasol(c, 56f, 236f + 4f * sin(time * 3f), 112f, time * 55f)
            parasol(c, 304f, 236f + 4f * sin(time * 3f + 2f), 112f, -time * 55f)
            parasol(c, 180f, 228f + 4f * sin(time * 3f + 4f), 140f, time * 45f)
            angels(c, s)
            porters(c, .6f)
            goldWords(c, 455f)
        }
        if (effects && s > 4f) rain(c)
    }

    /** The throne and its canopy take the cover from top to bottom; the lyrics go into an old book. */
    private fun palace(c: Board, part: Part, s: Float) {
        full(c) { c.drawColor(0xFF28140A.toInt()) }
        page(c) {
            val extra = (height / min(width / 330f, height / 640f) - 640f).coerceAtLeast(0f)
            val tall = 390f + extra
            val k = tall / art.throne.height
            val left = 180f - art.throne.width * k / 2f
            c.drawBitmap(art.throne, null, RectF(left, -extra, left + art.throne.width * k, 390f), pen.bitmap)
            val worn = if (effects) seg(s, .4f, 2.6f) else 1f
            hanging(c, left, -extra, k, worn)
            manuscript(c, part)
        }
    }

    /** Drawn in the throne picture's own pixels: rod under the dais, woven border, fringe. */
    private fun hanging(c: Board, left: Float, top: Float, k: Float, unrolled: Float) {
        c.save()
        c.translate(left, top)
        c.scale(k, k)
        c.rotate(.7f * sin(time * 1.6f), 360f, 292f)
        val paint = pen.shape
        paint.style = Paint.Style.FILL
        paint.color = 0xFF96691E.toInt()
        c.drawRect(246f, 292f, 250f, 322f, paint)
        c.drawRect(470f, 292f, 474f, 322f, paint)
        val bottom = 322f + 270f * unrolled
        c.save()
        c.clipRect(200f, 322f, 520f, bottom)
        paint.color = 0x6E280F05
        c.drawRect(234f, 332f, 502f, 602f, paint)
        paint.color = 0xFFAC4426.toInt()
        c.drawRect(226f, 322f, 494f, 592f, paint)
        // The border is the woven band of the embroidered cloth, laid on the four sides.
        val w = art.cloth.width
        val h = art.cloth.height
        val band = android.graphics.Rect((w * .13f).toInt(), (h * .03f).toInt(), (w * .87f).toInt(), (h * .23f).toInt())
        repeat(4) { side ->
            c.save()
            c.rotate(90f * side, 360f, 457f)
            c.drawBitmap(art.cloth, band, RectF(226f, 322f, 494f, 342f), pen.bitmap)
            c.restore()
        }
        val cover = RectF(246f, 342f, 474f, 572f)
        paint.color = 0xFFF0C355.toInt()
        c.drawRect(243f, 339f, 477f, 575f, paint)
        c.drawBitmap(art.cover, null, cover, pen.bitmap)
        c.restore()
        // The rolled cloth and its fringe come down together.
        paint.color = 0xFFCD9832.toInt(); paint.strokeWidth = 2f
        for (x in 232..488 step 13) {
            for (dx in -4..4 step 4) c.drawLine(x.toFloat(), bottom + 6f, (x + dx).toFloat(), bottom + 27f, paint)
            c.drawCircle(x.toFloat(), bottom + 4f, 4f, paint)
        }
        paint.color = 0xFF785019.toInt()
        c.drawRect(214f, 317f, 506f, 326f, paint)
        paint.color = 0xFFF5CD64.toInt()
        c.drawRect(214f, 318f, 506f, 321f, paint)
        paint.color = 0xFFDEAA3C.toInt()
        listOf(212f, 248f, 472f, 508f).forEach { c.drawCircle(it, 322f, 8f, paint) }
        c.restore()
    }

    /** A word of the manuscript: where it sits, and where it comes from in the song. */
    private class Inked(val spread: Int, val row: Int, val x: Float, val text: String, val line: Int, val from: Int)

    /** The words flow from the left page to the right one, seven rows each, beside the drop cap at first. */
    private fun flow(sung: List<Int>, p: Paint): Pair<String, List<Inked>> {
        var cap = ""
        val words = mutableListOf<Inked>()
        var sheet = 0
        var row = 0
        var used = 0f
        sung.forEach { n ->
            Regex("\\S+").findAll(lines[n].text).forEach { match ->
                var word = match.value
                var from = match.range.first
                if (cap.isEmpty()) {
                    val at = word.indexOfFirst { it.isLetter() }
                    if (at >= 0) {
                        cap = word[at].uppercase()
                        word = word.substring(at + 1)
                        from += at + 1
                    }
                }
                if (word.isNotEmpty()) {
                    while (true) {
                        val indent = if (sheet == 0 && row < 2) 40f else 0f
                        val gap = if (used > 0f) p.measureText(" ") else 0f
                        val wide = p.measureText(word)
                        if (used == 0f || indent + used + gap + wide <= 140f) {
                            val x = (if (sheet % 2 == 0) 28f else 195f) + indent + used + gap
                            words += Inked(sheet / 2, row, x, word, n, from)
                            used += gap + wide
                            break
                        }
                        used = 0f
                        if (++row == 7) { row = 0; sheet++ }
                    }
                }
            }
        }
        return cap to words
    }

    private fun manuscript(c: Board, part: Part) {
        val p = pen.text
        p.shader = null; p.style = Paint.Style.FILL
        p.typeface = pen.uncial

        // A visit to the palace goes on through its silences: the book keeps what was written.
        var first = parts.indexOf(part)
        while (first > 0 && parts[first - 1].stage in listOf(Stage.PALACE, Stage.STELE, Stage.THREAD)) first--
        while (parts[first].stage != Stage.PALACE) first++
        val opened = parts[first].startMs
        var chant = 0
        var inside = false
        parts.take(first + 1).forEach {
            if (it.stage == Stage.PALACE) { if (!inside) chant++; inside = true }
            else if (it.stage != Stage.STELE && it.stage != Stage.THREAD) inside = false
        }

        val sung = lines.indices.filter {
            it <= active && lines[it].timeMs >= opened && lines[it].timeMs < part.endMs && lines[it].text.isNotBlank()
        }
        p.textSize = 18f
        val (cap, words) = flow(sung, p)
        val visible = shown()
        val written = words.filter { it.line != active || it.from < visible }
        val spread = written.lastOrNull()?.spread ?: 0

        /** One open double page. [writing] adds the red ink and the quill. */
        fun sheet(number: Int, writing: Boolean) {
            c.drawBitmap(art.parchment, null, RectF(0f, 390f, 360f, 640f), pen.bitmap)
            p.shader = null; p.style = Paint.Style.FILL; p.typeface = pen.uncial
            p.textAlign = Paint.Align.CENTER; p.textSize = 13f; p.color = 0xFF962814.toInt()
            c.drawText("Chant " + "I".repeat(chant.coerceIn(1, 3)), 97f, 420f, p)
            c.drawText("Le Palais", 266f, 420f, p)
            if (number == 0 && cap.isNotEmpty() && written.isNotEmpty()) {
                pen.shape.color = 0xFFC8963C.toInt()
                c.drawRect(24f, 432f, 64f, 475f, pen.shape)
                pen.shape.color = 0xFF912D19.toInt()
                c.drawRect(27f, 435f, 61f, 472f, pen.shape)
                p.textSize = 30f; p.color = 0xFFF5D282.toInt()
                p.textSize *= min(1f, 27f / p.measureText(cap).coerceAtLeast(1f))
                c.drawText(cap, 44f, 465f, p)
            }
            p.textAlign = Paint.Align.LEFT; p.textSize = 18f
            val last = written.lastOrNull { it.spread == number }
            written.filter { it.spread == number }.forEach { w ->
                val letters = if (w.line == active) (visible - w.from).coerceIn(0, w.text.length) else w.text.length
                val part2 = w.text.take(letters)
                val fresh = writing && w === last && w.line == active && visible < lines[active].text.length
                p.color = if (fresh) 0xFF962814.toInt() else 0xFF3A1E0C.toInt()
                // A word longer than a page is narrowed to stay on it.
                p.textScaleX = min(1f, 140f / p.measureText(w.text).coerceAtLeast(1f))
                val y = 449f + w.row * 24.1f
                c.drawText(part2, w.x, y, p)
                if (writing && w === last && effects) quill(c, w.x + p.measureText(part2), y)
                p.textScaleX = 1f
            }
        }

        // When both pages are full, the right one turns over.
        val top = written.firstOrNull { it.spread == spread }
        var turn = 1f
        if (effects && spread > 0 && top != null && top.line == active) {
            val l = lines[top.line]
            val next = lines.getOrNull(top.line + 1)?.timeMs ?: l.endMs ?: (l.timeMs + 4_000L)
            val starts = l.words.firstOrNull { it.endChar > top.from }?.startMs
                ?: (l.timeMs + (((next - l.timeMs) * .7f).coerceIn(300f, 4_000f) * top.from / l.text.length).toLong())
            turn = ((now - starts) / 600f).coerceIn(0f, 1f)
        }
        if (turn >= 1f) sheet(spread, true)
        else {
            val old = turn < .5f
            c.save(); c.clipRect(0f, 390f, 180f, 640f); sheet(spread - 1, false); c.restore()
            c.save(); c.clipRect(180f, 390f, 360f, 640f); sheet(spread, false); c.restore()
            c.save()
            c.scale(abs(cos(turn * 3.1416f)), 1f, 180f, 515f)
            c.clipRect(if (old) 180f else 0f, 398f, if (old) 360f else 180f, 632f)
            sheet(if (old) spread - 1 else spread, false)
            c.restore()
        }
    }

    private fun quill(c: Board, x: Float, y: Float) {
        val feather = Path().apply {
            moveTo(x + 8f, y - 4f); lineTo(x + 18f, y - 13f); lineTo(x + 34f, y - 18f)
            lineTo(x + 37f, y - 15f); lineTo(x + 27f, y - 8f); lineTo(x + 13f, y - 3f); close()
        }
        pen.shape.color = 0xFFF5EEDC.toInt()
        c.drawPath(feather, pen.shape)
        pen.shape.color = 0xFF82551F.toInt(); pen.shape.strokeWidth = 1.5f
        c.drawLine(x, y, x + 34f, y - 16f, pen.shape)
    }

    /** Aksum: the central stele takes the cover from the ground up while the caravan arrives. */
    private fun stele(c: Board, s: Float) {
        backdrop(c, art.stele)
        val worn = if (effects) seg(s, .3f, 4f) else 1f
        full(c) {
            if (worn > 0f) {
                val y = 640f * (1f - worn * .93f)
                c.save(); c.clipRect(0f, y, 360f, 640f)
                c.drawBitmap(art.steleWorn, null, RectF(0f, 0f, 360f, 640f), pen.bitmap)
                c.restore()
                if (worn < 1f) { pen.shape.color = 0xFFFFE8A0.toInt(); c.drawRect(95f, y - 1.5f, 265f, y + 1.5f, pen.shape) }
            }
        }
        page(c) { camel(c, -30f, 470f, 210f, time * 6f); camel(c, 180f, 474f, 210f, time * 6f + 2f) }
    }

    private fun aksoum(c: Board, s: Float) {
        stele(c, s)
        if (effects && s > 3f) rain(c)
        page(c) { goldWords(c, 612f) }
    }

    /** The last picture becomes an illumination, the page turns, the book closes on the cover. */
    private fun outro(c: Board, s: Float) {
        val t = if (effects) (s / 9f).coerceIn(0f, 1f) else 1f
        backdrop(c, art.dunes, (((.35f + .3f * t) * 255).toInt() shl 24))
        page(c) {
            val top = 195f
            val shrink = seg(t, 0f, .25f)
            val turn = seg(t, .3f, .52f)
            val close = seg(t, .58f, .82f)
            if (close < 1f) {
                c.save(); c.clipRect(0f, top, if (close > 0f) 180f else 360f, top + 250f)
                c.drawBitmap(art.parchment, null, RectF(0f, top, 360f, top + 250f), pen.bitmap)
                c.restore()
                val x = 30f * shrink
                val y = (top + 24f) * shrink
                val scale = 1f - shrink * (1f - 128f / 360f)
                c.save()
                c.translate(x, y); c.scale(scale, scale)
                c.clipRect(0f, 0f, 360f, 640f - 90f * shrink)
                c.drawBitmap(art.steleWorn, null, RectF(0f, 0f, 360f, 640f), pen.bitmap)
                c.restore()
            }
            val wide = abs(cos(turn * 3.1416f)) * 175f
            if (close == 0f && turn > 0f && turn < 1f) {
                pen.shape.color = 0xFFE2C28C.toInt()
                if (turn < .5f) c.drawRect(180f, top + 8f, 180f + wide, top + 242f, pen.shape)
                else c.drawRect(180f - wide, top + 8f, 180f, top + 242f, pen.shape)
            }
            if (close > 0f && close < 1f) {
                val w = abs(cos(close * 3.1416f)) * 180f
                if (close < .5f) {
                    c.drawBitmap(art.parchment, android.graphics.Rect(360, 0, 720, 500), RectF(180f, top, 180f + w, top + 250f), pen.bitmap)
                } else c.drawBitmap(art.leather, null, RectF(180f - w, top, 180f, top + 250f), pen.bitmap)
            }
            if (close >= 1f) {
                val grow = seg(t, .82f, .97f)
                val cx = 90f + 90f * grow
                val half = 90f * (1f + .45f * grow)
                repeat(4) { dot(c, 180f, 320f, 120f + it * 22f, ((grow * 26).toInt() shl 24) or 0xFFCD64) }
                c.drawBitmap(art.leather, null, RectF(cx - half, 320f - half * 25f / 18f, cx + half, 320f + half * 25f / 18f), pen.bitmap)
            }
        }
    }

    private fun goldThread(c: Board, t: Float, y: Float) {
        fun at(u: Float) = (-30f + 420f * u) to (y + 60f * sin(u * 7f) - 50f * u)
        val head = (t * 90).toInt()
        pen.shape.color = GOLD
        for (i in max(0, head - 45) until min(head, 90)) {
            val (x0, y0) = at(i / 90f)
            val (x1, y1) = at((i + 1) / 90f)
            pen.shape.strokeWidth = max(1f, 5f * (1f - (head - i) / 45f))
            c.drawLine(x0, y0, x1, y1, pen.shape)
        }
        if (head in 1..89) {
            val (x, hy) = at(head / 90f)
            pen.shape.strokeWidth = 2f
            c.drawLine(x - 12f, hy, x + 12f, hy, pen.shape)
            c.drawLine(x, hy - 12f, x, hy + 12f, pen.shape)
        }
    }

    private fun night(c: Board) { backdrop(c, art.dunes, 0xB3080514.toInt()); stars(c) }

    /** A short silence: only the gold thread crosses the sky. */
    private fun thread(c: Board, s: Float) {
        night(c)
        page(c) {
            val t = if (effects) s / 2.5f else .5f
            goldThread(c, t % 1.4f, 220f)
            goldThread(c, (t + .2f) % 1.4f, 265f)
        }
    }

    /** A long silence: a stele rises and the title is carved into it, chips flying. */
    private fun engraving(c: Board, part: Part, s: Float) {
        night(c)
        val length = ((part.endMs - part.startMs) / 1000f).coerceIn(4f, 20f)
        val t = if (effects) (s / length).coerceIn(0f, 1f) else 1f
        page(c) {
            goldThread(c, t / .25f, 160f)
            val w = 300f
            val h = w * art.steleCut.height / art.steleCut.width
            val up = seg(t, .08f, .35f)
            val top = 640f - h * up
            c.drawBitmap(art.steleCut, null, RectF(30f, top, 330f, top + h), pen.bitmap)
            val letters = title.trim().uppercase()
            if (letters.isEmpty()) return@page
            val cx = 30f + .505f * w
            val from = top + .415f * h
            val room = .29f * h
            val p = pen.text
            p.shader = null; p.style = Paint.Style.FILL; p.typeface = pen.uncial
            var rows = fitted(letters, p, 24f, 74f, 7)
            while (rows.size * p.textSize * 1.2f > room && p.textSize > 7f) rows = fitted(letters, p, p.textSize * .92f, 74f, 7)
            var carved = (((t - .4f) / .45f).coerceIn(0f, 1f) * rows.sumOf { it.length }).toInt()
            val first = from + (room - rows.size * p.textSize * 1.2f) / 2f + p.textSize
            rows.forEachIndexed { i, row ->
                val part2 = row.take(carved.coerceAtLeast(0))
                val x = cx - p.measureText(row) / 2f
                val y = first + i * p.textSize * 1.2f
                p.color = 0xFFFFF4D6.toInt(); c.drawText(part2, x + 1f, y + 2f, p)
                p.color = 0xFF5C3818.toInt(); c.drawText(part2, x, y, p)
                if (carved > 0 && carved < row.length) {
                    val tip = x + p.measureText(part2)
                    repeat(10) {
                        val angle = it * 1.7f + time * 9f
                        val r = 5f + it % 5 * 4f
                        dot(c, tip + r * cos(angle), y + r * sin(angle), 1.6f, if (it % 2 == 0) GOLD else 0xFFBEA078.toInt())
                    }
                }
                carved -= row.length
            }
        }
    }

    // ---- from one stop to the next

    private fun transition(c: Board, from: Part, to: Part, k: Float) {
        fun old() = scene(c, from, (to.startMs - from.startMs) / 1000f)
        fun new() = scene(c, to, k * TRANSITION / 1000f)
        fun fadeIn(alpha: Float) {
            val count = c.saveLayerAlpha(0f, 0f, width, height, (alpha.coerceIn(0f, 1f) * 255).toInt())
            new()
            c.restoreToCount(count)
        }
        val e = ease(k)
        when {
            // The parasol closes over the treasure, turns into the sun and opens on the desert.
            from.stage == Stage.INTRO -> {
                old()
                val hole = Path().apply { addCircle(width / 2, height * .4f, height * seg(k, .35f, 1f), Path.Direction.CW) }
                c.save(); c.clipPath(hole); new(); c.restore()
                page(c) { parasol(c, 180f, -160f + 400f * seg(k, 0f, .4f), 340f * (1f - .9f * seg(k, .45f, 1f)) * (1f - seg(k, .9f, 1f)), k * 220f) }
            }
            // The embroidered cloth flies off in the wind.
            from.stage == Stage.DESERT && to.stage == Stage.WIND -> {
                old(); fadeIn(e)
                page(c) {
                    c.save(); c.rotate(300f * e, 180f + 100f * e, 205f)
                    cloth(c, 180f + 180f * e, 205f - 120f * e, 330f * (1f - .85f * e))
                    c.restore()
                }
            }
            // A wave climbs the screen and brings the sea.
            to.stage == Stage.SEA -> {
                old()
                val edge = height * (1.05f - 1.15f * e)
                val path = Path().apply {
                    moveTo(0f, height)
                    var x = 0f
                    while (x <= width + 20f) { lineTo(x, edge + sin(x * .02f + k * 9f) * height * .02f); x += 16f }
                    lineTo(width, height); close()
                }
                c.save(); c.clipPath(path); new(); c.restore()
                pen.shape.style = Paint.Style.STROKE; pen.shape.strokeWidth = 5f; pen.shape.color = GOLD
                c.drawPath(path, pen.shape)
                pen.shape.style = Paint.Style.FILL
            }
            // The gates open on the richer procession.
            from.stage == Stage.WAVES -> {
                new()
                doorHalves(c, 0f, 0f, width, height, e)
            }
            // The big parasol sweeps the palace in.
            to.stage == Stage.PALACE -> {
                old(); fadeIn(seg(k, .45f, 1f))
                page(c) { if (k < .7f) parasol(c, 180f, 280f, 200f + 700f * e, 180f * e) }
            }
            // The gold thread leaves the book and leads to Aksum.
            to.stage == Stage.AKSOUM -> {
                old(); fadeIn(e)
                page(c) { goldThread(c, k * 1.4f, 340f) }
            }
            to.stage == Stage.OUTRO -> new()
            else -> { old(); fadeIn(e) }
        }
    }
}
