package com.gagmusic.app.ambient

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import com.gagmusic.app.data.LrcParser
import com.gagmusic.app.data.LyricTiming
import com.gagmusic.app.ui.components.ImmersiveLyrics
import com.gagmusic.app.ui.screens.PlayerArtworkBackdrop
import com.gagmusic.app.ui.theme.UniverseBackdrop
import com.novastats.app.ui.theme.ThemeFxHost

/**
 * The player's immersive mode, without any control. It calls the very same composables as the
 * player, so a change to the immersive scenes reaches this screen with no second version.
 */
@Composable
internal fun AmbientScreen(now: AmbientNow, effects: Boolean, onClose: () -> Unit) {
    val original = now.lyrics?.original.orEmpty()
    val timing = now.lyrics?.originalTiming
    val lines = remember(original, timing, now.fix) {
        if (timing == null) emptyList() else com.gagmusic.app.data.LyricFix.of(original, now.fix).apply(LyricTiming.decode(original, timing))
    }
    ThemeFxHost(Modifier.fillMaxSize(), active = effects && !com.gagmusic.app.ui.components.angelImmersive) {
        Box(Modifier.fillMaxSize().testTag("ambient_screen")) {
            UniverseBackdrop(novaAmbience = true)
            PlayerArtworkBackdrop(now.artwork, immersive = true)
            ImmersiveLyrics(now.title, now.artist, lines, LrcParser.activeIndex(lines, now.positionMs),
                now.positionMs, now.playing, artwork = now.artwork.orEmpty(), onReveal = {})
            // Covers the scene: no touch reaches it, and a long press leaves the screen.
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onLongPress = { onClose() }) })
        }
    }
}
