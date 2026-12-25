package com.gagmusic.app.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import coil.request.SuccessResult
import coil.request.ImageRequest
import coil.imageLoader
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.gagmusic.app.R
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*
import kotlin.random.Random

private val Ink = Color(0xFF17081F)
private val Spray = listOf(Color(0xFFFF4DA6), Color(0xFFFFD800), Color(0xFF5BCEFA), Color(0xFF3BE06B), Color(0xFFC46BE0))

internal const val COVER_PIECES = 9
private const val FLIGHT = 700L

/** Sticker places around the edges, as fractions of the screen. */
private val Margins = listOf(Offset(.08f, .2f), Offset(.92f, .17f), Offset(.075f, .47f), Offset(.925f, .42f),
    Offset(.08f, .71f), Offset(.92f, .68f), Offset(.16f, .945f), Offset(.84f, .95f), Offset(.5f, .962f), Offset(.925f, .83f))

/** A moment when one piece of the cover is taped back ([home]) or torn off again. */
internal class Repair(val time: Long, val home: Boolean)

/**
 * The life of each torn piece along the song. The first verse rebuilds the whole cover, the later
 * ones lose its corners again, and every chorus finds it complete.
 */
internal fun repairPlan(starts: LongArray, chorus: BooleanArray, end: Long): List<List<Repair>> {
    val plan = List(COVER_PIECES) { mutableListOf<Repair>() }
    // A song opening on its chorus starts with a whole cover.
    if (chorus.firstOrNull() == true) plan.forEach { it.add(Repair(starts[0], true)) }
    var first = 0
    var verses = 0
    while (first < starts.size) {
        var after = first
        while (after < starts.size && chorus[after] == chorus[first]) after++
        if (!chorus[first]) {
            val from = starts[first]
            val until = if (after < starts.size) starts[after] else end
            val missing = if (verses == 0 && first == 0) listOf(4, 0, 8, 2, 6, 1, 7, 3, 5) else listOf(0, 8, 2, 6)
            val count = after - first
            val early = missing.size - 2
            // The last piece lands early enough for its glue to be seen before the poster opens.
            val latest = until - 2_000L
            val opening = if (first > 0) from + 900L + FLIGHT + 90L * missing.lastIndex else from
            // Never two pieces at once: each one gets its own moment, unless the verse is too short.
            val gap = ((latest - opening) / missing.lastIndex).coerceIn(0L, 1_600L)
            val arrivals = LongArray(missing.size)
            var following = latest + gap
            for (k in missing.indices.reversed()) {
                val wanted = if (k < early) starts[first + k * count / early] else latest
                // Torn off once the poster has folded back.
                val floor = if (first > 0) from + 900L + 90L * k + FLIGHT else from
                following = minOf(wanted, following - gap).coerceAtLeast(floor)
                arrivals[k] = following.coerceAtMost(until - FLIGHT - 100L)
            }
            // Lines that open a verse can hold several pieces: push them apart.
            for (k in 1..missing.lastIndex) {
                arrivals[k] = maxOf(arrivals[k], arrivals[k - 1] + gap).coerceAtMost(until - FLIGHT - 100L)
            }
            missing.forEachIndexed { k, piece ->
                if (first > 0) plan[piece].add(Repair(minOf(from + 900L + 90L * k, arrivals[k] - 1L), false))
                plan[piece].add(Repair(arrivals[k], true))
            }
            verses++
        }
        first = after
    }
    return plan
}

/** 0 while the piece is lost somewhere on the wall, 1 once it is back in the cover. */
private fun homeward(moves: List<Repair>, now: Long, moving: Boolean): Float {
    val last = moves.lastOrNull { it.time <= now }
        ?: return if (moves.firstOrNull()?.home == false) 1f else 0f
    val t = if (moving) clamp((now - last.time) / FLIGHT.toFloat()) else 1f
    return if (last.home) overshoot(t) else 1f - easeInOut(t)
}

/** One tear shared by the pieces [a] and [b], in the same unit square as their outlines. */
private class Seam(val a: Int, val b: Int, val points: List<Offset>)
private class Torn(val pieces: List<List<Offset>>, val seams: List<Seam>)

/** Nine pieces in a square of side 1. Neighbours share the same fine, irregular tear. */
private fun tearCover(): Torn {
    val random = Random(9)
    fun jag(a: Offset, b: Offset, inner: Boolean): List<Offset> {
        val side = Offset(-(b.y - a.y), b.x - a.x)
        // A slow wander carries the tear, small teeth roughen it.
        val wander = List(5) { if (it == 0 || it == 4) 0f else (random.nextFloat() - .5f) * .13f }
        return List(16) {
            val t = it / 16f
            val at = (t * 4f).toInt()
            val slow = wander[at] + (wander[at + 1] - wander[at]) * (t * 4f - at)
            val teeth = if (it == 0) 0f else (random.nextFloat() - .5f) * .05f
            a + (b - a) * t + if (inner) side * (slow + teeth) else Offset.Zero
        } + b
    }
    val grid = List(4) { r -> List(4) { c ->
        Offset(c / 3f + if (c in 1..2) (random.nextFloat() - .5f) * .08f else 0f,
            r / 3f + if (r in 1..2) (random.nextFloat() - .5f) * .08f else 0f)
    } }
    val across = List(4) { r -> List(3) { c -> jag(grid[r][c], grid[r][c + 1], r in 1..2) } }
    val down = List(3) { r -> List(4) { c -> jag(grid[r][c], grid[r + 1][c], c in 1..2) } }
    val pieces = List(COVER_PIECES) {
        val r = it / 3
        val c = it % 3
        across[r][c] + down[r][c + 1] + across[r + 1][c].asReversed() + down[r][c].asReversed()
    }
    val seams = buildList {
        for (r in 0..2) for (c in 1..2) add(Seam(r * 3 + c - 1, r * 3 + c, down[r][c]))
        for (r in 1..2) for (c in 0..2) add(Seam(r * 3 - 3 + c, r * 3 + c, across[r][c]))
    }
    return Torn(pieces, seams)
}

/** Where the lost pieces wait, as fractions of the hole they belong to. */
private val Lost = listOf(Offset(.17f, .47f), Offset(.83f, .45f), Offset(.18f, .63f), Offset(.82f, .62f), Offset(.5f, .57f),
    Offset(.36f, .72f), Offset(.66f, .74f), Offset(.39f, .87f), Offset(.62f, .88f))

/**
 * The dark empty middle of each wall, traced on the picture (fractions of its width and height),
 * clockwise from the top left. The cover is cut to this shape so it never hides the decorations.
 */
private val WallHole = listOf(.34f to .14f, .50f to .145f, .62f to .16f, .70f to .20f, .78f to .22f, .89f to .23f,
    .88f to .32f, .86f to .41f, .91f to .49f, .89f to .57f, .91f to .66f, .90f to .73f, .86f to .79f, .74f to .84f,
    .66f to .91f, .50f to .93f, .36f to .90f, .27f to .85f, .13f to .79f, .12f to .70f, .13f to .61f, .10f to .52f,
    .10f to .42f, .15f to .35f, .12f to .25f, .20f to .18f)
private val PartyHole = listOf(.36f to .16f, .48f to .135f, .59f to .14f, .60f to .20f, .72f to .22f, .80f to .245f,
    .82f to .31f, .80f to .37f, .85f to .40f, .82f to .46f, .89f to .50f, .89f to .58f, .79f to .63f, .81f to .71f,
    .71f to .78f, .64f to .87f, .54f to .90f, .46f to .885f, .40f to .83f, .31f to .78f, .23f to .73f, .14f to .69f,
    .17f to .64f, .12f to .59f, .13f to .50f, .15f to .43f, .13f to .37f, .21f to .29f, .16f to .235f, .22f to .20f)

/** The same number of points along both holes, with torn teeth, so one can glide into the other. */
private fun resample(shape: List<Pair<Float, Float>>, count: Int = 96): List<Offset> {
    val points = shape.map { Offset(it.first, it.second) }
    val lengths = points.indices.map { (points[(it + 1) % points.size] - points[it]).getDistance() }
    val step = lengths.sum() / count
    val random = Random(31)
    var edge = 0
    var walked = 0f
    return List(count) {
        val goal = it * step
        while (edge < points.lastIndex && walked + lengths[edge] < goal) walked += lengths[edge++]
        val t = ((goal - walked) / lengths[edge]).coerceIn(0f, 1f)
        val at = points[edge] + (points[(edge + 1) % points.size] - points[edge]) * t
        at + Offset((random.nextFloat() - .5f) * .012f, (random.nextFloat() - .5f) * .007f)
    }
}

private fun inside(point: Offset, shape: List<Offset>): Boolean {
    var odd = false
    var j = shape.lastIndex
    for (i in shape.indices) {
        val a = shape[i]
        val b = shape[j]
        if ((a.y > point.y) != (b.y > point.y) && point.x < (b.x - a.x) * (point.y - a.y) / (b.y - a.y) + a.x) odd = !odd
        j = i
    }
    return odd
}

private fun outline(points: List<Offset>, left: Float, top: Float, width: Float, height: Float) = Path().apply {
    points.forEachIndexed { i, p ->
        val x = left + p.x * width
        val y = top + p.y * height
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** Fills a rectangle with the cover, cropped from its middle so it is never distorted. */
private fun DrawScope.cropped(image: ImageBitmap, left: Float, top: Float, width: Float, height: Float, alpha: Float = 1f) {
    if (width < 1f || height < 1f) return
    val ratio = max(width / image.width, height / image.height)
    val w = (width / ratio).roundToInt().coerceIn(1, image.width)
    val h = (height / ratio).roundToInt().coerceIn(1, image.height)
    drawImage(image, IntOffset((image.width - w) / 2, (image.height - h) / 2), IntSize(w, h),
        IntOffset(left.roundToInt(), top.roundToInt()), IntSize(width.roundToInt(), height.roundToInt()), alpha = clamp(alpha))
}

private fun clamp(v: Float) = v.coerceIn(0f, 1f)
private fun easeOut(v: Float) = 1f - (1f - v).pow(3)
private fun easeInOut(v: Float) = v * v * (3f - 2f * v)
/** Goes slightly past the target, then settles. */
private fun overshoot(v: Float): Float { val x = v - 1f; return 1f + 2.7f * x * x * x + 1.7f * x * x }

private class ZineArt(
    val wall: ImageBitmap, val party: ImageBitmap,
    val papers: List<ImageBitmap>, val tapes: List<ImageBitmap>, val stickers: List<ImageBitmap>,
    val people: List<ImageBitmap>, val face: Typeface,
)

@Composable
private fun rememberZineArt(): ZineArt {
    val context = LocalContext.current
    @Composable fun load(id: Int) = ImageBitmap.imageResource(id)
    val wall = load(R.drawable.zine_wall)
    val party = load(R.drawable.zine_party)
    // Only the horizontal strips: the two upright ones would be crushed behind a word.
    val papers = listOf(load(R.drawable.zine_paper0), load(R.drawable.zine_paper2), load(R.drawable.zine_paper3),
        load(R.drawable.zine_paper4), load(R.drawable.zine_paper6), load(R.drawable.zine_paper7))
    val tapes = listOf(load(R.drawable.zine_piece0), load(R.drawable.zine_piece1), load(R.drawable.zine_piece2),
        load(R.drawable.zine_piece3), load(R.drawable.zine_piece4), load(R.drawable.zine_piece5))
    val stickers = listOf(load(R.drawable.zine_piece6), load(R.drawable.zine_piece7), load(R.drawable.zine_piece8),
        load(R.drawable.zine_piece9), load(R.drawable.zine_piece10), load(R.drawable.zine_piece11),
        load(R.drawable.zine_piece12), load(R.drawable.zine_piece13), load(R.drawable.zine_piece14))
    val people = listOf(load(R.drawable.zine_person0), load(R.drawable.zine_person1),
        load(R.drawable.zine_person2), load(R.drawable.zine_person3))
    return remember(wall) {
        val face = runCatching { ResourcesCompat.getFont(context, R.font.righteous) }.getOrNull() ?: Typeface.DEFAULT_BOLD
        ZineArt(wall, party, papers, tapes, stickers, people, face)
    }
}

private class Placed(val text: String, val x: Float, val row: Int, val width: Float, val start: Long)
private class Page(val words: List<Placed>, val rows: Int, val size: Float)

/** Lays the whole line out at once, so no word ever moves while the others arrive. */
private fun page(lines: List<LyricLine>, index: Int, paint: Paint, width: Float, biggest: Float, gap: Float): Page {
    val line = lines.getOrNull(index) ?: return Page(emptyList(), 0, biggest)
    val found = Regex("\\S+").findAll(line.text).toList()
    val nextAt = lines.getOrNull(index + 1)?.timeMs ?: line.endMs ?: (line.timeMs + 4000L)
    val span = ((nextAt - line.timeMs) * .7f).coerceIn(300f, 4000f)
    var size = biggest
    while (true) {
        paint.textSize = size
        val widths = found.map { paint.measureText(it.value) }
        val space = size * gap
        val rows = mutableListOf(mutableListOf<Int>())
        var used = 0f
        widths.forEachIndexed { i, w ->
            if (rows.last().isNotEmpty() && used + w > width) { rows.add(mutableListOf()); used = 0f }
            rows.last().add(i)
            used += w + space
        }
        if (size > biggest * .4f && (rows.size > 4 || widths.any { it > width })) { size *= .9f; continue }
        val placed = mutableListOf<Placed>()
        rows.forEachIndexed { r, row ->
            val total = row.sumOf { widths[it].toDouble() }.toFloat() + space * (row.size - 1)
            var x = -total / 2
            for (i in row) {
                val word = found[i]
                val real = line.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
                val start = (real?.startMs ?: (line.timeMs + (span * word.range.first / line.text.length).toLong()))
                    .coerceIn(line.timeMs, line.timeMs + span.toLong())
                placed.add(Placed(word.value, x, r, widths[i], start))
                x += widths[i] + space
            }
        }
        return Page(placed, rows.size, size)
    }
}

private fun DrawScope.picture(image: ImageBitmap, left: Float, top: Float, width: Float, height: Float, alpha: Float = 1f,
                              filter: ColorFilter? = null) {
    if (width < 1f || height < 1f || alpha <= 0f) return
    drawImage(image, dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
        dstSize = IntSize(width.roundToInt(), height.roundToInt()), alpha = clamp(alpha), colorFilter = filter)
}

/** Fills the screen without distorting, like a wallpaper. */
private fun DrawScope.wallpaper(image: ImageBitmap, zoom: Float = 1f, alpha: Float = 1f) {
    val ratio = max(size.width / image.width, size.height / image.height) * zoom
    val w = image.width * ratio
    val h = image.height * ratio
    picture(image, (size.width - w) / 2, (size.height - h) / 2, w, h, alpha)
}

/** A sticker or cut-out centred on a point, with its own proportions. */
private fun DrawScope.piece(image: ImageBitmap, center: Offset, width: Float, degrees: Float = 0f, grow: Float = 1f, alpha: Float = 1f) {
    val w = width * grow
    val h = w * image.height / image.width
    rotate(degrees, center) { picture(image, center.x - w / 2, center.y - h / 2, w, h, alpha) }
}

private fun DrawScope.write(text: String, x: Float, baseline: Float, paint: Paint, color: Color, alpha: Float = 1f,
                            outline: Float = 0f, edge: Color = Color.White) {
    val canvas = drawContext.canvas.nativeCanvas
    paint.shader = null
    if (outline > 0f) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = outline
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = edge.copy(alpha = clamp(alpha)).toArgb()
        canvas.drawText(text, x, baseline, paint)
    }
    paint.style = Paint.Style.FILL
    paint.color = color.copy(alpha = clamp(alpha)).toArgb()
    canvas.drawText(text, x, baseline, paint)
}

/** Everything needed to draw one instant of the song: nothing ever cuts, everything moves. */
private class Zine(
    val art: ZineArt, val cover: ImageBitmap, val lines: List<LyricLine>, val chorus: BooleanArray,
    val plan: List<List<Repair>>, val torn: Torn, val holes: Pair<List<Offset>, List<Offset>>, val title: String,
    val letters: MutableMap<String, List<Offset>>, val end: Long, val active: Int, val now: Long,
    val energy: Float, val moving: Boolean, val paint: Paint,
) {
    private fun progress(since: Long, duration: Float) = if (moving) clamp((now - since) / duration) else if (now >= since) 1f else 0f
    /** Hand-made jitter: the angle only changes eight times a second, like stop motion. */
    private fun jitter(seed: Int) = if (moving) (Random(seed * 31 + (now / 125).toInt()).nextFloat() - .5f) else 0f

    private fun sectionStart(index: Int): Int {
        var first = index
        while (first > 0 && chorus[first - 1] == chorus[index]) first--
        return first
    }

    private fun variant(index: Int): Int {
        val first = sectionStart(index)
        val before = (1..first).count { chorus[it] != chorus[it - 1] && chorus[it] == chorus[index] }
        return if (chorus[index]) before % 2 else (before + (index - first) / 4) % 3
    }

    fun DrawScope.frame() {
        val w = size.width
        val h = size.height
        val index = active.coerceIn(0, max(0, lines.lastIndex))
        val line = lines.getOrNull(index)
        val started = line != null && now >= line.timeMs
        val first = if (line != null) sectionStart(index) else 0
        val since = lines.getOrNull(first)?.timeMs ?: 0L
        val inChorus = started && chorus[index]
        val wasChorus = first > 0 && chorus[first - 1]
        // 0 is the torn cover of the verses, 1 the giant poster of the choruses.
        val change = if (moving) easeInOut(progress(since, 900f)) else 1f
        val m = when { inChorus -> if (wasChorus) 1f else change; started && wasChorus -> 1f - change; else -> 0f }
        val chorusFirst = when { inChorus -> first; wasChorus -> sectionStart(first - 1); else -> -1 }
        val finale = chorusFirst > 0 && (chorusFirst + 1 until lines.size).none { chorus[it] && !chorus[it - 1] } &&
            (0 until chorusFirst).any { chorus[it] }

        // The last second and a half before a chorus: the cover trembles and its scars light up.
        var next = index + 1
        while (next < lines.size && chorus[next] == chorus[index]) next++
        val build = if (!inChorus && started && next < lines.size && moving) clamp(1f - (lines[next].timeMs - now) / 1_600f) else 0f
        val glow = if (inChorus) 1f - m else build

        // Silences and the end of the song make room for the cover.
        val nextAt = lines.getOrNull(index + 1)?.timeMs ?: end
        val quiet = started && line != null && line.text.isBlank() && nextAt - line.timeMs >= 2_000L
        val silence = if (quiet) easeInOut(progress(line!!.timeMs, 700f)) * clamp((nextAt - now) / 700f) else 0f
        val ending = if (line != null) easeInOut(progress(end, 900f)) else 0f
        val calm = max(silence, ending)

        val wallZoom = 1.04f + if (moving) .02f * sin(now / 2600f) else 0f
        wallpaper(art.wall, wallZoom)
        val beat = if (moving) abs(sin(now / 159f)) * (.25f + energy) else 0f
        val partyZoom = 1.03f + beat.coerceAtMost(1f) * .02f
        if (m > 0f) {
            wallpaper(art.party, partyZoom, m)
            drawRect(Ink.copy(alpha = .28f * m))
        }
        if (finale) prideWall(lines[chorusFirst].timeMs, m)
        // The hole follows its wall, and glides from one wall's shape to the other.
        val from = onScreen(holes.first, art.wall, wallZoom)
        val to = onScreen(holes.second, art.party, partyZoom)
        val hole = from.indices.map { from[it] + (to[it] - from[it]) * m }
        repairedCover(hole, m, glow, calm, started)
        if (!quiet && ending == 0f && started) people(index, 1f - m)

        if (m > 0f) burst(lines[chorusFirst].timeMs, m, variant(chorusFirst))
        if (silence > 0f) stickerTitle(line!!.timeMs, silence)
        if (ending > 0f) piece(art.stickers[8], Offset(w * .7f, h * .7f), w * .3f, -8f,
            grow = 2.4f - 1.4f * easeOut(progress(end + 900L, 350f)), alpha = progress(end + 900L, 200f))

        if (!started || ending > 0f) return
        // The finished words are torn off and fall while the new ones arrive, whatever the change.
        val gone = progress(line!!.timeMs, 320f)
        if (gone < 1f && index > 0 && lines[index - 1].text.isNotBlank()) {
            val old = variant(index - 1)
            translate(top = easeOut(gone) * gone * h * .5f) {
                if (chorus[index - 1]) chorusWords(index - 1, old, 1f - gone, gone * 14f)
                else verseWords(index - 1, old, 1f - gone, gone * 14f)
            }
        }
        if (inChorus) chorusWords(index, variant(index), 1f, 0f) else verseWords(index, variant(index), 1f, 0f)
    }

    /** Where a point of the wall picture lands once the picture fills the screen. */
    private fun DrawScope.onScreen(shape: List<Offset>, image: ImageBitmap, zoom: Float): List<Offset> {
        val ratio = max(size.width / image.width, size.height / image.height) * zoom
        val w = image.width * ratio
        val h = image.height * ratio
        return shape.map {
            Offset(((size.width - w) / 2 + it.x * w).coerceIn(size.width * .025f, size.width * .975f),
                ((size.height - h) / 2 + it.y * h).coerceAtLeast(size.height * .135f))
        }
    }

    /** When the piece last touched down, or null while it is away. */
    private fun landed(piece: Int): Long? {
        val last = plan[piece].lastOrNull { it.time <= now } ?: return null
        return if (last.home) last.time + FLIGHT else null
    }

    /** The star of the show: torn pieces come home, are glued, and fill the empty middle of the wall. */
    private fun DrawScope.repairedCover(hole: List<Offset>, m: Float, glow: Float, calm: Float, started: Boolean) {
        val w = size.width
        val left = hole.minOf { it.x }
        val top = hole.minOf { it.y }
        val width = hole.maxOf { it.x } - left
        val height = hole.maxOf { it.y } - top
        val centre = Offset(left + width / 2, top + height / 2)
        val edge = outline(hole, 0f, 0f, 1f, 1f)
        val shake = if (moving) sin(now / 38f) * .5f * glow * (1f - m) else 0f
        val moves = List(COVER_PIECES) { homeward(plan[it], now, moving) }
        val filled = max(m, moves.sumOf { clamp(it).toDouble() }.toFloat() / COVER_PIECES)

        rotate(shake, centre) {
            if (m > 0f) {
                clipPath(edge) {
                    cropped(cover, left, top, width, height)
                    // Soft creases, only while the paper is changing shape.
                    val fold = sin(m * PI.toFloat())
                    if (fold > .01f) for (i in 1..2) {
                        val y = top + height * i / 3
                        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .3f * fold),
                            Color.White.copy(alpha = .25f * fold), Color.Transparent), y - w * .05f, y + w * .05f),
                            Offset(left, y - w * .05f), Size(width, w * .1f))
                    }
                }
                // The tears heal as the poster opens.
                if (m < 1f) clipPath(edge) {
                    torn.seams.forEach {
                        drawPath(line(it.points, left, top, width, height), Color(0xFFF7F1E6), alpha = .6f * (1f - m), style = Stroke(w * .004f))
                    }
                }
            } else {
                torn.pieces.forEachIndexed { i, points ->
                    val p = moves[i]
                    val away = (1f - p).coerceIn(-.1f, 1f)
                    val whole = outline(points, left, top, width, height)
                    val path = Path.combine(PathOperation.Intersect, edge, whole)
                    val home = path.getBounds().center
                    val random = Random(i * 41 + 3)
                    val drift = if (moving) Offset(sin(now / 1100f + i) * w * .012f, cos(now / 900f + i * 2) * w * .014f) else Offset.Zero
                    val lost = Offset(left + width * Lost[i].x, top + height * Lost[i].y) + drift
                    val at = home + (lost - home) * (1f - p)
                    // It presses into the glue when it touches down.
                    val press = landed(i)?.let { sin(progress(it, 260f) * PI.toFloat()) } ?: 0f
                    val small = 1f - .68f * away.coerceAtLeast(0f) - .02f * press
                    translate(at.x - home.x, at.y - home.y) {
                        rotate((random.nextFloat() - .5f) * 100f * away, home) {
                            scale(small, small, home) {
                                translate(w * .008f, w * .014f) { drawPath(path, Color.Black, alpha = .45f * clamp(away * 3f)) }
                                clipPath(path) { cropped(cover, left, top, width, height, .75f + .25f * clamp(p)) }
                                // White paper fibres along the tear, thinner once it is glued.
                                drawPath(path, Color(0xFFF7F1E6), alpha = .55f + .4f * clamp(away), style = Stroke(w * (.004f + .012f * clamp(away))))
                            }
                        }
                    }
                }
                glue(hole, left, top, width, height)
            }
            // A dark halo behind the words only, never a veil over the whole cover.
            val dim = max(.5f * filled, .6f * calm)
            if (started && dim > 0f) clipPath(edge) {
                val middle = Offset(w / 2, size.height * (.36f + .11f * m))
                drawRect(Brush.radialGradient(listOf(Ink.copy(alpha = dim), Ink.copy(alpha = dim * .5f), Color.Transparent),
                    middle, w * .62f), Offset(left, top), Size(width, height))
            }
            // The torn rim of the wall around the hole.
            drawPath(edge, Color(0xFFF7F1E6), alpha = .2f + .65f * filled, style = Stroke(w * (.005f + .004f * filled)))
            if (glow > 0f) drawPath(edge, Brush.sweepGradient(Spray + Spray.first(), centre), alpha = glow, style = Stroke(w * .014f))
        }
    }

    private fun line(points: List<Offset>, left: Float, top: Float, width: Float, height: Float) = Path().apply {
        points.forEachIndexed { i, p ->
            if (i == 0) moveTo(left + p.x * width, top + p.y * height) else lineTo(left + p.x * width, top + p.y * height)
        }
    }

    /** A drop of liquid glue at each end of every mended tear: it falls, squashes, shines, drips and dries. */
    private fun DrawScope.glue(hole: List<Offset>, left: Float, top: Float, width: Float, height: Float) {
        val w = size.width
        torn.seams.forEachIndexed { s, seam ->
            val first = landed(seam.a) ?: return@forEachIndexed
            val second = landed(seam.b) ?: return@forEachIndexed
            // The drop is on its way just before the last piece touches down.
            val since = max(first, second) - 200L
            if (now < since) return@forEachIndexed
            val age = if (moving) (now - since).toFloat() else 10_000f
            val points = seam.points.map { Offset(left + it.x * width, top + it.y * height) }
            val kept = points.indices.filter { inside(points[it], hole) }
            if (kept.size < 6) return@forEachIndexed
            intArrayOf(kept[2], kept[kept.size - 3]).forEachIndexed { k, i ->
                val along = points[min(i + 1, points.lastIndex)] - points[max(i - 1, 0)]
                val angle = atan2(along.y, along.x) * 180f / PI.toFloat()
                val random = Random(s * 17 + k)
                val r = w * (.014f + random.nextFloat() * .005f)
                val fall = easeOut(clamp(age / 200f))
                val squash = easeOut(clamp((age - 200f) / 160f))
                val wobble = sin(clamp((age - 360f) / 380f) * 2f * PI.toFloat()) * .14f
                val dry = clamp((age - 2_800f) / 3_000f)
                val at = points[i] - Offset(0f, w * .05f * (1f - fall))
                val long = r * (1f + .9f * squash + wobble)
                val thick = r * (1f - .35f * squash - wobble * .6f)
                val body = Color(0xFFF4F0E6)
                val alpha = (.96f - .46f * dry) * clamp(age / 90f)
                // The drip hangs from under the drop and stretches slowly.
                val drip = easeOut(clamp((age - 520f) / 2_200f))
                if (drip > 0f) {
                    val reach = w * (.02f + random.nextFloat() * .035f) * drip
                    val end = points[i] + Offset(0f, thick * .5f + reach)
                    drawLine(body, points[i], end, r * .55f, StrokeCap.Round, alpha = alpha)
                    drawCircle(body, r * .46f, end, alpha = alpha)
                    drawCircle(Color.White, r * .13f, end - Offset(r * .14f, r * .14f), alpha = 1f - .6f * dry)
                }
                rotate(angle * squash, at) {
                    drawOval(Color.Black, at - Offset(long, thick) + Offset(w * .003f, w * .006f), Size(long * 2, thick * 2), alpha = .3f * alpha)
                    drawOval(body, at - Offset(long, thick), Size(long * 2, thick * 2), alpha = alpha)
                    drawOval(Color(0xFFD9CCEB), at - Offset(long * .7f, thick * .05f), Size(long * 1.4f, thick * .8f), alpha = .5f * alpha)
                    drawOval(Color.White, at - Offset(long * .6f, thick * .7f), Size(long * .62f, thick * .55f), alpha = 1f - .6f * dry)
                }
                // A glint runs through the wet glue.
                val glint = sin(clamp((age - 260f) / 520f) * PI.toFloat())
                if (glint > 0f) {
                    drawLine(Color.White, at - Offset(r * 1.9f * glint, 0f), at + Offset(r * 1.9f * glint, 0f), r * .14f, StrokeCap.Round, alpha = glint)
                    drawLine(Color.White, at - Offset(0f, r * 1.9f * glint), at + Offset(0f, r * 1.9f * glint), r * .14f, StrokeCap.Round, alpha = glint)
                }
            }
        }
    }

    /** The cut-out people of the verses slide away when the poster opens, and come back after. */
    private fun DrawScope.people(index: Int, presence: Float) {
        if (presence <= 0f || chorus[index]) return
        val w = size.width
        val h = size.height
        val who = (index / 2) % art.people.size
        val entry = progress(lines[index - index % 2].timeMs, 520f)
        val side = if (who % 2 == 0) -1f else 1f
        val person = art.people[who]
        val tall = h * (if (variant(index) == 2) .27f else .23f)
        val wide = tall * person.width / person.height
        val x = w * (.5f + side * .34f) + side * (1f - overshoot(entry)) * w * .5f
        val bounce = if (moving) abs(sin(now / 250f)) * h * .006f * (.3f + energy) else 0f
        rotate(side * (1f - entry) * 14f + jitter(who) * 1.6f, Offset(x, h)) {
            picture(person, x - wide / 2, h - tall * .97f - bounce + (1f - presence) * tall, wide, tall, presence)
        }
    }

    /** Stickers pop out of the cover to their own place in the margins, always whole. */
    private fun DrawScope.burst(since: Long, m: Float, variant: Int) {
        val w = size.width
        val h = size.height
        val spots = if (variant == 1) Margins else Margins.take(8)
        spots.forEachIndexed { i, spot ->
            val out = progress(since + 350L + i * 70L, 620f)
            if (out <= 0f) return@forEachIndexed
            val at = center + (Offset(w * spot.x, h * spot.y) - center) * easeOut(out)
            val sway = if (moving) sin(now / 420f + i * 1.7f) * 9f else 0f
            val beat = if (moving) abs(sin(now / 159f + i % 2 * 1.57f)) * energy * .14f else 0f
            val image = art.stickers[(i + variant * 3) % art.stickers.size]
            // Fitted in a square, so a tall sticker is no bigger than a wide one.
            val fit = w * .11f * min(1f, image.width.toFloat() / image.height)
            piece(image, at, fit, sway + (1f - out) * 180f, grow = overshoot(out) + beat, alpha = m * clamp(out * 3f))
        }
    }

    /** Last chorus: hundreds of little posters cover the wall, spreading from the cover outwards. */
    private fun DrawScope.prideWall(since: Long, m: Float) {
        val w = size.width
        val h = size.height
        val cell = w / 9f
        val rows = (h / cell).toInt() + 1
        val random = Random(2024)
        for (r in 0 until rows) for (c in 0 until 9) {
            val at = Offset((c + .5f) * cell, (r + .5f) * cell)
            val turn = (random.nextFloat() - .5f) * 16f
            val color = Spray[random.nextInt(Spray.size)]
            val reach = (at - center).getDistance() / hypot(w, h)
            val pop = progress(since + 500L + (reach * 3_200L).toLong(), 320f)
            if (pop <= 0f) continue
            val side = cell * .9f * overshoot(pop)
            rotate(turn, at) {
                drawRect(Color.White, at - Offset(side / 2, side / 2), Size(side, side), alpha = m)
                drawRect(color, at - Offset(side * .42f, side * .42f), Size(side * .84f, side * .84f), alpha = m)
            }
        }
    }

    /** During a silence the stickers fly in and write the title. */
    private fun DrawScope.stickerTitle(since: Long, presence: Float) {
        val w = size.width
        val h = size.height
        val points = letters.getOrPut("${w.toInt()}x${h.toInt()}") {
            val all = constellation(title, w, h * .7f).flatten()
            val every = max(1, all.size / 90)
            all.filterIndexed { i, _ -> i % every == 0 }
        }
        points.forEachIndexed { i, point ->
            val random = Random(i * 7 + 1)
            val from = Offset(random.nextFloat() * w, if (i % 2 == 0) -w * .1f else h + w * .1f)
            val fly = overshoot(progress(since + 200L + i * 9L, 800f))
            val at = from + (point - from) * fly
            piece(art.stickers[i % art.stickers.size], at, w * .042f, (1f - fly) * 200f + jitter(i) * 10f, alpha = presence)
        }
    }

    private fun DrawScope.verseWords(index: Int, variant: Int, alpha: Float, tilt: Float) {
        val w = size.width
        val h = size.height
        paint.typeface = if (variant == 1) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else art.face
        paint.textAlign = Paint.Align.LEFT
        val page = page(lines, index, paint, w * .8f, w * (if (variant == 1) .072f else .088f), if (variant == 1) .6f else .55f)
        val step = page.size * 1.75f
        val top = h * .36f - (page.rows - 1) * step / 2
        val newest = page.words.indexOfLast { now >= it.start }
        val lineStart = lines[index].timeMs
        if (variant == 1) {
            // One strip per row unrolls from the left before the typing.
            for (row in 0 until page.rows) {
                val inRow = page.words.filter { it.row == row }
                val left = w / 2 + inRow.first().x - page.size * .5f
                val width = inRow.last().x + inRow.last().width - inRow.first().x + page.size
                val open = easeOut(progress(lineStart + row * 70L, 260f))
                rotate(tilt + if (row % 2 == 0) -1.2f else 1f, Offset(w / 2, top + row * step)) {
                    clipRect(left = left, top = 0f, right = left + width * open, bottom = h) {
                        picture(art.papers[4], left, top + row * step - page.size * 1.05f, width, page.size * 1.6f, alpha)
                    }
                }
            }
        }
        page.words.forEachIndexed { i, word ->
            val t = progress(word.start, 260f)
            if (moving && now < word.start) return@forEachIndexed
            val singing = i == newest
            val seed = index * 31 + i
            val random = Random(seed)
            val x = w / 2 + word.x
            val y = top + word.row * step
            val centre = Offset(x + word.width / 2, y - page.size * .32f)
            if (variant == 1) {
                rotate(tilt + if (word.row % 2 == 0) -1.2f else 1f, Offset(w / 2, y)) {
                    // The marker stroke follows the word being sung.
                    if (singing) drawRect(Spray[index % Spray.size], Offset(x - page.size * .12f, y - page.size * .8f),
                        Size((word.width + page.size * .24f) * easeOut(progress(word.start, 220f)), page.size * 1.05f), alpha = .75f * alpha)
                    val typed = if (moving) ((now - word.start) / 40L).toInt().coerceIn(1, word.text.length) else word.text.length
                    write(word.text.take(typed), x, y, paint, Ink, alpha)
                }
                return@forEachIndexed
            }
            // Slapped on the wall: big and crooked, then flat with a small rebound.
            val rest = (random.nextFloat() - .5f) * 7f
            val land = overshoot(t)
            var dx = 0f
            var dy = if (singing) -page.size * .12f else 0f
            var grow = 1.8f - .8f * land
            if (variant == 2) {
                // Shouted out of the megaphone, from the person up to its place.
                val from = Offset(w * (if ((index / 2) % art.people.size % 2 == 0) .24f else .76f), h * .82f)
                dx = (from.x - centre.x) * (1f - land)
                dy += (from.y - centre.y) * (1f - land)
                grow = .25f + .75f * land
            }
            translate(dx, dy) {
                scale(grow, grow, centre) {
                    rotate(rest + tilt + (1f - t) * (if (i % 2 == 0) -16f else 16f) + if (singing) jitter(seed) * 2.5f else 0f, centre) {
                        val paper = art.papers[abs(seed) % art.papers.size]
                        picture(paper, x - page.size * .34f, y - page.size * 1.08f, word.width + page.size * .68f, page.size * 1.55f,
                            alpha * clamp(t * 3f))
                        write(word.text, x, y, paint, Ink, alpha * clamp(t * 3f))
                        // The tape lands a beat after the paper.
                        val stuck = progress(word.start + 110L, 160f)
                        if (i % 2 == 0 && stuck > 0f) piece(art.tapes[abs(seed) % art.tapes.size],
                            Offset(x + word.width / 2, y - page.size * 1.05f), page.size * 1.15f, -rest * 2f,
                            grow = 1.5f - .5f * easeOut(stuck), alpha = alpha * stuck)
                    }
                }
            }
        }
    }

    private fun DrawScope.chorusWords(index: Int, variant: Int, alpha: Float, tilt: Float) {
        val w = size.width
        val h = size.height
        paint.typeface = art.face
        paint.textAlign = Paint.Align.LEFT
        val page = page(lines, index, paint, w * .82f, w * .13f, .42f)
        val step = page.size * 1.45f
        val top = h * .47f - (page.rows - 1) * step / 2
        page.words.forEachIndexed { i, word ->
            if (moving && now < word.start) return@forEachIndexed
            val t = progress(word.start, 240f)
            val seed = index * 17 + i
            val x = w / 2 + word.x
            val y = top + word.row * step
            val centre = Offset(x + word.width / 2, y - page.size * .34f)
            val text = word.text.uppercase()
            paint.textSize = page.size
            paint.textAlign = Paint.Align.CENTER
            // Capitals are wider than the layout measure: squeeze them into their place.
            paint.textScaleX = (word.width / paint.measureText(text).coerceAtLeast(1f)).coerceAtMost(1f)
            val beat = if (moving) abs(sin(now / 159f)) * energy * .07f else 0f
            val rest = (Random(seed).nextFloat() - .5f) * 6f
            if (variant == 0) {
                val grow = 1f + (1f - easeOut(t)) * .9f + sin(clamp((now - word.start - 240L) / 160f) * PI.toFloat()) * .07f + beat
                scale(grow, grow, centre) {
                    rotate(rest + tilt, centre) {
                        val paper = art.papers[abs(seed) % art.papers.size]
                        picture(paper, x - page.size * .2f, y - page.size * 1.05f, word.width + page.size * .4f, page.size * 1.42f,
                            alpha * clamp(t * 4f))
                        write(text, centre.x, y, paint, Ink, alpha * clamp(t * 4f))
                    }
                }
            } else {
                // Spray paint: the letters appear behind the nozzle, then drip.
                val spray = easeInOut(progress(word.start, 280f))
                val color = Spray[abs(seed) % Spray.size]
                scale(1f + beat, 1f + beat, centre) {
                    rotate(rest + tilt, centre) {
                        clipRect(left = x - page.size * .2f, top = 0f, right = x - page.size * .2f + (word.width + page.size * .4f) * spray, bottom = h) {
                            write(text, centre.x, y, paint, color, alpha, outline = page.size * .2f, edge = Ink)
                        }
                        if (spray < 1f) repeat(14) {
                            val random = Random(seed * 13 + it + (now / 60).toInt())
                            drawCircle(color, page.size * .03f * (1f + random.nextFloat()), Offset(
                                x + word.width * spray + (random.nextFloat() - .5f) * page.size * .6f,
                                y - page.size * random.nextFloat() * .75f), alpha = .8f * alpha)
                        }
                        val drip = progress(word.start + 250L, 900f)
                        if (i % 2 == 0) drawLine(color, Offset(x + word.width * .3f, y + page.size * .05f),
                            Offset(x + word.width * .3f, y + page.size * (.05f + .4f * easeOut(drip))), page.size * .06f,
                            StrokeCap.Round, alpha = alpha * clamp(drip * 4f))
                    }
                }
            }
            paint.textScaleX = 1f
            paint.textAlign = Paint.Align.LEFT
        }
    }

}

/** Survivor, "Recollés, debout": the torn cover is glued back by the song until it fills the hole in the wall. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun SurvivorScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val art = rememberZineArt()
    val context = LocalContext.current
    val loaded by produceState<ImageBitmap?>(null, artwork) {
        value = null
        if (artwork.isNotEmpty()) {
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(800).allowHardware(false).build())
            value = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
        }
    }
    val chorus = remember(lines) { BooleanArray(lines.size) { isChorus(lines, it) } }
    val end = remember(lines) { lines.lastOrNull()?.let { it.endMs ?: (it.timeMs + 5_000L) } ?: 0L }
    val plan = remember(lines) { repairPlan(LongArray(lines.size) { lines[it].timeMs }, chorus, end) }
    val torn = remember { tearCover() }
    val holes = remember { resample(WallHole) to resample(PartyHole) }
    val letters = remember(title) { mutableMapOf<String, List<Offset>>() }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG) }
    val line = lines.getOrNull(active)
    val energy = if (effects) AudioTap.energy else 0f
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").semantics { contentDescription = line?.text.orEmpty() }
        .clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            // Without a cover, the rainbow wall takes its place.
            val zine = Zine(art, loaded ?: art.party, lines, chorus, plan, torn, holes, title, letters, end, active, now, energy, effects, paint)
            clipRect { with(zine) { frame() } }
        }
        val card = RoundedCornerShape(4.dp)
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 24.dp, end = 24.dp)
            .background(Color(0xFFF4EFE4), card).border(2.dp, Ink, card).padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Ink, maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Color(0xFFA30262), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
