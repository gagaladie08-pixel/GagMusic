package com.gagmusic.app.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.random.Random

/**
 * Listening Party: the rules of a session, kept free of Android so they can be tested on the JVM.
 *
 * A party is a small room (five people at most) identified by a short code. The host is the only
 * one who owns the music; the guests receive the sound live and never need the files.
 *
 * Sound does not travel through this file: the link between phones is a [PartyTransport], and without
 * a relay address [NoNetworkPartyTransport] says so plainly instead of pretending that someone joined.
 */
const val PARTY_MAX_MEMBERS = 5
const val PARTY_CODE_LENGTH = 5
const val PARTY_MAX_PASSWORD = 32
const val PARTY_MAX_CHAT = 500
/** Sound quality the host may choose, in bit/s. The first is the default: it spares mobile data. */
val PARTY_BITRATES = listOf(128_000, 256_000)
const val PARTY_DEFAULT_BITRATE = 128_000
const val PARTY_CHAT_KEPT = 100
const val PARTY_MAX_VOICE_MS = 60_000L
/** A shorter press is a slip of the finger, not a message. */
const val PARTY_MIN_VOICE_MS = 1_000L

/**
 * Sound reaches a guest this long after the relay received it, and so does everything shown on screen
 * (title, cover, lyrics, position): the picture must not run ahead of the music.
 */
const val PARTY_DELAY_MS = 4_000L

/** No I, L, O, 0 or 1: a code read aloud or typed on a phone must not be ambiguous. */
const val PARTY_CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

enum class PartyRole { HOST, GUEST }

data class PartyMember(val id: String, val name: String, val isHost: Boolean = false,
    /** Cut from the network: the place is kept for a while. */
    val away: Boolean = false)

/** The quick reactions; the relay accepts no other. */
val PARTY_REACTIONS = listOf("❤️", "🔥", "😂", "👏")

/** One reaction rising on the player; [number] only tells them apart on this phone. */
data class PartyReaction(val number: Int, val emoji: String, val name: String)

/** What a guest is told once the session is over: songs heard and time spent in it. */
data class PartySummary(val songs: Int, val durationMs: Long) {
    fun sentence(): String {
        val minutes = durationMs / 60_000
        val time = when {
            minutes < 1 -> "moins d’une minute"
            minutes == 1L -> "1 minute"
            else -> "$minutes minutes"
        }
        return "$songs ${if (songs > 1) "morceaux" else "morceau"}, $time ensemble"
    }
}

/** One written message. [fromId] and [name] are the relay's, never the sender's own claim. */
data class PartyChatLine(val number: Int, val fromId: String, val name: String, val text: String, val serverTimeMs: Long,
    /** A voice message's sound (AAC in an MP4 file), null for a written one. */
    val voice: ByteArray? = null, val voiceMs: Long = 0,
    /** Replayed by the relay to a late joiner: never read aloud by itself. */
    val old: Boolean = false,
    /** Written by the relay about a member (joined, left, cut, back): shown as a line of its own. */
    val notice: Boolean = false)

data class PartySession(val code: String, val role: PartyRole, val members: List<PartyMember>, val selfId: String = "", val voice: Boolean = false) {
    val isFull: Boolean get() = members.size >= PARTY_MAX_MEMBERS
    val host: PartyMember? get() = members.firstOrNull { it.isHost }
}

enum class PartyMessage { INVALID_CODE, NOT_FOUND, WRONG_PASSWORD, UNREACHABLE, SESSION_FULL, INVALID_SERVER, ENDED, CONNECTION_LOST }

/** A look at a session before joining. A protected one only says that it is [protected]. */
data class PartyPreview(val protected: Boolean, val host: String, val members: Int, val title: String, val artist: String)

/** A code received through an invitation link, waiting for the Listening Party tab. */
object PartyInvite {
    val code = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    private val LINK = Regex("(?:/j/|gagmusic://join/)([A-Za-z0-9]{$PARTY_CODE_LENGTH})(?![A-Za-z0-9])")

    fun codeIn(text: String): String? =
        LINK.find(text)?.groupValues?.get(1)?.uppercase()?.takeIf { PartyRules.isValidCode(it) }
}

data class PartyState(
    val session: PartySession? = null,
    val joining: Boolean = false,
    val message: PartyMessage? = null,
    /** The player screen is open: always for a guest, for the host once someone has joined. */
    val live: Boolean = false,
    /** The network dropped and the link to the relay is being restored. */
    val reconnecting: Boolean = false,
    /** A guest's view: the host's network dropped and the session waits for it. */
    val hostAway: Boolean = false,
    val summary: PartySummary? = null,
)

/** What a guest currently sees of the host's player. The position is extrapolated from [anchorLocalMs]. */
data class GuestNow(
    val track: TrackInfo? = null,
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val anchorLocalMs: Long = 0,
    val durationMs: Long = 0,
) {
    fun positionAt(nowLocalMs: Long): Long {
        val moved = if (playing) positionMs + (nowLocalMs - anchorLocalMs) else positionMs
        return moved.coerceIn(0, if (durationMs > 0) durationMs else Long.MAX_VALUE)
    }
}

class PartyFullException : Exception("La session est complète")
class PartyNotFoundException : Exception("Aucune session avec ce code")
class PartyInvalidCodeException : Exception("Code invalide")
class PartyWrongPasswordException : Exception("Mot de passe incorrect")
class PartyUnreachableException : Exception("Le serveur est injoignable")

/** What the relay gives back when a session is created or joined. */
data class PartyEntry(val code: String, val selfId: String, val members: List<PartyMember>, val voice: Boolean = false)

sealed interface PartyEvent {
    data class MembersChanged(val members: List<PartyMember>) : PartyEvent
    /** The host closed the session. */
    object Ended : PartyEvent
    /** The link to the relay dropped for good. */
    object Lost : PartyEvent
    /** The link dropped and is being restored; [Reconnected], [Ended] or [Lost] follows. */
    object Reconnecting : PartyEvent
    data class HostAway(val away: Boolean) : PartyEvent
    data class Reaction(val emoji: String, val name: String) : PartyEvent
    data class Reconnected(val members: List<PartyMember>) : PartyEvent
    /** The host changed song. [serverTimeMs] is the relay's clock when it heard it. */
    data class TrackChanged(val serverTimeMs: Long, val info: TrackInfo) : PartyEvent
    data class PlaybackChanged(val serverTimeMs: Long, val info: PlaybackInfo) : PartyEvent
    data class ChatReceived(val line: PartyChatLine) : PartyEvent
    /** Only a Terrain d'Entente receives these. */
    data class Entente(val message: EntenteMessage) : PartyEvent
}

/** How phones reach each other. One transport serves one session: it is closed when the session ends. */
interface PartyTransport {
    /** What a session looks like before joining it; null when unknown. */
    suspend fun peek(code: String): PartyPreview? = null
    val events: Flow<PartyEvent>
    suspend fun create(name: String, password: String): Result<PartyEntry>
    suspend fun join(code: String, name: String, password: String): Result<PartyEntry>
    fun sendAudio(packet: ByteArray)
    /** Host only: what is playing, and where the player is. */
    fun publishTrack(info: TrackInfo)
    fun publishPlayback(info: PlaybackInfo)
    /** Any member: a written message for everyone, the sender included. */
    fun sendChat(text: String)
    /** Any member: a quick reaction for everyone, the sender included. */
    fun sendReaction(emoji: String) = Unit
    /** Any member: a voice message for everyone, the sender included. */
    fun sendVoice(sound: ByteArray, durationMs: Long) = Unit
    /** A Terrain d'Entente message, already written as JSON. */
    fun sendRaw(json: String) = Unit
    fun setAudioListener(listener: ((AudioPacket) -> Unit)?)
    /** The relay's date expressed on this phone's clock, or null until it is known. */
    fun toLocalTime(serverTimeMs: Long): Long?
    fun close()
}

/** What happens to the sound: the host encodes and sends it, a guest decodes and plays it. */
interface PartyAudio {
    fun startSending(send: (ByteArray) -> Unit)
    fun startPlaying(toLocalMs: (Long) -> Long?)
    fun play(packet: AudioPacket)
    fun stop()
    /** Host only: the bitrate of the sound sent, applied at once if a session is running. */
    fun setBitrate(bitrate: Int) = Unit
    /** A guest's own pause: the stream goes on silently, so resuming is instantly back in step. */
    fun setMuted(muted: Boolean) = Unit
    /** A guest's music goes down while a voice message is heard or recorded. */
    fun setDucked(ducked: Boolean) = Unit
}

/** Keeps a running session alive when the app is no longer on screen. */
interface PartyKeepAlive {
    /** [leave] is called when the person leaves from outside the app (the notification). */
    fun start(host: Boolean, leave: () -> Unit)
    fun stop()
}

object NoPartyKeepAlive : PartyKeepAlive {
    override fun start(host: Boolean, leave: () -> Unit) = Unit
    override fun stop() = Unit
}

/** Voice messages on this phone: one recording or one playback at a time. */
interface PartyVoice {
    /** [onLimit] is called when the longest allowed message is reached. False when the microphone cannot start. */
    fun startRecording(onLimit: () -> Unit): Boolean
    /** The sound and its length, or null when there is nothing worth sending. */
    fun stopRecording(): Pair<ByteArray, Long>?
    fun cancelRecording()
    fun play(sound: ByteArray, onDone: () -> Unit)
    fun stopPlaying()
}

object NoPartyVoice : PartyVoice {
    override fun startRecording(onLimit: () -> Unit) = false
    override fun stopRecording(): Pair<ByteArray, Long>? = null
    override fun cancelRecording() = Unit
    override fun play(sound: ByteArray, onDone: () -> Unit) = onDone()
    override fun stopPlaying() = Unit
}

object NoPartyAudio : PartyAudio {
    override fun startSending(send: (ByteArray) -> Unit) = Unit
    override fun startPlaying(toLocalMs: (Long) -> Long?) = Unit
    override fun play(packet: AudioPacket) = Unit
    override fun stop() = Unit
}

/** Used while no relay address is set: a session stays on this phone and nobody can join it. */
class NoNetworkPartyTransport(private val random: Random = Random.Default) : PartyTransport {
    override val events: Flow<PartyEvent> = emptyFlow()
    override suspend fun create(name: String, password: String): Result<PartyEntry> =
        Result.success(PartyEntry(PartyRules.generateCode(random), "host", listOf(PartyMember("host", name, isHost = true))))
    override suspend fun join(code: String, name: String, password: String): Result<PartyEntry> = Result.failure(PartyUnreachableException())
    override fun sendAudio(packet: ByteArray) = Unit
    override fun publishTrack(info: TrackInfo) = Unit
    override fun publishPlayback(info: PlaybackInfo) = Unit
    override fun sendChat(text: String) = Unit
    override fun setAudioListener(listener: ((AudioPacket) -> Unit)?) = Unit
    override fun toLocalTime(serverTimeMs: Long): Long? = null
    override fun close() = Unit
}

object PartyRules {
    fun generateCode(random: Random = Random.Default): String =
        buildString { repeat(PARTY_CODE_LENGTH) { append(PARTY_CODE_ALPHABET[random.nextInt(PARTY_CODE_ALPHABET.length)]) } }

    /** What the user typed, made comparable: capitals only, no spaces or dashes, at most one code long. */
    fun normalizeCode(input: String): String =
        input.uppercase().filter { it.isLetterOrDigit() }.take(PARTY_CODE_LENGTH)

    fun isValidCode(code: String): Boolean =
        code.length == PARTY_CODE_LENGTH && code.all { it in PARTY_CODE_ALPHABET }

    /** The password is kept as typed (spaces may be meant), only cut to the length the relay accepts. */
    fun cleanPassword(input: String): String = input.take(PARTY_MAX_PASSWORD)

    /** A message as it will be sent: one line of text, no stray spaces, cut to the length the relay accepts. */
    fun cleanChat(input: String): String = input.replace(Regex("\\s+"), " ").trim().take(PARTY_MAX_CHAT)

    fun cleanName(input: String, fallback: String = "Moi"): String =
        input.trim().replace(Regex("\\s+"), " ").take(24).ifBlank { fallback }

    fun hostSession(code: String, hostName: String): PartySession =
        PartySession(code, PartyRole.HOST, listOf(PartyMember("host", cleanName(hostName), isHost = true)))

    /** Adds a person; null when the room is full or the person is already in it. */
    fun withMember(session: PartySession, member: PartyMember): PartySession? =
        if (session.isFull || session.members.any { it.id == member.id }) null
        else session.copy(members = session.members + member)

    fun withoutMember(session: PartySession, id: String): PartySession =
        session.copy(members = session.members.filterNot { it.id == id })
}
