package com.gagmusic.app.data

import kotlin.random.Random

/**
 * Listening Party: the rules of a session, kept free of Android so they can be tested on the JVM.
 *
 * A party is a small room (five people at most) identified by a short code. The host is the only
 * one who owns the music; the guests receive the sound live and never need the files.
 *
 * What this file does NOT do: it does not move any sound. The link between phones goes through a
 * [PartyTransport]; until a real one exists, [NoNetworkPartyTransport] says so plainly instead of
 * pretending that someone joined.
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

enum class PartyMessage { INVALID_CODE, UNREACHABLE, SESSION_FULL }

data class PartyState(
    val session: PartySession? = null,
    val joining: Boolean = false,
    val message: PartyMessage? = null,
)

class PartyFullException : Exception("La session est complète")
class PartyUnreachableException : Exception("Aucune connexion entre téléphones n’est active")

/** How phones reach each other. The real one (live audio between phones) comes later. */
interface PartyTransport {
    /** False while no real link exists: the screen then tells the user nobody can join yet. */
    val isConnected: Boolean
    suspend fun join(code: String, name: String): Result<List<PartyMember>>
    fun close()
}

/** Honest placeholder: a session can be created on this phone, but nobody can reach it. */
class NoNetworkPartyTransport : PartyTransport {
    override val isConnected: Boolean = false
    override suspend fun join(code: String, name: String): Result<List<PartyMember>> = Result.failure(PartyUnreachableException())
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
