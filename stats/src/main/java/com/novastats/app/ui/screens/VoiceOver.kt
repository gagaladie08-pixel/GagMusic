package com.novastats.app.ui.screens

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.novastats.app.domain.CountdownEntry
import com.novastats.app.domain.Movement
import com.novastats.app.domain.VoiceOverScript
import java.util.Locale

private fun ChartItem.toCountdownEntry() = CountdownEntry(
    position = officialPosition,
    title = name,
    artist = secondary.orEmpty(),
    movement = when (val m = movement) {
        is Movement.Up -> m.places
        is Movement.Down -> -m.places
        Movement.Same -> 0
        else -> null
    },
    isNew = movement == Movement.New,
    isReentry = movement == Movement.Reentry,
    weeksInChart = periodsInChart,
    isNewPeak = officialPosition == peakPosition && timesAtPeak == 1,
)

/** Lit le script du compte à rebours avec la voix française du téléphone. */
internal class VoiceOverPlayer(private val context: Context) {
    var playing by mutableStateOf(false)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    // La musique baisse pendant que la voix parle.
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes).build()

    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: List<String>? = null
    private var lastId = ""
    private var run = 0

    fun toggle(items: List<ChartItem>) {
        if (playing) {
            stop()
            return
        }
        val lines = VoiceOverScript.build(items.map { it.toCountdownEntry() }).map { it.text }
        if (lines.isEmpty()) return
        playing = true
        pending = lines
        if (tts == null) {
            tts = TextToSpeech(context) { status -> main.post { onInit(status) } }
        } else if (ready) speak()
    }

    private fun onInit(status: Int) {
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS || engine.setLanguage(Locale.FRANCE) < TextToSpeech.LANG_AVAILABLE) {
            Toast.makeText(context, "Voix française indisponible sur ce téléphone", Toast.LENGTH_LONG).show()
            release()
            return
        }
        engine.setAudioAttributes(attributes)
        engine.setSpeechRate(1.08f)
        engine.setPitch(1.05f)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                main.post { if (utteranceId == lastId) finish() }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                main.post { if (utteranceId?.startsWith("$run-") == true) stop() }
            }
        })
        ready = true
        speak()
    }

    private fun speak() {
        val engine = tts ?: return
        val lines = pending ?: return
        pending = null
        run++
        lastId = "$run-${lines.lastIndex}"
        audio.requestAudioFocus(focus)
        lines.forEachIndexed { i, text ->
            engine.speak(text, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "$run-$i")
            if (i < lines.lastIndex) engine.playSilentUtterance(350, TextToSpeech.QUEUE_ADD, "$run-pause-$i")
        }
    }

    private fun finish() {
        playing = false
        audio.abandonAudioFocusRequest(focus)
    }

    fun stop() {
        pending = null
        tts?.stop()
        finish()
    }

    fun release() {
        stop()
        tts?.shutdown()
        tts = null
        ready = false
    }
}

@Composable
internal fun rememberVoiceOver(): VoiceOverPlayer {
    val context = LocalContext.current.applicationContext
    val player = remember { VoiceOverPlayer(context) }
    DisposableEffect(player) { onDispose { player.release() } }
    return player
}

@Composable
internal fun VoiceOverButton(player: VoiceOverPlayer, items: List<ChartItem>) {
    Button(
        onClick = { player.toggle(items) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
    ) { Text(if (player.playing) "⏹ Arrêter la voix off" else "🎙️ Écouter le Top 10") }
}
