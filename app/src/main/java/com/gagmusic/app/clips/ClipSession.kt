package com.gagmusic.app.clips

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.gagmusic.app.GagApplication
import com.gagmusic.app.data.ClipStore
import com.gagmusic.app.playback.PassageCounter
import com.gagmusic.app.playback.listenThresholdMs
import com.novastats.app.HostPlay
import com.novastats.app.HostRecorder
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import com.gagmusic.app.data.ClipViews
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** One clip of the queue. A blank [statsArtist] means it is not counted. */
data class ClipItem(
    val id: Long,
    val title: String,
    val artist: String,
    val statsArtist: String,
    val statsTitle: String,
    /** The same song in the music library, when there is one. */
    val trackId: String? = null,
    val songDurationMs: Long = 0L,
    /** A video of the phone that is not a clip: [artist] is then its folder, and nothing clip-related is offered. */
    val plain: Boolean = false,
)

/**
 * The clip being watched. It outlives the screens, so the same playback goes from the full page to the
 * mini player and the floating window, and is counted once, with the same rule as music.
 */
@OptIn(UnstableApi::class)
object ClipSession {
    var queue by mutableStateOf<List<ClipItem>>(emptyList()); private set
    var index by mutableIntStateOf(0); private set
    var expanded by mutableStateOf(false)
    var playing by mutableStateOf(false); private set
    var position by mutableLongStateOf(0L); private set
    var duration by mutableLongStateOf(0L); private set
    var autoNext by mutableStateOf(true); private set
    var speed by mutableFloatStateOf(1f); private set
    var inPictureInPicture by mutableStateOf(false)
    /** Grows with each correction made while watching, so that the lists read the names again. */
    var revision by mutableIntStateOf(0); private set
    /** Grows with each view counted. */
    var viewRevision by mutableIntStateOf(0); private set
    var muted by mutableStateOf(false); private set
    /** The picture fills its frame, losing its edges. */
    var fill by mutableStateOf(false)
    /** Filmed upright. */
    var tallVideo by mutableStateOf(false); private set
    /** An artist touched on the watching page, for the list to show. */
    var artistRequest by mutableStateOf<String?>(null)
    var player: ExoPlayer? by mutableStateOf(null); private set
    val current: ClipItem? get() = queue.getOrNull(index)

    private val handler = Handler(Looper.getMainLooper())
    private val scope = MainScope()
    private var app: GagApplication? = null
    private val counter = PassageCounter()
    private var thresholdSec = 30
    private var passage = -1
    private var passageDurationMs = 0L
    private var startedAt: Long? = null
    private var listen: HostRecorder.Listen? = null
    private var lastPlaying = false
    private var savedAt = 0L

    private val ticker = object : Runnable {
        override fun run() {
            sample()
            handler.postDelayed(this, 200)
        }
    }

    fun start(context: Context, items: List<ClipItem>, at: Int) {
        if (items.isEmpty()) return
        val application = context.applicationContext as GagApplication
        app = application
        val exo = player ?: create(application)
        closePassage()
        passage = -1
        queue = items
        index = at.coerceIn(0, items.lastIndex)
        autoNext = prefs(application).getBoolean(AUTO_NEXT, true)
        exo.pauseAtEndOfMediaItems = !autoNext
        exo.setMediaItems(items.map { MediaItem.fromUri(ClipStore.uri(it.id)) }, index, resumePosition(items[index].id))
        exo.prepare()
        exo.playWhenReady = true
        expanded = true
    }

    /** Puts clips right after the one being watched; without one, nothing happens. */
    fun playNext(items: List<ClipItem>) {
        val exo = player ?: return
        if (items.isEmpty() || queue.isEmpty()) return
        val at = (exo.currentMediaItemIndex + 1).coerceIn(0, queue.size)
        queue = queue.subList(0, at) + items + queue.subList(at, queue.size)
        exo.addMediaItems(at, items.map { MediaItem.fromUri(ClipStore.uri(it.id)) })
    }

    private fun create(application: GagApplication): ExoPlayer {
        val exo = ExoPlayer.Builder(application).build()
        exo.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        exo.setHandleAudioBecomingNoisy(true)
        exo.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) { if (videoSize.height > 0) tallVideo = videoSize.height > videoSize.width }
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying; sample() }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                // The player is already on the new item here, so the counter is fed directly.
                if (oldPosition.mediaItemIndex == passage &&
                    counter.sample(oldPosition.positionMs, SystemClock.elapsedRealtime(), lastPlaying, speed)
                ) validate()
                if (reason == Player.DISCONTINUITY_REASON_SEEK && oldPosition.mediaItemIndex == newPosition.mediaItemIndex) {
                    counter.rebase(newPosition.positionMs, SystemClock.elapsedRealtime(), exo.isPlaying, speed)
                } else {
                    queue.getOrNull(oldPosition.mediaItemIndex)?.let { keepPosition(it.id, oldPosition.positionMs, passageDurationMs) }
                    index = newPosition.mediaItemIndex
                    newPassage(newPosition.mediaItemIndex, newPosition.positionMs, exo.isPlaying)
                }
            }
        })
        player = exo
        scope.launch(Dispatchers.Main) { thresholdSec = application.settings.thresholdSec.first() }
        scope.launch { application.settings.thresholdSec.collect { thresholdSec = it } }
        handler.post(ticker)
        return exo
    }

    fun corrected(item: ClipItem) {
        queue = queue.map { if (it.id == item.id) item else it }
        revision++
    }

    fun togglePlay() {
        val exo = player ?: return
        if (exo.playbackState == Player.STATE_ENDED) exo.seekTo(0)
        if (exo.isPlaying) exo.pause() else exo.play()
    }
    fun pause() { player?.pause() }
    fun seekTo(ms: Long) { player?.seekTo(ms.coerceIn(0, duration.coerceAtLeast(0))) }
    fun seekBy(ms: Long) = seekTo((player?.currentPosition ?: 0L) + ms)
    fun next() { player?.seekToNextMediaItem() }
    fun previous() { player?.seekToPrevious() }
    fun jumpTo(at: Int) { player?.let { if (at in queue.indices) { it.seekTo(at, resumePosition(queue[at].id)); it.play() } } }
    fun changeSpeed(value: Float) { speed = value; player?.setPlaybackSpeed(value) }
    /** For a long press: fast for a moment, then back to the chosen speed. */
    fun boost(on: Boolean) { player?.setPlaybackSpeed(if (on) 2f else speed) }
    fun toggleMute() {
        muted = !muted
        player?.volume = if (muted) 0f else 1f
    }

    data class Subtitle(val group: Tracks.Group, val index: Int, val label: String, val chosen: Boolean)

    fun subtitles(): List<Subtitle> = player?.currentTracks?.groups.orEmpty().filter { it.type == C.TRACK_TYPE_TEXT }.flatMap { group ->
        (0 until group.length).filter { group.isTrackSupported(it) }.map { group to it }
    }.mapIndexed { number, (group, index) ->
        val format = group.getTrackFormat(index)
        val language = format.language?.takeIf { it != "und" }?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.FRENCH) }
        Subtitle(group, index, format.label ?: language ?: "Piste ${number + 1}", group.isTrackSelected(index))
    }

    fun chooseSubtitle(subtitle: Subtitle?) {
        val exo = player ?: return
        val next = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subtitle == null)
        if (subtitle != null) next.setOverrideForType(TrackSelectionOverride(subtitle.group.mediaTrackGroup, subtitle.index))
        exo.trackSelectionParameters = next.build()
    }

    fun toggleAutoNext() {
        autoNext = !autoNext
        player?.pauseAtEndOfMediaItems = !autoNext
        app?.let { prefs(it).edit().putBoolean(AUTO_NEXT, autoNext).apply() }
    }

    fun close() {
        val exo = player ?: return
        sample()
        current?.let { keepPosition(it.id, exo.currentPosition, exo.duration) }
        closePassage()
        passage = -1
        handler.removeCallbacks(ticker)
        exo.release()
        player = null
        queue = emptyList()
        expanded = false
        playing = false
        speed = 1f
        muted = false
        fill = false
        tallVideo = false
        inPictureInPicture = false
    }

    private fun sample() {
        val exo = player ?: return
        val now = SystemClock.elapsedRealtime()
        val at = exo.currentPosition
        val isPlaying = exo.isPlaying
        position = at
        duration = exo.duration.coerceAtLeast(0)
        if (exo.currentMediaItemIndex != passage) {
            index = exo.currentMediaItemIndex
            newPassage(exo.currentMediaItemIndex, at, isPlaying)
        } else {
            passageDurationMs = duration
            counter.thresholdMs = listenThresholdMs(thresholdSec, duration)
            if (counter.sample(at, now, isPlaying, exo.playbackParameters.speed)) validate()
        }
        if (isPlaying && startedAt == null) startedAt = System.currentTimeMillis()
        if ((lastPlaying && !isPlaying) || now - savedAt >= 10_000L) {
            save()
            current?.let { keepPosition(it.id, at, duration) }
        }
        lastPlaying = isPlaying
    }

    private fun newPassage(at: Int, positionMs: Long, isPlaying: Boolean) {
        closePassage()
        passage = at
        counter.newPassage(positionMs, SystemClock.elapsedRealtime(), isPlaying, player?.playbackParameters?.speed ?: 1f)
    }

    private fun closePassage() {
        save(ended = true)
        listen = null
        startedAt = null
    }

    private fun validate() {
        val item = queue.getOrNull(passage) ?: return
        val application = app ?: return
        val now = System.currentTimeMillis()
        if (!item.plain) {
            ClipViews(application).add(item.id, now)
            viewRevision++
        }
        if (item.statsArtist.isBlank() || item.statsTitle.isBlank()) return
        listen = application.statsRecorder.record(
            HostPlay(item.statsTitle, item.statsArtist, album = null,
                durationMs = item.songDurationMs.takeIf { it > 0 } ?: passageDurationMs,
                albumArtist = null, startedAt = startedAt ?: now, validatedAt = now),
            counter.playedMs,
        )
    }

    private fun save(ended: Boolean = false) {
        val running = listen ?: return
        savedAt = SystemClock.elapsedRealtime()
        app?.statsRecorder?.update(running, counter.playedMs, if (ended) System.currentTimeMillis() else null)
    }

    private fun prefs(context: Context) = context.getSharedPreferences("gagtube_player", Context.MODE_PRIVATE)
    private fun resumePosition(id: Long): Long = app?.let { prefs(it).getLong("at_$id", 0L) } ?: 0L
    /** A clip barely started or nearly over starts from the beginning next time. */
    private fun keepPosition(id: Long, at: Long, length: Long) {
        val application = app ?: return
        val editor = prefs(application).edit()
        if (at > 10_000L && length > 0 && at < length * 95 / 100) editor.putLong("at_$id", at) else editor.remove("at_$id")
        editor.apply()
    }

    private const val AUTO_NEXT = "auto_next"
}
