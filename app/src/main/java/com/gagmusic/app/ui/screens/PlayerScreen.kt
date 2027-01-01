@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.gagmusic.app.ui.screens

import com.gagmusic.app.ui.components.titleMarquee
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.gagmusic.app.data.durationLabel
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.PlaybackUi
import com.gagmusic.app.data.*
import com.gagmusic.app.ui.components.*
import com.gagmusic.app.ui.theme.*
import com.gagmusic.app.ui.gestures.lyricsPageAfterSwipe
import com.gagmusic.app.ui.gestures.PlayerLyricsVersion
import com.gagmusic.app.ui.gestures.lyricsVersionFromCoverSwipe
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * The mini player, and what it is allowed to promise.
 *
 * A strip of eleven hundred pixels of text and three buttons is the least useful part of the
 * screen, so the cover is used as the surface itself: blurred, darkened, blurred copy of the
 * artwork as the background, with the same cover at normal size on the left. The row stays
 * 88 dp tall — a bigger bar steals its height from the list above it forever.
 *
 * Gestures a thumb finds without aiming: vertical drag collapses or opens the bar (it comes
 * back with the next track), horizontal drag skips, a long press on the cover opens the queue,
 * and the progress bar is scrubbable — seeking never requires opening the full player.
 *
 * The time shown is the one people ask for: what is left, plus the place in the queue.
 */
@Composable
fun MiniPlayer(
    track: Track,
    vm: MainViewModel,
    onOpen: () -> Unit,
    onQueue: () -> Unit = {},
    collapsed: Boolean = false,
    onCollapsedChange: (Boolean) -> Unit = {},
) {
    var dx by remember { mutableFloatStateOf(0f) }
    var dy by remember { mutableFloatStateOf(0f) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubTo by remember { mutableFloatStateOf(0f) }
    var drag by remember { mutableFloatStateOf(0f) }
    val playback by vm.playback.collectAsStateWithLifecycle()
    val universe = LocalUniverse.current
    val duration = playback.duration
    val fraction = if (duration > 0) (playback.position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    // The strip is hidden as soon as the movement is downward. It comes back on the next
    // track: hiding is a request for quiet, not a permanent setting.
    LaunchedEffect(track.id) { if (collapsed) onCollapsedChange(false) }
    // The height is animated rather than switched: a bar that appears and disappears in one
    // frame makes the whole list jump under the finger.
    val height by animateDpAsState(if (collapsed) 0.dp else 88.dp, tween(180), label = "mini_player_height")

    Surface(color = Color.Transparent, tonalElevation = 0.dp, modifier = Modifier.fillMaxWidth().height(height)) {
        Box(
            Modifier.fillMaxWidth()
                .testTag("mini_player")
                .pointerInput(track.id) {
                    detectDragGestures(
                        onDragEnd = {
                            when {
                                scrubbing -> { vm.seek((scrubTo * duration).toLong()); scrubbing = false }
                                abs(dx) > 60.dp.toPx() && abs(dx) > abs(dy) -> if (dx < 0) vm.forward() else vm.previous()
                                // Down collapses, up opens: the two directions a bar can mean.
                                dy < -45.dp.toPx() -> onOpen()
                                dy > 45.dp.toPx() -> onCollapsedChange(true)
                            }
                            dx = 0f; dy = 0f; drag = 0f
                        },
                        onDragCancel = { dx = 0f; dy = 0f; scrubbing = false; drag = 0f },
                    ) { change, amount ->
                        change.consume()
                        if (scrubbing) {
                            // A scrub is read from the finger's distance from the left edge,
                            // which is what the bar is; the drag itself carries no fraction.
                            scrubTo = (change.position.x / size.width).coerceIn(0f, 1f)
                        } else {
                            dx += amount.x; dy += amount.y
                        }
                    }
                },
        ) {
            // The artwork *is* the surface: a blurred, darkened enlargement of the very cover
            // that is playing. No new image is fetched — the same source is drawn twice.
            if (track.artwork.isNotEmpty()) {
                AsyncImage(
                    model = track.artwork, contentDescription = null,
                    modifier = Modifier.matchParentSize().graphicsLayer { scaleX = 1.6f; scaleY = 1.6f; alpha = .55f }
                        .blur(26.dp),
                    contentScale = ContentScale.Crop,
                )
            }
            Box(Modifier.matchParentSize().background(universe.background.copy(alpha = .72f)))
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // The cover opens the queue on a long press and the player on a tap: two
                    // gestures where a menu would need a third.
                    Box(Modifier.pointerInput(track.id) {
                        detectTapGestures(onTap = { onOpen() }, onLongPress = { onQueue() })
                    }) {
                        // A slow turn while the track plays, frozen in place when it stops. The
                        // radius is kept, so it reads as a disc inside its sleeve.
                        val spin = rememberInfiniteTransition(label = "mini_spin")
                        val angle by spin.animateFloat(
                            initialValue = 0f, targetValue = 360f,
                            animationSpec = infiniteRepeatable(tween(24_000, easing = LinearEasing)),
                            label = "mini_angle",
                        )
                        Artwork(
                            track.artwork, track.title,
                            Modifier.size(56.dp).graphicsLayer { rotationZ = if (playback.playing) angle else angle * 0f },
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f).clickable(onClick = onOpen)) {
                        Text(track.title, modifier = Modifier.titleMarquee(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        Text(
                            if (track.shownAlbum.isBlank()) track.artist else "${track.artist} · ${track.shownAlbum}",
                            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = universe.text.copy(alpha = .78f),
                        )
                    }
                    IconButton(vm::previous, Modifier.size(44.dp)) { Icon(Icons.Outlined.SkipPrevious, "Morceau précédent") }
                    IconButton(vm::toggle, Modifier.size(48.dp)) { Icon(if (playback.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (playback.playing) "Pause" else "Lecture") }
                    IconButton(vm::forward, Modifier.size(44.dp)) { Icon(Icons.Outlined.SkipNext, "Morceau suivant") }
                }
                // Scrubbable: a drag on the bar seeks, a tap jumps. The hit area is 24 dp tall
                // around a 3 dp line, because a 3 dp target cannot be hit with a thumb.
                // The time has its own place to the right of the line, so it never sits on top of it.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.weight(1f).height(24.dp)
                        .pointerInput(duration) {
                            detectTapGestures { offset -> if (duration > 0) vm.seek((offset.x / size.width * duration).toLong()) }
                        }
                        .pointerInput(duration) {
                            detectHorizontalDragGestures(
                                onDragStart = { scrubbing = true; scrubTo = fraction },
                                onDragEnd = { vm.seek((scrubTo * duration).toLong()); scrubbing = false },
                                onDragCancel = { scrubbing = false },
                            ) { change, _ -> change.consume(); scrubTo = (change.position.x / size.width).coerceIn(0f, 1f) }
                        },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(Modifier.fillMaxWidth().height(3.dp).background(universe.primary.copy(alpha = .18f)))
                    Box(
                        Modifier.fillMaxWidth(if (scrubbing) scrubTo else fraction).height(3.dp)
                            .background(universe.accent),
                    )
                }
                        Text(
                            if (duration > 0) {
                                val left = ((if (scrubbing) scrubTo else fraction) * duration).toLong()
                                if (playback.queue.size > 1) "${durationLabel(duration - left)} · ${playback.index + 1}/${playback.queue.size}"
                                else durationLabel(duration - left)
                            } else "",
                            style = MaterialTheme.typography.labelMedium,
                            color = universe.text,
                            modifier = Modifier.padding(start = 10.dp, end = 12.dp),
                        )
                }
            }
        }
    }
}

/**
 * The stage of the full player: backdrop, immersive mode, swipes, cover and lyrics. The real player and
 * the Listening Party both stand on it, so a change made here shows in both. What belongs to one screen
 * only (header, commands) is handed in by that screen and never reaches the other.
 */
@Composable
internal fun PlayerStage(
    track: Track, playback: PlaybackUi, lyrics: SavedLyrics, automatic: com.gagmusic.app.enrichment.AutoLyricState,
    blocked: Boolean, snackbar: SnackbarHostState, onBack: () -> Unit,
    header: @Composable (compact: Boolean, lyricsPage: Boolean) -> Unit,
    footer: @Composable (compact: Boolean) -> Unit,
    onSeek: (Long) -> Unit = {},
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    coverActions: Boolean = false,
    favorite: Boolean = false,
    onFavorite: () -> Unit = {},
    onAdd: () -> Unit = {},
    onTranslateLyrics: (() -> Unit)? = null,
    onEditLyrics: () -> Unit = {},
    onLyricsInfo: () -> Unit = {},
) {
    var lyricsPage by rememberSaveable { mutableStateOf(false) }
    var controls by remember { mutableStateOf(true) }
    var lastTouch by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var touched by remember { mutableStateOf(false) }
    var french by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        val view = LocalView.current
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(view, lifecycle) {
            val previous = view.keepScreenOn
            fun applyKeepScreen() { view.keepScreenOn = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
            val observer = LifecycleEventObserver { _, _ -> applyKeepScreen() }
            lifecycle.addObserver(observer); applyKeepScreen()
            onDispose { lifecycle.removeObserver(observer); view.keepScreenOn = previous }
        }
        BackHandler { if (lyricsPage) { lyricsPage = false; controls = true } else onBack() }
        LaunchedEffect(lastTouch, controls, lyricsPage, blocked, touched) {
            if (controls && !lyricsPage && !blocked && !touched) { delay(7000); controls = false }
        }
        var dx by remember { mutableFloatStateOf(0f) }
        var dy by remember { mutableFloatStateOf(0f) }
        val currentControls by rememberUpdatedState(controls)
        val currentLyrics by rememberUpdatedState(lyricsPage)
        val t = LocalUniverse.current
        val saved = lyrics
        val showFrench = french && saved.french.isNotBlank()
        val text = if (showFrench) saved.french else saved.original
        val decoded = remember(text, showFrench, saved.originalTiming) { if (showFrench) LrcParser.parse(text) else LyricTiming.decode(text, saved.originalTiming) }
        val delayContext = androidx.compose.ui.platform.LocalContext.current
        val delayStore = remember { com.gagmusic.app.playback.PlayerPrefs(delayContext) }
        val delay = delayStore.delay(track.id)
        val fix = delayStore.fix(track.id)
        val timed = remember(decoded, fix) {
            val stored = com.gagmusic.app.data.LyricFix.of(saved.original, fix)
            // Single-line moves only make sense on a translation with the same lines.
            val sameLines = !showFrench || decoded.size == LrcParser.parse(saved.original).size
            (if (sameLines) stored else stored.copy(offsets = emptyMap())).apply(decoded)
        }
        val lyricPosition = playback.position - delay
        val active = LrcParser.activeIndex(timed, lyricPosition)
        val immersive = !controls && !lyricsPage
        Box(Modifier.fillMaxSize().background(t.background).testTag("full_player").semantics { paneTitle = "Lecteur plein écran" }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        lastTouch = System.currentTimeMillis()
                        touched = event.changes.any { it.pressed }
                    }
                }
            }
            .pointerInput(lyricsPage) {
                detectDragGestures(onDragEnd = {
                    if (abs(dx) > 75.dp.toPx() && abs(dx) > abs(dy)) {
                        if (!currentLyrics) {
                            // A right swipe deliberately opens the French page even when no VF exists,
                            // so the explicit empty state can offer a way to create one.
                            lyricsVersionFromCoverSwipe(dx, dy, 75.dp.toPx())?.let { version ->
                                lyricsPage = true
                                french = version == PlayerLyricsVersion.FRENCH
                                controls = true
                            }
                        } else {
                            val nextPage = lyricsPageAfterSwipe(true, dx, dy, 75.dp.toPx())
                            if (nextPage != currentLyrics) { lyricsPage = nextPage; french = false; controls = true }
                        }
                    } else if (!currentControls && !currentLyrics && abs(dy) > 75.dp.toPx()) {
                        if (dy < 0) onPrevious?.invoke() else onNext?.invoke()
                    }
                    dx = 0f; dy = 0f
                }, onDragCancel = { dx = 0f; dy = 0f }) { change, amount ->
                    if (!currentLyrics || abs(amount.x) > abs(amount.y)) { change.consume(); dx += amount.x; dy += amount.y }
                }
            }) {
            UniverseBackdrop(novaAmbience = true)
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp))
            if (!lyricsPage) {
                PlayerArtworkBackdrop(track.artwork, immersive)
            } else {
                PuzzleBackdrop(track.artwork, playback.playing, medley = true)
                // Dark (or light) veil so the lyrics stay readable over the cover.
                Box(Modifier.fillMaxSize().background(t.background.copy(alpha = .65f)))
            }
            PlayerFrame(
                insets = WindowInsets.safeDrawing.union(WindowInsets.safeGestures).union(rememberPlayerWindowInsets()),
                // Immersive mode hides the header: the title used to be shown twice, once
                // in the header and once in the body. The cover page owns it now.
                header = { compact -> if (controls || lyricsPage) header(compact, lyricsPage) },
                footer = { compact ->
                    if (controls || lyricsPage) footer(compact)
                    else if (!immersive) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton({ controls = true }) { Text("Afficher les commandes") }
                    }
                }
            ) { compact ->
                if (lyricsPage && french && saved.french.isBlank()) {
                    Column(Modifier.fillMaxSize().testTag("player_lyrics_page"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text("Aucune VF sauvegardée", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text("La version originale est conservée. Vous pouvez créer une traduction française depuis les actions du morceau.", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(16.dp))
                        if (onTranslateLyrics != null) Button(onClick = onTranslateLyrics, modifier = Modifier.testTag("player_create_translation")) { Text("Créer une traduction") }
                    }
                } else if (lyricsPage) Column(Modifier.fillMaxSize().testTag("player_lyrics_page")) {
                    LyricsBody(track.id, text, timed, active, lyricPosition, playback.playing, automatic, Modifier.weight(1f), { onSeek(it + delay) })
                    val credit = if (showFrench) saved.frenchSource else saved.originalSource
                    if (credit.isNotBlank() || saved.french.isNotBlank()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (credit.isNotBlank()) TextButton(onLyricsInfo, Modifier.weight(1f)) {
                            Text(credit.lineSequence().firstOrNull().orEmpty().take(36), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                        } else Spacer(Modifier.weight(1f))
                        if (saved.french.isNotBlank()) {
                            TextButton({ french = false }, enabled = showFrench) { Text("VO") }
                            TextButton({ french = true }, enabled = !showFrench) { Text("FR") }
                        }
                    }
                    if (showFrench && saved.frenchSource.startsWith("Google Translate")) GoogleTranslationAttribution()
                } else if (immersive) Spacer(Modifier.fillMaxSize())
                else PlayerCoverPage(track, controls, compact, lyricWindow(timed, active),
                    text.isBlank() && automatic.trackId == track.id && automatic.status == com.gagmusic.app.enrichment.AutoLyricStatus.LOADING,
                    favorite, actions = coverActions, onReveal = { controls = true; lastTouch = System.currentTimeMillis() },
                    onFavorite = onFavorite, onAdd = onAdd, onLyrics = { lyricsPage = true }, onEditLyrics = onEditLyrics)
            }
            if (immersive) ImmersiveLyrics(track.title, track.artist, timed, active, lyricPosition, playback.playing, track.artwork, playback.duration) {
                controls = true; lastTouch = System.currentTimeMillis()
            }
        }
    }
}

@Composable
fun FullPlayer(track: Track, data: LocalData, tracks: List<Track>, vm: MainViewModel,
               lyrics: SavedLyrics, automatic: com.gagmusic.app.enrichment.AutoLyricState,
               onDismiss: () -> Unit, onMenu: () -> Unit, onTranslateLyrics: () -> Unit, onAdd: () -> Unit,
               onEditLyrics: () -> Unit, onLyricsInfo: () -> Unit, blocked: Boolean) {
    var queue by remember { mutableStateOf(false) }
    var repeatTimes by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val playback by vm.playback.collectAsStateWithLifecycle()
    PlayerStage(
        track, playback, lyrics, automatic, blocked = blocked || queue, snackbar = snackbar, onBack = onDismiss,
        header = { compact, lyricsPage -> PlayerHeader(track, lyricsPage, compact, onDismiss, onMenu) },
        footer = { compact -> PlayerTransport(playback, compact, vm::seek, vm::toggle, vm::previous, vm::forward, vm::cycleRepeat, { queue = true }, { repeatTimes = true }) },
        onSeek = vm::seek, onPrevious = vm::previous, onNext = vm::forward,
        coverActions = true, favorite = track.id in data.favorites, onFavorite = { vm.favorite(track) }, onAdd = onAdd,
        onTranslateLyrics = onTranslateLyrics, onEditLyrics = onEditLyrics, onLyricsInfo = onLyricsInfo,
    )
    if (repeatTimes) RepeatTimesDialog(playback.repeatTimes, onDismiss = { repeatTimes = false }) { times ->
        vm.setRepeatTimes(times); repeatTimes = false
    }
    if (queue) PlayerQueueSheet(vm, playback, tracks, snackbar, scope) { queue = false }
}

/** The queue as the full player opens it, shared with the Listening Party host. */
@Composable
internal fun PlayerQueueSheet(vm: MainViewModel, playback: PlaybackUi, tracks: List<Track>,
                              snackbar: SnackbarHostState, scope: kotlinx.coroutines.CoroutineScope, onClose: () -> Unit) {
        ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            val byId = remember(tracks) { tracks.associateBy { it.id } }
            QueueSheet(
                queue = playback.queue,
                currentIndex = playback.index,
                byId = byId,
                positionMs = playback.position,
                repeatProgress = playback.repeatProgress,
                onJump = { vm.jumpTo(it) },
                onMove = { from, to -> vm.moveInQueue(from, to) },
                // Swiping a row to the right programs it right after the current track,
                // which is the action people expect on that side; the left side removes.
                onPlayNext = { index -> playback.queue.getOrNull(index)?.let { id -> byId[id]?.let { vm.next(listOf(it)) } } },
                onCleanDuplicates = { vm.removeQueueDuplicates() },
                onRemove = { index ->
                    // Undo keeps the row exactly where it was; the message says so instead
                    // of silently dropping the track from the queue.
                    val removed = vm.removeFromQueue(index)
                    if (removed != null) {
                        scope.launch {
                            val (item, at) = removed
                            val name = byId[item.mediaId]?.title
                            val result = snackbar.showSnackbar(
                                message = if (name != null) "« $name » retiré de la file" else "Titre retiré de la file",
                                actionLabel = "Annuler",
                                duration = SnackbarDuration.Long,
                            )
                            if (result == SnackbarResult.ActionPerformed) vm.restoreToQueue(item, at)
                        }
                    }
                },
                onDismiss = onClose,
            )
        }
}

/** The cover behind the player; the night screen draws exactly the same one. */
@Composable
internal fun PlayerArtworkBackdrop(artwork: Any?, immersive: Boolean) {
    val t = LocalUniverse.current
    AsyncImage(artwork, null, Modifier.fillMaxSize().alpha(if (immersive) .95f else .55f), contentScale = ContentScale.Crop)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(t.background.copy(alpha = if (immersive) .2f else .5f), Color.Transparent, t.background.copy(alpha = if (immersive) .35f else .92f)))))
}

@Composable
internal fun PlayerHeader(track: Track, lyricsPage: Boolean, compact: Boolean, onDismiss: () -> Unit, onMenu: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = if (compact) 4.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onDismiss, Modifier.themedChrome()) { GagIcon(Icons.Outlined.KeyboardArrowDown, "Réduire le player") }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!compact) Text(if (lyricsPage) "PAROLES" else "LECTURE LOCALE", style = MaterialTheme.typography.labelMedium, color = LocalUniverse.current.accent, maxLines = 1)
            Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onMenu, Modifier.themedChrome()) { GagIcon(Icons.Outlined.MoreVert, "Actions du morceau") }
    }
}

@Composable
internal fun PlayerCoverPage(track: Track, controls: Boolean, compact: Boolean, lyrics: LyricWindow, loading: Boolean,
                             favorite: Boolean, onReveal: () -> Unit, onFavorite: () -> Unit, onAdd: () -> Unit,
                             onLyrics: () -> Unit, onEditLyrics: () -> Unit, actions: Boolean = true) {
    val t = LocalUniverse.current
    BoxWithConstraints(Modifier.fillMaxSize().testTag("player_cover_page").clickable(onClick = onReveal)) {
        // The lyric window is the centre of the screen, as asked: the cover sits above it and
        // is sized from the height that remains once the fixed 132 dp window and the actions
        // are removed. Previously the window was pinned under a cover that took 58 % of the
        // screen, which pushed the three lines down to roughly 70 % of the height.
        val actionsDp = if (controls && actions) 56f else 20f
        val coverSize = minOf(maxWidth * .86f, maxHeight * centeredCoverFraction(maxHeight.value - actionsDp))
        Column(Modifier.fillMaxSize().padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                if (controls && coverSize > 0.dp) Artwork(track.artwork, track.title, Modifier.size(coverSize).testTag("player_artwork"))
                // Immersive mode hides the header, and the header was the only place the
                // title existed: the screen turned into an anonymous cover. When the
                // controls are gone, the cover page names the track itself.
                if (!controls) Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.titleMarquee().testTag("immersive_title"))
                    Text(track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = t.text.copy(alpha = .75f), textAlign = TextAlign.Center)
                }
            }
            LyricsWindowView(lyrics, loading, Modifier.fillMaxWidth().clickable(onClick = onLyrics))
            if (controls && actions) Row(Modifier.fillMaxWidth().padding(bottom = if (compact) 4.dp else 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(onFavorite, Modifier.themedChrome()) { Icon(if (favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Favori", tint = if (favorite) t.primary else t.text) }
                IconButton(onAdd, Modifier.themedChrome()) { Icon(Icons.Outlined.PlaylistAdd, "Ajouter à une playlist") }
                IconButton(onLyrics, Modifier.themedChrome()) { Icon(Icons.Outlined.Lyrics, "Afficher les paroles") }
                IconButton(onEditLyrics, Modifier.themedChrome()) { Icon(Icons.Outlined.EditNote, "Modifier les paroles") }
            } else Spacer(Modifier.height(if (compact) 8.dp else 20.dp))
        }
    }
}
/**
 * Chooses how many times [RepeatMode.TIMES] plays the current track.
 * Long press on the repeat button opens this instead of forcing a full cycle.
 */
@Composable
internal fun RepeatTimesDialog(current: Int, onDismiss: () -> Unit, onChoose: (Int) -> Unit) {
    var value by remember { mutableStateOf(current) }
    // Free number instead of a fixed menu: the suggestions stay as shortcuts, but any
    // count between 2 and 99 can be typed. The old dialog only offered 2/3/5/10, which
    // made "7 times" impossible even though the engine already supported it.
    val valid = value in 2..99
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Répéter le titre") },
        text = {
            Column {
                Text("Combien de fois ce morceau doit-il être joué ?", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = value.toString(),
                    onValueChange = { input -> value = input.filter(Char::isDigit).take(2).toIntOrNull() ?: 0 },
                    singleLine = true,
                    isError = !valid,
                    label = { Text("Nombre de lectures") },
                    suffix = { Text("fois") },
                    modifier = Modifier.fillMaxWidth().testTag("repeat_times_input"),
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.gagmusic.app.playback.repeatTimesChoices.forEach { choice ->
                        FilterChip(
                            selected = value == choice,
                            onClick = { value = choice },
                            label = { Text("$choice") },
                            modifier = Modifier.weight(1f).testTag("repeat_times_$choice"),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    if (valid) "Le compteur repart à chaque nouveau titre." else "Choisissez entre 2 et 99 lectures.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton({ onChoose(value) }, enabled = valid, modifier = Modifier.testTag("repeat_times_confirm")) {
                Text(if (valid) "Répéter $value fois" else "Répéter")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}

