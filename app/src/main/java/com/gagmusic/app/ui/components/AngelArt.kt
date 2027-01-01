package com.gagmusic.app.ui.components

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.gagmusic.app.R
import kotlin.math.*
import kotlin.random.Random

internal class AngelArt(val crack: ImageBitmap, val storm: ImageBitmap, val umbrella: ImageBitmap,
                        val doors: ImageBitmap, val confessional: ImageBitmap, val nave: ImageBitmap,
                        val vault: ImageBitmap, val feather: ImageBitmap,
                        val cloth: ImageBitmap)

@Composable
internal fun rememberAngelArt() = AngelArt(
    ImageBitmap.imageResource(R.drawable.angel_crack), ImageBitmap.imageResource(R.drawable.angel_storm),
    ImageBitmap.imageResource(R.drawable.angel_umbrella), ImageBitmap.imageResource(R.drawable.angel_doors),
    ImageBitmap.imageResource(R.drawable.angel_confessional), ImageBitmap.imageResource(R.drawable.angel_nave),
    ImageBitmap.imageResource(R.drawable.angel_vault), ImageBitmap.imageResource(R.drawable.angel_plume),
    ImageBitmap.imageResource(R.drawable.angel_umbrella_cloth))

/** Draws [image] centred on [centre] at the given width, keeping its proportions. */
internal fun DrawScope.art(image: ImageBitmap, centre: Offset, width: Float, alpha: Float = 1f, filter: ColorFilter? = null) {
    if (alpha <= .01f) return
    val height = width * image.height / image.width
    drawImage(image, dstOffset = IntOffset((centre.x - width / 2).toInt(), (centre.y - height / 2).toInt()),
        dstSize = IntSize(width.toInt(), height.toInt()), alpha = alpha.coerceAtMost(1f), colorFilter = filter)
}

/** Chorus, "under the storm": no wings, only the sky, the umbrella, the rain and the lightning. */
internal fun DrawScope.stormStage(a: AngelArt, time: Float, energy: Float, cover: ImageBitmap?, fly: Float = 0f) {
    val w = size.width
    val h = size.height
    val zoom = 1.04f + .03f * sin(time * .25f)
    val fit = maxOf(w / a.storm.width, h / a.storm.height) * zoom
    val width = a.storm.width * fit
    val height = a.storm.height * fit
    drawImage(a.storm, dstOffset = IntOffset(((w - width) / 2).toInt(), ((h - height) / 2).toInt()),
        dstSize = IntSize(width.toInt(), height.toInt()))
    // One short double flash every few seconds; none when effects are off (time stays at 0).
    val beat = time % 3.7f
    val flash = if (time == 0f) 0f else when {
        beat < .08f -> .45f
        beat in .16f.. .24f -> .25f
        else -> 0f
    }
    if (flash > 0f) drawRect(Color(0xFFFFD6DC).copy(alpha = flash))
    rain(time, 90, .35f)
    // Last chorus: the wind tears the umbrella away, up and to the right.
    val gone = ((fly - .3f) / .7f).coerceIn(0f, 1f).pow(1.6f)
    val wobble = if (gone > 0f) sin(time * 10f) * w * .012f else 0f
    val centre = Offset(w / 2 + w * .72f * gone + wobble,
        h * .35f - h * .47f * gone + sin(time * 1.7f) * h * .006f - energy * h * .008f)
    rotate(sin(time * 1.1f) * 3f + 55f * gone, centre) {
        coverUmbrella(a.umbrella, a.cloth, cover, centre, w * .95f * (1f - .35f * gone))
    }
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .6f)), startY = h * .45f, endY = h))
    rain(time, 45, .55f)
}

private fun DrawScope.rain(time: Float, drops: Int, alpha: Float) {
    val random = Random(drops)
    repeat(drops) {
        val x = random.nextFloat() * size.width * 1.2f
        val speed = 1.1f + random.nextFloat() * .7f
        val y = ((random.nextFloat() + time * speed) % 1f) * size.height * 1.1f - size.height * .05f
        val length = size.height * (.018f + .02f * random.nextFloat())
        drawLine(Color(0xFFDDE6FF).copy(alpha = alpha), Offset(x - y * .12f, y),
            Offset(x - (y + length) * .12f, y + length), strokeWidth = 2f)
    }
}

/**
 * The two seconds before a chorus ([opening] 0 to 1): the crack grows, then the verse world splits
 * in two halves that slide apart over the storm.
 */
internal fun DrawScope.splitStage(a: AngelArt, opening: Float, energy: Float, verse: Int, progress: Float, time: Float,
                                  cover: ImageBitmap?) {
    val w = size.width
    val slide = ((opening - .45f) / .55f).coerceIn(0f, 1f)
    val offset = w / 2 * slide * slide
    if (offset > 0f) stormStage(a, time, energy, cover)
    for (half in 0..1) {
        translate(left = if (half == 0) -offset else offset) {
            clipRect(left = half * w / 2, right = (half + 1) * w / 2) {
                drawRect(Color(0xFF0B0608))
                verseStage(a, verse, progress, time, cover)
            }
        }
    }
    val grow = (opening / .45f).coerceAtMost(1f)
    art(a.crack, Offset(w / 2, size.height * .5f), w * (.35f + 1.1f * grow), (.4f + .6f * grow) * (1f - slide))
}

/** The cover becomes the cloth of the umbrella: ribs, red edge and handle stay. */
private fun DrawScope.coverUmbrella(umbrella: ImageBitmap, cloth: ImageBitmap, cover: ImageBitmap?, centre: Offset, width: Float) {
    art(umbrella, centre, width)
    if (cover == null) return
    val unit = width / umbrella.width
    val size = Size(width, umbrella.height * unit)
    val corner = Offset(centre.x - size.width / 2, centre.y - size.height / 2)
    // Where the cloth sits in the picture.
    val area = Rect(corner.x + 0 * unit, corner.y + 70 * unit, corner.x + 900 * unit, corner.y + 443 * unit)
    val at = IntOffset(corner.x.toInt(), corner.y.toInt())
    val to = IntSize(size.width.toInt(), size.height.toInt())
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(corner, size), Paint())
        cropped(cover, area)
        drawImage(cloth, dstOffset = at, dstSize = to, blendMode = BlendMode.Multiply)
        drawImage(cloth, dstOffset = at, dstSize = to, blendMode = BlendMode.DstIn)
        canvas.restore()
    }
}

/** Fills [area] with the middle of [image], without stretching it. */
internal fun DrawScope.cropped(image: ImageBitmap, area: Rect, alpha: Float = 1f) {
    val scale = maxOf(area.width / image.width, area.height / image.height)
    val w = (area.width / scale).toInt().coerceIn(1, image.width)
    val h = (area.height / scale).toInt().coerceIn(1, image.height)
    drawImage(image, srcOffset = IntOffset((image.width - w) / 2, ((image.height - h) * .3f).toInt()), srcSize = IntSize(w, h),
        dstOffset = IntOffset(area.left.toInt(), area.top.toInt()),
        dstSize = IntSize(area.width.toInt(), area.height.toInt()), alpha = alpha)
}

/** Verse decors: the doors, then the confessional, then the nave for every later verse. */
internal fun DrawScope.verseStage(a: AngelArt, verse: Int, progress: Float, time: Float, cover: ImageBitmap?) {
    val image = when (verse) { 0 -> a.doors; 1 -> a.confessional; else -> a.nave }
    // Positions below are measured on a 1449 x 2576 picture, scaled to cover the screen.
    val unit = maxOf(size.width / 1449f, size.height / 2576f)
    val left = (size.width - 1449f * unit) / 2
    val top = (size.height - 2576f * unit) / 2
    fun at(x: Float, y: Float) = Offset(left + x * unit, top + y * unit)
    fun picture() = drawImage(image, dstOffset = IntOffset(left.toInt(), top.toInt()),
        dstSize = IntSize((1449f * unit).toInt(), (2576f * unit).toInt()))
    val moving = time != 0f
    drawRect(Color.Black)
    when (verse) {
        0 -> {
            picture()
            if (cover != null) {
                val arch = Path().apply {
                    moveTo(at(277f, 884f).x, at(277f, 884f).y)
                    cubicTo(at(290f, 640f).x, at(290f, 640f).y, at(480f, 450f).x, at(480f, 450f).y, at(727f, 332f).x, at(727f, 332f).y)
                    cubicTo(at(970f, 450f).x, at(970f, 450f).y, at(1160f, 640f).x, at(1160f, 640f).y, at(1173f, 884f).x, at(1173f, 884f).y)
                    close()
                }
                clipPath(arch) { cropped(cover, Rect(at(277f, 332f), at(1173f, 884f))) }
            }
            val cracks = ((progress - .55f) / .45f).coerceIn(0f, 1f)
            val random = Random(7)
            repeat(7) { branch ->
                var x = 724f
                var y = 1200f + branch * 150f
                val side = if (branch % 2 == 0) -1f else 1f
                repeat((10 * cracks).toInt()) {
                    val nx = x + side * (10f + 24f * random.nextFloat())
                    val ny = y - 34f + 58f * random.nextFloat()
                    drawLine(Color(0xFFFFCD82), at(x, y), at(nx, ny), strokeWidth = 4f * unit)
                    x = nx
                    y = ny
                }
            }
            val grow = ((progress - .6f) / .4f).coerceIn(0f, 1f)
            drawLine(Color(0xFFFFB45A).copy(alpha = .35f + .4f * grow), at(724f, 1005f), at(724f, 2340f), strokeWidth = (8f + 26f * grow) * unit)
        }
        1 -> {
            val sweep = if (moving) (time % 9f) / 9f else .5f
            val near = 1f + .08f * progress
            val middle = at(724f, 1300f)
            val half = Offset(390f * unit * near, 780f * unit * near)
            if (cover != null) cropped(cover, Rect(middle - half, middle + half))
            drawRect(Color.Black.copy(alpha = .6f))
            val x = size.width * (sweep * 1.8f - .4f)
            val ray = Brush.linearGradient(listOf(Color.Transparent, Color(0x66FFD9A0), Color.Transparent),
                Offset(x - size.width * .25f, 0f), Offset(x + size.width * .25f, size.height * .12f))
            drawRect(ray, blendMode = BlendMode.Plus)
            picture()
            drawRect(ray, alpha = .4f, blendMode = BlendMode.Plus)
        }
        else -> {
            picture()
            val red = ((progress - .6f) / .4f).coerceIn(0f, 1f)
            val flame = lerp(Color(0xFFFFB446), Color(0xFFFF3C19), red)
            val lit = if (moving) (progress / .55f).coerceIn(0f, 1f) else 1f
            if (cover != null) cropped(cover, Rect(at(638f, 1149f), at(814f, 1409f)), .1f + .9f * lit)
            val front = 1415f + 435f * lit
            for (i in CandleTips.indices step 2) {
                val y = CandleTips[i + 1].toFloat()
                if (y > front) continue
                val near = .65f + .75f * (y - 1415f) / 435f
                val flicker = if (moving) sin(time * 9f + i) else 0f
                val tip = at(CandleTips[i].toFloat(), y)
                val height = (21f + 3f * flicker) * near * unit
                drawCircle(Brush.radialGradient(listOf(flame.copy(alpha = .45f), Color.Transparent), tip, 34f * near * unit), 34f * near * unit, tip)
                drawOval(flame, Offset(tip.x - 5f * near * unit, tip.y - height), Size(10f * near * unit, height))
                drawCircle(Color(0xFFFFF0BE), 3f * near * unit, Offset(tip.x, tip.y - 5f * near * unit))
            }
        }
    }
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .75f)), startY = size.height * .72f, endY = size.height))
}

private val CandleTips = intArrayOf(1180,1459, 273,1466, 286,1480, 261,1485, 298,1487, 248,1490, 1051,1513, 407,1513, 527,1539, 926,1541, 546,1543, 963,1543, 486,1548, 1055,1551, 508,1556, 1000,1556, 498,1561, 950,1561, 1013,1561, 450,1562, 534,1562, 558,1564, 989,1567, 1111,1567, 360,1568, 1079,1568, 375,1569, 437,1570, 466,1570, 909,1572, 518,1580, 572,1581, 1096,1581, 885,1583, 501,1586, 1017,1587, 972,1589, 486,1590, 1035,1592, 947,1594, 472,1596, 417,1597, 917,1597, 536,1598, 987,1598, 526,1602, 233,1604, 1218,1605, 999,1606, 1104,1606, 462,1607, 1115,1609, 374,1610, 433,1611, 498,1611, 510,1614, 1236,1615, 958,1616, 1293,1619, 250,1619, 141,1623, 208,1628, 1246,1632, 1335,1634, 220,1638, 1224,1638, 180,1638, 1268,1639, 168,1639, 1298,1642, 87,1644, 248,1645, 275,1645, 1257,1648, 1324,1651, 126,1652, 153,1654, 1206,1656, 1312,1657, 194,1657, 27,1658, 232,1659, 1176,1659, 112,1660, 185,1663, 1341,1664, 48,1664, 1368,1665, 1280,1665, 1355,1666, 218,1669, 1263,1672, 259,1673, 1250,1673, 96,1674, 60,1675, 1195,1675, 243,1677, 271,1677, 1331,1678, 150,1679, 205,1679, 26,1681, 140,1684, 86,1688, 312,1688, 1144,1689, 129,1690, 1305,1690, 1223,1690, 47,1691, 190,1696, 1266,1699, 249,1700, 1133,1701, 173,1702, 107,1702, 322,1702, 302,1704, 220,1705, 239,1705, 1283,1705, 24,1710, 157,1714, 1170,1714, 94,1715, 290,1720, 276,1727, 219,1728, 81,1728, 1181,1731, 1196,1732, 1358,1733, 45,1734, 261,1737, 22,1737, 1230,1738, 191,1740, 94,1744, 298,1744, 123,1746, 1248,1750, 165,1752, 220,1753, 233,1753, 108,1761, 190,1769, 208,1773, 1260,1773, 177,1775, 79,1790, 144,1792, 1286,1792, 164,1793, 1300,1797, 190,1800, 130,1803)
