package com.gagmusic.app.clips

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.lifecycle.lifecycleScope
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.gagmusic.app.GagApplication
import com.gagmusic.app.data.ClipInfo
import com.gagmusic.app.data.ClipRules
import com.gagmusic.app.data.ClipStore
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.Video
import com.gagmusic.app.playback.PassageCounter
import com.gagmusic.app.playback.listenThresholdMs
import com.novastats.app.HostPlay
import com.novastats.app.HostRecorder
import kotlinx.coroutines.launch

/**
 * Full-screen video player. It takes the audio focus, so the music pauses, and it handles rotation itself
 * (see the manifest) so turning the phone does not restart the clip.
 */
@OptIn(UnstableApi::class)
class ClipPlayerActivity : ComponentActivity() {
    private var player: ExoPlayer? = null

    // Stats: the same threshold and the same "really played" rule as for music.
    private val app get() = application as GagApplication
    private val handler = Handler(Looper.getMainLooper())
    private val counter = PassageCounter()
    private var thresholdSec = 30
    private var passage = -1
    private var startedAt: Long? = null
    private var listen: HostRecorder.Listen? = null
    private var lastPlaying = false
    private var savedAt = 0L
    private var passageDurationMs = 0L
    private val ticker = object : Runnable {
        override fun run() {
            sample()
            handler.postDelayed(this, 200)
        }
    }

    private fun sample(position: Long = player?.currentPosition ?: 0L, playing: Boolean = player?.isPlaying == true) {
        val exo = player ?: return
        val now = SystemClock.elapsedRealtime()
        if (exo.currentMediaItemIndex != passage) {
            newPassage(exo.currentMediaItemIndex, position, playing)
        } else {
            val duration = exo.duration.coerceAtLeast(0)
            passageDurationMs = duration
            counter.thresholdMs = listenThresholdMs(thresholdSec, duration)
            if (counter.sample(position, now, playing, exo.playbackParameters.speed)) validate(passage, duration)
        }
        if (playing && startedAt == null) startedAt = System.currentTimeMillis()
        if ((lastPlaying && !playing) || now - savedAt >= 10_000L) save()
        lastPlaying = playing
    }

    private fun newPassage(index: Int, position: Long, playing: Boolean) {
        save(ended = true)
        listen = null
        startedAt = null
        passage = index
        counter.newPassage(position, SystemClock.elapsedRealtime(), playing, player?.playbackParameters?.speed ?: 1f)
    }

    private fun validate(index: Int, videoDurationMs: Long) {
        val artist = intent.getStringArrayExtra(ARTISTS)?.getOrNull(index).orEmpty()
        val title = intent.getStringArrayExtra(TITLES)?.getOrNull(index).orEmpty()
        // A clip still "to correct" is not counted.
        if (artist.isBlank() || title.isBlank()) return
        val songDuration = intent.getLongArrayExtra(DURATIONS)?.getOrNull(index) ?: 0L
        val now = System.currentTimeMillis()
        listen = app.statsRecorder.record(
            HostPlay(title, artist, album = null, durationMs = songDuration.takeIf { it > 0 } ?: videoDurationMs,
                albumArtist = null, startedAt = startedAt ?: now, validatedAt = now),
            counter.playedMs,
        )
    }

    private fun save(ended: Boolean = false) {
        val current = listen ?: return
        savedAt = SystemClock.elapsedRealtime()
        app.statsRecorder.update(current, counter.playedMs, if (ended) System.currentTimeMillis() else null)
    }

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
        lifecycleScope.launch { app.settings.thresholdSec.collect { thresholdSec = it } }
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = sample(playing = isPlaying)
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                // Credit the end of the previous stretch, never the jump.
                // The player is already on the new item here, so the counter is fed directly.
                if (oldPosition.mediaItemIndex == passage &&
                    counter.sample(oldPosition.positionMs, SystemClock.elapsedRealtime(), lastPlaying, exo.playbackParameters.speed)
                ) validate(passage, passageDurationMs)
                if (reason == Player.DISCONTINUITY_REASON_SEEK && oldPosition.mediaItemIndex == newPosition.mediaItemIndex) {
                    counter.rebase(newPosition.positionMs, SystemClock.elapsedRealtime(), exo.isPlaying, exo.playbackParameters.speed)
                } else {
                    newPassage(newPosition.mediaItemIndex, newPosition.positionMs, exo.isPlaying)
                }
            }
        })
        handler.post(ticker)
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
        handler.removeCallbacksAndMessages(null)
        sample()
        save(ended = true)
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        private const val IDS = "ids"
        private const val INDEX = "index"
        private const val POSITION = "position"
        private const val ARTISTS = "artists"
        private const val TITLES = "titles"
        private const val DURATIONS = "durations"
        /** An intent has a size limit: only the clips around the chosen one are queued. */
        private const val QUEUE_AROUND = 150

        fun intent(context: Context, videos: List<Video>, index: Int, infos: Map<Long, ClipInfo>, tracks: List<Track>): Intent {
            val from = (index - QUEUE_AROUND).coerceAtLeast(0)
            val queue = videos.subList(from, (index + QUEUE_AROUND).coerceAtMost(videos.size))
            val songs = tracks.associateBy { ClipRules.normalize(it.artist) to ClipRules.normalize(it.title) }
            // Empty names mean "do not count".
            val read = queue.map { infos[it.id]?.takeUnless(ClipInfo::review) }
            return Intent(context, ClipPlayerActivity::class.java)
                .putExtra(IDS, queue.map { it.id }.toLongArray())
                .putExtra(INDEX, index - from)
                .putExtra(ARTISTS, read.map { it?.artist.orEmpty() }.toTypedArray())
                .putExtra(TITLES, read.map { it?.statsTitle.orEmpty() }.toTypedArray())
                .putExtra(DURATIONS, read.map { info ->
                    info?.let { songs[ClipRules.normalize(it.artist) to ClipRules.normalize(it.statsTitle)]?.durationMs } ?: 0L
                }.toLongArray())
        }
    }
}
