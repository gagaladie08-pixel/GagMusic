package com.gagmusic.app.ui.components

import android.graphics.Paint
import android.graphics.Typeface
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

private fun flagOf(vararg hex: Long) = hex.map { Color(0xFF000000 or it) }

/** The letter written on each placard of the chorus, from left to right. */
internal val prideLetters = listOf("L", "G", "B", "T", "Q", "+")
private val placardFlags = listOf(
    flagOf(0xD52D00, 0xFF9A56, 0xFFFFFF, 0xD362A4, 0xA30262), flagOf(0x078D70, 0x98E8C1, 0xFFFFFF, 0x7BADE2, 0x3D1A78),
    flagOf(0xD60270, 0xD60270, 0x9B4F96, 0x0038A8, 0x0038A8), flagOf(0x5BCEFA, 0xF5A9B8, 0xFFFFFF, 0xF5A9B8, 0x5BCEFA),
    flagOf(0xB57EDC, 0xFFFFFF, 0x4A8123), flagOf(0xE40303, 0xFF8C00, 0xFFED00, 0x008026, 0x004DFF, 0x750787))

/** How the screen goes from the previous line's world to the current one. */
internal enum class ZineCut { NONE, TEAR, SHEET, CRUMPLE }

/**
 * Entering a chorus rips the wall apart, the last chorus crumples it into a ball, and coming back
 * to a verse slaps a new sheet on top.
 */
internal fun zineCut(chorus: BooleanArray, index: Int): ZineCut {
    if (index <= 0 || index >= chorus.size || chorus[index] == chorus[index - 1]) return ZineCut.NONE
    if (!chorus[index]) return ZineCut.SHEET
    val later = (index + 1 until chorus.size).any { chorus[it] && !chorus[it - 1] }
    val earlier = (1 until index).any { chorus[it] && !chorus[it - 1] } || (index > 0 && chorus[0])
    return if (!later && earlier) ZineCut.CRUMPLE else ZineCut.TEAR
}

private fun clamp(v: Float) = v.coerceIn(0f, 1f)
private fun easeOut(v: Float) = 1f - (1f - v).pow(3)
private fun easeInOut(v: Float) = v * v * (3f - 2f * v)
/** Goes slightly past the target, then settles. */
private fun overshoot(v: Float): Float { val x = v - 1f; return 1f + 2.7f * x * x * x + 1.7f * x * x }

private class ZineArt(
    val wall: ImageBitmap, val party: ImageBitmap, val tear: ImageBitmap,
    val papers: List<ImageBitmap>, val tapes: List<ImageBitmap>, val stickers: List<ImageBitmap>,
    val people: List<ImageBitmap>, val face: Typeface,
)

@Composable
private fun rememberZineArt(): ZineArt {
    val context = LocalContext.current
    @Composable fun load(id: Int) = ImageBitmap.imageResource(id)
    val wall = load(R.drawable.zine_wall)
    val party = load(R.drawable.zine_party)
    val tear = load(R.drawable.zine_tear)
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
        ZineArt(wall, party, tear, papers, tapes, stickers, people, face)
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
private fun DrawScope.wallpaper(image: ImageBitmap, zoom: Float = 1f) {
    val ratio = max(size.width / image.width, size.height / image.height) * zoom
    val w = image.width * ratio
    val h = image.height * ratio
    picture(image, (size.width - w) / 2, (size.height - h) / 2, w, h)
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

/** Everything needed to draw the world of one line at one instant. */
private class Zine(
    val art: ZineArt, val lines: List<LyricLine>, val chorus: BooleanArray, val now: Long,
    val energy: Float, val moving: Boolean, val paint: Paint,
) {
    private fun progress(since: Long, duration: Float) = if (moving) clamp((now - since) / duration) else 1f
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

    fun DrawScope.world(index: Int, leaving: Boolean = true) {
        if (index !in lines.indices) { wallpaper(art.wall); return }
        val since = lines[sectionStart(index)].timeMs
        if (chorus[index]) chorusWorld(index, since, variant(index)) else verseWorld(index, variant(index))
        // The previous words are ripped off the wall and fall while the new ones arrive.
        val gone = progress(lines[index].timeMs, 320f)
        if (leaving && gone < 1f && index > 0 && chorus[index - 1] == chorus[index]) {
            val old = variant(index - 1)
            translate(top = easeOut(gone) * gone * size.height * .5f) {
                if (chorus[index]) chorusWords(index - 1, old, 1f - gone, gone * 14f)
                else verseWords(index - 1, old, 1f - gone, gone * 14f)
            }
        }
    }

    private fun DrawScope.verseWorld(index: Int, variant: Int) {
        val w = size.width
        val h = size.height
        val start = lines[index].timeMs
        val drift = if (moving) 1.04f + .02f * sin(now / 2600f) else 1.04f
        wallpaper(art.wall, drift)
        // The cut-out person: swapped with a sideways slap, then breathing.
        val who = (index / 2) % art.people.size
        val entry = progress(lines[index - index % 2].timeMs, 480f)
        val side = if (who % 2 == 0) -1f else 1f
        val person = art.people[who]
        val tall = h * (if (variant == 2) .47f else .36f)
        val wide = tall * person.width / person.height
        val centre = w * (if (variant == 2) .5f + side * .22f else .5f + side * .24f)
        val x = centre + side * (1f - overshoot(entry)) * w * .8f
        val bounce = if (moving) abs(sin(now / 250f)) * h * .006f * (.3f + energy) else 0f
        val pivot = Offset(x, h)
        rotate(side * (1f - entry) * 14f + jitter(who) * 1.6f, pivot) {
            picture(person, x - wide / 2, h - tall * .98f - bounce, wide, tall)
        }
        // A sticker slapped on the other side at each new line.
        val slap = progress(start, 300f)
        val sticker = art.stickers[(index * 5 + 1) % art.stickers.size]
        piece(sticker, Offset(w * (.5f - side * .27f), h * .8f), w * .26f, side * 9f + jitter(index) * 5f,
            grow = if (slap < 1f) 2.2f - 1.2f * easeOut(slap) else 1f, alpha = slap * 3f)
        verseWords(index, variant, 1f, 0f)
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

    private fun DrawScope.chorusWorld(index: Int, since: Long, variant: Int) {
        val w = size.width
        val h = size.height
        val beat = if (moving) abs(sin(now / 159f)) * (.25f + energy) else 0f
        wallpaper(art.party, 1.03f + beat * .025f)
        drawRect(Ink.copy(alpha = .28f))
        if (variant == 1) {
            // The party: stickers fall around the words, never over them.
            clipRect(left = w * .05f, top = h * .2f, right = w * .95f, bottom = h * .54f, clipOp = ClipOp.Difference) {
                val random = Random(77)
                repeat(14) {
                    val fall = if (moving) (random.nextFloat() + now / 1000f * (.07f + random.nextFloat() * .09f)) % 1f else random.nextFloat()
                    val x = random.nextFloat() * w
                    val spin = random.nextFloat() * 360f + if (moving) now / 14f * (if (it % 2 == 0) 1 else -1) else 0f
                    piece(art.stickers[it % art.stickers.size], Offset(x, fall * h * 1.2f - h * .1f), w * (.1f + random.nextFloat() * .07f), spin,
                        alpha = progress(since, 500f))
                }
            }
        }
        // The people jump in turn, rising from below when the chorus starts.
        art.people.forEachIndexed { i, person ->
            val rise = overshoot(progress(since + 120L + i * 90L, 500f))
            val tall = h * (if (variant == 1) .34f else .25f)
            val wide = tall * person.width / person.height
            val x = w * (.14f + i * .24f)
            val jump = if (moving) abs(sin(now / 159f + i * 1.6f)) * h * .022f * (.35f + energy) else 0f
            val y = h - tall * .93f + (1f - rise) * tall * 1.1f - jump
            rotate(if (moving) sin(now / 318f + i * 2f) * 3f else 0f, Offset(x, h)) { picture(person, x - wide / 2, y, wide, tall) }
        }
        placards(since, variant)
        chorusWords(index, variant, 1f, 0f)
    }

    /** Six placards, raised one after the other: L, G, B, T, Q, +. */
    private fun DrawScope.placards(since: Long, variant: Int) {
        val w = size.width
        val h = size.height
        val cell = w / prideLetters.size
        prideLetters.forEachIndexed { i, letter ->
            val rise = progress(since + 250L + i * 130L, 450f)
            if (rise <= 0f) return@forEachIndexed
            val board = Size(cell * .9f, cell * .9f)
            val cx = cell * i + cell / 2
            val wave = if (moving) sin(now / 318f + i * 1.3f) else 0f
            val low = if (i % 2 == 0) 0f else cell * .34f
            val cy = h * (if (variant == 1) .6f else .66f) + low + (1f - overshoot(rise)) * h * .45f - abs(wave) * h * .01f * (.4f + energy)
            rotate(wave * 6f + (i - 2.5f) * 1.2f, Offset(cx, cy + cell * 2f)) {
                drawRect(Color(0xFF8A5A33), Offset(cx - cell * .05f, cy), Size(cell * .1f, h - cy))
                val left = cx - board.width / 2
                val top = cy - board.height / 2
                drawRect(Color.Black, Offset(left + cell * .06f, top + cell * .07f), board, alpha = .35f)
                drawRect(Color.White, Offset(left - cell * .04f, top - cell * .04f), Size(board.width + cell * .08f, board.height + cell * .08f))
                val stripes = placardFlags[i]
                val band = board.height / stripes.size
                stripes.forEachIndexed { j, color -> drawRect(color, Offset(left, top + j * band), Size(board.width, band + 1f)) }
                if (letter == "+") flagOf(0x000000, 0x613915, 0x5BCEFA, 0xF5A9B8, 0xFFFFFF).forEachIndexed { j, color ->
                    val reach = board.width * (.44f - j * .08f)
                    drawPath(Path().apply { moveTo(left, top); lineTo(left + reach, cy); lineTo(left, top + board.height); close() }, color)
                }
                paint.typeface = art.face
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = cell * .66f
                write(letter, cx, cy + cell * .23f, paint, Color.White, outline = cell * .12f, edge = Ink)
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
        val top = h * .37f - (page.rows - 1) * step / 2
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

    /** The wall is ripped down the middle; both halves fall away on the chorus. */
    fun DrawScope.tear(index: Int, q: Float) {
        val w = size.width
        val h = size.height
        val crack = clamp(q / .32f)
        val fall = clamp((q - .32f) / .68f)
        val random = Random(5)
        val seam = List(17) { Offset(w / 2 + (random.nextFloat() - .5f) * w * .07f, h * it / 16f) }
        val strip = w * .15f
        translate(top = 0f) {
            scale(1.18f - .18f * easeOut(fall), 1.18f - .18f * easeOut(fall), center) { world(index, leaving = false) }
        }
        for (side in listOf(-1f, 1f)) {
            val half = Path().apply {
                val edge = if (side < 0) 0f else w
                moveTo(edge, 0f)
                seam.forEach { lineTo(it.x, it.y) }
                lineTo(edge, h)
                close()
            }
            val away = fall * fall
            // Small jolt while the crack runs down, then the fall.
            val jolt = if (fall <= 0f) sin(crack * 40f) * w * .006f else 0f
            translate(side * (away * w * .85f + easeOut(fall) * w * .04f) + jolt, away * h * .12f) {
                rotate(side * away * 16f, Offset(w / 2, h)) {
                    clipPath(half) { world(index - 1, leaving = false) }
                    clipRect(left = if (side < 0) 0f else w / 2, top = 0f, right = if (side < 0) w / 2 else w, bottom = h * crack) {
                        picture(art.tear, w / 2 - strip / 2, -h * .01f, strip, h * 1.02f)
                    }
                }
            }
        }
    }

    /** The old wall is crushed into a ball and thrown away. */
    fun DrawScope.crumple(index: Int, q: Float) {
        val w = size.width
        val h = size.height
        world(index, leaving = false)
        val crush = easeInOut(clamp(q / .6f))
        val away = clamp((q - .6f) / .4f)
        val random = Random((q * 12).toInt() + 3)
        val points = List(14) {
            val angle = it * 2f * PI.toFloat() / 14
            val reach = hypot(w, h) * .62f * (1f - crush) + w * .2f * crush * (.7f + random.nextFloat() * .6f)
            center + Offset(cos(angle) * reach, sin(angle) * reach)
        }
        val ball = Path().apply {
            moveTo(points[0].x, points[0].y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
            close()
        }
        translate(away * w * .9f, -away * away * h * .9f) {
            rotate(crush * 40f + away * 260f, center) {
                clipPath(ball) {
                    scale(1f - crush * .55f, 1f - crush * .55f, center) { world(index - 1, leaving = false) }
                    // Creases grow as the paper folds.
                    points.forEachIndexed { i, p ->
                        drawLine(if (i % 2 == 0) Color.White else Color.Black, center, p, w * .012f, alpha = crush * .55f)
                    }
                }
                drawPath(ball, Color.White, alpha = crush, style = Stroke(w * .012f))
            }
        }
    }

    /** A new sheet is slapped over the party, from above, and bounces. */
    fun DrawScope.sheet(index: Int, q: Float) {
        val w = size.width
        val h = size.height
        val land = clamp(q / .72f)
        val after = clamp((q - .72f) / .28f)
        val shake = sin(after * 30f) * (1f - after) * h * .008f * if (land >= 1f) 1f else 0f
        translate(top = shake) { world(index - 1, leaving = false) }
        drawRect(Color.Black, alpha = .5f * land)
        val drop = -(1f - land * land) * h * 1.08f
        translate(top = drop + shake) {
            rotate((1f - land) * -9f, Offset(w / 2, h / 2)) {
                drawRect(Color.Black, Offset(-w * .02f, h * .02f), Size(w * 1.04f, h), alpha = .45f)
                clipRect { world(index, leaving = false) }
                // Two strips of tape press the corners once it has landed.
                val press = easeOut(after)
                if (land >= 1f) for (side in 0..1) piece(art.tapes[side + 1], Offset(w * (.08f + .84f * side), h * .12f), w * .3f,
                    if (side == 0) -42f else 42f, grow = 1.6f - .6f * press, alpha = press)
            }
        }
    }
}

/** Survivor, "Fanzine de la fierté": a wall of cut paper, torn open for every chorus. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun SurvivorScene(title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val art = rememberZineArt()
    val chorus = remember(lines) { BooleanArray(lines.size) { isChorus(lines, it) } }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG) }
    val line = lines.getOrNull(active)
    val energy = if (effects) AudioTap.energy else 0f
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").semantics { contentDescription = line?.text.orEmpty() }
        .clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            val zine = Zine(art, lines, chorus, now, energy, effects, paint)
            val cut = zineCut(chorus, active)
            val length = when (cut) { ZineCut.TEAR -> 800f; ZineCut.CRUMPLE -> 850f; ZineCut.SHEET -> 650f; ZineCut.NONE -> 1f }
            val q = if (effects && cut != ZineCut.NONE && line != null) clamp((now - line.timeMs) / length) else 1f
            clipRect {
                with(zine) {
                    when {
                        q >= 1f -> world(active)
                        cut == ZineCut.TEAR -> tear(active, q)
                        cut == ZineCut.CRUMPLE -> crumple(active, q)
                        else -> sheet(active, q)
                    }
                }
            }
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
