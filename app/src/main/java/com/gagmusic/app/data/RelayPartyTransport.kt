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
        .pingInterval(25, TimeUnit.SECONDS)      // keeps mobile networks from dropping the link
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

    override suspend fun create(name: String, password: String): Result<PartyEntry> = request(PartyProtocol.create(name, password, mode))

    override suspend fun join(code: String, name: String, password: String): Result<PartyEntry> = request(PartyProtocol.join(code, name, password, mode))

    override suspend fun peek(code: String): PartyPreview? {
        val answer = CompletableDeferred<RelayMessage>()
        reply = answer
        pendingFirst = PartyProtocol.peek(code)
        socket = client.newWebSocket(Request.Builder().url(url).build(), listener)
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
        // The first message must be ready before the link opens: it goes out the moment it does.
        pendingFirst = first
        socket = client.newWebSocket(Request.Builder().url(url).build(), listener)
        val message = withTimeoutOrNull(REPLY_TIMEOUT_MS) { answer.await() }
            ?: return Result.failure(PartyUnreachableException())
        return when (message) {
            is RelayMessage.Created -> Result.success(PartyEntry(message.code, message.selfId, message.members, message.voice)).also { startClockSync() }
            is RelayMessage.Joined -> Result.success(PartyEntry(message.code, message.selfId, message.members, message.voice)).also { startClockSync() }
            is RelayMessage.Error -> Result.failure(PartyProtocol.failureFor(message.reason))
            else -> Result.failure(PartyUnreachableException())
        }
    }

    @Volatile private var pendingFirst: String? = null

    private fun startClockSync() {
        scope.launch {
            repeat(8) { sendPing(); delay(250) }
            while (true) { delay(30_000); sendPing() }
        }
    }

    private fun sendPing() {
        if (open) socket?.send(PartyProtocol.ping(nowMs()))
    }

    private fun lost() {
        open = false
        if (!closedByUs) mutableEvents.tryEmit(PartyEvent.Lost)
        reply?.complete(RelayMessage.Error("unreachable"))
    }

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            open = true
            pendingFirst?.let { webSocket.send(it) }
            pendingFirst = null
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            when (val message = PartyProtocol.parse(text) ?: return) {
                is RelayMessage.Created, is RelayMessage.Joined, is RelayMessage.Error, is RelayMessage.Peek -> {
                    // Who broadcasts is part of the answer: it must reach the session like any later change.
                    val dj = (message as? RelayMessage.Created)?.dj ?: (message as? RelayMessage.Joined)?.dj
                    if (!dj.isNullOrEmpty()) mutableEvents.tryEmit(PartyEvent.Entente(EntenteMessage.Dj(dj)))
                    reply?.complete(message)
                }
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
            val packet = PartyProtocol.parseAudio(bytes.toByteArray()) ?: return
            audioListener?.invoke(packet)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            lost()
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = lost()

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = lost()
    }

    private companion object {
        /** A sleeping free server needs about a minute to wake up. */
        const val REPLY_TIMEOUT_MS = 70_000L
    }
}
