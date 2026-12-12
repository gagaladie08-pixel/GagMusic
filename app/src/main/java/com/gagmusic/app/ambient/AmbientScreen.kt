package com.gagmusic.app.ambient

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.ui.theme.fontResources
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import androidx.compose.ui.layout.ContentScale

/**
 * A miniature of the night screen for the settings page.
 *
 * It calls the same rules and the same renderers as the real screen, so the preview cannot
 * drift from what the user will actually get — the usual failure of this kind of option.
 */
@Composable
fun AmbientPreview(now: AmbientNow, preferences: AmbientPreferences, accent: Color) {
    // The real screen is drawn at 38 %: same code, same rules, no second implementation to keep
    // in step. A preview that lies is worse than no preview.
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Box(Modifier.graphicsLayer { scaleX = PREVIEW_SCALE; scaleY = PREVIEW_SCALE }) {
            AmbientScreen(now = now, preferences = preferences, accent = accent, onClose = {}, gutter = 10.dp)
        }
    }
}

private const val PREVIEW_SCALE = .38f

/**
 * What the night screen shows, and nothing else.
 *
 * Rules enforced here rather than left to the caller: the words come from the sound that is
 * playing, a translation is never guessed into place, a hidden file never appears, and an empty
 * library still produces a screen that looks finished instead of an empty rectangle.
 */
@Composable
internal fun AmbientScreen(
    now: AmbientNow,
    preferences: AmbientPreferences,
    accent: Color,
    onClose: () -> Unit,
    /** Horizontal breathing room; smaller in the miniature so the text keeps its proportion. */
    gutter: androidx.compose.ui.unit.Dp = 28.dp,
) {
    val scene = remember(now.trackId, now.lyrics, now.durationMs) { ambientScene(now.lyrics, now.durationMs) }
    val titleFont = preferTypography()
    var showChrome by remember { mutableStateOf(true) }
    val breathe = rememberInfiniteTransition(label = "respiration")
    val drift = if (preferences.antiBurnIn) breathe.animateFloat(-1f, 1f, infiniteRepeatable(tween(60_000, easing = LinearEasing), repeatMode = androidx.compose.animation.core.RepeatMode.Reverse), label = "derive").value else 0f

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            // Long press anywhere is the third exit, and the only one that works when the
            // under-display fingerprint reader refuses to cooperate with a lock-screen activity.
            .pointerInput(Unit) { detectTapGestures(onLongPress = { onClose() }, onTap = { showChrome = !showChrome }) }
            .testTag("ambient_screen"),
    ) {
        if (preferences.artwork && now.artwork != null) BackdropArtwork(now.artwork)

        // The whole set of words drifts by a few pixels over a minute so a static verse cannot
        // burn into the panel. The drift is invisible, the mark it prevents is not.
        Column(
            Modifier
                .fillMaxSize()
                .offset(x = (drift * 3).dp, y = (drift * 5).dp)
                .padding(horizontal = gutter)
                .padding(top = 40.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when {
                scene.kind == AmbientLyricKind.NONE -> AmbientSilence(now, titleFont)
                scene.kind == AmbientLyricKind.UNTIMED -> AmbientUntimed(scene, now, preferences, titleFont)
                else -> when (preferences.layout) {
                    AmbientLayout.LINE -> AmbientLine(scene, now, preferences, titleFont, accent)
                    AmbientLayout.COLUMN -> AmbientColumn(scene, now, preferences, titleFont, accent)
                }
            }
        }

        if (showChrome) {
            AmbientChrome(now, preferences, onClose)
        }
    }
}

/** Title and artist in the chosen font, then the words above them. */
@Composable
private fun AmbientLine(
    scene: AmbientScene,
    now: AmbientNow,
    preferences: AmbientPreferences,
    titleFont: androidx.compose.ui.text.font.FontFamily?,
    accent: Color,
) {
    val index = activeLineIndex(scene.lines, now.positionMs)
    val current = scene.lines.getOrNull(index)
    val next = scene.lines.getOrNull(index + 1)
    val scale = preferences.size.scale
    val progress by animateFloatAsState(
        targetValue = if (current == null) 0f else lineProgress(scene.lines, index, now.positionMs, now.durationMs),
        animationSpec = tween(220, easing = LinearEasing),
        label = "avancement",
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (current == null) {
            // A rest before the first verse: the song has begun, the words have not.
            Text("·", color = Color(0xFF303030), fontSize = (44 * scale).sp)
        } else {
            AnimatedContent(
                targetState = index,
                transitionSpec = {
                    (fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 5 }) togetherWith
                        (fadeOut(tween(260)) + slideOutVertically(tween(420)) { -it / 5 })
                },
                label = "vers",
            ) { shown ->
                Text(
                    scene.lines.getOrNull(shown)?.text.orEmpty(),
                    color = Color(0xFFEDEDED),
                    fontSize = (30 * scale).sp,
                    lineHeight = (40 * scale).sp,
                    fontWeight = FontWeight.Light,
                    textAlign = TextAlign.Center,
                    fontFamily = titleFont,
                    modifier = Modifier.testTag("ambient_current_line"),
                )
            }
            Translation(scene, index, scale)
            if (next != null) {
                Spacer(Modifier.height(26.dp))
                Text(
                    next.text,
                    color = Color(0xFF7C7C7C),
                    fontSize = (19 * scale).sp,
                    lineHeight = (27 * scale).sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(34.dp))
            LineProgress(progress, accent, (180 * scale).dp)
        }
    }
}

/** The whole song as a slow column, the sung verse held in the middle. */
@Composable
private fun AmbientColumn(
    scene: AmbientScene,
    now: AmbientNow,
    preferences: AmbientPreferences,
    titleFont: androidx.compose.ui.text.font.FontFamily?,
    accent: Color,
) {
    val index = activeLineIndex(scene.lines, now.positionMs)
    val list = rememberLazyListState()
    val scale = preferences.size.scale
    LaunchedEffect(index) {
        if (index >= 0) list.animateScrollToItem(index.coerceAtLeast(0))
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(vertical = 180.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().testTag("ambient_column"),
        ) {
            itemsIndexed(scene.lines) { position, line ->
                val current = position == index
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
                    Text(
                        line.text,
                        color = if (current) Color(0xFFEDEDED) else Color(0xFF4A4A4A),
                        fontSize = (if (current) 27 * scale else 22 * scale).sp,
                        lineHeight = (36 * scale).sp,
                        fontWeight = if (current) FontWeight.Normal else FontWeight.Light,
                        textAlign = TextAlign.Center,
                        fontFamily = titleFont,
                    )
                    if (current) {
                        Spacer(Modifier.height(10.dp))
                        LineProgress(lineProgress(scene.lines, position, now.positionMs, now.durationMs), accent, (120 * scale).dp)
                        Translation(scene, position, scale)
                    }
                }
            }
        }
        // Two short veils rather than one full-screen gradient: the verses must fade at the
        // edges of the screen, not disappear behind a wash of black in its middle.
        Box(Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to Color.Black, .16f to Color.Transparent, .84f to Color.Transparent, 1f to Color.Black,
            ),
        ))
    }
}

/** Text without timings: read at the pace of the track, never claimed as synchronised. */
@Composable
private fun AmbientUntimed(
    scene: AmbientScene,
    now: AmbientNow,
    preferences: AmbientPreferences,
    titleFont: androidx.compose.ui.text.font.FontFamily?,
) {
    val scale = preferences.size.scale
    val (rows, focus) = remember(scene.plain, now.positionMs, now.durationMs) {
        untimedFocus(scene.plain, now.positionMs, now.durationMs)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        LazyColumn(horizontalAlignment = Alignment.CenterHorizontally) {
            itemsIndexed(rows.take(14)) { position, row ->
                Text(
                    row,
                    color = if (position == focus) Color(0xFFE0E0E0) else Color(0xFF4A4A4A),
                    fontSize = (if (position == focus) 26 * scale else 20 * scale).sp,
                    lineHeight = (34 * scale).sp,
                    textAlign = TextAlign.Center,
                    fontFamily = titleFont,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("Texte sans horodatage · défilement au rythme de la piste", color = Color(0xFF454545), fontSize = 12.sp)
    }
}

/** No lyrics at all: the screen still answers the question "what is playing". */
@Composable
private fun AmbientSilence(now: AmbientNow, titleFont: androidx.compose.ui.text.font.FontFamily?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (now.valid) now.title else "Aucune lecture en cours",
            color = Color(0xFFBDBDBD),
            fontSize = 26.sp,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            fontFamily = titleFont,
        )
        if (now.valid) {
            Spacer(Modifier.height(10.dp))
            Text(now.artist, color = Color(0xFF6E6E6E), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(22.dp))
        Text(
            if (now.valid) "Aucune parole pour ce morceau" else "Ouvrez un morceau puis revenez",
            color = Color(0xFF3E3E3E),
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun Translation(scene: AmbientScene, index: Int, scale: Float) {
    val line = scene.translation.getOrNull(index) ?: return
    if (line.isBlank()) return
    Spacer(Modifier.height(12.dp))
    Text(line, color = Color(0xFF8C8C8C), fontSize = (17 * scale).sp, lineHeight = (24 * scale).sp, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
}

/** A thin rule that fills under the sung verse: the eye knows where it is in the phrase. */
@Composable
private fun LineProgress(progress: Float, accent: Color, width: androidx.compose.ui.unit.Dp) {
    Canvas(Modifier.width(width).height(2.dp)) {
        drawRect(Color(0xFF232323))
        drawRect(Brush.horizontalGradient(listOf(accent.copy(alpha = .45f), accent.copy(alpha = .85f))), size = size.copy(width = size.width * progress))
    }
}

/** The album, huge and almost invisible: enough to recognise, not enough to light the room. */
@Composable
private fun BackdropArtwork(uri: String) {
    AsyncImage(
        model = uri,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alpha = if (android.os.Build.VERSION.SDK_INT >= 31) .16f else .20f,
        modifier = Modifier.fillMaxSize().testTag("ambient_artwork"),
    )
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xD8000000), Color(0xE6000000), Color(0xF2000000)))))
}

/** Clock, track line, exit. Hidden by a single tap so the verse has the whole screen. */
@Composable
private fun AmbientChrome(now: AmbientNow, preferences: AmbientPreferences, onClose: () -> Unit) {
    var clock by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); clock = LocalTime.now() } }
    Box(Modifier.fillMaxSize().padding(24.dp)) {
        if (preferences.clock) {
            Text(
                clock.format(DateTimeFormatter.ofPattern("HH:mm")),
                color = Color(0xFF5C5C5C),
                fontSize = 15.sp,
                modifier = Modifier.align(Alignment.TopStart),
            )
        }
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(now.title.ifBlank { "GagMusic" }, color = Color(0xFF9C9C9C), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (now.artist.isNotBlank()) Text(now.artist, color = Color(0xFF575757), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            "Appui long pour quitter",
            color = Color(0xFF3A3A3A),
            fontSize = 11.sp,
            modifier = Modifier.align(Alignment.BottomEnd),
        )
    }
}

/** The universe's title font, as a family the night palette can use. */
@Composable
private fun preferTypography(): androidx.compose.ui.text.font.FontFamily? {
    val spec = com.gagmusic.app.ui.theme.LocalUniverse.current
    return remember(spec.titleFont) {
        runCatching {
            androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(fontResources.getValue(spec.titleFont)))
        }.getOrNull()
    }
}
