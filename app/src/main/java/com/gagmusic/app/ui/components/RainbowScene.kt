package com.gagmusic.app.ui.components

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.*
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

private val Pink = Color(0xFFFF4DA6)
private val Blue = Color(0xFF4D79FF)
private val Violet = Color(0xFF9B4DFF)
private val Sun = Color(0xFFFFD700)
private val Dusk = Color(0xFF0A0010)
private val candies = listOf(Pink, Blue, Violet, Sun)

// Worlds: four verse looks, three chorus looks, then silence and the ending.
private const val CANDY = 0
private const val ORBIT = 1
private const val FACETS = 2
private const val RIBBONS = 3
private const val PRISM = 4
private const val GIANT = 5
private const val PARADE = 6
private const val PAUSE = 7

private fun chorusWorld(world: Int) = world in PRISM..PARADE
private fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
private fun spring(t: Float) = 1f + 2.7f * (t - 1f).pow(3) + 1.7f * (t - 1f).pow(2)

/** Each new verse or chorus takes the next look of its family. */
private fun rainbowWorlds(lines: List<LyricLine>): IntArray {
    var verses = -1
    var choruses = -1
    var last: Boolean? = null
    return IntArray(lines.size) { i ->
        if (lines[i].text.isBlank()) PAUSE else {
            val chorus = isChorus(lines, i)
            if (chorus != last) if (chorus) choruses++ else verses++
            last = chorus
            if (chorus) PRISM + choruses % 3 else verses % 4
        }
    }
}

private fun DrawScope.sprite(image: ImageBitmap, centre: Offset, width: Float, alpha: Float = 1f) {
    if (alpha <= 0f || width < 1f) return
    drawImage(image, dstOffset = IntOffset((centre.x - width / 2).toInt(), (centre.y - width / 2).toInt()),
        dstSize = IntSize(width.toInt(), width.toInt()), alpha = alpha.coerceAtMost(1f))
}

/** The cover in a gold-rimmed round window. */
private fun DrawScope.medallion(cover: ImageBitmap?, centre: Offset, radius: Float, alpha: Float = 1f) {
    if (alpha <= 0f || radius < 1f) return
    drawCircle(Violet, radius, centre, alpha = alpha)
    if (cover != null) clipPath(Path().apply { addOval(Rect(centre, radius)) }) {
        drawImage(cover, dstOffset = IntOffset((centre.x - radius).toInt(), (centre.y - radius).toInt()),
            dstSize = IntSize((radius * 2).toInt(), (radius * 2).toInt()), alpha = alpha)
    }
    drawCircle(Sun, radius, centre, alpha = alpha, style = Stroke(radius * .09f))
}

private fun DrawScope.sparkle(centre: Offset, radius: Float, colour: Color, alpha: Float) {
    if (alpha <= 0f) return
    val path = Path().apply {
        moveTo(centre.x, centre.y - radius)
        quadraticBezierTo(centre.x, centre.y, centre.x + radius, centre.y)
        quadraticBezierTo(centre.x, centre.y, centre.x, centre.y + radius)
        quadraticBezierTo(centre.x, centre.y, centre.x - radius, centre.y)
        quadraticBezierTo(centre.x, centre.y, centre.x, centre.y - radius)
    }
    drawPath(path, colour, alpha = alpha.coerceAtMost(1f))
}

/** The ring picture is drawn so that its empty globe matches the sphere (radius 0.205 of the screen). */
private fun ringWidth(screen: Float) = screen * .205f / .2656f

/** Rainbow Pop: a candy planet for the verses, a puzzle diamond for the choruses, one continuous flight between them. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun RainbowScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val sky = ImageBitmap.imageResource(R.drawable.rainbow_sky)
    val rocket = ImageBitmap.imageResource(R.drawable.rainbow_rocket)
    val ring = ImageBitmap.imageResource(R.drawable.rainbow_ring)
    val context = LocalContext.current
    val cover by produceState<ImageBitmap?>(null, artwork) {
        value = null
        if (artwork.isNotEmpty()) {
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(720).allowHardware(false).build())
            value = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
        }
    }
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val worlds = remember(lines) { rainbowWorlds(lines) }
    val measurer = rememberTextMeasurer()
    val family = MaterialTheme.typography.titleLarge.fontFamily
    val spin = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val map = remember(title) { mutableMapOf<String, List<List<Offset>>>() }
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal).pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val radius = size.width * .21f
            if ((down.position - Offset(size.width / 2f, size.height * .29f)).getDistance() > radius * 1.8f) return@awaitEachGesture
            val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
            val speed = VelocityTracker()
            var turned = spin.value + (drag.position.x - down.position.x) / radius
            scope.launch { spin.stop(); spin.snapTo(turned) }
            horizontalDrag(drag.id) { change ->
                turned += change.positionChange().x / radius
                speed.addPosition(change.uptimeMillis, change.position)
                val target = turned
                scope.launch { spin.snapTo(target) }
                change.consume()
            }
            // The planet keeps its momentum, then goes back to its slow turn.
            val velocity = (speed.calculateVelocity().x / radius).coerceIn(-18f, 18f)
            scope.launch { spin.animateDecay(velocity, exponentialDecay(frictionMultiplier = .55f)) }
        }
    }) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val time = if (effects) now / 1000f else 0f
            val energy = if (effects) AudioTap.energy else 0f
            val line = lines.getOrNull(active)
            val last = lines.lastOrNull()
            val finish = last?.let { it.endMs ?: (it.timeMs + 6_000L) } ?: Long.MAX_VALUE
            val ended = active >= lines.lastIndex && now > finish
            val intro = line == null && lines.isNotEmpty() && now < lines.first().timeMs
            val world = if (ended) PAUSE else worlds.getOrNull(active) ?: PAUSE
            var first = active.coerceAtLeast(0)
            while (first > 0 && worlds.getOrNull(first - 1) == worlds.getOrNull(first)) first--
            val previous = if (ended) worlds.lastOrNull() ?: PAUSE else worlds.getOrNull(first - 1) ?: PAUSE
            val began = if (ended) finish else lines.getOrNull(first)?.timeMs ?: 0L
            val following = lines.getOrNull(active + 1)
            val next = following?.timeMs ?: finish
            val coming = worlds.getOrNull(active + 1) ?: PAUSE
            val arrived = if (effects) ((now - began) / 700f).coerceIn(0f, 1f) else 1f
            val leaving = if (effects && next - now < 450L) smooth(1f - (next - now) / 450f) else 0f

            // Text tools.
                fun style(px: Float) = TextStyle(fontFamily = family, fontSize = (px / density / fontScale).sp)
                fun measure(text: String, px: Float) = measurer.measure(text, style(px), maxLines = 1, softWrap = false)
                /** A word centred on [at]: dark rim, candy fill. */
                fun candy(look: TextLayoutResult, at: Offset, colour: Color, alpha: Float, fade: Float = 1f) {
                    val corner = at - Offset(look.size.width / 2f, look.size.height / 2f)
                    val a = (alpha * fade).coerceIn(0f, 1f)
                    if (a <= 0f) return
                    drawText(look, Dusk, corner, alpha = a, drawStyle = Stroke(look.size.height * .14f, join = StrokeJoin.Round))
                    drawText(look, colour, corner, alpha = a, drawStyle = Fill)
                }
            class Slot(val look: TextLayoutResult, val at: Offset, val row: Int)
                /* Words laid out in centred rows, shrunk until they fit the lower part of the screen. */
                fun layout(shown: List<MatchResult>, centreY: Float, start: Float, room: Float): List<Slot> {
                    var px = start
                    while (true) {
                        val looks = shown.map { word ->
                            var look = measure(word.value.uppercase(), px)
                            if (look.size.width > w * .86f) look = measure(word.value.uppercase(), px * w * .86f / look.size.width)
                            look
                        }
                        val gap = px * .28f
                        val rows = mutableListOf(mutableListOf<Int>())
                        var used = 0f
                        looks.forEachIndexed { i, look ->
                            if (used + look.size.width > w * .88f && rows.last().isNotEmpty()) { rows.add(mutableListOf()); used = 0f }
                            rows.last().add(i)
                            used += look.size.width + gap
                        }
                        val tall = px * 1.35f
                        if (rows.size * tall <= room || px < w * .045f) {
                            val slots = arrayOfNulls<Slot>(shown.size)
                            rows.forEachIndexed { r, row ->
                                var x = (w - row.sumOf { looks[it].size.width } - gap * (row.size - 1)) / 2
                                row.forEach { i ->
                                    slots[i] = Slot(looks[i], Offset(x + looks[i].size.width / 2f, centreY + (r - (rows.size - 1) / 2f) * tall), r)
                                    x += looks[i].size.width + gap
                                }
                            }
                            return slots.map { it!! }
                        }
                        px *= .9f
                    }
                }
            fun wordsOf(index: Int) = lines.getOrNull(index)?.text?.let { Regex("\\S+").findAll(it).toList() }.orEmpty()
            fun startOf(index: Int, word: MatchResult): Long {
                val sung = lines[index]
                val after = lines.getOrNull(index + 1)?.timeMs ?: sung.endMs ?: (sung.timeMs + 4_000L)
                val span = ((after.coerceAtMost(sung.timeMs + 8_000L) - sung.timeMs) * .7f).coerceIn(300f, 4_000f)
                val real = sung.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
                return real?.startMs ?: (sung.timeMs + (span * word.range.first / sung.text.length).toLong())
            }

            // Sky: a slow breathing zoom, never a cut.
            val zoom = max(w / sky.width, h / sky.height) * (1.08f + .03f * sin(time * .23f) + .02f * energy)
            drawRect(Dusk)
            drawImage(sky, dstOffset = IntOffset(((w - sky.width * zoom) / 2 + sin(time * .11f) * w * .02f).toInt(), ((h - sky.height * zoom) / 2).toInt()),
                dstSize = IntSize((sky.width * zoom).toInt(), (sky.height * zoom).toInt()))
            repeat(28) { i ->
                val at = Offset(w * ((i * .618f) % 1f), h * ((i * .371f + time * .006f) % 1f))
                val twinkle = .5f + .5f * sin(time * (1.1f + i % 5 * .23f) + i)
                sparkle(at, w * (.008f + .006f * (i % 3)) * (1f + energy * .5f), if (i % 3 == 0) Sun else Color.White, .2f + .5f * twinkle)
            }

            // How much of the chorus crystal and of the pause is on screen: both glide from one world to the next.
            fun blend(test: (Int) -> Boolean): Float {
                val from = if (test(previous)) 1f else 0f
                val to = if (test(world)) 1f else 0f
                return from + (to - from) * smooth(arrived)
            }
            val prism = blend(::chorusWorld)
            val rest = if (intro) 1f else blend { it == PAUSE }

            // Sugar planet: small in a corner, dancing low on the stage during silences.
            val turn = time * .35f - spin.value
            val dance = Offset(sin(time * 1.3f) * w * .09f, cos(time * 1.7f) * h * .012f) * rest
            coverSphere(cover, Offset(w * (.83f - .33f * rest), h * (.17f + .66f * rest)) + dance + Offset(0f, sin(time * .8f) * h * .008f),
                w * (.075f + .03f * rest) * (1f + energy * .08f), turn * 1.7f, Violet)

            val hero = Offset(w / 2, h * .29f + sin(time * .9f) * h * .008f)
            val beat = 1f + energy * .06f
            // 0 is the planet, 1 is the diamond. The change takes 900 ms in both directions.
            val morph = if (effects) smooth((now - began) / 900f) else 1f
            val was = if (chorusWorld(previous)) 1f else 0f
            val stone = was + ((if (chorusWorld(world)) 1f else 0f) - was) * morph
            // Rainbow rays open behind the diamond.
            if (stone > 0f) {
                val colours = listOf(Color(0xFFFF4D6D), Color(0xFFFF9F43), Sun, Color(0xFF4DE38A), Blue, Violet, Pink)
                repeat(14) { i ->
                    val angle = i * PI.toFloat() * 2 / 14 + time * .18f
                    val reach = max(w, h) * stone
                    val ray = Path().apply {
                        moveTo(hero.x, hero.y)
                        lineTo(hero.x + cos(angle - .09f) * reach, hero.y + sin(angle - .09f) * reach)
                        lineTo(hero.x + cos(angle + .09f) * reach, hero.y + sin(angle + .09f) * reach)
                        close()
                    }
                    drawPath(ray, colours[i % colours.size], alpha = (.1f + .12f * energy) * stone)
                }
            }

            // The star word of a verse circles the planet, then dives into its place as it is sung.
            class Moon(val look: TextLayoutResult, val at: Offset, val size: Float, val alpha: Float, val behind: Boolean)
            val moons = if (!effects) emptyList() else listOf(active, active + 1).mapNotNull { index ->
                val words = wordsOf(index)
                if (words.isEmpty() || (worlds.getOrNull(index) ?: PAUSE) > RIBBONS) return@mapNotNull null
                val chosen = star(words, title)
                val start = startOf(index, chosen)
                if (now < start - 1_800L || now >= start) return@mapNotNull null
                val slot = layout(words, h * .67f, w * .105f, h * .34f)[words.indexOf(chosen)]
                val landing = smooth((now - (start - 550L)) / 550f)
                val angle = time * 3.4f + index
                val orbit = hero + Offset(cos(angle) * w * .4f, sin(angle) * h * .065f + cos(angle) * h * .022f)
                Moon(slot.look, orbit + (slot.at - orbit) * landing, .55f + .45f * landing + .08f * sin(angle) * (1f - landing),
                    smooth((now - (start - 1_800L)) / 300f), sin(angle) < 0f && landing < .25f)
            }
            fun moon(it: Moon) = scale(it.size, it.size, it.at) { candy(it.look, it.at, Sun, it.alpha) }
            moons.filter { it.behind }.forEach { moon(it) }

            // The planet trembles just before it bursts.
            val tremble = if (effects && !chorusWorld(world) && chorusWorld(coming)) leaving else 0f
            val globe = hero + Offset(sin(now * .09f) * w * .012f * tremble, cos(now * .11f) * w * .008f * tremble)
            val radius = w * .205f * beat * (1f + .07f * tremble)
            val body = 1f - smooth(stone / .2f)
            val band = ringWidth(w) * beat * (1f + .07f * tremble)
            if (body > 0f) {
                if (body < 1f) drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { alpha = body })
                coverSphere(cover, globe, radius, turn, Pink)
                // The ring picture passes in front of the globe.
                drawImage(ring, dstOffset = IntOffset((globe.x - .497f * band).toInt(), (globe.y - .459f * band).toInt()),
                    dstSize = IntSize(band.toInt(), band.toInt()))
                if (body < 1f) drawContext.canvas.restore()
            }
            val gemWidth = w * .82f * beat
            val whole = smooth((stone - .8f) / .2f)
            if (stone > 0f && stone < 1f) shards(cover, globe, radius, hero, gemWidth, stone, smooth(stone / .15f) * (1f - whole))
            // The puzzle starts once the pieces have gathered, and stays still while the stone breaks up.
            var chorusStart = when { chorusWorld(world) -> first; ended -> lines.lastIndex; else -> first - 1 }
            while (chorusStart > 0 && chorusWorld(worlds.getOrNull(chorusStart - 1) ?: PAUSE)) chorusStart--
            val puzzle = if (!effects) 3_500L
                else (if (chorusWorld(world)) now else began) - (lines.getOrNull(chorusStart)?.timeMs ?: 0L) - 900L
            puzzleDiamond(cover, hero, gemWidth, puzzle, whole)
            moons.filter { !it.behind }.forEach { moon(it) }

            // In a silence the stars link up and write the title.
            if (world == PAUSE && !intro) {
                val since = if (effects) (now - began).toFloat() else 5_000f
                val until = if (ended) Long.MAX_VALUE else next
                val length = if (ended) 6_000f else (next - began).toFloat()
                val fade = if (effects && until != Long.MAX_VALUE) ((until - now) / 400f).coerceIn(0f, 1f) else 1f
                if (length >= 2_000f) {
                    val letters = map.getOrPut("${w.toInt()}x${h.toInt()}") { constellation(title, w, h * .62f) }
                    val total = letters.sumOf { it.size }
                    val drawn = (total * smooth(since / min(2_600f, length * .65f))).toInt()
                    var index = 0
                    letters.forEach { contour ->
                        contour.forEachIndexed { i, point ->
                            if (index < drawn) {
                                if (i > 0) drawLine(Color(0xFFB8C8FF), contour[i - 1], point, 1.5.dp.toPx(), alpha = .7f * fade)
                                val twinkle = .75f + .25f * sin(time * 3f + index)
                                sparkle(point, w * .012f * twinkle * (1f + .8f * max(0f, 1f - (drawn - index) / 8f)), if (index % 7 == 0) Sun else Color.White, fade)
                            }
                            index++
                        }
                    }
                }
            }

            // Intro: the rocket flies in with the cover in its porthole, then leaves as the song starts.
            if (intro) {
                val start = lines.first().timeMs.toFloat()
                val enter = if (effects) smooth(now / min(1600f, start * .6f).coerceAtLeast(1f)) else 1f
                val exit = if (effects) smooth(1f - (start - now) / min(900f, start * .4f).coerceAtLeast(1f)) else 0f
                val at = Offset(w * (-.45f + .95f * enter + .95f * exit), h * (.92f - .5f * enter - .5f * exit) + sin(time * 3f) * h * .007f)
                val width = w * .78f
                repeat(16) { i ->
                    val p = (time * 1.2f + i / 16f) % 1f
                    sparkle(at + Offset(-width * (.22f + .5f * p), width * (.2f + .45f * p) + sin(i * 2.4f) * width * .06f * p),
                        w * .035f * (1f - p), candies[i % 4], if (effects) 1f - p else 0f)
                }
                sprite(rocket, at, width)
                medallion(cover, at + Offset(width * .129f, -width * .136f), width * .092f)
            }

            // Words of the current line, timed on the singing and fading upwards before the next line.
            val words = line?.text?.let { Regex("\\S+").findAll(it).toList() }.orEmpty()
            if (line != null && words.isNotEmpty() && !ended) {
                val exit = if (effects && following != null) ((next - now) / 260f).coerceIn(0f, 1f) else 1f
                val moonWord = if (effects && world <= RIBBONS) star(words, title) else null
                fun age(word: MatchResult): Float {
                    if (!effects) return 1f
                    val start = startOf(active, word)
                    // The orbiting word has already landed at full size.
                    if (word === moonWord && word.range == moonWord.range && now >= start) return 1f
                    return ((now - start) / 420f).coerceIn(0f, 1f)
                }
                val strong = star(words, title)
                val ink = listOf(Color.White, Color(0xFFFF8CC6), Color(0xFF9DB6FF), Sun)
                fun colourOf(i: Int) = if (words[i] === strong) Sun else ink[(i + active) % 3]

                val lift = Offset(0f, -(1f - exit) * h * .035f)
                val centre = h * .67f
                when (world) {
                    CANDY, ORBIT, FACETS, RIBBONS -> {
                        val slots = layout(words, centre, w * .105f, h * .34f)
                        if (world == RIBBONS) slots.groupBy { it.row }.forEach { (row, set) ->
                            val t = smooth(age(words[slots.indexOf(set.first())]) * 1.4f)
                            val from = if (row % 2 == 0) -w else w
                            val y = set.first().at.y
                            val tall = set.maxOf { it.look.size.height }.toFloat()
                            rotate(-2.5f, Offset(w / 2, y)) {
                                drawRect(candies[row % 3], Offset(-w * .1f + from * (1f - t), y - tall * .5f) + lift, Size(w * 1.2f, tall), alpha = .72f * exit)
                            }
                        }
                        slots.forEachIndexed { i, slot ->
                            val t = age(words[i])
                            if (t <= 0f) return@forEachIndexed
                            val float = Offset(0f, sin(time * 2.2f + i * .7f) * h * .003f)
                            when (world) {
                                CANDY -> {
                                    val pop = .25f + .75f * spring(t)
                                    val at = slot.at + float + lift + Offset(0f, (1f - smooth(t)) * h * .05f)
                                    rotate((1f - smooth(t)) * if (i % 2 == 0) -14f else 14f, at) {
                                        scale(pop, pop, at) { candy(slot.look, at, colourOf(i), t * 3f, exit) }
                                    }
                                    if (t < 1f) repeat(5) { s ->
                                        val angle = s * 1.257f + i
                                        sparkle(at + Offset(cos(angle), sin(angle)) * (slot.look.size.width * (.3f + .5f * t)), w * .022f * (1f - t), candies[s % 4], 1f - t)
                                    }
                                }
                                ORBIT -> {
                                    // A spiral around the block, landing exactly in place.
                                    val left = 1f - smooth(t)
                                    val angle = i * .9f + left * 4f
                                    val at = slot.at + Offset(cos(angle) * w * .55f, sin(angle) * h * .16f) * left + float + lift
                                    scale(.4f + .6f * smooth(t), .4f + .6f * smooth(t), at) { candy(slot.look, at, colourOf(i), t * 2.5f, exit) }
                                }
                                FACETS -> {
                                    val at = slot.at + float + lift
                                    val halfW = slot.look.size.width / 2f + w * .022f
                                    val halfH = slot.look.size.height * .52f
                                    val gem = Path().apply {
                                        moveTo(at.x - halfW - w * .025f, at.y); lineTo(at.x - halfW * .8f, at.y - halfH)
                                        lineTo(at.x + halfW * .8f, at.y - halfH); lineTo(at.x + halfW + w * .025f, at.y)
                                        lineTo(at.x + halfW * .8f, at.y + halfH); lineTo(at.x - halfW * .8f, at.y + halfH); close()
                                    }
                                    val flip = spring(t).coerceAtLeast(0f)
                                    scale(flip, 1f, at) {
                                        drawPath(gem, candies[i % 3], alpha = .55f * smooth(t) * exit)
                                        drawPath(gem, Color.White, alpha = .8f * smooth(t) * exit, style = Stroke(1.5.dp.toPx()))
                                        candy(slot.look, at, if (words[i] === strong) Sun else Color.White, t * 2f, exit)
                                    }
                                }
                                else -> {
                                    val from = if (slot.row % 2 == 0) -w else w
                                    candy(slot.look, slot.at + lift + Offset(from * (1f - smooth(t * 1.2f)), 0f), if (words[i] === strong) Sun else Color.White, t * 2f, exit)
                                }
                            }
                        }
                    }
                    PRISM -> {
                        layout(words, centre, w * .11f, h * .32f).forEachIndexed { i, slot ->
                            val t = age(words[i])
                            val at = hero + (slot.at - hero) * smooth(t) + lift
                            val pop = (.2f + .8f * spring(t)) * if (words[i] === strong) 1f + .08f * energy else 1f
                            if (t > 0f) scale(pop, pop, at) { candy(slot.look, at, colourOf(i), t * 2f, exit) }
                        }
                    }
                    GIANT -> {
                        val text = strong.value.trim(',', '.', '!', '?').uppercase()
                        val probe = measure(text, 100f)
                        val look = measure(text, (100f * w * .92f / probe.size.width.coerceAtLeast(1)).coerceAtMost(h * .13f))
                        val t = age(strong)
                        val at = Offset(w / 2, h * .61f) + lift
                        val pop = 1f + 1.1f * (1f - smooth(t)) + .05f * energy
                        if (t > 0f) {
                            scale(pop, pop, at) { candy(look, at, Sun, t * 2f, exit) }
                            repeat(12) { s ->
                                val spot = at + Offset(look.size.width * (((s * .618f) % 1f) - .5f), look.size.height * (((s * .371f) % 1f) - .5f))
                                sparkle(spot, w * .028f, Color.White, max(0f, sin(time * 2.4f + s)) * t * exit)
                            }
                        }
                        val others = words.filter { it !== strong }
                        if (others.isNotEmpty()) layout(others, h * .76f, w * .07f, h * .18f).forEachIndexed { i, slot ->
                            val a = age(others[i])
                            candy(slot.look, slot.at + lift + Offset(0f, (1f - smooth(a)) * h * .03f), Color.White, a, exit)
                        }
                    }
                    else -> {
                        // Parade: the star word marches in both directions behind the line.
                        val text = strong.value.trim(',', '.', '!', '?').uppercase() + "  ★  "
                        val look = measure(text, w * .1f)
                        val width = look.size.width.toFloat().coerceAtLeast(1f)
                        listOf(.5f, .82f, .9f).forEachIndexed { band, at ->
                            val y = h * at
                            val t = smooth(arrived * 1.3f - band * .1f)
                            val direction = if (band % 2 == 0) 1f else -1f
                            val drift = ((time * w * .16f * direction) % width + width) % width
                            translate(left = direction * -w * (1f - t)) {
                                drawRect(candies[band], Offset(0f, y - look.size.height * .5f), Size(w, look.size.height.toFloat()), alpha = .85f * exit)
                                var x = drift - width
                                while (x < w) {
                                    drawText(look, Color.White, Offset(x, y - look.size.height / 2f), alpha = exit)
                                    x += width
                                }
                            }
                        }
                        layout(words, h * .66f, w * .095f, h * .2f).forEachIndexed { i, slot ->
                            val t = age(words[i])
                            val pop = .3f + .7f * spring(t)
                            if (t > 0f) scale(pop, pop, slot.at + lift) { candy(slot.look, slot.at + lift, colourOf(i), t * 2f, exit) }
                        }
                    }
                }
            }

            if (effects) {
                // Leaving a chorus: a glitter wave crosses the screen, peaking on the change.
                val out = if (chorusWorld(world) && !chorusWorld(coming) && coming != PAUSE) leaving * .5f else 0f
                val back = if (chorusWorld(previous) && !chorusWorld(world) && world != PAUSE && arrived < 1f) .5f + arrived * .5f else 0f
                val wave = max(out, back)
                if (wave > 0f && wave < 1f) repeat(150) { i ->
                    val x = w * (-.6f + 2.2f * wave) + w * .55f * (((i * .618f) % 1f) - .5f)
                    val y = h * ((i * .3819f) % 1f) + sin(i + time * 5f) * h * .01f
                    sparkle(Offset(x, y), w * (.012f + .03f * ((i * .137f) % 1f)), candies[i % 4], sin(wave * PI.toFloat()))
                }
                // Into a silence: one soft bubble swells, then bursts into sparkles.
                if (world == PAUSE && previous != PAUSE && arrived < 1f) {
                    val middle = Offset(w / 2, h * .6f)
                    val radius = w * (.1f + .75f * smooth(arrived))
                    drawCircle(Violet, radius, middle, alpha = .25f * (1f - arrived))
                    drawCircle(Color.White, radius, middle, alpha = .8f * (1f - smooth(arrived)), style = Stroke(3.dp.toPx()))
                    if (arrived > .55f) repeat(24) { i ->
                        val angle = i * PI.toFloat() / 12
                        sparkle(middle + Offset(cos(angle), sin(angle)) * (radius * 1.08f), w * .025f, candies[i % 4], 1f - arrived)
                    }
                }
            }
            // The end: confetti starts gently, then the sky settles.
            if (ended && effects) {
                val since = (now - finish).toFloat()
                val strength = smooth(since / 900f) * (1f - smooth((since - 7_000f) / 3_000f))
                if (strength > 0f) repeat(90) { i ->
                    val fall = (time * (.09f + .08f * ((i * .29f) % 1f)) + i * .618f) % 1f
                    val at = Offset(w * ((i * .3819f) % 1f) + sin(time * 2f + i) * w * .025f, h * fall)
                    rotate(time * 90f + i * 37f, at) { drawRect(candies[i % 4], at, Size(w * .022f, w * .011f), alpha = strength) }
                }
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 24.dp, end = 24.dp)
            .background(Dusk.copy(alpha = .8f), RoundedCornerShape(50)).padding(horizontal = 22.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFB3D9), maxLines = 1)
        }
    }
}
