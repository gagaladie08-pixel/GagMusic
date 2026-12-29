package com.gagmusic.app.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.SystemClock
import com.gagmusic.app.data.PARTY_MAX_VOICE_MS
import com.gagmusic.app.data.PARTY_MIN_VOICE_MS
import com.gagmusic.app.data.PartyVoice
import java.io.File

/**
 * Records and plays the Listening Party's voice messages. Audio focus is asked "may duck" so that the
 * host's own player lowers its music without pausing the session; what guests receive is not touched.
 */
class AndroidPartyVoice(private val context: Context) : PartyVoice {
    private val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()
    private val recorded = File(context.cacheDir, "party-voice-out.m4a")
    private val heard = File(context.cacheDir, "party-voice-in.m4a")
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var booster: LoudnessEnhancer? = null
    private var startedAt = 0L

    override fun startRecording(onLimit: () -> Unit): Boolean {
        stopPlaying()
        cancelRecording()
        @Suppress("DEPRECATION")
        val next = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        return runCatching {
            manager.requestAudioFocus(focus)
            next.setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            next.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            next.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            next.setAudioChannels(1)
            next.setAudioSamplingRate(44_100)
            next.setAudioEncodingBitRate(32_000)
            next.setMaxDuration(PARTY_MAX_VOICE_MS.toInt())
            next.setOnInfoListener { _, what, _ -> if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) onLimit() }
            next.setOutputFile(recorded.path)
            next.prepare()
            next.start()
            recorder = next
            startedAt = SystemClock.elapsedRealtime()
        }.onFailure { next.release(); manager.abandonAudioFocusRequest(focus) }.isSuccess
    }

    override fun stopRecording(): Pair<ByteArray, Long>? {
        val current = recorder ?: return null
        recorder = null
        val length = (SystemClock.elapsedRealtime() - startedAt).coerceAtMost(PARTY_MAX_VOICE_MS)
        // stop() throws when almost nothing was captured; after the time limit the file is already complete.
        val stopped = runCatching { current.stop() }.isSuccess
        current.release()
        manager.abandonAudioFocusRequest(focus)
        val complete = stopped || length >= PARTY_MAX_VOICE_MS
        return if (complete && length >= PARTY_MIN_VOICE_MS && recorded.length() > 0) recorded.readBytes() to length else null
    }

    override fun cancelRecording() {
        val current = recorder ?: return
        recorder = null
        runCatching { current.stop() }
        current.release()
        manager.abandonAudioFocusRequest(focus)
    }

    override fun play(sound: ByteArray, onDone: () -> Unit) {
        stopPlaying()
        val next = MediaPlayer()
        val started = runCatching {
            heard.writeBytes(sound)
            manager.requestAudioFocus(focus)
            next.setAudioAttributes(attributes)
            next.setDataSource(heard.path)
            next.setOnCompletionListener { stopPlaying(); onDone() }
            next.setOnErrorListener { _, _, _ -> stopPlaying(); onDone(); true }
            next.prepare()
            // Voices are recorded far quieter than music is mastered: they are amplified, when the phone can.
            booster = runCatching { LoudnessEnhancer(next.audioSessionId).apply { setTargetGain(BOOST_MILLIBELS); enabled = true } }.getOrNull()
            next.start()
            player = next
        }.isSuccess
        if (!started) {
            booster?.release()
            booster = null
            next.release()
            manager.abandonAudioFocusRequest(focus)
            onDone()
        }
    }

    override fun stopPlaying() {
        val current = player ?: return
        player = null
        booster?.release()
        booster = null
        current.release()
        manager.abandonAudioFocusRequest(focus)
    }

    private companion object {
        /** +12 dB. */
        const val BOOST_MILLIBELS = 1_200
    }
}
