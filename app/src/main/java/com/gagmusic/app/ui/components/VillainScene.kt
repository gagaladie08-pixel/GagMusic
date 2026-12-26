package com.gagmusic.app.ui.components

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.gagmusic.app.R
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*
import kotlinx.coroutines.launch

private val Black = Color(0xFF080808)
private val Paper = Color(0xFFE9DEC8)
private val Red = Color(0xFFCC0000)
private val Ember = Color(0xFFFF6A1A)

// Verse looks, chorus looks, silence.
private const val CUTOUT = 0
private const val TYPEWRITER = 1
private const val CENSOR = 2
private const val STENCIL = 3
private const val FRONT = 4
private const val WALL = 5
private const val SILENCE = 6

// Dark newsprint for the sheet and the tears.
private val Newsprint = Color(0xFF3F3A32)
private val NewsEdge = Color(0xFF6E6555)

private fun chorusLook(world: Int) = world == FRONT || world == WALL
private fun ease(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
private fun noise(i: Int) = (i * .6180339f + .137f) % 1f

private fun villainWorlds(lines: List<LyricLine>): IntArray {
    val chorus = BooleanArray(lines.size) { lines[it].text.isNotBlank() && isChorus(lines, it) }
    val worlds = IntArray(lines.size) { SILENCE }
    var verses = 0
    var choruses = -1
    var wasChorus = false
    var i = 0
    while (i < lines.size) {
        if (lines[i].text.isBlank()) { i++; continue }
        var end = i + 1
        while (end < lines.size && lines[end].text.isNotBlank() && chorus[end] == chorus[i]) end++
        if (chorus[i]) {
            if (!wasChorus) choruses++
            for (k in i until end) worlds[k] = FRONT + choruses % 2
        } else {
            // A long verse changes look every four to six lines.
            val count = end - i
            val parts = (count + 5) / 6
            for (k in 0 until count) worlds[i + k] = (verses + k * parts / count) % 4
            verses += parts
        }
        wasChorus = chorus[i]
        i = end
    }
    return worlds
}

/** Where the cover sits in a given look: it travels between these, so it never jumps. */
private class Frame(val x: Float, val y: Float, val wide: Float, val tall: Float, val round: Float, val tilt: Float) {
    fun towards(o: Frame, t: Float) = Frame(x + (o.x - x) * t, y + (o.y - y) * t, wide + (o.wide - wide) * t,
        tall + (o.tall - tall) * t, round + (o.round - round) * t, tilt + (o.tilt - tilt) * t)
}

private fun frame(world: Int, w: Float, h: Float): Frame = when (world) {
    // The window of the front page picture (page 86 % of the screen, centred at 42 % of its height).
    FRONT -> Frame(w * .509f, h * .42f - w * .86f * 1.44f * .0365f, w * .86f * .626f, w * .86f * 1.44f * .486f, 0f, 0f)
    WALL -> Frame(w * .5f, h * .27f, w * .56f, w * .56f, 0f, 4f)
    SILENCE -> Frame(w * .5f, h * .45f, w * .56f, w * .56f, 0f, 0f)
    else -> Frame(w * .5f, h * .27f, w * .52f, w * .52f, 0f, 0f)
}

private fun DrawScope.picture(image: ImageBitmap, centre: Offset, width: Float, height: Float, alpha: Float = 1f, tint: Color? = null) {
    if (alpha <= 0f || width < 1f || height < 1f) return
    drawImage(image, dstOffset = IntOffset((centre.x - width / 2).toInt(), (centre.y - height / 2).toInt()),
        dstSize = IntSize(width.toInt(), height.toInt()), alpha = alpha.coerceAtMost(1f),
        colorFilter = tint?.let { ColorFilter.tint(it, BlendMode.Modulate) })
}

/** The cover cropped to a rectangle whose corners can round all the way into a disc. */
private fun DrawScope.photo(cover: ImageBitmap?, haze: ImageBitmap?, f: Frame, alpha: Float = 1f) {
    val box = Rect(Offset(f.x - f.wide / 2, f.y - f.tall / 2), Size(f.wide, f.tall))
    val shape = Path().apply { addRoundRect(RoundRect(box, CornerRadius(f.wide / 2 * f.round, f.tall / 2 * f.round))) }
    clipPath(shape) {
        drawRect(Color(0xFF241013), box.topLeft, box.size, alpha = alpha)
        if (cover != null) {
            // Nothing of the cover is cut off: a taller or wider window is filled with its blur.
            val large = max(f.wide, f.tall)
            val small = min(f.wide, f.tall)
            if (haze != null && large > small * 1.01f) {
                picture(haze, Offset(f.x, f.y), large, large, alpha)
                drawRect(Color.Black, box.topLeft, box.size, alpha = .3f * alpha)
            }
            picture(cover, Offset(f.x, f.y), small, small, alpha)
        }
    }
}

/** The song's headline: initials beyond three words, without brackets or featured artists. */
private fun headlineOf(title: String): String {
    val plain = title.replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
        .replace(Regex("(?i)\\b(feat|ft)\\.?\\s.*$"), " ").trim().ifEmpty { title }
    val words = plain.split(Regex("\\s+")).filter { word -> word.any { it.isLetterOrDigit() } }
    return (if (words.size > 3) words.joinToString("") { word -> word.first { it.isLetterOrDigit() }.toString() } else words.joinToString(" ").ifEmpty { plain }).uppercase()
}

/** One artist per bottom column (a lone one takes the middle); beyond three, the rest share the last. */
private fun columnsOf(artist: String): List<Pair<Int, String>> {
    val names = artist.split(Regex("(?i)\\s*(?:,|;|&|\\bfeat\\.?|\\bft\\.)\\s*")).map { it.trim() }.filter { it.isNotEmpty() }
    return when (names.size) {
        0 -> emptyList()
        1 -> listOf(1 to names[0])
        2 -> listOf(0 to names[0], 2 to names[1])
        else -> listOf(0 to names[0], 1 to names[1], 2 to names.drop(2).joinToString(", "))
    }
}

/** A ragged line from the top to the bottom of the screen, around [x]. */
private fun Path.ragged(x: Float, height: Float, width: Float, down: Boolean) {
    for (i in 0..24) {
        val k = if (down) i else 24 - i
        lineTo(x + (noise(k * 7) - .5f) * width * .09f, height * k / 24f)
    }
}

/** Villain Era: a scandal newspaper that is cut up, typed, censored, printed, pasted and torn. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun VillainScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val paperBack = ImageBitmap.imageResource(R.drawable.villain_bg)
    val page = ImageBitmap.imageResource(R.drawable.villain_front)
    val strip = ImageBitmap.imageResource(R.drawable.villain_strip)
    val tape = ImageBitmap.imageResource(R.drawable.villain_tape)
    val context = LocalContext.current
    val cover by produceState<ImageBitmap?>(null, artwork) {
        value = null
        if (artwork.isNotEmpty()) {
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(720).allowHardware(false).build())
            value = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
        }
    }
    val haze = remember(cover) { cover?.let { android.graphics.Bitmap.createScaledBitmap(it.asAndroidBitmap(), 18, 18, true).asImageBitmap() } }
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val worlds = remember(lines) { villainWorlds(lines) }
    val measurer = rememberTextMeasurer()
    val headline = MaterialTheme.typography.titleLarge.fontFamily
    val rip = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var pressedAt by remember { mutableStateOf(0f) }
    var width by remember { mutableStateOf(1f) }
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)
        .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
        // Hold, then drag sideways to tear the page open on the cover; it glues itself back.
        .holdThenDrag(
            onStart = { pressedAt = it.x },
            onDrag = { change ->
                val pulled = (abs(change.position.x - pressedAt) / width * 1.5f).coerceAtMost(1f)
                scope.launch { rip.snapTo(pulled) }
            },
            onEnd = { scope.launch { rip.animateTo(0f, spring(dampingRatio = .8f, stiffness = 120f)) } },
        )) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val time = if (effects) now / 1000f else 0f
            val energy = if (effects) AudioTap.energy else 0f
            val line = lines.getOrNull(active)
            val finish = lines.lastOrNull()?.let { it.endMs ?: (it.timeMs + 6_000L) } ?: Long.MAX_VALUE
            val ended = active >= lines.lastIndex && now > finish
            val intro = line == null && lines.isNotEmpty() && now < lines.first().timeMs
            val world = when { intro -> FRONT; ended -> SILENCE; else -> worlds.getOrNull(active) ?: SILENCE }
            var first = active.coerceAtLeast(0)
            while (first > 0 && worlds.getOrNull(first - 1) == worlds.getOrNull(first)) first--
            // The first line takes over from the freshly printed front page.
            val previous = when { intro -> FRONT; ended -> worlds.lastOrNull() ?: SILENCE; first == 0 -> FRONT; else -> worlds[first - 1] }
            val began = if (ended) finish else lines.getOrNull(first)?.timeMs ?: 0L
            val following = lines.getOrNull(active + 1)
            val next = following?.timeMs ?: finish
            val coming = worlds.getOrNull(active + 1) ?: SILENCE
            val surging = chorusLook(world) && !chorusLook(previous)
            val step = if (effects && !intro) ease((now - began) / if (surging) 320f else 800f) else 1f
            val leaving = if (effects && !intro && next - now < 420L) ease(1f - (next - now) / 420f) else 0f

            // Newsprint, breathing slowly.
            val zoom = max(w / paperBack.width, h / paperBack.height) * (1.05f + .025f * sin(time * .3f) + .015f * energy)
            drawRect(Black)
            // The wall really moves, and whatever is taped to it moves along.
            val drift = Offset(sin(time * .55f) * w * .02f, sin(time * .4f) * h * .007f)
            picture(paperBack, Offset(w / 2, h / 2) + drift, paperBack.width * zoom * 1.04f, paperBack.height * zoom * 1.04f)

            // The press: rollers push the front page up before the first line.
            val printed = if (intro && effects) ease(now / min(2_200f, lines.first().timeMs * .8f).coerceAtLeast(1f)) else 1f
            val press = h * (1f - printed)

            // Cover, then the page built around it.
            val moved = frame(previous, w, h).towards(frame(world, w, h), step)
            val here = if (intro) Frame(moved.x, moved.y + press, moved.wide, moved.tall, 0f, 0f) else moved
            val paged = (if (previous == FRONT) 1f - step else 0f) + (if (world == FRONT) step else 0f)
            val coiled = (if (previous == SILENCE) 1f - step else 0f) + (if (world == SILENCE) step else 0f)
            val centre = Offset(here.x, here.y)

            // Posters slapped over one another, one per chorus line.
            val wall = (if (previous == WALL) 1f - step else 0f) + (if (world == WALL) step else 0f)
            if (wall > 0f) {
                var start = if (world == WALL) first else (first - 1).coerceAtLeast(0)
                while (start > 0 && worlds[start - 1] == WALL) start--
                val upTo = if (world == WALL) active else first - 1
                for (i in max(start, upTo - 6)..upTo) {
                    val slam = if (effects && i == active) ease((now - lines[i].timeMs) / 260f) else 1f
                    val at = Offset(w * (.18f + .64f * noise(i * 3 + 1)), h * (.16f + .7f * noise(i * 5 + 2)))
                    val width = w * .46f * (1.5f - .5f * slam)
                    rotate((noise(i) - .5f) * 24f, at) {
                        picture(page, at, width, width * 1.44f, wall * slam * .5f)
                        photo(cover, haze, Frame(at.x + width * .011f, at.y - width * .053f, width * .626f, width * .7f, 0f, 0f), wall * slam * .5f)
                    }
                }
            }

            // Taped to the wall: one of the four tapes gives way every four seconds, down to a single one.
            fun verse(it: Int) = it <= STENCIL
            val taped = (if (verse(previous) && !intro) 1f - step else 0f) + (if (verse(world)) step else 0f)
            var run = if (verse(world)) active.coerceAtLeast(0) else (first - 1).coerceAtLeast(0)
            while (run > 0 && verse(worlds.getOrNull(run - 1) ?: SILENCE)) run--
            val hung = if (!effects) 0f else ((if (verse(world)) now else began) - (lines.getOrNull(run)?.timeMs ?: 0L)).coerceAtLeast(0L).toFloat()
            val released = (hung / 4_000f).toInt().coerceIn(0, 3)
            val after = (hung - released * 4_000f) / 1_000f
            val leans = floatArrayOf(0f, 2.5f, 8f, 25f)
            val settle = if (released == 0) 1f else 1f - exp(-4f * after) * cos(10f * after)
            val lean = if (released == 0) 0f else leans[released - 1] + (leans[released] - leans[released - 1]) * settle
            val sway = sin(time * 2.1f - .6f) * floatArrayOf(.3f, .8f, 1.8f, 3.5f)[released] + energy * released * 1.2f
            // On the last tape it slips down by jerks.
            val slips = if (released == 3) ((hung - 12_000f) / 2_500f).coerceAtLeast(0f) else 0f
            val slipped = min(4f, floor(slips) + ease((slips - floor(slips)) * 6f))
            val hang = (sway - lean) * taped
            val pivot = centre + Offset(here.wide * .46f, -here.tall * .46f)
            val ride = drift * taped + Offset(0f, slipped * h * .006f * taped)

            // The chorus is announced by four seconds of fire on the cover.
            var chorusAt = active + 1
            while (chorusAt < lines.size && !chorusLook(worlds[chorusAt])) chorusAt++
            val heat = if (!effects || intro || !verse(world) || chorusAt >= lines.size) 0f
                else ((now - (lines[chorusAt].timeMs - 4_000L)) / 4_000f).coerceIn(0f, 1f)

            // During a pause the wall cracks behind the cover.
            val silent = world == SILENCE && effects && !intro
            val pause = if (ended) 7_000f else (next - began).toFloat()
            if (silent) wallCracks(centre, here.wide, (now - began).toFloat(), pause, energy)

            translate(ride.x, ride.y) {
                rotate(here.tilt, centre) {
                    rotate(hang, pivot) {
                        if (paged > 0f) {
                            val bounce = if (surging && world == FRONT) 1f + .1f * sin(step * PI.toFloat()) else 1f
                            val pageWidth = here.wide / .626f * (.92f + .08f * paged) * bounce
                            val pageHeight = pageWidth * 1.44f
                            val middle = Offset(here.x - pageWidth * .011f, here.y + pageHeight * .0365f)
                            picture(page, middle, pageWidth, pageHeight, paged)
                            // The artists, printed in the three black boxes at the foot of the page.
                            val boxes = floatArrayOf(.192f, .507f, .818f)
                            columnsOf(artist).forEach { (column, name) ->
                                var look = measurer.measure(name.uppercase(), TextStyle(fontFamily = headline, fontSize = (pageHeight * .027f / density / fontScale).sp), maxLines = 1, softWrap = false)
                                if (look.size.width > pageWidth * .245f) look = measurer.measure(name.uppercase(),
                                    TextStyle(fontFamily = headline, fontSize = (pageHeight * .027f * pageWidth * .245f / look.size.width / density / fontScale).sp), maxLines = 1, softWrap = false)
                                val spot = Offset(middle.x + (boxes[column] - .5f) * pageWidth, middle.y + (.7575f - .5f) * pageHeight)
                                drawText(look, Paper, spot - Offset(look.size.width / 2f, look.size.height / 2f), alpha = paged)
                            }
                        }
                        photo(cover, haze, here)
                        blaze(centre, here.wide, here.tall, heat, time)
                        // A corner comes unstuck and lifts with the beat.
                        if (taped > 0f && heat == 0f) {
                            val fold = here.wide * (.06f + .05f * energy + (if (released > 0) .05f else 0f) + .012f * sin(time * 4f))
                            val corner = centre + Offset(here.wide / 2, here.tall / 2)
                            drawPath(Path().apply { moveTo(corner.x, corner.y); lineTo(corner.x - fold, corner.y); lineTo(corner.x, corner.y - fold); close() },
                                Black, alpha = .85f * taped)
                            drawPath(Path().apply { moveTo(corner.x - fold, corner.y); lineTo(corner.x - fold * .85f, corner.y - fold * .85f); lineTo(corner.x, corner.y - fold); close() },
                                Paper, alpha = taped)
                        }
                        // Tapes still holding: the top right one never lets go.
                        val corners = listOf(Offset(1f, 1f), Offset(-1f, 1f), Offset(-1f, -1f), Offset(1f, -1f))
                        corners.forEachIndexed { rank, side ->
                            val strength = if (rank >= released) taped else 0f
                            val posters = if (side.y < 0f) (1f - paged) * (1f - coiled) * (1f - taped) else 0f
                            val spot = centre + Offset(side.x * here.wide * .47f, side.y * here.tall * .47f)
                            val stretch = if (rank == 3 && released == 3) 1f + .15f * slipped / 4f else 1f
                            rotate(side.x * side.y * -42f, spot) { paperTape(spot, w * .27f * stretch, w * .072f, max(strength, posters)) }
                        }
                    }
                }
                // The tape that has just let go drops away.
                if (verse(world) && released > 0 && after < 1.1f) {
                    val rank = released - 1
                    val side = listOf(Offset(1f, 1f), Offset(-1f, 1f), Offset(-1f, -1f))[rank]
                    val spot = centre + Offset(side.x * here.wide * .47f + side.x * w * .07f * after, side.y * here.tall * .47f + h * .45f * after * after)
                    rotate(side.x * side.y * -42f + 220f * after, spot) { paperTape(spot, w * .27f, w * .072f, 1f - after / 1.1f) }
                }
            }

            // Text tools.
            fun measure(text: String, px: Float, family: FontFamily? = headline) = measurer.measure(text,
                TextStyle(fontFamily = family, fontSize = (px / density / fontScale).sp, fontWeight = if (family == headline) FontWeight.Normal else FontWeight.Bold),
                maxLines = 1, softWrap = false)
            fun write(look: TextLayoutResult, at: Offset, colour: Color, alpha: Float = 1f) {
                if (alpha > 0f) drawText(look, colour, at - Offset(look.size.width / 2f, look.size.height / 2f), alpha = alpha.coerceAtMost(1f))
            }
            class Slot(val look: TextLayoutResult, val at: Offset)
            fun layout(shown: List<String>, centreY: Float, start: Float, room: Float, family: FontFamily? = headline): List<Slot> {
                var px = start
                while (true) {
                    val looks = shown.map { text ->
                        val look = measure(text, px, family)
                        if (look.size.width > w * .8f) measure(text, px * w * .8f / look.size.width, family) else look
                    }
                    val gap = px * .42f
                    val rows = mutableListOf(mutableListOf<Int>())
                    var used = 0f
                    looks.forEachIndexed { i, look ->
                        if (used + look.size.width > w * .86f && rows.last().isNotEmpty()) { rows.add(mutableListOf()); used = 0f }
                        rows.last().add(i)
                        used += look.size.width + gap
                    }
                    val tall = px * 1.3f
                    if (rows.size * tall <= room || px < w * .045f) {
                        val slots = arrayOfNulls<Slot>(shown.size)
                        rows.forEachIndexed { r, row ->
                            var x = (w - row.sumOf { looks[it].size.width } - gap * (row.size - 1)) / 2
                            row.forEach { i ->
                                slots[i] = Slot(looks[i], Offset(x + looks[i].size.width / 2f, centreY + (r - (rows.size - 1) / 2f) * tall))
                                x += looks[i].size.width + gap
                            }
                        }
                        return slots.map { it!! }
                    }
                    px *= .9f
                }
            }
            /** A word on a torn label. */
            fun label(slot: Slot, at: Offset, back: Color, ink: Color, alpha: Float = 1f) {
                picture(strip, at, slot.look.size.width + slot.look.size.height * .55f, slot.look.size.height * 1.18f, alpha, back)
                write(slot.look, at, ink, alpha)
            }

            // Headline on the front page: the star word of the chorus, or the song while printing.
            if (paged > 0f && !(world != FRONT && step > .5f)) {
                val text = headlineOf(title)
                val pageWidth = here.wide / .626f
                val top = here.y + pageWidth * 1.44f * .0365f - pageWidth * .72f
                var look = measure(text, pageWidth * .13f)
                if (look.size.width > pageWidth * .72f) look = measure(text, pageWidth * .13f * pageWidth * .72f / look.size.width)
                val slam = if (effects && !intro && world == FRONT) ease((now - (line?.timeMs ?: 0L)) / 220f) else 1f
                val at = Offset(w / 2, top + pageWidth * 1.44f * .15f)
                scale(1.5f - .5f * slam, 1.5f - .5f * slam, at) { write(look, at, Black, paged * slam) }
            }

            val words = line?.text?.let { Regex("\\S+").findAll(it).toList() }.orEmpty()
            if (line != null && words.isNotEmpty() && !ended) {
                // A short exit, sharp but not a cut.
                val gone = if (effects && following != null) ease(1f - (next - now) / 160f) else 0f
                val alive = 1f - gone
                val span = ((next.coerceAtMost(line.timeMs + 8_000L) - line.timeMs) * .7f).coerceIn(300f, 4_000f)
                val starts = words.map { word ->
                    line.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }?.startMs
                        ?: (line.timeMs + (span * word.range.first / line.text.length).toLong())
                }
                fun age(i: Int, length: Float) = if (effects) ((now - starts[i]) / length).coerceIn(0f, 1f) else 1f
                val strong = words.indexOf(star(words, title))
                val away = Offset(-gone * w * .12f, 0f)
                when (world) {
                    CUTOUT -> layout(words.map { it.value.uppercase() }, h * .68f, w * .13f, h * .36f).forEachIndexed { i, slot ->
                        val t = age(i, 200f)
                        if (t > 0f) {
                            val at = slot.at + away + Offset(0f, (noise(i + active) - .5f) * h * .008f)
                            val back = when { i == strong -> Red; (i + active) % 3 == 1 -> Color(0xFF3A3A3A); else -> Color.White }
                            val pop = 1f + .8f * (1f - ease(t))
                            rotate((noise(i * 3 + active) - .5f) * 11f + (1f - ease(t)) * 18f, at) {
                                scale(pop, pop, at) { label(slot, at, back, if (back == Color.White) Black else Color.White, alive) }
                            }
                        }
                    }
                    TYPEWRITER -> {
                        // Every letter keeps its place from the start; they are only uncovered in turn.
                        val slots = layout(words.map { it.value }, h * .68f, w * .085f, h * .34f, FontFamily.Monospace)
                        slots.forEachIndexed { i, slot ->
                            val typing = age(i, 45f * words[i].value.length + 60f)
                            if (typing > 0f) {
                                val letters = ceil(words[i].value.length * typing).toInt().coerceIn(1, words[i].value.length)
                                val left = slot.at.x - slot.look.size.width / 2f + away.x
                                val right = left + slot.look.getBoundingBox(letters - 1).right
                                val tall = slot.look.size.height.toFloat()
                                picture(strip, slot.at + away, slot.look.size.width + tall * .4f, tall * 1.2f, alive)
                                clipRect(left - 2f, slot.at.y - tall, right, slot.at.y + tall) { write(slot.look, slot.at + away, Black, alive) }
                                if (typing < 1f) drawRect(Red, Offset(right, slot.at.y - tall * .35f), Size(tall * .08f, tall * .7f))
                                // Once typed, the star word is struck through in red.
                                val strike = if (i == strong) ease(((now - starts.last() - 350L) / 250f).coerceIn(0f, 1f)) else 0f
                                if (effects && strike > 0f) drawLine(Red, Offset(left - tall * .2f, slot.at.y + tall * .08f),
                                    Offset(left - tall * .2f + (slot.look.size.width + tall * .4f) * strike, slot.at.y - tall * .1f), tall * .14f, alpha = alive)
                            }
                        }
                    }
                    CENSOR -> layout(words.map { it.value.uppercase() }, h * .68f, w * .14f, h * .36f).forEachIndexed { i, slot ->
                        val t = age(i, 420f)
                        val at = slot.at + away
                        val wide = slot.look.size.width + slot.look.size.height * .4f
                        val tall = slot.look.size.height.toFloat()
                        if (t > 0f) write(slot.look, at, if (i == strong) Color(0xFFFF2A2A) else Color.White, alive)
                        // The black band is ripped off as the word is sung.
                        if (t < 1f) {
                            val side = if (i % 2 == 0) -1f else 1f
                            val pull = ease(t)
                            val tile = at + Offset(side * w * .8f * pull * pull, -h * .05f * pull)
                            rotate(side * 30f * pull, tile) { picture(tape, tile, wide * 1.05f, tall * 1.05f, (1f - pull * pull) * alive) }
                        }
                    }
                    // Sprayed through a stencil: each word is swept onto the wall and drips.
                    STENCIL -> layout(words.map { it.value.uppercase() }, h * .68f, w * .14f, h * .36f).forEachIndexed { i, slot ->
                        val t = age(i, 260f)
                        if (t > 0f) {
                            val at = slot.at + away
                            val left = at.x - slot.look.size.width / 2f
                            val tall = slot.look.size.height.toFloat()
                            val ink = if (i == strong) Color(0xFFFF2A2A) else Color.White
                            clipRect(left - tall, at.y - tall, left + (slot.look.size.width + tall) * t, at.y + tall) {
                                write(slot.look, at + Offset(tall * .06f, tall * .07f), Black, .9f * alive)
                                write(slot.look, at, ink, alive)
                            }
                            val drip = tall * (.2f + .5f * noise(i + active)) * age(i, 1_400f)
                            val x = left + slot.look.size.width * (.15f + .7f * noise(i * 5 + active))
                            drawLine(ink, Offset(x, at.y + tall * .25f), Offset(x, at.y + tall * .25f + drip), tall * .05f, StrokeCap.Round, alpha = .8f * alive)
                        }
                    }
                    FRONT -> layout(words.map { it.value.uppercase() }, h * .81f, w * .085f, h * .19f).forEachIndexed { i, slot ->
                        val t = age(i, 220f)
                        if (t > 0f) label(slot, slot.at + away + Offset(0f, (1f - ease(t)) * h * .03f), if (i == strong) Red else Color.White,
                            if (i == strong) Color.White else Black, ease(t) * alive)
                    }
                    WALL -> layout(words.map { it.value.uppercase() }, h * .66f, w * .15f, h * .42f).forEachIndexed { i, slot ->
                        val t = age(i, 240f)
                        if (t > 0f) {
                            val at = slot.at + away
                            val pop = 1f + 1.2f * (1f - ease(t)) + if (i == strong) .06f * energy else 0f
                            rotate((noise(i * 7 + active) - .5f) * 8f, at) {
                                scale(pop, pop, at) { label(slot, at, if (i == strong) Red else Color.White, if (i == strong) Color.White else Black, alive) }
                            }
                        }
                    }
                }
                // Three claw marks lacerate the wall before the next line.
                if (world == WALL && leaving > 0f) repeat(3) { k ->
                    val from = Offset(w * (.12f + .22f * k), h * .2f)
                    val to = from + Offset(w * .34f, h * .6f) * ease(leaving * 1.5f - k * .2f)
                    drawLine(Black, from, to, w * .035f, StrokeCap.Round)
                    drawLine(Red, from, to, w * .008f, StrokeCap.Round)
                }
            }

            // The press rollers.
            if (intro && effects && printed < 1f) for (k in 0..1) {
                val y = h * (.9f + .055f * k)
                drawRect(Brush.verticalGradient(listOf(Black, Color(0xFF6A6A6A), Black), y - h * .024f, y + h * .024f), Offset(0f, y - h * .024f), Size(w, h * .048f))
                repeat(14) { i ->
                    val x = w * ((i / 14f + time * .5f * if (k == 0) 1f else -1f).mod(1f))
                    drawLine(Black, Offset(x, y - h * .02f), Offset(x, y + h * .02f), 3f, alpha = .6f)
                }
            }

            // Red embers always drift up.
            repeat(22) { i ->
                val p = (noise(i) + time * (.035f + .05f * noise(i + 9))) % 1f
                val at = Offset(w * noise(i * 4 + 3) + sin(time * 1.4f + i) * w * .03f, h * (1f - p))
                drawLine(if (i % 3 == 0) Ember else Red, at, at + Offset(sin(time * 2f + i) * w * .006f, w * .016f), w * .0045f * (1f + energy), StrokeCap.Round, alpha = .75f * (1f - p))
            }

            // Between verses and after a chorus: a sheet rises, then is torn in two.
            if (effects && !intro) {
                fun turns(a: Int, b: Int) = chorusLook(a) && verse(b)
                val rising = if (turns(world, coming)) leaving else 0f
                val apart = if (first > 0 && turns(previous, world)) ease((now - began) / 650f) else 1f
                fun sheet(side: Float) {
                    val half = Path().apply {
                        val edge = if (side < 0) -w * .05f else w * 1.05f
                        moveTo(edge, 0f); lineTo(w / 2, 0f); ragged(w / 2, h, w, true); lineTo(edge, h); close()
                    }
                    drawPath(half, Newsprint)
                    clipPath(half) {
                        for (row in 0..38) for (column in 0..2) drawRect(Black, Offset(w * (.06f + .31f * column), h * (.03f + row * .025f)),
                            Size(w * (.2f + .06f * noise(row * 3 + column)), h * .007f), alpha = .6f)
                    }
                    drawPath(half, NewsEdge, style = Stroke(w * .012f))
                }
                if (rising > 0f) translate(top = h * (1f - rising)) { sheet(-1f); sheet(1f) }
                else if (apart < 1f) for (side in listOf(-1f, 1f)) translate(side * apart * w * .72f, apart * h * .06f) {
                    rotate(side * apart * 9f, Offset(w / 2, h)) { sheet(side) }
                }
            }

            if (silent && !ended) wallBurst(centre, (now - began).toFloat(), pause)

            // The tear opened by the finger, with the whole cover underneath.
            val open = rip.value
            if (open > .01f) {
                val half = w * .55f * open
                val hole = Path().apply {
                    moveTo(w / 2 - half, 0f)
                    ragged(w / 2 - half, h, w, true)
                    ragged(w / 2 + half, h, w, false)
                    close()
                }
                clipPath(hole) {
                    drawRect(Black)
                    photo(cover, haze, Frame(w / 2, h / 2, w, w, 0f, 0f))
                }
                drawPath(hole, NewsEdge, style = Stroke(w * .025f))
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 24.dp, end = 24.dp)
            .background(Black.copy(alpha = .85f)).padding(horizontal = 18.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Color(0xFFFF3B3B), maxLines = 1)
        }
    }
}
