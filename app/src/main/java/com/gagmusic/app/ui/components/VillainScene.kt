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
private const val DARKROOM = 7
private const val KIOSK = 8
private const val FINALE = 9

// Dark newsprint for the sheet and the tears.
private val Newsprint = Color(0xFF3F3A32)
private val NewsEdge = Color(0xFF6E6555)

private fun chorusLook(world: Int) = world == FRONT || world == WALL || world == FINALE
private fun onPage(world: Int) = world == FRONT || world == KIOSK || world == FINALE
private val Lipstick = Color(0xFFD6001C)
private fun ease(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
private fun noise(i: Int) = (i * .6180339f + .137f) % 1f

private fun villainWorlds(lines: List<LyricLine>): IntArray {
    val chorus = BooleanArray(lines.size) { lines[it].text.isNotBlank() && isChorus(lines, it) }
    val worlds = IntArray(lines.size) { SILENCE }
    // Verses move house in turn: taped wall, darkroom, newsstand.
    var verses = 0
    var choruses = 0
    var lastChorus = -1
    var i = 0
    while (i < lines.size) {
        if (lines[i].text.isBlank()) { i++; continue }
        var end = i + 1
        while (end < lines.size && lines[end].text.isNotBlank() && chorus[end] == chorus[i]) end++
        if (chorus[i]) {
            for (k in i until end) worlds[k] = FRONT + choruses % 2
            choruses++
            lastChorus = i
        } else {
            val count = end - i
            // On the wall, a long verse still changes its lettering every four to six lines.
            val parts = (count + 5) / 6
            for (k in 0 until count) worlds[i + k] = when (verses % 3) {
                1 -> DARKROOM
                2 -> KIOSK
                else -> (verses / 3 + k * parts / count) % 4
            }
            verses++
        }
        i = end
    }
    // The last chorus, when there are several: the whole wall is hers.
    if (choruses > 1) {
        var k = lastChorus
        while (k < lines.size && chorus[k]) worlds[k++] = FINALE
    }
    return worlds
}

/** Where the cover sits in a given look: it travels between these, so it never jumps. */
private class Frame(val x: Float, val y: Float, val wide: Float, val tall: Float, val round: Float, val tilt: Float) {
    fun towards(o: Frame, t: Float) = Frame(x + (o.x - x) * t, y + (o.y - y) * t, wide + (o.wide - wide) * t,
        tall + (o.tall - tall) * t, round + (o.round - round) * t, tilt + (o.tilt - tilt) * t)
}

/** The window of a front page [page] wide whose centre is at ([x], [y]). */
private fun pageFrame(page: Float, x: Float, y: Float, tilt: Float) =
    Frame(x + page * .011f, y - page * 1.44f * .0365f, page * .626f, page * 1.44f * .486f, 0f, tilt)

private fun frame(world: Int, w: Float, h: Float, film: Film): Frame = when (world) {
    DARKROOM -> Frame(w * .5f, film.middle, w * .4f, w * .4f, 0f, 0f)
    KIOSK -> pageFrame(w * .62f, w * .5f, h * .36f, -3f)
    FINALE -> pageFrame(w * .7f, w * .5f, h * .39f, -2f)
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

/** The song's title without brackets or featured artists. */
private fun headlineOf(title: String): String = title.replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
    .replace(Regex("(?i)\\b(feat|ft)\\.?\\s.*$"), " ").trim().replace(Regex("\\s+"), " ").ifEmpty { title }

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
    val darkroom = ImageBitmap.imageResource(R.drawable.villain_darkroom)
    val clothesLine = ImageBitmap.imageResource(R.drawable.villain_line)
    val tray = ImageBitmap.imageResource(R.drawable.villain_tray)
    val kiosk = ImageBitmap.imageResource(R.drawable.villain_kiosk)
    val kiss = ImageBitmap.imageResource(R.drawable.villain_kiss)
    val lipstick = ImageBitmap.imageResource(R.drawable.villain_lipstick)
    val context = LocalContext.current
    val cover by produceState<ImageBitmap?>(null, artwork) {
        value = null
        if (artwork.isNotEmpty()) {
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(720).allowHardware(false).build())
            value = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
        }
    }
    val cursive = remember { FontFamily(android.graphics.Typeface.createFromAsset(context.assets, "scene-fonts/pacifico.ttf")) }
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
            val world = when { intro -> FRONT; ended -> FRONT; else -> worlds.getOrNull(active) ?: SILENCE }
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
            val film = Film(w, clothesLine)
            val moved = frame(previous, w, h, film).towards(frame(world, w, h, film), step)
            fun share(r: Int) = (if (previous == r) 1f - step else 0f) + (if (world == r) step else 0f)
            val dark = share(DARKROOM)
            val street = share(KIOSK)
            // How far the verse in progress has gone, to develop the picture.
            var last = active.coerceAtLeast(0)
            while (last < lines.lastIndex && worlds.getOrNull(last + 1) == world) last++
            val span = (lines.getOrNull(last + 1)?.timeMs ?: finish) - began
            val developed = if (!effects) 1f else ((now - began) / (span.coerceAtLeast(1L) * .8f)).coerceIn(0f, 1f)
            val here = if (intro) Frame(moved.x, moved.y + press, moved.wide, moved.tall, 0f, 0f) else moved
            val paged = (if (onPage(previous)) 1f - step else 0f) + (if (onPage(world)) step else 0f)
            val coiled = (if (previous == SILENCE) 1f - step else 0f) + (if (world == SILENCE) step else 0f)
            val centre = Offset(here.x, here.y)

            room(darkroom, 1.02f, dark)
            room(kiosk, 1.03f + .02f * sin(time * .25f), street)
            if (street > 0f && effects) repeat(70) { i ->
                val at = Offset(w * noise(i * 3), h * ((noise(i * 7 + 1) + time * .9f) % 1f))
                drawLine(Color(0xFFB9AEC0), at, at + Offset(-w * .008f, h * .02f), 1.5f, alpha = .35f * street)
            }

            // Her front pages take over the wall, from the middle outwards.
            val finale = share(FINALE)
            if (finale > 0f) {
                val spots = (0..14).map { Offset(w * (.14f + .36f * (it % 3)), h * (.1f + .2f * (it / 3))) }
                    .sortedBy { (it - Offset(w / 2, h * .4f)).getDistance() }
                var start = active.coerceAtLeast(0)
                while (start > 0 && worlds[start - 1] == FINALE) start--
                val age = if (ended || !effects) 60_000L else now - (lines.getOrNull(start)?.timeMs ?: now)
                spots.forEachIndexed { i, at ->
                    val slam = ease((age - i * 260L) / 240f)
                    val pageWidth = w * .36f * (1.7f - .7f * slam)
                    if (slam > 0f) rotate((noise(i * 3 + 2) - .5f) * 18f, at) {
                        picture(page, at, pageWidth, pageWidth * 1.44f, finale * slam)
                        photo(cover, haze, pageFrame(pageWidth, at.x, at.y, 0f), finale * slam)
                    }
                }
                drawRect(Color(0xFF200000), alpha = .4f * finale)
            }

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
                        picture(page, at, width, width * 1.44f, wall * slam)
                        photo(cover, haze, Frame(at.x + width * .011f, at.y - width * .053f, width * .626f, width * .7f, 0f, 0f), wall * slam)
                    }
                }
            }

            // Taped to the wall: one of the four tapes gives way every four seconds, down to a single one.
            fun verse(it: Int) = it <= STENCIL
            val taped = (if (verse(previous) && !intro) 1f - step else 0f) + (if (verse(world)) step else 0f)
            var run = if (verse(world)) active.coerceAtLeast(0) else (first - 1).coerceAtLeast(0)
            while (run > 0 && verse(worlds.getOrNull(run - 1) ?: SILENCE)) run--
            val hung = if (!effects) 0f else ((if (verse(world)) now else began) - (lines.getOrNull(run)?.timeMs ?: 0L)).coerceAtLeast(0L).toFloat()
            var runEnd = run
            while (runEnd < lines.lastIndex && verse(worlds[runEnd + 1])) runEnd++
            val give = (((lines.getOrNull(runEnd + 1)?.timeMs ?: finish) - (lines.getOrNull(run)?.timeMs ?: 0L)) / 4f).coerceIn(2_000f, 9_000f)
            val released = (hung / give).toInt().coerceIn(0, 3)
            val after = (hung - released * give) / 1_000f
            val leans = floatArrayOf(0f, 2.5f, 8f, 25f)
            val settle = if (released == 0) 1f else 1f - exp(-4f * after) * cos(10f * after)
            val lean = if (released == 0) 0f else leans[released - 1] + (leans[released] - leans[released - 1]) * settle
            val sway = sin(time * 2.1f - .6f) * floatArrayOf(.3f, .8f, 1.8f, 3.5f)[released] + energy * released * 1.2f
            // On the last tape it slips down by jerks.
            val slips = if (released == 3) ((hung - 3f * give) / 2_500f).coerceAtLeast(0f) else 0f
            val slipped = min(4f, floor(slips) + ease((slips - floor(slips)) * 6f))
            val hang = (sway - lean) * taped
            val pivot = centre + Offset(here.wide * .46f, -here.tall * .46f)
            val ride = drift * taped + Offset(0f, slipped * h * .006f * taped)

            // The chorus is announced by four seconds of fire on the cover.
            var chorusAt = active + 1
            while (chorusAt < lines.size && !chorusLook(worlds[chorusAt])) chorusAt++
            fun anyVerse(it: Int) = !chorusLook(it) && it != SILENCE
            val heat = if (!effects || intro || ended || !anyVerse(world) || chorusAt >= lines.size) 0f
                else ((now - (lines[chorusAt].timeMs - 4_000L)) / 4_000f).coerceIn(0f, 1f)

            // During a pause the wall cracks behind the cover.
            val silent = world == SILENCE && effects && !intro
            val pause = if (ended) 7_000f else (next - began).toFloat()
            if (silent) wallCracks(centre, here.wide, (now - began).toFloat(), pause, energy)

            filmStrip(cover, film, dark)

            translate(ride.x, ride.y) {
                rotate(here.tilt, centre) {
                    rotate(hang, pivot) {
                        if (paged > 0f) {
                            val bounce = if (surging && onPage(world)) 1f + .1f * sin(step * PI.toFloat()) else 1f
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
                        if (dark > 0f) developing(centre, here.wide, developed, dark)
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
                            val posters = if (side.y < 0f) (1f - paged) * (1f - coiled) * (1f - taped) * (1f - dark) else 0f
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

            if (dark > 0f) {
                prop(clothesLine, Offset(w / 2, film.lineTop + film.lineHeight / 2), film.lineWidth, dark)
                prop(tray, Offset(w / 2, h * .74f), w * 1.08f, dark)
                ripples(Offset(w / 2, h * .74f), time, dark)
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

            /** A strong word on a smear of lipstick. */
            fun smear(slot: Slot, at: Offset, alpha: Float) {
                val tall = slot.look.size.height.toFloat()
                picture(lipstick, at, slot.look.size.width + tall * 1.1f, tall * 1.35f, alpha)
                write(slot.look, at + Offset(tall * .04f, tall * .05f), Black, alpha * .7f)
                write(slot.look, at, Color(0xFFFFF4E8), alpha)
            }

            // The title on the front page: printed in black at first, rewritten in lipstick from her first chorus.
            val firstChorus = worlds.indexOfFirst { chorusLook(it) }
            val hers = !intro && firstChorus >= 0 && (ended || active >= firstChorus)
            if (paged > 0f) {
                val pageWidth = here.wide / .626f
                val pageHeight = pageWidth * 1.44f
                val top = here.y + pageHeight * .0365f - pageHeight / 2
                val at = Offset(here.x - pageWidth * .011f, top + pageHeight * .113f)
                val room = pageWidth * .72f
                /** One line if it fits, else two, and only then an ellipsis. */
                fun fitted(text: String, family: FontFamily?, start: Float): List<TextLayoutResult> {
                    val small = start * .55f
                    val one = measure(text, start, family)
                    if (one.size.width <= room) return listOf(one)
                    val shrunk = measure(text, start * room / one.size.width, family)
                    if (start * room / one.size.width >= start * .7f) return listOf(shrunk)
                    val parts = text.split(" ")
                    val rows = if (parts.size < 2) listOf(text) else (1 until parts.size)
                        .map { listOf(parts.take(it).joinToString(" "), parts.drop(it).joinToString(" ")) }
                        .minBy { pair -> max(pair[0].length, pair[1].length) }
                    val longest = rows.maxOf { measure(it, small, family).size.width }
                    val px = if (longest <= room) small else max(small * room / longest, start * .34f)
                    return rows.map { row ->
                        var shown = row
                        while (shown.length > 2 && measure(shown, px, family).size.width > room) shown = shown.dropLast(2).trimEnd() + "…"
                        measure(shown, px, family)
                    }
                }
                fun stack(rows: List<TextLayoutResult>, colour: Color, alpha: Float, shift: Float = 0f) = rows.forEachIndexed { i, look ->
                    write(look, at + Offset(shift, (i - (rows.size - 1) / 2f) * pageHeight * .046f + shift), colour, alpha)
                }
                val name = headlineOf(title)
                val since = if (ended || !effects) 5_000L else now - (lines.getOrNull(firstChorus)?.timeMs ?: now)
                val redrawn = if (hers) ease((since - 350L) / 700f) else 0f
                val tilted = surging && world == FRONT && active == firstChorus
                if (!hers || (tilted && redrawn <= 0f)) stack(fitted(name.uppercase(), headline, pageHeight * .075f), Black, paged)
                if (hers) {
                    if (redrawn < 1f && tilted) drawLine(Lipstick, at - Offset(room / 2, 0f), at + Offset(-room / 2 + room * ease(since / 300f), -pageHeight * .01f),
                        pageHeight * .022f, StrokeCap.Round, alpha = paged * (1f - redrawn))
                    // Cursive for a short title, heavy capitals for a long one so that it stays readable.
                    val red = if (name.length <= 14) fitted(name, cursive, pageHeight * .068f) else fitted(name.uppercase(), headline, pageHeight * .072f)
                    clipRect(at.x - room, at.y - pageHeight * .1f, at.x - room / 2 + room * 1.05f * redrawn, at.y + pageHeight * .1f) {
                        stack(red, Black, .35f * paged, pageHeight * .003f)
                        stack(red, Lipstick, paged)
                    }
                }
                // The stamp slams under the picture.
                val pressed = if (!intro || !effects) 1f else ease((now - lines.first().timeMs * .8f) / 220f)
                if (pressed > 0f) {
                    val spot = Offset(here.x, top + pageHeight * .87f)
                    val stamp = measure("VILLAIN ERA", pageWidth * .105f)
                    rotate(-11f, spot) {
                        scale(2f - pressed, 2f - pressed, spot) {
                            val box = Size(stamp.size.width * 1.14f, stamp.size.height * 1.12f)
                            drawRect(Red, spot - Offset(box.width / 2, box.height / 2), box, alpha = paged * pressed * .85f, style = Stroke(pageWidth * .012f))
                            write(stamp, spot, Red, paged * pressed * .9f)
                        }
                    }
                }
            }

            // The last word is a kiss.
            if (ended) {
                val since = if (effects) now - finish else 10_000L
                val kissed = ease((since - 1_500L) / 250f)
                if (kissed > 0f) rotate(-14f, Offset(w * .73f, h * .57f)) {
                    prop(kiss, Offset(w * .73f, h * .57f), w * .3f * (1.6f - .6f * kissed), kissed)
                }
                val signed = ease((since - 3_000L) / 300f)
                if (signed > 0f) {
                    val look = measure("DERNIÈRE ÉDITION", w * .075f)
                    label(Slot(look, Offset(w / 2, h * .76f)), Offset(w / 2, h * .76f), Color.White, Black, signed)
                }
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
                        if (t > 0f) {
                            val at = slot.at + away + Offset(0f, (1f - ease(t)) * h * .03f)
                            if (i == strong) smear(slot, at, ease(t) * alive) else label(slot, at, Color.White, Black, ease(t) * alive)
                        }
                    }
                    WALL -> layout(words.map { it.value.uppercase() }, h * .66f, w * .15f, h * .42f).forEachIndexed { i, slot ->
                        val t = age(i, 240f)
                        if (t > 0f) {
                            val at = slot.at + away
                            val pop = 1f + 1.2f * (1f - ease(t)) + if (i == strong) .06f * energy else 0f
                            rotate((noise(i * 7 + active) - .5f) * 8f, at) {
                                scale(pop, pop, at) { if (i == strong) smear(slot, at, alive) else label(slot, at, Color.White, Black, alive) }
                            }
                        }
                    }
                    // The words surface in the bath, wavering until they settle.
                    DARKROOM -> layout(words.map { it.value.uppercase() }, h * .74f, w * .09f, h * .14f).forEachIndexed { i, slot ->
                        val t = age(i, 800f)
                        if (t > 0f) {
                            val wave = (1f - ease(t)) * w * .02f + w * .003f
                            val at = slot.at + away + Offset(sin(time * 3f + i) * wave, sin(time * 4f + i * 1.7f) * wave)
                            write(slot.look, at + Offset(w * .004f, w * .006f), Black, ease(t) * alive)
                            write(slot.look, at, if (i == strong) Color(0xFFFF6A5A) else Color(0xFFFFE8DC), ease(t) * alive)
                        }
                    }
                    // Headlines thrown onto the stacks of the newsstand.
                    KIOSK -> layout(words.map { it.value.uppercase() }, h * .7f, w * .11f, h * .26f).forEachIndexed { i, slot ->
                        val t = age(i, 240f)
                        if (t > 0f) {
                            val at = slot.at + away + Offset((1f - ease(t)) * w * .5f, 0f)
                            rotate((noise(i + active) - .5f) * 7f, at) {
                                label(slot, at, if (i == strong) Red else Color.White, if (i == strong) Color.White else Black, ease(t) * alive)
                            }
                        }
                    }
                    FINALE -> layout(words.map { it.value.uppercase() }, h * .77f, w * .14f, h * .28f).forEachIndexed { i, slot ->
                        val t = age(i, 220f)
                        if (t > 0f) {
                            val at = slot.at + away
                            val pop = 1f + .8f * (1f - ease(t)) + .05f * energy
                            scale(pop, pop, at) { if (i == strong) smear(slot, at, alive) else label(slot, at, Color.White, Black, alive) }
                        }
                    }
                }
                // Paparazzi on the newsstand, on the strong beats.
                if (world == KIOSK && effects && energy > .55f) drawCircle(
                    Brush.radialGradient(listOf(Color.White, Color.Transparent), Offset(w * noise(active), h * .34f), w * .4f),
                    w * .4f, Offset(w * noise(active), h * .34f), alpha = (energy - .55f).coerceAtMost(.45f))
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
                fun turns(a: Int, b: Int) = chorusLook(a) && anyVerse(b)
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

            if (effects && surging && !intro && !ended) fireWipe((now - began) / 1_100f, time)
            // In the darkroom, the light goes out before the red bulb comes on.
            if (effects && world == DARKROOM && previous != DARKROOM) drawRect(Black, alpha = 1f - ease((now - began) / 900f))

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
