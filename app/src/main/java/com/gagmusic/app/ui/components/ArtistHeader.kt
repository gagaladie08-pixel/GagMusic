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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import com.gagmusic.app.ui.theme.LocalUniverse
import com.gagmusic.app.ui.theme.ThemeSpec

/** Height of the banner while it is fully open, inset excluded. */
val ArtistHeroHeight = 268.dp
/** Height of the bar that replaces it once it has scrolled away. */
val ArtistPinnedHeight = 56.dp

/**
 * The artist banner: the artist's own artwork, blurred and veiled, with the round portrait
 * overlapping its bottom edge.
 *
 * Everything fades and lifts as [collapse] goes from 0 to 1, so the page changes shape
 * while the finger scrolls instead of swapping one layout for another. The name shrinks
 * rather than disappearing: that continuous movement is what separates a considered page
 * from a stack of widgets.
 */
@Composable
fun ArtistHero(
    name: String,
    portrait: String?,
    facts: List<String>,
    collapse: Float,
    onBack: () -> Unit,
    onMenu: () -> Unit,
    caption: String? = null,
    /** Height already scrolled away; the banner gives it back so the collapse is seamless. */
    heightTrim: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val universe = LocalUniverse.current
    val tint = rememberArtworkTint(portrait)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val inset = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val open = 1f - collapse
    Box(Modifier.fillMaxWidth().height((ArtistHeroHeight + inset - heightTrim).coerceAtLeast(ArtistPinnedHeight + inset)).testTag("artist_header")) {
        Box(
            Modifier
                .fillMaxWidth()
                .height((212.dp + inset - heightTrim).coerceAtLeast(ArtistPinnedHeight + inset)),
        ) {
            if (portrait != null) AsyncArtwork(
                uri = portrait,
                modifier = Modifier.fillMaxSize().blur(30.dp),
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(
                            universe.background.copy(alpha = .30f),
                            tint.copy(alpha = .26f),
                            universe.background.copy(alpha = .93f),
                            universe.background,
                        ),
                    ),
                ),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(top = inset).height(ArtistPinnedHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onBack) { GagIcon(Icons.Outlined.ArrowBack, "Retour") }
            if (collapse > .55f) {
                Artwork(portrait, name, Modifier.size(32.dp), round = true, artist = true)
                Spacer(Modifier.width(10.dp))
                Text(
                    name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else Spacer(Modifier.weight(1f))
            IconButton(onMenu) { GagIcon(Icons.Outlined.MoreVert, "Actions de l’artiste") }
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .alpha(open)
                .offset(y = 14.dp * collapse),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Box(
                    Modifier
                        .size(112.dp)
                        .clip(CircleShape)
                        .background(tint.copy(alpha = .22f)),
                ) {
                    Artwork(portrait, name, Modifier.fillMaxSize(), round = true, artist = true)
                }
                Spacer(Modifier.width(16.dp))
                Text(
                    name,
                    style = MaterialTheme.typography.displaySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(bottom = 6.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                facts.joinToString("  ·  "),
                style = MaterialTheme.typography.labelLarge,
                color = universe.text.copy(alpha = .85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("artist_facts"),
            )
            if (!caption.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(caption, style = MaterialTheme.typography.labelSmall, color = universe.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(10.dp))
        }
    }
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
 * The stat line of an artist page: "63 titres  ·  9 sorties  ·  2016—2024".
 *
 * A pure function, because the plural and the date range have to be right: a header
 * reading "1 albums" would undo the effect of the whole redesign.
 */
fun artistFacts(tracks: Int, releases: Int, firstYear: Int?, lastYear: Int?): List<String> {
    val list = mutableListOf(
        "$tracks ${if (tracks == 1) "titre" else "titres"}",
        "$releases ${if (releases == 1) "sortie" else "sorties"}",
    )
    val start = firstYear?.takeIf { it in 1000..2999 }
    val end = lastYear?.takeIf { it in 1000..2999 }
    when {
        start != null && end != null && end > start -> list += "$start—$end"
        start != null && end != null -> list += "$start"
        start != null -> list += "depuis $start"
        end != null -> list += "jusqu’en $end"
    }
    return list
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
