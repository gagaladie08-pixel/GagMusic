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

/** No I, L, O, 0 or 1: a code read aloud or typed on a phone must not be ambiguous. */
const val PARTY_CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

enum class PartyRole { HOST, GUEST }

data class PartyMember(val id: String, val name: String, val isHost: Boolean = false)

data class PartySession(val code: String, val role: PartyRole, val members: List<PartyMember>) {
    val isFull: Boolean get() = members.size >= PARTY_MAX_MEMBERS
    val host: PartyMember? get() = members.firstOrNull { it.isHost }
}

enum class PartyMessage { INVALID_CODE, NOT_FOUND, UNREACHABLE, SESSION_FULL, INVALID_SERVER, ENDED, CONNECTION_LOST }

data class PartyState(
    val session: PartySession? = null,
    val joining: Boolean = false,
    val message: PartyMessage? = null,
)

class PartyFullException : Exception("La session est complète")
class PartyNotFoundException : Exception("Aucune session avec ce code")
class PartyInvalidCodeException : Exception("Code invalide")
class PartyUnreachableException : Exception("Le serveur est injoignable")

/** What the relay gives back when a session is created or joined. */
data class PartyEntry(val code: String, val selfId: String, val members: List<PartyMember>)

sealed interface PartyEvent {
    data class MembersChanged(val members: List<PartyMember>) : PartyEvent
    /** The host closed the session. */
    object Ended : PartyEvent
    /** The link to the relay dropped. */
    object Lost : PartyEvent
}

/** How phones reach each other. One transport serves one session: it is closed when the session ends. */
interface PartyTransport {
    val events: Flow<PartyEvent>
    suspend fun create(name: String): Result<PartyEntry>
    suspend fun join(code: String, name: String): Result<PartyEntry>
    fun sendAudio(packet: ByteArray)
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
    override suspend fun create(name: String): Result<PartyEntry> =
        Result.success(PartyEntry(PartyRules.generateCode(random), "host", listOf(PartyMember("host", name, isHost = true))))
    override suspend fun join(code: String, name: String): Result<PartyEntry> = Result.failure(PartyUnreachableException())
    override fun sendAudio(packet: ByteArray) = Unit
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
