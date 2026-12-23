package com.gagmusic.app.clips

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.gagmusic.app.data.ClipStore

/**
 * Full-screen video player. It takes the audio focus, so the music pauses, and it handles rotation itself
 * (see the manifest) so turning the phone does not restart the clip.
 */
@OptIn(UnstableApi::class)
class ClipPlayerActivity : ComponentActivity() {
    private var player: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ids = intent.getLongArrayExtra(IDS) ?: return finish()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        val start = savedInstanceState?.getInt(INDEX) ?: intent.getIntExtra(INDEX, 0)
        val exo = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            setHandleAudioBecomingNoisy(true)
            setMediaItems(ids.map { MediaItem.fromUri(ClipStore.uri(it)) }, start.coerceIn(0, ids.lastIndex.coerceAtLeast(0)), savedInstanceState?.getLong(POSITION) ?: 0L)
            prepare()
            playWhenReady = true
        }
        player = exo
        setContentView(PlayerView(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            this.player = exo
            setShowNextButton(true)
            setShowPreviousButton(true)
        })
    }

    override fun onStop() {
        player?.pause()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        player?.let {
            outState.putInt(INDEX, it.currentMediaItemIndex)
            outState.putLong(POSITION, it.currentPosition)
        }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        private const val IDS = "ids"
        private const val INDEX = "index"
        private const val POSITION = "position"
        /** An intent has a size limit: only the clips around the chosen one are queued. */
        private const val QUEUE_AROUND = 250

        fun intent(context: Context, ids: List<Long>, index: Int): Intent {
            val from = (index - QUEUE_AROUND).coerceAtLeast(0)
            val window = ids.subList(from, (index + QUEUE_AROUND).coerceAtMost(ids.size))
            return Intent(context, ClipPlayerActivity::class.java)
                .putExtra(IDS, window.toLongArray()).putExtra(INDEX, index - from)
        }
    }
}
