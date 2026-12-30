@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.gagmusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import coil.request.ImageRequest
import com.gagmusic.app.data.totalDurationLabel
import com.gagmusic.app.ui.theme.LocalUniverse
import com.gagmusic.app.ui.theme.ThemeSpec
import kotlin.math.roundToInt

/** Height of the banner while it is fully open, inset excluded. */
val ArtistHeroHeight = 268.dp
/** Height of the bar that replaces it once it has scrolled away. */
val ArtistPinnedHeight = 56.dp

/**
 * The artist banner: the artist's artwork, whole and legible, with the portrait, the name and
 * the figures on top of it.
 *
 * The artwork is not something to hide. An earlier version laid two full-surface gradients and
 * a tint over it, so the image the tag carried was never actually seen; here a single veil
 * reaches down from the middle, the top of the photograph keeps its contrast, and the only
 * thing the veil has to do is make white text readable where the text sits.
 *
 * Everything moves with [collapse] rather than jumping: the picture fades to nothing, the
 * portrait shrinks from 104 to 36 dp, the name slides from under the portrait to beside it and
 * the figures come to rest under the name. The name is measured, not truncated: it is set as
 * large as the remaining room allows, down to a readable floor.
 */
@Composable
fun ArtistHero(
    name: String,
    portrait: String?,
    stats: List<String>,
    collapse: Float,
    onBack: () -> Unit,
    onMenu: () -> Unit,
    caption: String? = null,
    /** Height already scrolled away; the banner gives it back so the collapse is seamless. */
    heightTrim: Dp = 0.dp,
    roundPortrait: Boolean = true,
    menuLabel: String = "Actions de l’artiste",
) {
    val universe = LocalUniverse.current
    val tint = rememberArtworkTint(portrait)
    val density = LocalDensity.current
    // The GagMusic bar above already covers the status bar; adding it here left an empty band.
    val inset = 0.dp
    val open = (1f - collapse).coerceIn(0f, 1f)
    // Twenty steps over the scroll: the text is re-measured twenty times, not every frame.
    val step = (collapse * 20f).roundToInt() / 20f
    val height = (ArtistHeroHeight + inset - heightTrim).coerceAtLeast(ArtistPinnedHeight + inset)

    BoxWithConstraints(Modifier.fillMaxWidth().height(height).testTag("artist_header")) {
        val portraitSize = lerp(104.dp, 36.dp, step)
        val gap = lerp(16.dp, 10.dp, step)
        // Folded, the portrait has to clear the back button: the zoning puts it after the
        // chevron, not underneath it. Open, it starts at the page margin like the rows do.
        val start = lerp(20.dp, 56.dp, step)
        val nameRoom = (maxWidth - start - portraitSize - gap - 12.dp).coerceAtLeast(80.dp)
        val measurer = rememberTextMeasurer()
        val titleStyle = MaterialTheme.typography.displaySmall
        val bodyStyle = MaterialTheme.typography.labelLarge
        // A white name on a pale cover has no contrast; the shadow gives it one without
        // darkening the photograph behind it.
        val typeShadow = androidx.compose.ui.graphics.Shadow(
            color = Color.Black.copy(alpha = .62f),
            offset = androidx.compose.ui.geometry.Offset(0f, 2f),
            blurRadius = 10f,
        )
        val nameRoomPx = with(density) { nameRoom.toPx() }.roundToInt()
        val nameLines = if (step > .6f) 1 else 2

        // Measured, then shrunk until it fits. A name is never cut in the middle of a word.
        val nameSize = remember(name, nameRoomPx, nameLines, step) {
            fitFontSize(start = 23f - 6f * step, floor = 12f) { size ->
                !measurer.measure(
                    AnnotatedString(name),
                    TextStyle(fontSize = size.sp, lineHeight = (size * 1.18f).sp),
                    maxLines = nameLines,
                    constraints = Constraints(maxWidth = nameRoomPx),
                ).hasVisualOverflow
            }
        }
        val statsRoomPx = with(density) { (maxWidth - 44.dp).toPx() }.roundToInt()
        val statsText = stats.joinToString("  ·  ")
        val statsSize = remember(statsText, statsRoomPx, step) {
            fitFontSize(start = 13f - 2.5f * step, floor = 9.5f) { size ->
                !measurer.measure(
                    AnnotatedString(statsText),
                    TextStyle(fontSize = size.sp, lineHeight = (size * 1.3f).sp),
                    maxLines = 1,
                    constraints = Constraints(maxWidth = statsRoomPx),
                ).hasVisualOverflow
            }
        }

        // The picture itself. `drawWithContent` keeps the fade in the draw phase, so the
        // photograph disappears with the finger without re-laying anything out.
        Box(
            Modifier.matchParentSize().drawWithContent {
                drawContent()
                drawRect(universe.background, alpha = collapse)
            },
        ) {
            if (portrait != null) AsyncArtwork(
                uri = portrait,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
            )
            // One veil, and a light one: it exists so the text stays readable, not so the
            // picture disappears. The photograph keeps its own colours; only the last quarter
            // is dimmed enough for white type, and the type carries its own shadow for the
            // bright covers that would otherwise swallow it.
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        .45f to universe.background.copy(alpha = .04f),
                        .70f to universe.background.copy(alpha = .30f),
                        .88f to universe.background.copy(alpha = .58f),
                        1f to universe.background.copy(alpha = .74f),
                    ),
                ),
            )
            // The dominant colour of the artwork, at a strength that colours the picture
            // instead of replacing it.
            Box(Modifier.matchParentSize().background(tint.copy(alpha = .06f)))
        }

        Row(
            Modifier.fillMaxWidth().padding(top = inset).height(ArtistPinnedHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onBack, Modifier.padding(6.dp).size(36.dp).themedFrame()) { GagIcon(Icons.Outlined.ArrowBack, "Retour") }
            Spacer(Modifier.weight(1f))
            IconButton(onMenu, Modifier.padding(6.dp).size(36.dp).themedFrame()) { GagIcon(Icons.Outlined.MoreVert, menuLabel) }
        }

        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = start, end = 12.dp, bottom = lerp(14.dp, 3.dp, step)),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Box(
                    Modifier
                        .size(portraitSize)
                        .clip(if (roundPortrait) CircleShape else androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                        .background(tint.copy(alpha = .22f)),
                ) {
                    Artwork(portrait, name, Modifier.fillMaxSize(), round = roundPortrait, artist = roundPortrait)
                }
                Spacer(Modifier.width(gap))
                Column(Modifier.weight(1f)) {
                    Text(
                        name,
                        style = titleStyle.copy(
                            fontSize = nameSize.sp,
                            lineHeight = (nameSize * 1.18f).sp,
                            shadow = typeShadow,
                        ),
                        maxLines = nameLines,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("artist_hero_name"),
                    )
                    Text(
                        statsText,
                        style = bodyStyle.copy(
                            fontSize = statsSize.sp,
                            lineHeight = (statsSize * 1.3f).sp,
                            shadow = typeShadow,
                        ),
                        color = universe.text.copy(alpha = .95f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("artist_facts"),
                    )
                }
            }
            if (!caption.isNullOrBlank() && open > .05f) {
                Spacer(Modifier.height(6.dp * open))
                Text(
                    caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = universe.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alpha(open),
                )
            }
        }
    }
}

/**
 * The largest size between [start] and [floor], stepping down by half a point, for which [fits]
 * answers true. Pure on purpose: the measurement is passed in, so the rule can be tested
 * without a text renderer or a device.
 */
internal fun fitFontSize(start: Float, floor: Float, fits: (Float) -> Boolean): Float {
    var size = start
    while (size > floor && !fits(size)) size -= .5f
    return size.coerceAtLeast(floor)
}

/** A small avatar that prefers a real image and never leaves a hole when there is none. */
@Composable
private fun AsyncArtwork(uri: String, modifier: Modifier, contentScale: ContentScale) {
    val context = LocalContext.current
    coil.compose.AsyncImage(
        model = ImageRequest.Builder(context).data(uri).crossfade(200).build(),
        contentDescription = null,
        modifier = modifier,
        contentScale = contentScale,
    )
}

/**
 * The dominant colours of an artwork, computed once per image.
 *
 * There is no palette library in the project, so this stays deliberately small: the image
 * is decoded at 24×24 pixels (instant, no memory pressure), reduced to 30° hue buckets
 * weighted by saturation, and the winning family is lifted towards white so it reads on a
 * dark universe. Grey pixels are skipped: on most photographs they would win by count and
 * give every artist the same beige accent.
 */
@Composable
fun rememberArtworkTint(uri: String?): Color = rememberArtworkTint(uri, LocalUniverse.current)

@Composable
fun rememberArtworkTint(uri: String?, universe: ThemeSpec): Color {
    val fallback = universe.primary
    if (uri.isNullOrBlank()) return fallback
    val context = LocalContext.current
    return produceState(fallback, uri) {
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val loader = coil.Coil.imageLoader(context)
                val request = ImageRequest.Builder(context)
                    .data(uri)
                    .size(24, 24)
                    .allowHardware(false)
                    .build()
                val drawable = (loader.execute(request) as? coil.request.SuccessResult)?.drawable
                    ?: return@runCatching null
                val width = drawable.intrinsicWidth.coerceIn(1, 256)
                val height = drawable.intrinsicHeight.coerceIn(1, 256)
                val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bitmap)
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(canvas)
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                dominantColors(pixels)
            }.getOrNull()
        }
        if (result != null) value = result
    }.value
}

/**
 * One representative colour from a list of pixels.
 *
 * Pure on purpose: it can be tested on synthetic arrays without a device or a network.
 */
internal fun dominantColors(pixels: IntArray): Color {
    fun hueOf(color: Color): Float {
        val max = maxOf(color.red, color.green, color.blue)
        val min = minOf(color.red, color.green, color.blue)
        if (max - min < .05f) return -1f
        val hue = when (max) {
            color.red -> 60f * ((color.green - color.blue) / (max - min))
            color.green -> 60f * ((color.blue - color.red) / (max - min)) + 120f
            else -> 60f * ((color.red - color.green) / (max - min)) + 240f
        }
        return (hue + 360f) % 360f
    }
    val buckets = FloatArray(12)
    val sums = Array(12) { floatArrayOf(0f, 0f, 0f, 0f) }
    pixels.forEach { argb ->
        val color = Color(argb)
        if (color.alpha < .5f) return@forEach
        val hue = hueOf(color)
        if (hue < 0f) return@forEach
        val saturation = maxOf(color.red, color.green, color.blue) - minOf(color.red, color.green, color.blue)
        val bucket = ((hue + 15f) / 30f).toInt() % 12
        val weight = .2f + saturation
        buckets[bucket] += weight
        sums[bucket][0] += color.red * weight
        sums[bucket][1] += color.green * weight
        sums[bucket][2] += color.blue * weight
        sums[bucket][3] += weight
    }
    val best = buckets.indices.filter { buckets[it] > 0f }.maxByOrNull { buckets[it] }
        ?: return Color(0xFF888888)
    val sum = sums[best]
    if (sum[3] <= 0f) return Color(0xFF888888)
    return lerp(Color(sum[0] / sum[3], sum[1] / sum[3], sum[2] / sum[3]), Color(0xFFDDDDDD), .18f)
}

/**
 * The stat line of an artist page: "53 titres  ·  21 sorties  ·  2 h 29 min".
 *
 * The last figure is the time it would take to hear everything the artist has here — the sum
 * of the durations of their tracks, which the library already computes for its own header. It
 * is not a listening time: the history stores when a track was played, never how long it was.
 *
 * A pure function, because the plural and the total have to be right: a header reading
 * "1 albums" would undo the effect of the whole redesign.
 */
fun artistStats(tracks: Int, releases: Int, totalMs: Long = 0L): List<String> {
    val list = mutableListOf(
        "$tracks ${if (tracks == 1) "titre" else "titres"}",
        "$releases ${if (releases == 1) "sortie" else "sorties"}",
    )
    if (totalMs > 0L) list += totalDurationLabel(totalMs)
    return list
}

/**
 * The years of activity, kept for the "À propos" block rather than the header line: with the
 * total duration the header already carries three figures, and a fourth would not fit beside
 * the portrait. Pure, like the stats, and silent about bad tags.
 */
fun artistYears(firstYear: Int?, lastYear: Int?): String? {
    val start = firstYear?.takeIf { it in 1000..2999 }
    val end = lastYear?.takeIf { it in 1000..2999 }
    return when {
        start != null && end != null && end > start -> "$start—$end"
        start != null && end != null -> "$start"
        start != null -> "depuis $start"
        end != null -> "jusqu’en $end"
        else -> null
    }
}

/**
 * Themed chip used for section counts and short attributions, so the two look like the
 * same interface instead of two different attempts.
 */
@Composable
fun GagChip(text: String, modifier: Modifier = Modifier, tint: Color = LocalUniverse.current.accent) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = tint,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(tint.copy(alpha = .13f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}
