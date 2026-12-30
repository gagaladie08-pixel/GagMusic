package com.gagmusic.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.util.Base64

/** The song the host is playing, as guests see it. [cover] is a small JPEG; guests never need the files. */
class TrackInfo(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val cover: ByteArray?,
    val lyrics: String,
    /** Word and line timings of [lyrics], in the app's own format, so guests highlight the same line. */
    val timing: String,
)

/** Where the host's player is: guests extrapolate the position from it while [playing]. */
data class PlaybackInfo(val playing: Boolean, val positionMs: Long, val durationMs: Long)

/** What the relay can tell the app. */
sealed interface RelayMessage {
    data class Created(val code: String, val selfId: String, val members: List<PartyMember>, val dj: String = "", val voice: Boolean = false, val token: String = "") : RelayMessage
    data class Joined(val code: String, val selfId: String, val members: List<PartyMember>, val dj: String = "", val voice: Boolean = false, val token: String = "") : RelayMessage
    /** The place was taken back after a network cut. */
    data class HostAway(val away: Boolean) : RelayMessage
    data class Reaction(val emoji: String, val name: String) : RelayMessage
    data class Resumed(val members: List<PartyMember>) : RelayMessage
    data class Members(val members: List<PartyMember>) : RelayMessage
    object Ended : RelayMessage
    data class Peek(val preview: PartyPreview) : RelayMessage
    data class Pong(val clientTimeMs: Long, val serverTimeMs: Long) : RelayMessage
    data class Track(val serverTimeMs: Long, val info: TrackInfo) : RelayMessage
    data class Playback(val serverTimeMs: Long, val info: PlaybackInfo) : RelayMessage
    data class Chat(val line: PartyChatLine) : RelayMessage
    data class Error(val reason: String) : RelayMessage
    data class Entente(val message: EntenteMessage) : RelayMessage
}

/** A batch of AAC frames (about 100 ms) with the relay's clock at the moment the host's packet reached it. */
class AudioPacket(val serverTimeMs: Long, val sequence: Int, val frames: ByteArray)

/** The words spoken with the relay, kept free of any network code so they can be tested on the JVM. */
object PartyProtocol {
    const val AUDIO_HEADER_BYTES = 12

    fun create(name: String, password: String = "", mode: String? = null): String =
        JSONObject().put("t", "create").put("name", name).apply { if (password.isNotEmpty()) put("password", password); if (mode != null) put("mode", mode) else put("resume", true) }.toString()
    fun join(code: String, name: String, password: String = "", mode: String? = null): String =
        JSONObject().put("t", "join").put("code", code).put("name", name).apply { if (password.isNotEmpty()) put("password", password); if (mode != null) put("mode", mode) else put("resume", true) }.toString()
    fun resume(code: String, token: String): String = JSONObject().put("t", "resume").put("code", code).put("token", token).toString()
    fun track(info: TrackInfo): String = JSONObject().put("t", "track").put("id", info.id).put("title", info.title).put("artist", info.artist)
        .put("durationMs", info.durationMs).put("cover", info.cover?.let { Base64.getEncoder().encodeToString(it) } ?: "")
        .put("lyrics", info.lyrics).put("timing", info.timing).toString()
    fun playback(info: PlaybackInfo): String = JSONObject().put("t", "playback").put("playing", info.playing)
        .put("positionMs", info.positionMs).put("durationMs", info.durationMs).toString()
    fun peek(code: String): String = JSONObject().put("t", "peek").put("code", code).toString()
    fun chat(text: String): String = JSONObject().put("t", "chat").put("text", text).toString()
    fun voice(sound: ByteArray, durationMs: Long): String =
        JSONObject().put("t", "voice").put("data", Base64.getEncoder().encodeToString(sound)).put("ms", durationMs).toString()
    fun reaction(emoji: String): String = JSONObject().put("t", "react").put("emoji", emoji).toString()
    fun ping(clientTimeMs: Long): String = JSONObject().put("t", "ping").put("c", clientTimeMs).toString()

    /** Null when the text is not something this app understands: unknown messages are ignored, never fatal. */
    fun parse(text: String): RelayMessage? = try {
        val json = JSONObject(text)
        when (json.optString("t")) {
            "created" -> RelayMessage.Created(json.getString("code"), json.getString("id"), members(json.getJSONArray("members")), json.optString("dj"), json.optBoolean("voice"), json.optString("token"))
            "joined" -> RelayMessage.Joined(json.getString("code"), json.getString("id"), members(json.getJSONArray("members")), json.optString("dj"), json.optBoolean("voice"), json.optString("token"))
            "react" -> RelayMessage.Reaction(json.getString("emoji"), json.optString("name"))
            "host" -> RelayMessage.HostAway(json.optBoolean("away"))
            "notice" -> noticeText(json.optString("kind"), json.optString("name"))?.let { text ->
                RelayMessage.Chat(PartyChatLine(json.optInt("n"), "", "", text, json.optLong("s"), old = json.optBoolean("old"), notice = true))
            }
            "resumed" -> RelayMessage.Resumed(members(json.getJSONArray("members")))
            "members" -> RelayMessage.Members(members(json.getJSONArray("members")))
            "ended" -> RelayMessage.Ended
            "peek" -> RelayMessage.Peek(PartyPreview(json.optBoolean("protected"), json.optString("host"), json.optInt("members"), json.optString("title"), json.optString("artist")))
            "pong" -> RelayMessage.Pong(json.optLong("c"), json.getLong("s"))
            "error" -> RelayMessage.Error(json.optString("reason", "unknown"))
            "track" -> RelayMessage.Track(json.getLong("s"), TrackInfo(
                json.optString("id"), json.optString("title"), json.optString("artist"), json.optLong("durationMs"),
                json.optString("cover").takeIf { it.isNotEmpty() }?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() },
                json.optString("lyrics"), json.optString("timing")))
            "playback" -> RelayMessage.Playback(json.getLong("s"), PlaybackInfo(json.optBoolean("playing"), json.optLong("positionMs"), json.optLong("durationMs")))
            "chat" -> RelayMessage.Chat(PartyChatLine(json.optInt("n"), json.getString("from"), json.optString("name"), json.getString("text"), json.optLong("s"),
                json.optString("voice").takeIf { it.isNotEmpty() }?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() },
                json.optLong("ms"), json.optBoolean("old")))
            else -> EntenteProtocol.parse(json)?.let { RelayMessage.Entente(it) }
        }
    } catch (_: Exception) {
        null
    }

    private fun noticeText(kind: String, name: String): String? = when (kind) {
        "joined" -> "$name a rejoint la session"
        "left" -> "$name a quitté la session"
        "lost" -> "$name s’est déconnecté"
        "back" -> "$name est revenu"
        else -> null
    }

    /** Splits the relay's binary message into its date, its number and the frames. */
    fun parseAudio(data: ByteArray): AudioPacket? {
        if (data.size <= AUDIO_HEADER_BYTES) return null
        val buffer = ByteBuffer.wrap(data)
        return AudioPacket(buffer.getLong(0), buffer.getInt(8), data.copyOfRange(AUDIO_HEADER_BYTES, data.size))
    }

    /** The failure to show for an error the relay reported. */
    fun failureFor(reason: String): Throwable = when (reason) {
        "full" -> PartyFullException()
        "not_found" -> PartyNotFoundException()
        "bad_code" -> PartyInvalidCodeException()
        "wrong_password" -> PartyWrongPasswordException()
        else -> PartyUnreachableException()
    }

    private fun members(array: JSONArray): List<PartyMember> =
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            PartyMember(item.getString("id"), item.getString("name"), item.optBoolean("isHost", false), item.optBoolean("away", false))
        }
}

/**
 * Works out how far the relay's clock is ahead of this phone's, from the round trip of a few pings.
 * The sample with the shortest round trip is the most trustworthy: the reply travelled fast both ways,
 * so the relay's reading was taken close to the middle of the trip.
 */
class ClockSync {
    private var bestRoundTrip = Long.MAX_VALUE
    private var offset = 0L
    var ready = false
        private set

    /** [sentMs] and [receivedMs] are read on this phone, [serverMs] is the relay's clock in its reply. */
    fun addSample(sentMs: Long, receivedMs: Long, serverMs: Long) {
        val roundTrip = receivedMs - sentMs
        if (roundTrip < 0 || roundTrip > bestRoundTrip) return
        bestRoundTrip = roundTrip
        offset = serverMs - (sentMs + roundTrip / 2)
        ready = true
    }

    /** The relay's date expressed on this phone's clock, or null before the first reply. */
    fun toLocal(serverMs: Long): Long? = if (ready) serverMs - offset else null
}

/** The address of the relay, as someone would paste it from the host's website. */
object RelayUrl {
    private val HOST = Regex("^[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?(\\.[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?)*(:\\d{1,5})?(/\\S*)?$")

    /** A secure address ("wss://…"), or null when the text cannot be one. Unencrypted addresses are refused. */
    fun normalize(input: String): String? {
        val text = input.trim().trimEnd('/')
        val lower = text.lowercase()
        val rest = when {
            lower.startsWith("wss://") -> text.substring(6)
            lower.startsWith("https://") -> text.substring(8)
            text.contains("://") -> return null
            else -> text
        }
        return if (rest.isNotEmpty() && HOST.matches(rest)) "wss://$rest" else null
    }
}
