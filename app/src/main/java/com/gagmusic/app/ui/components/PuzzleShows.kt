package com.gagmusic.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.*
import kotlin.random.Random

/*
 * Themes with a show of their own: pieces, way of breaking and way of rebuilding.
 * A cycle: assembled, break apart (.22-.48), change course (.50-.62), rebuild (.63-.93), assembled.
 */
internal val showThemes = setOf("survivor", "villain", "queen", "angel", "cyber", "disco", "y2k", "velvet", "venom", "cloud", "solara", "chaos", "rainbow", "revolution", "african")

private const val TAU = (2 * PI).toFloat()
private const val POINTS = 48

/** One piece at rest: its centre, the outline around that centre, and two private random values. */
internal class Piece(val index: Int, val home: Offset, val rest: List<Offset>, val a: Float, val b: Float)

/** Where a piece is, compared with its place in the picture. */
internal data class Pose(val move: Offset = Offset.Zero, val turn: Float = 0f, val scale: Float = 1f, val alpha: Float = 1f, val morph: Float = 0f)

private fun ease(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
private fun mix(a: Offset, b: Offset, t: Float) = a + (b - a) * t
private fun heart(t: Float): Offset {
    val x = sin(t).pow(3)
    val y = 13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t)
    return Offset(x, -(y + 2.5f) / 14.5f)
}

/** The outline a square piece turns into while it flies, in half-cell units. */
private fun silhouette(id: String, i: Int): Offset {
    val t = i * TAU / POINTS
    val s = sin(t)
    val c = cos(t)
    return when (id) {
        "survivor" -> heart(t) * 1.25f
        "queen" -> Offset(s, -c) / (abs(s) + abs(c)) * 1.35f
        "angel" -> Offset(.48f * s * (if (i % 4 == 0) .7f else 1f), -c * 1.35f)
        // Mirror-ball facet, bubble, drop of venom, puff of cloud.
        "disco" -> {
            val a = (t / (TAU / 6)) % 1f - .5f
            Offset(s, -c) * (.866f / cos(a * TAU / 6))
        }
        "y2k" -> Offset(s, -c)
        "venom" -> Offset(s * (1f - max(0f, c)).coerceAtLeast(.08f) * .85f, -c * 1.2f - max(0f, c).pow(4) * .5f)
        "cloud" -> Offset(s, -c) * (1.1f + .22f * abs(sin(t * 3.5f)))
        else -> Offset(s, -c) / max(abs(s), abs(c))
    }
}

internal fun showPieces(id: String, w: Float, h: Float): List<Piece> {
    val random = Random(41)
    fun piece(index: Int, points: List<Offset>): Piece {
        val centre = points.reduce(Offset::plus) / points.size.toFloat()
        return Piece(index, centre, points.map { it - centre }, random.nextFloat(), random.nextFloat())
    }
    val pieces = mutableListOf<Piece>()
    when (id) {
        "cyber" -> {
            val rows = 26
            val rh = h / rows
            for (r in 0 until rows) {
                val cut = w * (.25f + random.nextFloat() * .5f)
                listOf(0f to cut, cut to w).forEach { (x0, x1) ->
                    pieces += piece(pieces.size, listOf(Offset(x0, r * rh), Offset(x1, r * rh), Offset(x1, (r + 1) * rh + 1), Offset(x0, (r + 1) * rh + 1)))
                }
            }
        }
        "velvet" -> {
            val count = 12
            val sw = w / count
            repeat(count) { c ->
                pieces += piece(c, listOf(Offset(c * sw, 0f), Offset((c + 1) * sw + 1, 0f), Offset((c + 1) * sw + 1, h), Offset(c * sw, h)))
            }
        }
        // Sun rays (from the middle) and rainbow arcs (from low in the picture): slices of rings.
        "solara", "rainbow" -> {
            val c = Offset(w / 2, if (id == "solara") h / 2 else h * .66f)
            val reach = listOf(Offset.Zero, Offset(w, 0f), Offset(0f, h), Offset(w, h)).maxOf { (it - c).getDistance() }
            val rings = if (id == "solara") 4 else 9
            val slices = if (id == "solara") 16 else 7
            for (r in 0 until rings) for (n in 0 until slices) {
                val inner = reach * r / rings
                val outer = reach * (r + 1) / rings + 1.2f
                val start = n * TAU / slices + if (id == "rainbow") r * .37f else 0f
                fun at(radius: Float, step: Int) = (start + step * (TAU / slices + .006f) / 6).let { c + Offset(cos(it), sin(it)) * radius }
                pieces += piece(pieces.size, List(7) { at(outer, it) } + List(7) { at(inner, 6 - it) })
            }
        }
        // Woven cloth: every square is two triangles, alternating like a weave.
        "african" -> {
            val cols = 6
            val cw = w / cols
            val rows = ceil(h / cw).toInt().coerceAtLeast(1)
            val ch = h / rows
            for (r in 0 until rows) for (c in 0 until cols) {
                val a = Offset(c * cw, r * ch); val b = Offset((c + 1) * cw + 1, r * ch)
                val d = Offset((c + 1) * cw + 1, (r + 1) * ch + 1); val e = Offset(c * cw, (r + 1) * ch + 1)
                val halves = if ((c + r) % 2 == 0) listOf(listOf(a, b, d), listOf(a, d, e)) else listOf(listOf(a, b, e), listOf(b, d, e))
                halves.forEach { pieces += piece(pieces.size, it) }
            }
        }
        // Posters: wide sheets whose torn edges still fit each other.
        "revolution" -> {
            val cols = 2
            val rows = 7
            val cw = w / cols
            val ch = h / rows
            val teeth = 8
            val edges = List(rows + 1) { r ->
                List(cols * teeth + 1) { i ->
                    val jag = if (r == 0 || r == rows) 0f else (random.nextFloat() - .5f) * ch * .35f
                    Offset(i * cw / teeth, r * ch + jag)
                }
            }
            for (r in 0 until rows) for (c in 0 until cols) {
                val top = edges[r].subList(c * teeth, (c + 1) * teeth + 1)
                val bottom = edges[r + 1].subList(c * teeth, (c + 1) * teeth + 1)
                pieces += piece(pieces.size, top + bottom.reversed().map { it + Offset(0f, 1f) })
            }
        }
        // Rubble: uneven blocks.
        "chaos" -> {
            val cols = 5
            val cw = w / cols
            val rows = ceil(h / cw).toInt().coerceAtLeast(1)
            val ch = h / rows
            val grid = List(rows + 1) { r ->
                List(cols + 1) { c ->
                    val jx = if (c == 0 || c == cols) 0f else (random.nextFloat() - .5f) * .6f
                    val jy = if (r == 0 || r == rows) 0f else (random.nextFloat() - .5f) * .6f
                    Offset((c + jx) * cw, (r + jy) * ch)
                }
            }
            for (r in 0 until rows) for (c in 0 until cols) {
                pieces += piece(pieces.size, listOf(grid[r][c], grid[r][c + 1], grid[r + 1][c + 1], grid[r + 1][c]))
            }
        }
        "villain" -> {
            val cols = 4
            val cw = w / cols
            val rows = ceil(h / (cw * 1.2f)).toInt().coerceAtLeast(1)
            val ch = h / rows
            val grid = List(rows + 1) { r ->
                List(cols + 1) { c ->
                    val jx = if (c == 0 || c == cols) 0f else (random.nextFloat() - .5f) * .55f
                    val jy = if (r == 0 || r == rows) 0f else (random.nextFloat() - .5f) * .55f
                    Offset((c + jx) * cw, (r + jy) * ch)
                }
            }
            for (r in 0 until rows) for (c in 0 until cols) {
                val a = grid[r][c]; val b = grid[r][c + 1]; val d = grid[r + 1][c + 1]; val e = grid[r + 1][c]
                val halves = if ((c + r) % 2 == 0) listOf(listOf(a, b, d), listOf(a, d, e)) else listOf(listOf(a, b, e), listOf(b, d, e))
                halves.forEach { pieces += piece(pieces.size, it) }
            }
        }
        else -> {
            val cols = if (id == "queen" || id == "cloud") 5 else 6
            val cw = w / cols
            val rows = ceil(h / cw).toInt().coerceAtLeast(1)
            val ch = h / rows
            for (r in 0 until rows) for (c in 0 until cols) {
                val centre = Offset((c + .5f) * cw, (r + .5f) * ch)
                val square = List(POINTS) { val p = silhouette("", it); Offset(p.x * (cw / 2 + .7f), p.y * (ch / 2 + .7f)) }
                pieces += Piece(pieces.size, centre, square, random.nextFloat(), random.nextFloat())
            }
        }
    }
    return pieces
}

/** [pulse] is the music's beat (null: no music followed, the heart keeps its own). */
internal fun showPose(id: String, phase: Float, piece: Piece, count: Int, w: Float, h: Float, pulse: Float? = null): Pose {
    val centre = Offset(w / 2, h / 2)
    val home = piece.home
    val away = home - centre
    val far = (away.getDistance() / centre.getDistance().coerceAtLeast(1f)).coerceIn(0f, 1f)
    // Each theme has its own order of departure and of return.
    val leave = when (id) {
        "villain" -> far
        "queen" -> 1f - far
        "angel" -> home.y / h
        "velvet" -> 1f - abs(away.x) / centre.x
        "venom" -> 1f - home.y / h
        "cloud" -> 1f - home.x / w
        "solara" -> far
        "african" -> home.y / h
        else -> piece.a
    }.coerceIn(0f, 1f)
    val come = when (id) {
        "villain", "queen" -> far
        "cyber", "venom" -> home.y / h
        "disco" -> far
        "velvet", "african" -> home.x / w
        "solara" -> 1f - home.y / h
        "rainbow" -> far
        "angel" -> 1f - home.y / h
        else -> piece.b
    }.coerceIn(0f, 1f)
    val out = ease((phase - .22f - leave * .10f) / .16f)
    // Rubble and posters do not glide home: they slam into place.
    val back = if (id == "chaos" || id == "revolution") ((phase - .66f - come * .19f) / .07f).coerceIn(0f, 1f).let { it * it }
    else ease((phase - .63f - come * .12f) / .18f)
    val k = out * (1f - back)
    if (k <= 0f) return Pose()
    val w2 = ease((phase - .50f) / .12f) // from the breaking path to the rebuilding one
    val morph = ease(k * 3f)
    val sway = sin(phase * TAU * 5 + piece.a * TAU)
    return when (id) {
        // Hearts burst upwards, gather into one great beating heart, then go home.
        "survivor" -> {
            val beat = 1f + if (pulse == null) .09f * max(0f, sin(phase * TAU * 14)).pow(2) else .16f * pulse
            val burst = away * .7f + Offset(sway * w * .06f, -h * (.08f + .22f * piece.a))
            val spot = heart(piece.index * 2.39996f) * (sqrt((piece.index + .5f) / count) * w * .44f * beat)
            val gathered = centre + spot - home
            Pose(mix(burst, gathered, w2) * k, sway * 18f * k * (1 - w2), 1f + ((if (pulse != null) pulse * .22f else if (w2 < .5f) 0f else beat - 1f) - .25f * w2) * k, 1f, morph)
        }
        // Glass shards fall under their weight, then climb back from the point of impact.
        "villain" -> {
            val fall = Offset(away.x * .35f, (h - home.y) * .75f + h * .12f * piece.a)
            val rise = Offset(away.x * .9f, away.y * .9f)
            Pose(mix(fall, rise, w2) * k, (piece.a - .5f) * 220f * k, 1f - .15f * k, 1f - .2f * k)
        }
        // The crown opens: jewels rise into an arc of points, then are set one by one from the centre.
        "queen" -> {
            val u = piece.index.toFloat() / (count - 1).coerceAtLeast(1)
            val point = abs(((u * 5f) % 1f) - .5f) * 2f
            val crown = Offset(w * (.06f + .88f * u), h * (.16f + .14f * point)) - home
            val halo = away * 1.25f
            Pose(mix(crown, halo, w2) * k, sway * 14f * k, 1f - .45f * k, 1f, morph)
        }
        // Feathers lift off, then drift softly down from above.
        "angel" -> {
            val lift = Offset(sway * w * .12f, -home.y * .8f - h * .1f * piece.a)
            val drift = Offset(sin(phase * TAU * 3 + piece.b * TAU) * w * .18f, -h * (.35f + .25f * piece.b))
            Pose(mix(lift, drift, w2) * k, sway * 40f * k, 1f - .2f * k, 1f - .35f * k, morph)
        }
        // Mirror ball: facets whirl outwards, then spiral back in the other direction.
        "disco" -> {
            fun whirl(angle: Float, reach: Float) = Offset(
                away.x * cos(angle) - away.y * sin(angle), away.x * sin(angle) + away.y * cos(angle)) * reach - away
            val burst = whirl(2.2f * k, 1f + .7f * k)
            val spiral = whirl(-4f * k, 1f - .55f * k)
            Pose(mix(burst, spiral, w2), (if (piece.index % 2 == 0) 180f else -180f) * k, 1f - .3f * k, 1f, morph)
        }
        // Bubbles swell and pop, then blow up again from nothing, in their place.
        "y2k" -> {
            val float = Offset(sway * w * .03f, -h * .05f) * k
            val popped = (1f + .5f * k) + ((1f - .97f * k) - (1f + .5f * k)) * w2
            val fading = (1f - k) + ((1f - .25f * k) - (1f - k)) * w2
            Pose(float * (1f - w2), 0f, popped, fading, morph)
        }
        // The curtain parts and gathers into folds, then the cloth drops back from above.
        "velvet" -> {
            val side = if (home.x < centre.x) home.x * .14f else w - (w - home.x) * .14f
            val folded = Offset(side - home.x, 0f)
            val hung = Offset(0f, -h * 1.02f)
            Pose(mix(folded, hung, w2) * k)
        }
        // The picture drips away, then climbs back as swaying tentacles.
        "venom" -> {
            val drip = Offset(sway * w * .015f, h - home.y + h * .08f * piece.a)
            val wave = sin(phase * TAU * 3 + home.x / w * 9f + home.y / h * 6f)
            val tentacle = Offset(wave * w * .14f, h - home.y * .4f)
            Pose(mix(drip, tentacle, w2) * k, wave * 25f * k * w2, 1f - .25f * k, 1f, morph)
        }
        // The wind carries the clouds off, then they condense again from all around.
        "cloud" -> {
            val wind = Offset(w * (.5f + .5f * piece.a), -h * .05f * piece.b + sway * h * .015f)
            val mist = away * .55f + Offset(sway * w * .05f, sin(phase * TAU * 3 + piece.b * TAU) * h * .03f)
            Pose(mix(wind, mist, w2) * k, 0f, 1f + .7f * k, 1f - .92f * k, morph)
        }
        // Solar burst: rays are blown outwards, then rise again from below the horizon.
        "solara" -> {
            val burst = away * 1.5f
            val dawn = Offset(away.x * .25f, h * 1.05f - home.y * .35f)
            Pose(mix(burst, dawn, w2) * k, 0f, 1f + .35f * k * (1 - w2), 1f - .3f * k)
        }
        // Tornado: everything circles and climbs, then drops like stones.
        "chaos" -> {
            val angle = piece.a * TAU + phase * TAU * 5
            val radius = w * (.12f + .42f * piece.b)
            val twister = centre + Offset(cos(angle) * radius, (piece.a - .5f) * h * .75f + sin(angle) * radius * .28f) - home
            val sky = Offset(0f, -h * (.75f + .35f * piece.b))
            Pose(mix(twister, sky, w2) * k, (piece.b - .5f) * 540f * k * (1 - w2), 1f - .3f * k * (1 - w2))
        }
        // Arcs slide around their common centre, then close back from the other side.
        "rainbow" -> {
            val pivot = Offset(w / 2, h * .66f)
            val arm = home - pivot
            val ring = (arm.getDistance() / (h / 9f)).toInt()
            val way = if (ring % 2 == 0) 1f else -1f
            val angle = way * (2.2f + (-3f - 2.2f) * w2) * k
            val turned = Offset(arm.x * cos(angle) - arm.y * sin(angle), arm.x * sin(angle) + arm.y * cos(angle))
            Pose(turned - arm, angle * 360f / TAU, 1f, 1f - .75f * k)
        }
        // Posters are ripped off, then new pasting blows slap them back one by one.
        "revolution" -> {
            val side = if (piece.index % 2 == 0) -1f else 1f
            val ripped = Offset(side * w * .95f, h * (.12f + .2f * piece.a))
            Pose(ripped * (k * (1 - w2)), side * 55f * k * (1 - w2), 1f + 1.3f * k * w2, 1f - k * (.15f + .85f * w2))
        }
        // Unweaving thread by thread, then weaving again: warp and weft cross.
        "african" -> {
            val column = (home.x / (w / 6f)).toInt()
            val row = (home.y / (w / 6f)).toInt()
            val thread = Offset(if (row % 2 == 0) -w * 1.05f else w * 1.05f, 0f)
            val loom = Offset(0f, if (column % 2 == 0) -h * .85f else h * .85f)
            Pose(mix(thread, loom, w2) * k)
        }
        // Digital fault: strips jump by steps, then a scan line prints them back from top to bottom.
        else -> {
            val step = floor(phase * 90f).toInt()
            val jump = (Random(piece.index * 131 + step).nextFloat() - .5f) * w * .9f
            val glitch = Offset(jump, 0f)
            val queued = Offset(if (piece.index % 2 == 0) -w * .18f else w * .18f, 0f)
            Pose(mix(glitch, queued, w2) * k, 0f, 1f, 1f - k * (.25f + .75f * w2))
        }
    }
}

/** The finish of a flying piece: glass edge, rainbow tint, mirror flash, bubble shine, fold shadow... */
private fun DrawScope.decorate(id: String, phase: Float, piece: Piece, pose: Pose, path: Path, half: Float, flying: Float, accent: Color) {
    val edge = flying * pose.alpha
    fun outline(colour: Color, width: Float = 2f) = drawPath(path, colour.copy(alpha = edge), style = Stroke(width * density))
    when (id) {
        "survivor" -> {
            // Hearts take the colours of the rainbow while they are in the air.
            val colour = Color.hsv((piece.index % 6) * 55f, .85f, 1f)
            drawPath(path, colour.copy(alpha = .38f * flying))
            outline(colour)
        }
        "disco" -> {
            val flash = max(0f, sin(phase * TAU * 9 + piece.a * TAU)).pow(6)
            drawPath(path, Color.hsv((piece.b * 360f + phase * 720f) % 360f, .6f, 1f, .28f * flying))
            drawPath(path, Color.White.copy(alpha = .75f * flash * flying))
            outline(Color.White, 1f)
        }
        "y2k" -> {
            val r = half * 1.2f
            drawCircle(Color.White.copy(alpha = .7f * edge), r, piece.home, style = Stroke(1.5f * density))
            drawCircle(Color.White.copy(alpha = .9f * edge), r * .18f, piece.home + Offset(-r * .42f, -r * .42f))
        }
        "velvet" -> drawPath(path, Brush.horizontalGradient(
            listOf(Color.Black.copy(alpha = .75f * flying), accent.copy(alpha = .12f * flying), Color.Black.copy(alpha = .55f * flying)),
            startX = piece.home.x - half, endX = piece.home.x + half,
        ))
        "venom" -> {
            drawPath(path, accent.copy(alpha = .22f * flying))
            drawLine(accent.copy(alpha = .7f * edge), piece.home, piece.home + Offset(0f, -half * 2.4f), strokeWidth = half * .22f, cap = StrokeCap.Round)
            outline(accent)
        }
        "solara" -> {
            drawPath(path, Color(0xFFFFC23D).copy(alpha = .28f * flying))
            outline(Color(0xFFFFE9A8), 1.5f)
        }
        "rainbow" -> {
            val colour = Color.hsv((piece.index / 7 % 7) * 48f, .8f, 1f)
            drawPath(path, colour.copy(alpha = .4f * flying))
            outline(colour)
        }
        "revolution" -> outline(Color(0xFFF2E8D5), 3f)
        "african" -> {
            // The thread that pulls the piece.
            val colour = listOf(Color(0xFFE8A317), Color(0xFFB7410E), Color(0xFF2E7D32))[piece.index % 3]
            val pull = pose.move / pose.move.getDistance().coerceAtLeast(1f)
            drawLine(colour.copy(alpha = .85f * edge), piece.home, piece.home - pull * (half * 2.5f), strokeWidth = 3f * density, cap = StrokeCap.Round)
            outline(colour)
        }
        "chaos" -> {
            drawPath(path, Color.Black.copy(alpha = .2f * flying))
            outline(accent, 1.5f)
        }
        "cloud" -> drawPath(path, Color.White.copy(alpha = .3f * flying * (.3f + .7f * pose.alpha)))
        else -> outline(accent, if (id == "villain") 1f else 2f)
    }
}

/** Draws one frame of a theme's own show over the whole area. */
internal fun DrawScope.drawShow(
    id: String, phase: Float, pieces: List<Piece>, bitmap: ImageBitmap, dstAt: IntOffset, dstSize: IntSize, accent: Color,
    pulse: Float? = null,
) {
    // Whole picture while assembled: no seams and almost no work.
    if (phase <= .22f || phase >= .94f) {
        drawImage(bitmap, dstOffset = dstAt, dstSize = dstSize)
    } else {
        val path = Path()
        pieces.forEach { piece ->
            val pose = showPose(id, phase, piece, pieces.size, size.width, size.height, pulse)
            path.reset()
            val half = piece.rest.maxOf { abs(it.x) }
            val halfHeight = piece.rest.maxOf { abs(it.y) }
            piece.rest.forEachIndexed { i, point ->
                val p = if (pose.morph <= 0f) point else {
                    val s = silhouette(id, i)
                    mix(point, Offset(s.x * half * 1.3f, s.y * halfHeight * 1.3f), pose.morph)
                }
                val at = piece.home + p
                if (i == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
            }
            path.close()
            withTransform({
                translate(pose.move.x, pose.move.y)
                rotate(pose.turn, piece.home)
                scale(pose.scale, pose.scale, piece.home)
            }) {
                clipPath(path) { drawImage(bitmap, dstOffset = dstAt, dstSize = dstSize, alpha = pose.alpha) }
                val flying = max(pose.morph, (pose.move.getDistance() / (size.width * .08f)).coerceAtMost(1f))
                if (flying > .02f) decorate(id, phase, piece, pose, path, half, flying, accent)
            }
        }
    }
    // Signature touches.
    if (id == "villain" && phase > .14f && phase < .30f) {
        // Cracks spread from the impact before the glass gives way.
        val reach = ease((phase - .14f) / .09f) * size.height * .6f
        val fade = 1f - ease((phase - .25f) / .05f)
        val centre = Offset(size.width / 2, size.height / 2)
        val random = Random(9)
        repeat(11) { ray ->
            var from = centre
            val angle = ray * TAU / 11 + random.nextFloat() * .3f
            repeat(4) { step ->
                val bend = angle + (random.nextFloat() - .5f) * .7f
                val to = from + Offset(cos(bend), sin(bend)) * (reach / 4 * (1f - step * .1f))
                drawLine(Color.White.copy(alpha = .8f * fade), from, to, strokeWidth = 1.4f * density)
                from = to
            }
        }
    }
    if (id == "cyber" && phase > .63f && phase < .93f) {
        val y = size.height * ((phase - .66f) / .24f).coerceIn(0f, 1f)
        drawLine(accent.copy(alpha = .35f), Offset(0f, y), Offset(size.width, y), strokeWidth = 14f * density)
        drawLine(Color.White, Offset(0f, y), Offset(size.width, y), strokeWidth = 2f * density)
    }
    if (id == "y2k" && phase > .28f && phase < .55f) {
        // Droplets thrown by each popping bubble.
        pieces.forEach { piece ->
            val pop = ((phase - .34f - piece.a * .10f) / .07f)
            if (pop > 0f && pop < 1f) repeat(6) { n ->
                val dir = Offset(cos(n * TAU / 6), sin(n * TAU / 6))
                val reach = size.width / 12 * (.7f + pop)
                drawLine(Color.White.copy(alpha = 1f - pop), piece.home + dir * reach, piece.home + dir * (reach * 1.3f), strokeWidth = 2f * density)
            }
        }
    }
    if (id == "solara") {
        // The sun flares at the burst, then dawns on the horizon during the return.
        val flare = sin(((phase - .22f) / .30f).coerceIn(0f, 1f) * TAU / 2)
        val dawn = sin(((phase - .55f) / .38f).coerceIn(0f, 1f) * TAU / 2)
        listOf(Offset(size.width / 2, size.height / 2) to flare, Offset(size.width / 2, size.height) to dawn).forEach { (at, glow) ->
            if (glow > .01f) drawCircle(
                Brush.radialGradient(listOf(Color(0xFFFFF1B8).copy(alpha = .7f * glow), Color(0xFFFF9A1F).copy(alpha = .3f * glow), Color.Transparent), at, size.width * .8f),
                size.width * .8f, at,
            )
        }
    }
    if (id == "queen" && phase > .80f && phase < .98f) {
        // A last glint crosses the finished jewel.
        val x = size.width * (((phase - .80f) / .18f) * 1.6f - .3f)
        drawLine(Color.White.copy(alpha = .35f), Offset(x, 0f), Offset(x - size.width * .25f, size.height), strokeWidth = 18f * density)
    }
}
