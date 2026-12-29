package com.gagmusic.app.data

import android.os.SystemClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.util.concurrent.TimeUnit

/**
 * The real link: one WebSocket to the relay, for one session.
 *
 * The host sends its encoded sound through [sendAudio]; a guest receives it through the listener. The
 * relay's clock is measured with a few pings so that every guest can play the same instant together.
 */
class RelayPartyTransport(
    private val url: String,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)   // a WebSocket is silent for long periods
        .pingInterval(15, TimeUnit.SECONDS)      // keeps mobile networks from dropping the link, and notices a dead one
        .build(),
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
    /** "entente" for a Terrain d'Entente, null for a Listening Party. */
    private val mode: String? = null,
) : PartyTransport {
    // A new collector must still see the first "members" message, sent right after "joined".
    private val mutableEvents = MutableSharedFlow<PartyEvent>(replay = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val events: Flow<PartyEvent> = mutableEvents.asSharedFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = ClockSync()
    @Volatile private var socket: WebSocket? = null
    @Volatile private var open = false
    @Volatile private var closedByUs = false
    @Volatile private var reply: CompletableDeferred<RelayMessage>? = null
    @Volatile private var audioListener: ((AudioPacket) -> Unit)? = null
    /** Bumped for each new socket, so that late news from an abandoned one is ignored. */
    @Volatile private var generation = 0
    /** What the relay gave to take the place back after a cut; null when it cannot be done. */
    @Volatile private var ticket: Pair<String, String>? = null
    @Volatile private var reconnecting = false

    override suspend fun create(name: String, password: String): Result<PartyEntry> = request(PartyProtocol.create(name, password, mode))

    override suspend fun join(code: String, name: String, password: String): Result<PartyEntry> = request(PartyProtocol.join(code, name, password, mode))

    override suspend fun peek(code: String): PartyPreview? {
        val answer = CompletableDeferred<RelayMessage>()
        reply = answer
        connect(PartyProtocol.peek(code))
        return (withTimeoutOrNull(REPLY_TIMEOUT_MS) { answer.await() } as? RelayMessage.Peek)?.preview
    }

    override fun publishTrack(info: TrackInfo) {
        if (open) socket?.send(PartyProtocol.track(info))
    }

    override fun publishPlayback(info: PlaybackInfo) {
        if (open) socket?.send(PartyProtocol.playback(info))
    }

    override fun sendChat(text: String) {
        if (open) socket?.send(PartyProtocol.chat(text))
    }

    override fun sendReaction(emoji: String) {
        if (open) socket?.send(PartyProtocol.reaction(emoji))
    }

    override fun sendVoice(sound: ByteArray, durationMs: Long) {
        if (open) socket?.send(PartyProtocol.voice(sound, durationMs))
    }

    override fun sendRaw(json: String) {
        if (open) socket?.send(json)
    }

    override fun sendAudio(packet: ByteArray) {
        if (open) socket?.send(packet.toByteString())
    }

    override fun setAudioListener(listener: ((AudioPacket) -> Unit)?) {
        audioListener = listener
    }

    override fun toLocalTime(serverTimeMs: Long): Long? = synchronized(clock) { clock.toLocal(serverTimeMs) }

    override fun close() {
        closedByUs = true
        open = false
        audioListener = null
        scope.cancel()
        socket?.close(1000, null)
        socket = null
    }

    private suspend fun request(first: String): Result<PartyEntry> {
        val answer = CompletableDeferred<RelayMessage>()
        reply = answer
        connect(first)
        val message = withTimeoutOrNull(REPLY_TIMEOUT_MS) { answer.await() }
            ?: return Result.failure(PartyUnreachableException())
        return when (message) {
            is RelayMessage.Created -> Result.success(PartyEntry(message.code, message.selfId, message.members, message.voice))
                .also { keepTicket(message.code, message.token); startClockSync() }
            is RelayMessage.Joined -> Result.success(PartyEntry(message.code, message.selfId, message.members, message.voice))
                .also { keepTicket(message.code, message.token); startClockSync() }
            is RelayMessage.Error -> Result.failure(PartyProtocol.failureFor(message.reason))
            else -> Result.failure(PartyUnreachableException())
        }
    }

    private fun keepTicket(code: String, token: String) {
        ticket = if (token.isEmpty()) null else code to token
    }

    /** The first message goes out the moment the link opens. */
    private fun connect(first: String) {
        val mine = ++generation
        socket = client.newWebSocket(Request.Builder().url(url).build(), Listener(mine, first))
    }

    /** Takes the place back, again and again, until the relay would have given it away. */
    private fun reconnect(code: String, token: String) {
        reconnecting = true
        mutableEvents.tryEmit(PartyEvent.Reconnecting)
        scope.launch {
            val deadline = nowMs() + RECONNECT_WINDOW_MS
            var pause = 1_000L
            while (nowMs() < deadline) {
                socket?.cancel()
                val answer = CompletableDeferred<RelayMessage>()
                reply = answer
                connect(PartyProtocol.resume(code, token))
                when (val message = withTimeoutOrNull(RESUME_TIMEOUT_MS) { answer.await() }) {
                    is RelayMessage.Resumed -> {
                        reconnecting = false
                        mutableEvents.tryEmit(PartyEvent.Reconnected(message.members))
                        sendPing()
                        return@launch
                    }
                    is RelayMessage.Error -> if (message.reason == "not_found") {
                        // The relay no longer has the session: it is over.
                        reconnecting = false
                        mutableEvents.tryEmit(PartyEvent.Ended)
                        return@launch
                    }
                    else -> Unit
                }
                delay(pause)
                pause = (pause * 2).coerceAtMost(5_000)
            }
            generation++
            socket?.cancel()
            reconnecting = false
            mutableEvents.tryEmit(PartyEvent.Lost)
        }
    }

    private fun startClockSync() {
        scope.launch {
            repeat(8) { sendPing(); delay(250) }
            while (true) { delay(30_000); sendPing() }
        }
    }

    private fun sendPing() {
        if (open) socket?.send(PartyProtocol.ping(nowMs()))
    }

    private fun lost(from: Int) {
        if (from != generation) return
        open = false
        reply?.complete(RelayMessage.Error("unreachable"))
        if (closedByUs || reconnecting) return
        val place = ticket
        if (place == null) mutableEvents.tryEmit(PartyEvent.Lost) else reconnect(place.first, place.second)
    }

    private inner class Listener(private val mine: Int, private val first: String) : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (mine != generation) return
            webSocket.send(first)
            // While reconnecting, nothing else is sent before the relay has given the place back.
            if (!reconnecting) open = true
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (mine != generation) return
            when (val message = PartyProtocol.parse(text) ?: return) {
                is RelayMessage.Created, is RelayMessage.Joined, is RelayMessage.Error, is RelayMessage.Peek -> {
                    // Who broadcasts is part of the answer: it must reach the session like any later change.
                    val dj = (message as? RelayMessage.Created)?.dj ?: (message as? RelayMessage.Joined)?.dj
                    if (!dj.isNullOrEmpty()) mutableEvents.tryEmit(PartyEvent.Entente(EntenteMessage.Dj(dj)))
                    reply?.complete(message)
                }
                is RelayMessage.Resumed -> {
                    open = true
                    reply?.complete(message)
                }
                is RelayMessage.Reaction -> mutableEvents.tryEmit(PartyEvent.Reaction(message.emoji, message.name))
                is RelayMessage.HostAway -> mutableEvents.tryEmit(PartyEvent.HostAway(message.away))
                is RelayMessage.Members -> mutableEvents.tryEmit(PartyEvent.MembersChanged(message.members))
                RelayMessage.Ended -> mutableEvents.tryEmit(PartyEvent.Ended)
                is RelayMessage.Track -> mutableEvents.tryEmit(PartyEvent.TrackChanged(message.serverTimeMs, message.info))
                is RelayMessage.Playback -> mutableEvents.tryEmit(PartyEvent.PlaybackChanged(message.serverTimeMs, message.info))
                is RelayMessage.Chat -> mutableEvents.tryEmit(PartyEvent.ChatReceived(message.line))
                is RelayMessage.Entente -> mutableEvents.tryEmit(PartyEvent.Entente(message.message))
                is RelayMessage.Pong -> synchronized(clock) { clock.addSample(message.clientTimeMs, nowMs(), message.serverTimeMs) }
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            if (mine != generation) return
            val packet = PartyProtocol.parseAudio(bytes.toByteArray()) ?: return
            audioListener?.invoke(packet)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            lost(mine)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = lost(mine)

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = lost(mine)
    }

    private companion object {
        /** A sleeping free server needs about a minute to wake up. */
        const val REPLY_TIMEOUT_MS = 70_000L
        /** A little less than the time the relay keeps the place (90 s). */
        const val RECONNECT_WINDOW_MS = 80_000L
        const val RESUME_TIMEOUT_MS = 15_000L
    }
}
