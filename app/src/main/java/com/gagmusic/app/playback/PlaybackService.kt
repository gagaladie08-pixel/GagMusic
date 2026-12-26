package com.gagmusic.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.gagmusic.app.MainActivity
import com.gagmusic.app.GagApplication
import com.gagmusic.app.data.*
import com.gagmusic.app.ambient.AmbientNow
import com.gagmusic.app.ambient.AmbientActivity
import com.gagmusic.app.ambient.AmbientAutoState
import com.gagmusic.app.ambient.AmbientLyricKind
import com.gagmusic.app.ambient.ambientScene
import com.gagmusic.app.ambient.shouldOpenOnScreenOff
import com.gagmusic.app.ambient.AmbientSession
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import android.app.ActivityOptions
import android.os.Build
import android.os.Bundle
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.gagmusic.app.enrichment.resolveLyrics
import com.gagmusic.app.enrichment.ArtistPlayback
import com.gagmusic.app.enrichment.artistRequestsForTrack
import com.gagmusic.app.enrichment.LyricPlayback
import com.gagmusic.app.enrichment.MusicQuery
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

/** The wait between the screen going off and the keyguard being settled enough for us. */
private const val SCREEN_OFF_DELAY_MS = 900L

/** Channel and notification id of the full-screen notification that opens the night screen. */
private const val AMBIENT_CHANNEL = "gagmusic_ambient"
private const val AMBIENT_NOTIFICATION = 4711

/** Action of the custom notification button that opens the night screen. */
private const val AMBIENT_ACTION = "com.gagmusic.app.AMBIENT_LYRICS"

@UnstableApi
class PlaybackService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val counter = PassageCounter()
    private var passageId: String? = null
    private var lastPlaying = false
    private val lyricPlayback = MutableStateFlow<LyricPlayback?>(null)
    /** Mirrors the ViewModel's persisted choice; the service owns the countdown. */
    private val preferences: SharedPreferences by lazy { getSharedPreferences("gagmusic_playback", 0) }
    private var repeatMode: RepeatMode = RepeatMode.OFF
    private var repeatTimes: Int = 3
    private val queueStore by lazy { QueueStore(this) }
    private var placeSavedAt = 0L
    private val playerPrefs by lazy { PlayerPrefs(this) }
    private var equalizer: android.media.audiofx.Equalizer? = null
    private var equalizerSession = 0
    private var equalizerPreset = -2

    /** Sleep timer and equalizer chosen in the player. */
    private fun applyPlayerChoices() {
        val until = playerPrefs.sleepUntil
        if (player.pauseAtEndOfMediaItems != (until == -1L)) player.pauseAtEndOfMediaItems = until == -1L
        if (until > 0 && System.currentTimeMillis() >= until) { player.pause(); playerPrefs.sleepUntil = 0 }
        val session = player.audioSessionId
        val preset = playerPrefs.equalizer
        if (session == 0 || (session == equalizerSession && preset == equalizerPreset)) return
        // Some phones have no equalizer: the choice then simply does nothing.
        runCatching {
            if (session != equalizerSession) {
                equalizer?.release()
                equalizer = android.media.audiofx.Equalizer(0, session)
                playerPrefs.equalizerNames = equalizer?.let { eq -> List(eq.numberOfPresets.toInt()) { eq.getPresetName(it.toShort()) } }.orEmpty()
            }
            equalizer?.let { eq ->
                if (preset in 0 until eq.numberOfPresets.toInt()) { eq.usePreset(preset.toShort()); eq.enabled = true } else eq.enabled = false
            }
        }
        equalizerSession = session
        equalizerPreset = preset
    }
    private var repeatCounter: RepeatTimesCounter? = null
    private var counterTrackId: String? = null
    private fun refreshRepeatSetting() {
        repeatMode = runCatching { RepeatMode.valueOf(preferences.getString("repeat_mode", RepeatMode.OFF.name)!!) }.getOrDefault(RepeatMode.OFF)
        repeatTimes = preferences.getInt("repeat_times", 3).coerceIn(2, 99)
    }
    private val app get() = application as GagApplication
    private val repository get() = (application as GagApplication).repository
    private val ticker = object : Runnable {
        override fun run() {
            sample()
            applyPlayerChoices()
            publishAmbient()
            if (player.isPlaying && SystemClock.elapsedRealtime() - placeSavedAt >= 5_000L) {
                placeSavedAt = SystemClock.elapsedRealtime()
                queueStore.savePlace(player)
            }
            handler.postDelayed(this, 200)
        }
    }

    /**
     * Feeds the night screen with the *current* value of the player, never a copy.
     *
     * The screen lives in another task and cannot bind a controller on Android 15+, so the
     * service is the only thing allowed to tell it what time it is. Lyrics are attached here
     * because the service already holds the library and the chosen texts; the screen only reads.
     */
    private fun publishAmbient() {
        val item = player.currentMediaItem ?: return AmbientSession.clear()
        val local = repository.data.value
        val metadata = item.mediaMetadata
        val known = repository.trackById.value[item.mediaId]
        val lyrics = resolveLyrics(item.mediaId, local.lyrics[item.mediaId], app.automaticLyrics.state.value,
            local.automaticLyrics[item.mediaId]?.forTrack(known))
        AmbientSession.publish(
            AmbientNow(
                trackId = item.mediaId,
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                album = metadata.albumTitle?.toString().orEmpty(),
                artwork = known?.artwork ?: metadata.artworkUri?.toString(),
                durationMs = metadata.extras?.getLong("duration_ms")?.takeIf { it > 0 }
                    ?: player.duration.takeIf { it > 0 } ?: known?.durationMs ?: 0L,
                positionMs = (player.currentPosition - playerPrefs.delay(item.mediaId)).coerceAtLeast(0),
                playing = player.isPlaying,
                lyrics = lyrics,
                fix = playerPrefs.fix(item.mediaId),
            ),
        )
    }
    /** The single threshold shared by GagMusic and Stats. */
    private var thresholdSec = 30
    private fun applyThreshold() {
        val duration = player.currentMediaItem?.mediaMetadata?.extras?.getLong("duration_ms")?.takeIf { it > 0 }
            ?: player.duration.coerceAtLeast(0)
        counter.thresholdMs = listenThresholdMs(thresholdSec, duration)
    }
    /** The Stats side of the current passage, once validated. */
    private var statsListen: com.novastats.app.HostRecorder.Listen? = null
    private var passageStartedAt: Long? = null
    private var statsSavedAt = 0L

    private fun validateListen(id: String) {
        repository.recordListen(id)
        val track = repository.trackById.value[id] ?: return
        val now = System.currentTimeMillis()
        statsListen = app.statsRecorder.record(
            com.novastats.app.HostPlay(
                title = track.title,
                artist = track.artist,
                album = track.album.takeIf(String::isNotBlank),
                durationMs = track.durationMs,
                albumArtist = track.catalogAlbumArtist,
                startedAt = passageStartedAt ?: now,
                validatedAt = now,
            ),
            counter.playedMs,
        )
    }
    private fun saveListenedTime(ended: Boolean = false) {
        val listen = statsListen ?: return
        statsSavedAt = SystemClock.elapsedRealtime()
        app.statsRecorder.update(listen, counter.playedMs, if (ended) System.currentTimeMillis() else null)
    }
    /** Writes the final time of the passage being left. Call before the counter is reset. */
    private fun closePassage() {
        saveListenedTime(ended = true)
        statsListen = null
        passageStartedAt = null
    }
    private fun sample(position: Long = player.currentPosition, playing: Boolean = player.isPlaying) {
        val id = player.currentMediaItem?.mediaId ?: return
        if (id == passageId) applyThreshold()
        if (id != passageId) {
            closePassage()
            passageId = id
            applyThreshold()
            counter.newPassage(position, SystemClock.elapsedRealtime(), playing, player.playbackParameters.speed)
        } else if (counter.sample(position, SystemClock.elapsedRealtime(), playing, player.playbackParameters.speed)) {
            validateListen(id)
        }
        if (playing && passageStartedAt == null) passageStartedAt = System.currentTimeMillis()
        // Saved regularly and on pause, so little is lost if Android stops the process.
        if ((lastPlaying && !playing) || SystemClock.elapsedRealtime() - statsSavedAt >= 10_000L) saveListenedTime()
        lastPlaying = playing
    }
    private fun publishLyricsRequest() {
        val item = player.currentMediaItem
        lyricPlayback.value = item?.let {
            val metadata = it.mediaMetadata
            val duration = metadata.extras?.getLong("duration_ms")?.takeIf { d -> d > 0 } ?: player.duration.coerceAtLeast(0)
            LyricPlayback(it.mediaId, MusicQuery(metadata.title?.toString().orEmpty(), metadata.artist?.toString().orEmpty(), metadata.albumTitle?.toString().orEmpty(), duration), player.isPlaying)
        }
    }
    /**
     * Decides whether an automatically finished track must start again.
     *
     * The budget is per track: [previousIndex] identifies the track that just ended, and
     * the counter is rebuilt whenever that track changes, so the countdown never leaks
     * from one song to the next.
     */
    private fun repeatReplaysPrevious(previousIndex: Int): Boolean {
        refreshRepeatSetting()
        if (repeatMode != RepeatMode.TIMES) { RepeatProgress.write(preferences, null, 0, 0); return false }
        if (previousIndex !in 0 until player.mediaItemCount) return false
        val id = player.getMediaItemAt(previousIndex).mediaId
        if (counterTrackId != id) { counterTrackId = id; repeatCounter = RepeatTimesCounter(repeatTimes) }
        val counter = repeatCounter ?: RepeatTimesCounter(repeatTimes).also { repeatCounter = it }
        if (counter.finished) { RepeatProgress.write(preferences, null, 0, 0); return false }
        val again = counter.onTrackEnded()
        // Publish the countdown so the queue can show "3/7" instead of leaving the user
        // guessing how many plays are left.
        RepeatProgress.write(preferences, id, counter.currentPlay, counter.plays)
        return again
    }

    /** The night screen tells the service it exists, so it is never opened twice. */
    private var ambientVisible = false
    /** When the user last switched the screen off on the night screen: it must then stay off. */
    private var ambientDismissedAt: Long? = null
    private val ambientVisibility = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
            ambientVisible = intent.getBooleanExtra(AmbientActivity.EXTRA_VISIBLE, false)
            if (intent.getBooleanExtra(AmbientActivity.EXTRA_SCREEN_OFF, false)) ambientDismissedAt = SystemClock.elapsedRealtime()
            // The wake request has done its job once the screen is up.
            if (ambientVisible) cancelAmbientNotification()
        }
    }
    private val screenReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
            // Android reports the screen going off a moment before the keyguard settles.
            // Waiting 900 ms means the lock screen is really there: a full-screen intent posted
            // earlier is downgraded to a banner and the user never sees the lyrics.
            if (intent.action != android.content.Intent.ACTION_SCREEN_OFF) return
            handler.postDelayed({ maybeOpenAmbient() }, SCREEN_OFF_DELAY_MS)
        }
    }

    /**
     * The gesture-free path the user asked for.
     *
     * Android only lets a music app light the screen this way when "full screen intents" has
     * been granted to it — a permission the user can refuse. [shouldOpenOnScreenOff] is the
     * single place that decision is taken, and it is unit-tested case by case.
     */
    private fun maybeOpenAmbient() {
        // Without this, the power button would reopen the screen it has just closed.
        val dismissed = ambientDismissedAt
        if (dismissed != null && SystemClock.elapsedRealtime() - dismissed < SCREEN_OFF_DELAY_MS * 3) return
        val settings = app.ambientSettings.state.value
        val now = AmbientSession.now.value
        val scene = ambientScene(now.lyrics, now.durationMs)
        val manager = getSystemService(android.app.NotificationManager::class.java)
        val allowed = Build.VERSION.SDK_INT < 34 || manager?.canUseFullScreenIntent() == true
        val open = shouldOpenOnScreenOff(
            AmbientAutoState(
                enabled = settings.autoOpen,
                canUseFullScreenIntent = allowed,
                playing = now.playing && now.valid,
                timedLyrics = scene.kind == AmbientLyricKind.TIMED,
                alreadyOpen = ambientVisible,
            ),
        )
        if (!open) return
        val pending = AmbientActivity.pendingIntent(this)
        val builder = android.app.Notification.Builder(this, AMBIENT_CHANNEL)
            .setSmallIcon(com.gagmusic.app.R.drawable.ic_ambient_tile)
            .setContentTitle(now.title)
            .setContentText(now.artist)
            .setOngoing(true)
            .setCategory(android.app.Notification.CATEGORY_SERVICE)
            // A tap still opens the screen when the manufacturer only shows the notification.
            .setContentIntent(pending)
            .setVisibility(android.app.Notification.VISIBILITY_PUBLIC)
            .setFullScreenIntent(pending, true)
        notifyAmbient(builder)
    }

    private fun notifyAmbient(builder: android.app.Notification.Builder) {
        val manager = getSystemService(android.app.NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            android.app.NotificationChannel(AMBIENT_CHANNEL, "Paroles en veille", android.app.NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null); enableVibration(false); setShowBadge(false)
            },
        )
        // Re-posting the same id is a mere update and does not fire the full-screen intent again.
        runCatching {
            manager.cancel(AMBIENT_NOTIFICATION)
            manager.notify(AMBIENT_NOTIFICATION, builder.build())
        }
    }

    private fun cancelAmbientNotification() {
        getSystemService(android.app.NotificationManager::class.java)?.cancel(AMBIENT_NOTIFICATION)
    }

    override fun onCreate() {
        super.onCreate()
        refreshRepeatSetting()
        scope.launch { app.settings.thresholdSec.collect { thresholdSec = it } }
        // Not exported, and only accepted from our own package: the visibility of a private
        // screen is not something another application may claim to know.
        // Android 13 introduced an explicit "this listener is private" flag. ContextCompat
        // applies it where it exists and keeps the older, equivalent behaviour elsewhere, so the
        // screen visibility of a private screen is never readable by another application.
        androidx.core.content.ContextCompat.registerReceiver(
            this, ambientVisibility,
            android.content.IntentFilter(AmbientActivity.ACTION_VISIBILITY),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        androidx.core.content.ContextCompat.registerReceiver(
            this, screenReceiver,
            android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        player = ExoPlayer.Builder(this, TapRenderersFactory(this)).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_LOCAL)
            addListener(object : Player.Listener {
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) playerPrefs.sleepUntil = 0
                }
                override fun onEvents(player: Player, events: Player.Events) {
                    publishLyricsRequest()
                    if (events.contains(Player.EVENT_TIMELINE_CHANGED)) queueStore.saveItems(player)
                    else if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED,
                            Player.EVENT_POSITION_DISCONTINUITY)) queueStore.savePlace(player)
                }
                override fun onIsPlayingChanged(isPlaying: Boolean) { sample(playing = isPlaying) }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) sample(playing = false)
                }
                override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                    val now = SystemClock.elapsedRealtime()
                    val oldId = oldPosition.mediaItem?.mediaId
                    // Credit the tail before a natural transition/seek; never credit the jump.
                    if (oldId != null && oldId == passageId && counter.sample(oldPosition.positionMs, now, lastPlaying, player.playbackParameters.speed)) validateListen(oldId)
                    if (reason == Player.DISCONTINUITY_REASON_SEEK && oldId == newPosition.mediaItem?.mediaId) {
                        counter.rebase(newPosition.positionMs, now, player.isPlaying, player.playbackParameters.speed)
                    } else {
                        closePassage()
                        passageId = newPosition.mediaItem?.mediaId
                        counter.newPassage(newPosition.positionMs, now, player.isPlaying, player.playbackParameters.speed)
                    }
                    lastPlaying = player.isPlaying
                }
                override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                    // "Repeat N times" is our own mode: Media3 already moved to the next
                    // item, so we undo the move and replay the one that just finished
                    // until the budget is spent. Only automatic transitions are undone;
                    // a manual skip always wins.
                    if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) return
                    val previous = player.currentMediaItemIndex - 1
                    if (previous < 0 || !repeatReplaysPrevious(previous)) return
                    player.seekTo(previous, 0)
                    player.play()
                }
            })
        }
        queueStore.restore(player)
        val intent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // The custom command below needs its action name known to the session before it is used.
        session = MediaSession.Builder(this, player).setSessionActivity(intent)
            // One extra button in the media notification: it appears on the lock screen with the
            // controls, and the user's tap is what authorises the night screen to open — a
            // permission the quick-settings tile cannot always obtain.
            .setMediaButtonPreferences(
                // A custom button appears with the transport controls, including on the lock
                // screen, and the user's tap on it is what authorises the night screen to open.
                // On some Android 16 builds the system accepts a slot only for commands it knows,
                // so the button may be dropped; the tile and the settings page remain.
                listOf(
                    CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                        .setSessionCommand(SessionCommand(AMBIENT_ACTION, Bundle.EMPTY))
                        .setDisplayName("Paroles en veille")
                        .setIconResId(com.gagmusic.app.R.drawable.ic_ambient_tile)
                        .setEnabled(true)
                        .build(),
                ),
            )
            .setCallback(object : MediaSession.Callback {
            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                if (customCommand.customAction == AMBIENT_ACTION) {
                    // The command arrives from the notification, i.e. from a background service.
                    // Android 14+ only accepts the start when the PendingIntent opts in, and the
                    // user's tap on that same notification is what grants the privilege.
                    val options = ActivityOptions.makeBasic()
                    if (Build.VERSION.SDK_INT >= 34) {
                        options.setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                        )
                    }
                    AmbientActivity.pendingIntent(this@PlaybackService).send(this@PlaybackService, 0, null, null, null, null, options.toBundle())
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }
            /**
             * Hand the queue back when the system asks to resume the session.
             *
             * A headset reconnecting, Android Auto attaching, a watchdog restarting the media
             * session: all of them ask the service what was playing. Answering with the queue
             * and its position means the headset's pause and skip buttons act on the music from
             * the first press, instead of finding an empty player and doing nothing.
             */
            override fun onPlaybackResumption(session: MediaSession, controller: MediaSession.ControllerInfo): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
                if (items.isEmpty()) return Futures.immediateFailedFuture(UnsupportedOperationException("Aucune file à reprendre."))
                return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(items, player.currentMediaItemIndex, player.currentPosition))
            }
            override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
                return if (controller.uid == android.os.Process.myUid() || controller.isTrusted) super.onConnect(session, controller)
                else MediaSession.ConnectionResult.reject()
            }
        }).build()
        handler.post(ticker)
        scope.launch {
            combine(lyricPlayback, repository.data, repository.localDataReady, app.lyricPreferences.automatic) { playback, local, ready, enabled ->
                app.automaticLyrics.onPlayback(playback?.takeUnless { it.trackId in local.hidden }, enabled, playback?.let { local.lyrics[it.trackId] }, ready,
                    stored = playback?.let { local.automaticLyrics[it.trackId] })
            }.collect { }
        }
        scope.launch {
            combine(lyricPlayback, repository.library, repository.data, repository.localDataReady, app.artistPreferences.state) { playback, library, local, ready, settings ->
                val active = playback?.takeIf { it.playing && it.trackId !in local.hidden }
                val artists = if (active == null) emptyList() else artistGroups(playableTracks(library.tracks, local.hidden), local.catalog).filter { group -> group.tracks.any { it.id == active.trackId } }
                val track = active?.let { playing -> library.tracks.firstOrNull { it.id == playing.trackId } }
                val request = track?.let { ArtistPlayback(it.id, artistRequestsForTrack(it, local, artists), true) }
                app.automaticArtists.onPlayback(request, settings.copy(portrait = false), artists.associate { it.id to artistNote(it, local) }, ready)
            }.collect { }
        }
        scope.launch {
            repository.data.collect { local ->
                if (player.currentMediaItem?.mediaId in local.hidden) {
                    val next = (player.currentMediaItemIndex + 1 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId !in local.hidden }
                    if (next == null) { player.stop(); player.clearMediaItems() }
                    else player.seekTo(next, 0)
                }
                for (i in player.mediaItemCount - 1 downTo 0) {
                    if (player.getMediaItemAt(i).mediaId in local.hidden) player.removeMediaItem(i)
                }
            }
        }
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        refreshRepeatSetting()
        if (!player.playWhenReady || player.mediaItemCount == 0 || player.playbackState == Player.STATE_ENDED) stopSelf()
    }

    override fun onDestroy() {
        sample()
        closePassage()
        runCatching { unregisterReceiver(ambientVisibility) }
        cancelAmbientNotification()
        runCatching { unregisterReceiver(screenReceiver) }
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        app.automaticLyrics.stop()
        app.automaticArtists.stop()
        session?.release()
        player.release()
        super.onDestroy()
    }
}
