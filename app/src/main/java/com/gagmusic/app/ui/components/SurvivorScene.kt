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
            missing.forEachIndexed { k, piece ->
                val early = missing.size - 2
                var arrive = if (k < early) starts[first + k * count / early] + 180L * (k % 3)
                    else until - if (k == early) 1_500L else 950L
                arrive = arrive.coerceAtMost(until - FLIGHT - 100L)
                if (first > 0) {
                    // Torn off once the poster has folded back.
                    val leave = from + 900L + 90L * k
                    arrive = arrive.coerceAtLeast(leave + FLIGHT).coerceAtMost(until - FLIGHT - 100L)
                    plan[piece].add(Repair(minOf(leave, arrive - 1L), false))
                }
                plan[piece].add(Repair(arrive, true))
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

/** The nine torn pieces, as outlines in a square of side 1. Neighbours share the same jagged edge. */
private fun tornOutlines(): List<List<Offset>> {
    val random = Random(9)
    fun jag(a: Offset, b: Offset, inner: Boolean): List<Offset> = List(6) {
        val t = it / 6f
        val base = a + (b - a) * t
        if (!inner || it == 0) base else {
            val side = Offset(-(b.y - a.y), b.x - a.x)
            base + side * ((random.nextFloat() - .5f) * .2f)
        }
    } + b
    val grid = List(4) { r -> List(4) { c ->
        Offset(c / 3f + if (c in 1..2) (random.nextFloat() - .5f) * .08f else 0f,
            r / 3f + if (r in 1..2) (random.nextFloat() - .5f) * .08f else 0f)
    } }
    val across = List(4) { r -> List(3) { c -> jag(grid[r][c], grid[r][c + 1], r in 1..2) } }
    val down = List(3) { r -> List(4) { c -> jag(grid[r][c], grid[r + 1][c], c in 1..2) } }
    return List(COVER_PIECES) {
        val r = it / 3
        val c = it % 3
        across[r][c] + down[r][c + 1] + across[r + 1][c].asReversed() + down[r][c].asReversed()
    }
}

/** Where the lost pieces wait, as fractions of the screen: below and beside the words. */
private val Lost = listOf(Offset(.16f, .52f), Offset(.84f, .5f), Offset(.12f, .68f), Offset(.88f, .67f), Offset(.5f, .57f),
    Offset(.3f, .79f), Offset(.7f, .8f), Offset(.22f, .9f), Offset(.79f, .91f))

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
    val plan: List<List<Repair>>, val outlines: List<List<Offset>>, val title: String,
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

        wallpaper(art.wall, 1.04f + if (moving) .02f * sin(now / 2600f) else 0f)
        val beat = if (moving) abs(sin(now / 159f)) * (.25f + energy) else 0f
        if (m > 0f) {
            wallpaper(art.party, 1.03f + beat * .02f, m)
            drawRect(Ink.copy(alpha = .28f * m))
        }
        if (finale) prideWall(lines[chorusFirst].timeMs, m)
        if (!quiet && ending == 0f && started) people(index, 1f - m)

        repairedCover(m, glow, calm, ending, finale, beat)

        if (m > 0f) burst(lines[chorusFirst].timeMs, m, variant(chorusFirst))
        if (silence > 0f) stickerTitle(line!!.timeMs, silence)
        if (ending > 0f) piece(art.stickers[8], Offset(w * .72f, h * .46f + w * .22f), w * .3f, -8f,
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

    /** The star of the show: torn pieces that come home, then unfold into a poster. */
    private fun DrawScope.repairedCover(m: Float, glow: Float, calm: Float, ending: Float, finale: Boolean, beat: Float) {
        val w = size.width
        val h = size.height
        val side = w * (.56f + .14f * calm)
        val restY = h * (.57f - .22f * calm + .11f * ending)
        val breathe = if (moving) sin(now / 900f) * h * .004f else 0f
        // It unfolds sideways first, then downwards.
        val wide = easeInOut(clamp(m / .6f))
        val long = easeInOut(clamp((m - .4f) / .6f))
        val width = side + (w * (if (finale) .8f else .93f) - side) * wide
        val height = side + (h * (if (finale) .6f else .68f) - side) * long
        val cx = w / 2
        val cy = restY + (h * .52f - restY) * long + breathe * (1f - m)
        val left = cx - width / 2
        val top = cy - height / 2
        val shake = if (moving) sin(now / 38f) * 1.3f * glow * (1f - m) else 0f

        rotate(shake, Offset(cx, cy)) {
            if (m > 0f) {
                drawRect(Color.Black, Offset(left + w * .025f, top + w * .03f), Size(width, height), alpha = .45f * m)
                cropped(cover, left, top, width, height)
                drawRect(Ink, Offset(left, top), Size(width, height), alpha = .55f * m)
                // Folds are deepest in the middle of the movement.
                val fold = sin(m * PI.toFloat()) * .5f + .12f * m
                for (i in 1..2) {
                    val x = left + width * i / 3
                    val y = top + height * i / 3
                    drawRect(Color.Black, Offset(x - w * .012f, top), Size(w * .012f, height), alpha = fold)
                    drawRect(Color.White, Offset(x, top), Size(w * .008f, height), alpha = fold * .7f)
                    drawRect(Color.Black, Offset(left, y - w * .012f), Size(width, w * .012f), alpha = fold)
                    drawRect(Color.White, Offset(left, y), Size(width, w * .008f), alpha = fold * .7f)
                }
                Spray.forEachIndexed { i, color ->
                    val out = w * .009f * (i + 1)
                    drawRect(color, Offset(left - out, top - out), Size(width + out * 2, height + out * 2),
                        alpha = m * (.55f + .3f * beat.coerceAtMost(1f)), style = Stroke(w * .009f))
                }
                // The scars stretch with the paper and fade into it.
                outlines.forEachIndexed { i, points ->
                    drawPath(outline(points, left, top, width, height), Spray[i % Spray.size], alpha = 1f - m, style = Stroke(w * .012f))
                }
                if (m < 1f) outlines.indices.forEach { tape(it, left + width * middle(it).x, top + height * middle(it).y, side, 1f - m) }
            } else {
                outlines.forEachIndexed { i, points ->
                    val p = homeward(plan[i], now, moving)
                    val away = 1f - p
                    val mid = middle(i)
                    val random = Random(i * 41 + 3)
                    val drift = if (moving) Offset(sin(now / 1100f + i) * w * .012f, cos(now / 900f + i * 2) * w * .014f) else Offset.Zero
                    val home = Offset(left + width * mid.x, top + height * mid.y)
                    val lost = Offset(w * Lost[i].x, h * Lost[i].y) + drift
                    val at = home + (lost - home) * away
                    translate(at.x - home.x, at.y - home.y) {
                        rotate((random.nextFloat() - .5f) * 100f * away, home) {
                            scale(1f - .42f * away.coerceIn(0f, 1f), 1f - .42f * away.coerceIn(0f, 1f), home) {
                                val path = outline(points, left, top, width, height)
                                translate(w * .012f, w * .018f) { drawPath(path, Color.Black, alpha = .35f * away.coerceIn(0f, 1f)) }
                                clipPath(path) { cropped(cover, left, top, width, height, .55f + .45f * clamp(p)) }
                                drawPath(path, Color.White, alpha = .7f, style = Stroke(w * .006f))
                                if (glow > 0f) drawPath(path, Spray[i % Spray.size], alpha = glow, style = Stroke(w * .014f))
                            }
                        }
                    }
                }
                outlines.indices.forEach {
                    if (homeward(plan[it], now, moving) > .97f) {
                        val taped = plan[it].lastOrNull { move -> move.time <= now }?.time ?: 0L
                        val press = progress(taped + FLIGHT, 220f)
                        tape(it, left + width * middle(it).x, top + height * middle(it).y, side, press)
                    }
                }
            }
        }
    }

    private fun middle(piece: Int) = Offset((piece % 3 + .5f) / 3f, (piece / 3 + .5f) / 3f)

    /** A rainbow tape across one scar of the piece. The middle piece holds by the others. */
    private fun DrawScope.tape(piece: Int, x: Float, y: Float, side: Float, alpha: Float) {
        if (piece == 4 || alpha <= 0f) return
        val dx = (piece % 3 - 1) * side / 6f
        val dy = (piece / 3 - 1) * side / 6f
        piece(art.tapes[1], Offset(x - dx, y - dy), side * .2f, if (piece % 2 == 0) 38f else -42f,
            grow = 1.7f - .7f * easeOut(alpha), alpha = alpha)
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
        val tall = h * (if (variant(index) == 2) .36f else .3f)
        val wide = tall * person.width / person.height
        val x = w * (.5f + side * .34f) + side * (1f - overshoot(entry)) * w * .5f
        val bounce = if (moving) abs(sin(now / 250f)) * h * .006f * (.3f + energy) else 0f
        rotate(side * (1f - entry) * 14f + jitter(who) * 1.6f, Offset(x, h)) {
            picture(person, x - wide / 2, h - tall * .97f - bounce + (1f - presence) * tall, wide, tall, presence)
        }
    }

    /** Stickers burst out of the cover, then fall around the words, never over them. */
    private fun DrawScope.burst(since: Long, m: Float, variant: Int) {
        val w = size.width
        val h = size.height
        clipRect(left = w * .08f, top = h * .34f, right = w * .92f, bottom = h * .66f, clipOp = ClipOp.Difference) {
            val random = Random(77)
            repeat(if (variant == 1) 18 else 10) {
                val fall = if (moving) (random.nextFloat() + (now - since) / 1000f * (.05f + random.nextFloat() * .07f)) % 1f else random.nextFloat()
                val spot = Offset(random.nextFloat() * w, fall * h * 1.2f - h * .1f)
                val out = easeOut(progress(since + 350L + it * 25L, 700f))
                val at = center + (spot - center) * out
                val spin = random.nextFloat() * 360f + if (moving) now / 14f * (if (it % 2 == 0) 1 else -1) else 0f
                // A sticker fades at both ends of its fall instead of jumping back to the top.
                val seen = clamp(min(fall, 1f - fall) * 10f)
                piece(art.stickers[it % art.stickers.size], at, w * (.1f + random.nextFloat() * .07f), spin,
                    grow = .3f + .7f * out, alpha = m * out * seen)
            }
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
        val top = h * .29f - (page.rows - 1) * step / 2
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
                val from = Offset(w * (if ((index / 2) % art.people.size % 2 == 0) .28f else .72f), h * .66f)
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
        val top = h * .49f - (page.rows - 1) * step / 2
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

/** Survivor, "Recollés, debout": the torn cover is repaired by the song, then unfolds into a pride poster. */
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
    val outlines = remember { tornOutlines() }
    val letters = remember(title) { mutableMapOf<String, List<Offset>>() }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG) }
    val line = lines.getOrNull(active)
    val energy = if (effects) AudioTap.energy else 0f
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").semantics { contentDescription = line?.text.orEmpty() }
        .clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            // Without a cover, the rainbow wall takes its place.
            val zine = Zine(art, loaded ?: art.party, lines, chorus, plan, outlines, title, letters, end, active, now, energy, effects, paint)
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
