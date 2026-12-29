@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.gagmusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.ui.theme.LocalUniverse
import kotlin.math.roundToInt

/**
 * A card of the dense grid: a round picture, a fixed badge on its lower edge, and the name.
 *
 * Measured against the screenshots this was drawn from. The badge does **not** shrink with the
 * circle — it is one size whatever the column count, which is exactly why a two-digit number
 * stays readable at four columns. The name runs wider than the picture, into the gutter, so
 * "Aya Nakamura" and "Michael Jackson" fit whole at 71 dp; when a name is longer still it is
 * measured down instead of being cut in the middle of a word.
 *
 * A missing photograph is not a hole: the initials keep two artists apart, where a grey
 * silhouette would make them identical.
 */
@Composable
fun ArtistGridCard(
    name: String,
    portrait: String?,
    /** The figure of the active sort — titles or plays — already formatted. */
    badge: String?,
    badgeLabel: String?,
    circle: Dp,
    gutter: Dp,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val universe = LocalUniverse.current
    val density = LocalDensity.current
    // The badge is a fixed size, never a fraction of the circle: 20 dp holds two digits at
    // 10 dp and still accepts three ("128") before it starts to crowd the picture.
    val badgeSize = if ((badge?.length ?: 0) >= 4) 24.dp else 20.dp
    val badgeRoom = with(density) { (badgeSize - 4.dp).toPx() }.roundToInt()
    val thumbStyle = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    // One line, but as wide as the cell plus its gutter on both sides.
    val nameRoom = with(density) { (circle + gutter * 2).toPx() }.roundToInt()
    val nameSize = remember(name, nameRoom) {
        fitFontSize(start = 11f, floor = 8f) { size ->
            !measurer.measure(
                androidx.compose.ui.text.AnnotatedString(name),
                TextStyle(fontSize = size.sp),
                maxLines = 1,
                constraints = Constraints(maxWidth = nameRoom),
            ).hasVisualOverflow
        }
    }
    val badgeTextSize = remember(badge) {
        val length = badge?.length ?: 2
        (if (length >= 10) 8.5f else 10f).sp
    }

    Column(
        Modifier.width(circle).combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("grid_card_${name}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(circle), contentAlignment = Alignment.Center) {
            Box(
                Modifier.matchParentSize().clip(CircleShape)
                    .background(Brush.linearGradient(listOf(universe.primary.copy(alpha = .22f), universe.secondary.copy(alpha = .13f), universe.surface)))
                    .border(if (selected) 2.dp else 1.dp, if (selected) universe.accent else universe.primary.copy(alpha = .3f), CircleShape),
            ) {
                Artwork(portrait, name, Modifier.fillMaxSize(), round = true, artist = true)
                if (selected) Box(Modifier.matchParentSize().background(universe.accent.copy(alpha = .18f)))
            }
            if (!badge.isNullOrBlank()) {
                Box(
                    Modifier.align(Alignment.BottomCenter)
                        .offset(y = badgeSize * .35f)
                        .height(badgeSize)
                        .widthIn(min = badgeSize)
                        .clip(controlShape(universe.id))
                        .background(universe.surface)
                        .border(1.dp, universe.primary.copy(alpha = .6f), controlShape(universe.id))
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        badge,
                        style = thumbStyle.copy(fontSize = badgeTextSize, lineHeight = badgeTextSize * 1.1f),
                        color = universe.text.copy(alpha = .85f),
                        maxLines = 1,
                        // The visible number is an abbreviation; the description says what it
                        // counts, otherwise "82" would mean nothing to a screen reader.
                        modifier = Modifier.badgeMeaning(badgeLabel),
                    )
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            name,
            style = thumbStyle.copy(fontSize = nameSize.sp, lineHeight = (nameSize * 1.2f).sp),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            modifier = Modifier.width(circle + gutter * 2).testTag("grid_name_${name}"),
        )
    }
}

/**
 * The albums grid keeps its rectangular artwork: a sleeve is recognised by its shape as much
 * as by its colour, and squeezing it into a disc would say "artist".
 */
@Composable
fun AlbumGridCard(
    name: String,
    artist: String,
    artwork: String?,
    /** The figure of the active sort — titles of the release — already formatted. */
    badge: String?,
    badgeLabel: String?,
    cell: Dp,
    gutter: Dp,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val universe = LocalUniverse.current
    val badgeSize = if ((badge?.length ?: 0) >= 4) 24.dp else 20.dp
    Column(
        Modifier.width(cell).combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("grid_card_$name"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(cell), contentAlignment = Alignment.Center) {
            Box(
                Modifier.matchParentSize().clip(MaterialTheme.shapes.medium)
                    .background(universe.primary.copy(alpha = .18f))
                    .border(if (selected) 2.dp else 1.dp, if (selected) universe.accent else universe.primary.copy(alpha = .3f), MaterialTheme.shapes.medium),
            ) {
                Artwork(artwork, name, Modifier.fillMaxSize())
                if (selected) Box(Modifier.matchParentSize().background(universe.accent.copy(alpha = .18f)))
            }
            if (!badge.isNullOrBlank()) {
                Box(
                    Modifier.align(Alignment.BottomCenter).offset(y = badgeSize * .35f).size(badgeSize)
                        .clip(CircleShape).background(universe.surface)
                        .border(1.dp, universe.primary.copy(alpha = .25f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        badge,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = if ((badge?.length ?: 2) >= 3) 8.5f.sp else 10f.sp,
                            lineHeight = 11.sp,
                        ),
                        color = universe.text.copy(alpha = .85f),
                        maxLines = 1,
                        modifier = Modifier.badgeMeaning(badgeLabel),
                    )
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            name,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, lineHeight = 13.sp),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(cell + gutter * 2),
        )
        Text(
            artist,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 11.sp),
            color = universe.text.copy(alpha = .6f),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(cell + gutter * 2),
        )
    }
}

/**
 * A badge shows a number without its unit. This gives the number one for a screen reader:
 * "82" alone says nothing, "82 titres" says what was counted.
 */
private fun Modifier.badgeMeaning(label: String?): Modifier =
    if (label.isNullOrBlank()) this
    else this.then(Modifier.semantics(mergeDescendants = true) { contentDescription = label })
