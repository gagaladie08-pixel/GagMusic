package com.gagmusic.app.playback

import java.util.concurrent.atomic.AtomicLong

/** A photo of [SoundReport] at one moment. */
data class SoundSnapshot(
    val framesEncoded: Long = 0,
    val packetsSent: Long = 0,
    val packetsReceived: Long = 0,
    val framesDecoded: Long = 0,
    val bytesPlayed: Long = 0,
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val error: String? = null,
)

/**
 * What happened to the sound of the session, written for the screen.
 *
 * The sound is handled on worker threads where a failure must never close the app, so a failure used to be
 * invisible: nothing was heard and nothing said why. This keeps the last problem and a few counters, so
 * "no sound" can be traced to the exact step that stopped.
 */
object SoundReport {
    private val encoded = AtomicLong()
    private val sent = AtomicLong()
    private val received = AtomicLong()
    private val decoded = AtomicLong()
    private val played = AtomicLong()
    @Volatile private var rate = 0
    @Volatile private var channelCount = 0
    @Volatile private var lastError: String? = null

    fun reset() {
        encoded.set(0); sent.set(0); received.set(0); decoded.set(0); played.set(0)
        rate = 0; channelCount = 0; lastError = null
    }

    fun frameEncoded() { encoded.incrementAndGet() }
    fun packetSent() { sent.incrementAndGet() }
    fun packetReceived() { received.incrementAndGet() }
    fun frameDecoded() { decoded.incrementAndGet() }
    fun bytesPlayed(count: Int) { played.addAndGet(count.toLong()) }
    fun format(sampleRate: Int, channels: Int) { rate = sampleRate; channelCount = channels }

    /** Keeps the step that failed and the reason, short enough to read on a phone. */
    fun fail(step: String, error: Throwable) {
        val reason = error.message?.takeIf { it.isNotBlank() }?.let { " : $it" }.orEmpty()
        lastError = "$step — ${error.javaClass.simpleName}$reason".take(180)
    }

    fun failText(step: String) { lastError = step.take(180) }

    fun snapshot() = SoundSnapshot(encoded.get(), sent.get(), received.get(), decoded.get(), played.get(), rate, channelCount, lastError)

    /** One sentence saying where the sound stands, then the numbers behind it. */
    fun describe(isHost: Boolean, s: SoundSnapshot = snapshot()): String {
        val verdict = when {
            s.error != null -> "Problème : ${s.error}"
            isHost && s.framesEncoded == 0L -> "Le son n'est pas encore capté : lancez un morceau."
            isHost && s.packetsSent == 0L -> "Le son est encodé mais rien n'est encore envoyé."
            isHost -> "Le son est envoyé aux invités."
            s.packetsReceived == 0L -> "Aucun son reçu de l'hôte (a-t-il lancé un morceau ?)."
            s.framesDecoded == 0L -> "Du son arrive mais il n'est pas décodé."
            s.bytesPlayed == 0L -> "Le son est prêt : la lecture démarre dans quelques secondes."
            else -> "Lecture en cours."
        }
        val numbers = if (isHost) "encodé ${s.framesEncoded} · envoyé ${s.packetsSent}"
        else "reçu ${s.packetsReceived} · décodé ${s.framesDecoded} · joué ${playedSeconds(s)} s"
        val format = if (s.sampleRate > 0) " · ${s.sampleRate} Hz ${if (s.channels == 1) "mono" else "stéréo"}" else ""
        return "$verdict\n$numbers$format"
    }

    private fun playedSeconds(s: SoundSnapshot): Long {
        val perSecond = if (s.sampleRate > 0 && s.channels > 0) s.sampleRate * s.channels * 2L else 0L
        return if (perSecond > 0) s.bytesPlayed / perSecond else 0L
    }
}
