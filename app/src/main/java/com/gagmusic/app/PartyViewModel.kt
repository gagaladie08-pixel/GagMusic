package com.gagmusic.app

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gagmusic.app.data.GuestNow
import com.gagmusic.app.data.NoNetworkPartyTransport
import com.gagmusic.app.data.NoPartyAudio
import com.gagmusic.app.data.NoPartyVoice
import com.gagmusic.app.data.PartyVoice
import com.gagmusic.app.playback.AndroidPartyVoice
import com.gagmusic.app.data.PartyAudio
import com.gagmusic.app.data.PartyKeepAlive
import com.gagmusic.app.data.NoPartyKeepAlive
import com.gagmusic.app.data.PartyMember
import com.gagmusic.app.data.PARTY_BITRATES
import com.gagmusic.app.data.PARTY_REACTIONS
import com.gagmusic.app.data.PartyReaction
import com.gagmusic.app.data.PartySummary
import com.gagmusic.app.data.CoverEncoder
import com.gagmusic.app.playback.AndroidPartyKeepAlive
import kotlinx.coroutines.flow.Flow
import com.gagmusic.app.data.PARTY_CHAT_KEPT
import com.gagmusic.app.data.PartyChatLine
import com.gagmusic.app.data.PartyEntry
import com.gagmusic.app.data.PartyEvent
import com.gagmusic.app.data.PartyFullException
import com.gagmusic.app.data.PartyInvalidCodeException
import com.gagmusic.app.data.PARTY_DELAY_MS
import com.gagmusic.app.data.PartyMessage
import com.gagmusic.app.data.PartyNotFoundException
import com.gagmusic.app.data.PartyWrongPasswordException
import com.gagmusic.app.data.PlaybackInfo
import com.gagmusic.app.data.PartyRole
import com.gagmusic.app.data.PartyRules
import com.gagmusic.app.data.PartySession
import com.gagmusic.app.data.PartySettings
import com.gagmusic.app.data.PartyState
import com.gagmusic.app.data.PartyTransport
import com.gagmusic.app.data.RelayPartyTransport
import com.gagmusic.app.data.RelayUrl
import com.gagmusic.app.data.StoredPartySettings
import com.gagmusic.app.data.PartyPreview
import com.gagmusic.app.data.TrackInfo
import com.gagmusic.app.playback.AndroidPartyAudio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val REACTION_SHOWN_MS = 3_000L

/** Whether the relay has answered since the tab was opened. */
enum class RelayStatus { IDLE, CONNECTING, READY, UNREACHABLE }

/** A plain request to the relay: it is enough to wake a sleeping free server. */
private suspend fun pingRelay(relayUrl: String): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val client = OkHttpClient.Builder().callTimeout(90, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).build()
        client.newCall(Request.Builder().url(relayUrl.replaceFirst("wss://", "https://")).build()).execute().use { it.isSuccessful }
    }.getOrDefault(false)
}

/**
 * State of the Listening Party tab. It lives apart from [MainViewModel] so the library code stays untouched.
 *
 * [transportFor] builds the link for one session from the saved relay address (null when none is set).
 * [injectedScope] and [nowMs] are only for tests; the app uses the view model's own scope and the system clock.
 */
class PartyViewModel(
    private val settings: PartySettings,
    private val transportFor: (relayUrl: String?) -> PartyTransport,
    private val audio: PartyAudio = NoPartyAudio,
    private val injectedScope: CoroutineScope? = null,
    private val nowMs: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    private val ping: suspend (String) -> Boolean = ::pingRelay,
    private val voice: PartyVoice = NoPartyVoice,
    private val keepAlive: PartyKeepAlive = NoPartyKeepAlive,
    private val coverOf: suspend (String?) -> ByteArray? = { null },
) : ViewModel() {
    private val scope: CoroutineScope by lazy { injectedScope ?: viewModelScope }
    private val mutableState = MutableStateFlow(PartyState())
    val state: StateFlow<PartyState> = mutableState.asStateFlow()

    private val mutableRelayUrl = MutableStateFlow(settings.relayUrl)
    /** The saved relay address, or null while none is set. */
    val relayUrl: StateFlow<String?> = mutableRelayUrl.asStateFlow()

    val savedName: String get() = settings.displayName

    private val mutableRelayStatus = MutableStateFlow(RelayStatus.IDLE)
    val relayStatus: StateFlow<RelayStatus> = mutableRelayStatus.asStateFlow()

    /** Called when the tab opens, so a sleeping server starts waking before anyone taps a button. */
    fun wakeRelay() {
        val url = mutableRelayUrl.value ?: return
        if (mutableRelayStatus.value == RelayStatus.CONNECTING) return
        mutableRelayStatus.value = RelayStatus.CONNECTING
        scope.launch { mutableRelayStatus.value = if (ping(url)) RelayStatus.READY else RelayStatus.UNREACHABLE }
    }

    private val mutableGuestNow = MutableStateFlow(GuestNow())
    /** What a guest sees of the host's player, already delayed to match the sound. */
    val guestNow: StateFlow<GuestNow> = mutableGuestNow.asStateFlow()

    private val mutableChat = MutableStateFlow<List<PartyChatLine>>(emptyList())
    /** The written messages of this session, oldest first. Chat is never delayed: it is not tied to the sound. */
    val chat: StateFlow<List<PartyChatLine>> = mutableChat.asStateFlow()

    private val mutableGuestPaused = MutableStateFlow(false)
    /** The guest paused for itself only; the session goes on for everyone else. */
    val guestPaused: StateFlow<Boolean> = mutableGuestPaused.asStateFlow()

    fun toggleGuestPause() {
        if (mutableState.value.session?.role != PartyRole.GUEST) return
        mutableGuestPaused.value = !mutableGuestPaused.value
        audio.setMuted(mutableGuestPaused.value)
    }

    private val mutableBitrate = MutableStateFlow(settings.bitrate)
    /** The quality of the sound this phone sends when it hosts, in bit/s. */
    val bitrate: StateFlow<Int> = mutableBitrate.asStateFlow()

    fun setBitrate(value: Int) {
        if (value !in PARTY_BITRATES) return
        settings.bitrate = value
        mutableBitrate.value = value
        audio.setBitrate(value)
    }

    private val mutableReactions = MutableStateFlow<List<PartyReaction>>(emptyList())
    /** The reactions now rising on the player; each one goes away by itself. */
    val reactions: StateFlow<List<PartyReaction>> = mutableReactions.asStateFlow()
    private var reactionNumber = 0

    fun sendReaction(emoji: String) {
        if (mutableState.value.session == null || mutableState.value.reconnecting || emoji !in PARTY_REACTIONS) return
        transport?.sendReaction(emoji)
    }

    private fun showReaction(emoji: String, name: String) {
        val reaction = PartyReaction(reactionNumber++, emoji, name)
        mutableReactions.update { (it + reaction).takeLast(12) }
        scope.launch {
            delay(REACTION_SHOWN_MS)
            mutableReactions.update { list -> list - reaction }
        }
    }

    private val songsHeard = mutableSetOf<String>()
    private var joinedAtMs = 0L

    private var hostSong: HostSong? = null
    private var hostPosition: () -> PlaybackInfo? = { null }
    private var hostFeed: Job? = null
    private var heartbeat: Job? = null
    private var sentSong: HostSong? = null

    /**
     * What this phone's player is doing, sent to the guests while hosting. It is collected here and not by
     * a screen, so a locked phone keeps telling them about new songs.
     */
    fun followHost(songs: Flow<HostSong?>, position: () -> PlaybackInfo) {
        hostPosition = position
        hostFeed?.cancel()
        hostFeed = scope.launch { songs.collect { hostSong = it; sendHost() } }
    }

    private suspend fun sendHost() {
        if (mutableState.value.session?.role != PartyRole.HOST || mutableState.value.reconnecting) return
        val song = hostSong ?: return
        val sent = sentSong
        if (sent == null || !sent.sameTrack(song)) {
            val session = epoch
            val cover = coverOf(song.artwork)
            // The session or the song may have changed while the picture was being shrunk.
            if (session != epoch || hostSong?.sameTrack(song) != true) return
            publishTrack(TrackInfo(song.id, song.title, song.artist, song.durationMs, cover, song.lyrics, song.timing))
        } else if (sent.playing == song.playing) return
        sentSong = song
        hostPosition()?.let(::publishPlayback)
    }

    private val mutableVoiceAuto = MutableStateFlow(settings.voiceAutoPlay)
    /** Whether voice messages of others are read aloud as they arrive, on this phone. */
    val voiceAutoPlay: StateFlow<Boolean> = mutableVoiceAuto.asStateFlow()

    private val mutablePlayingVoice = MutableStateFlow<Int?>(null)
    /** The number of the voice message being heard. */
    val playingVoice: StateFlow<Int?> = mutablePlayingVoice.asStateFlow()

    private val mutableRecording = MutableStateFlow(false)
    val recording: StateFlow<Boolean> = mutableRecording.asStateFlow()

    /** Voice messages waiting their turn: they are never heard on top of each other. */
    private val waiting = ArrayDeque<PartyChatLine>()

    fun setVoiceAutoPlay(on: Boolean) {
        settings.voiceAutoPlay = on
        mutableVoiceAuto.value = on
        if (!on) waiting.clear()
    }

    /** A tap on a voice message: hear it now, or stop it when it is the one playing. */
    fun toggleVoice(line: PartyChatLine) {
        if (mutableRecording.value) return
        val stop = mutablePlayingVoice.value == line.number
        waiting.clear()
        voice.stopPlaying()
        mutablePlayingVoice.value = null
        if (stop) duck() else hear(line)
    }

    fun startVoice() {
        if (mutableRecording.value || mutableState.value.session?.voice != true || mutableState.value.reconnecting) return
        voice.stopPlaying()
        mutablePlayingVoice.value = null
        mutableRecording.value = voice.startRecording { finishVoice(send = true) }
        duck()
    }

    fun finishVoice(send: Boolean) {
        if (!mutableRecording.value) return
        mutableRecording.value = false
        if (send) voice.stopRecording()?.let { (sound, length) -> transport?.sendVoice(sound, length) }
        else voice.cancelRecording()
        hearNext()
    }

    private fun hear(line: PartyChatLine) {
        val sound = line.voice ?: return
        val session = epoch
        mutablePlayingVoice.value = line.number
        duck()
        voice.play(sound) {
            if (session == epoch) {
                mutablePlayingVoice.value = null
                hearNext()
            }
        }
    }

    private fun hearNext() {
        if (mutablePlayingVoice.value != null || mutableRecording.value) return
        val next = waiting.removeFirstOrNull()
        if (next != null) hear(next) else duck()
    }

    private fun duck() = audio.setDucked(mutableRecording.value || mutablePlayingVoice.value != null)

    /** Bumped each time a session ends, so a delayed update from the old session is never applied to a new one. */
    private var epoch = 0

    private var transport: PartyTransport? = null
    private var eventsJob: Job? = null

    /** Saves what the user pasted; an empty field forgets the address. False when it cannot be an address. */
    fun saveRelayUrl(input: String): Boolean {
        if (input.isBlank()) {
            settings.relayUrl = null
            mutableRelayUrl.value = settings.relayUrl
            return true
        }
        val url = RelayUrl.normalize(input)
        if (url == null) {
            mutableState.update { it.copy(message = PartyMessage.INVALID_SERVER) }
            return false
        }
        settings.relayUrl = url
        mutableRelayUrl.value = url
        mutableState.update { it.copy(message = null) }
        return true
    }

    private val mutablePreview = MutableStateFlow<PartyPreview?>(null)
    val preview: StateFlow<PartyPreview?> = mutablePreview.asStateFlow()
    private var previewJob: Job? = null

    /** Looks at the session behind a complete code, without joining it. */
    fun peek(rawCode: String) {
        previewJob?.cancel()
        mutablePreview.value = null
        val code = PartyRules.normalizeCode(rawCode)
        if (!PartyRules.isValidCode(code)) return
        previewJob = scope.launch {
            val link = transportFor(mutableRelayUrl.value)
            try { mutablePreview.value = link.peek(code) } finally { link.close() }
        }
    }

    fun create(name: String, password: String) {
        scope.launch { createNow(name, password) }
    }

    fun join(rawCode: String, name: String, password: String) {
        scope.launch { joinNow(rawCode, name, password) }
    }

    /** Host only: a new song. Ignored for anyone else. */
    fun publishTrack(info: TrackInfo) {
        if (mutableState.value.session?.role == PartyRole.HOST) transport?.publishTrack(info)
    }

    fun publishPlayback(info: PlaybackInfo) {
        if (mutableState.value.session?.role == PartyRole.HOST) transport?.publishPlayback(info)
    }

    /** Sends a written message to everyone in the session. False when there is nothing to send. */
    fun sendChat(text: String): Boolean {
        val cleaned = PartyRules.cleanChat(text)
        if (cleaned.isEmpty() || mutableState.value.session == null || mutableState.value.reconnecting) return false
        transport?.sendChat(cleaned)
        return true
    }

    internal suspend fun createNow(name: String, password: String = "") {
        if (busy()) return
        val cleaned = PartyRules.cleanName(name)
        settings.displayName = name.trim()
        mutableState.value = PartyState(joining = true)
        val link = transportFor(mutableRelayUrl.value).also { transport = it }
        link.create(cleaned, PartyRules.cleanPassword(password))
            .onSuccess { enter(link, it, PartyRole.HOST) }
            .onFailure { failed(link, it) }
    }

    internal suspend fun joinNow(rawCode: String, name: String, password: String = "") {
        if (busy()) return
        val code = PartyRules.normalizeCode(rawCode)
        if (!PartyRules.isValidCode(code)) {
            mutableState.value = PartyState(message = PartyMessage.INVALID_CODE)
            return
        }
        val cleaned = PartyRules.cleanName(name)
        settings.displayName = name.trim()
        mutableState.value = PartyState(joining = true)
        val link = transportFor(mutableRelayUrl.value).also { transport = it }
        link.join(code, cleaned, PartyRules.cleanPassword(password))
            .onSuccess { enter(link, it, PartyRole.GUEST) }
            .onFailure { failed(link, it) }
    }

    fun leave() = closeSession(null)

    fun dismissMessage() = mutableState.update { it.copy(message = null) }

    override fun onCleared() = closeSession(null)

    private fun busy() = mutableState.value.session != null || mutableState.value.joining

    private fun enter(link: PartyTransport, entry: PartyEntry, role: PartyRole) {
        mutableState.value = PartyState(session = PartySession(entry.code, role, entry.members, entry.selfId, entry.voice), live = role == PartyRole.GUEST || entry.members.size >= 2)
        mutableGuestNow.value = GuestNow()
        mutableChat.value = emptyList()
        eventsJob = scope.launch { link.events.collect { onEvent(it) } }
        songsHeard.clear()
        joinedAtMs = nowMs()
        keepAlive.start(role == PartyRole.HOST, ::leave)
        if (role == PartyRole.HOST) {
            audio.setBitrate(mutableBitrate.value)
            audio.startSending(link::sendAudio)
            sentSong = null
            scope.launch { sendHost() }
            // Guests extrapolate the position between messages; a regular update corrects any drift or seek.
            heartbeat = scope.launch {
                while (true) {
                    delay(3_000)
                    if (!mutableState.value.reconnecting) hostPosition()?.let(::publishPlayback)
                }
            }
        } else {
            link.setAudioListener(audio::play)
            audio.startPlaying(link::toLocalTime)
        }
    }

    private fun failed(link: PartyTransport, error: Throwable) {
        link.close()
        transport = null
        mutableState.value = PartyState(
            message = when (error) {
                is PartyFullException -> PartyMessage.SESSION_FULL
                is PartyNotFoundException -> PartyMessage.NOT_FOUND
                is PartyWrongPasswordException -> PartyMessage.WRONG_PASSWORD
                is PartyInvalidCodeException -> PartyMessage.INVALID_CODE
                else -> PartyMessage.UNREACHABLE
            },
        )
    }

    private fun onEvent(event: PartyEvent) {
        when (event) {
            is PartyEvent.MembersChanged -> mutableState.update { current ->
                val session = current.session
                // The player opens when the first guest arrives and stays open if everyone leaves again.
                if (session == null) current else current.copy(session = session.copy(members = event.members), live = current.live || event.members.size >= 2)
            }
            is PartyEvent.TrackChanged -> whenHeard(event.serverTimeMs) { anchor ->
                songsHeard += event.info.id
                mutableGuestNow.value = GuestNow(track = event.info, positionMs = 0, anchorLocalMs = anchor, durationMs = event.info.durationMs)
            }
            is PartyEvent.PlaybackChanged -> whenHeard(event.serverTimeMs) { anchor ->
                mutableGuestNow.update {
                    it.copy(playing = event.info.playing, positionMs = event.info.positionMs, anchorLocalMs = anchor,
                        durationMs = if (event.info.durationMs > 0) event.info.durationMs else it.durationMs)
                }
            }
            is PartyEvent.ChatReceived -> {
                val line = event.line
                // A line the relay replays to a late joiner must not appear twice.
                if (mutableChat.value.any { it.number == line.number }) return
                mutableChat.update { (it + line).takeLast(PARTY_CHAT_KEPT) }
                val mine = line.fromId == mutableState.value.session?.selfId
                if (line.voice != null && !line.old && !mine && mutableVoiceAuto.value) {
                    waiting.addLast(line)
                    hearNext()
                }
            }
            is PartyEvent.Entente -> Unit
            PartyEvent.Reconnecting -> {
                finishVoice(send = false)
                mutableState.update { it.copy(reconnecting = true) }
            }
            is PartyEvent.Reconnected -> resume(event.members)
            is PartyEvent.HostAway -> hostAway(event.away)
            is PartyEvent.Reaction -> showReaction(event.emoji, event.name)
            PartyEvent.Ended -> closeSession(PartyMessage.ENDED)
            PartyEvent.Lost -> closeSession(PartyMessage.CONNECTION_LOST)
        }
    }

    private fun resume(members: List<PartyMember>) {
        val session = mutableState.value.session ?: return
        mutableState.update { it.copy(session = session.copy(members = members), reconnecting = false, live = it.live || members.size >= 2) }
        if (session.role == PartyRole.HOST) {
            // The song may have changed during the cut.
            sentSong = null
            scope.launch { sendHost() }
        } else restartGuestSound()
    }

    private fun hostAway(away: Boolean) {
        if (mutableState.value.session?.role != PartyRole.GUEST || mutableState.value.hostAway == away) return
        mutableState.update { it.copy(hostAway = away) }
        // The picture stops where it is until the host says otherwise.
        if (away) mutableGuestNow.update { it.copy(playing = false, positionMs = it.positionAt(nowMs()), anchorLocalMs = nowMs()) }
        // The host is back: a fresh player, or the sound would stay behind by the length of the cut.
        else restartGuestSound()
    }

    private fun restartGuestSound() {
        val link = transport ?: return
        audio.startPlaying(link::toLocalTime)
        audio.setMuted(mutableGuestPaused.value)
        duck()
    }

    /**
     * Applies a change of the host's player at the moment its sound reaches this phone: [PARTY_DELAY_MS]
     * after the relay heard it. Before the relay's clock is known, or for an old change, it applies at once.
     */
    private fun whenHeard(serverTimeMs: Long, apply: (anchorLocalMs: Long) -> Unit) {
        val anchor = transport?.toLocalTime(serverTimeMs)?.plus(PARTY_DELAY_MS) ?: nowMs()
        val wait = anchor - nowMs()
        if (wait <= 0) {
            apply(anchor)
            return
        }
        val session = epoch
        scope.launch {
            delay(wait)
            if (session == epoch) apply(anchor)
        }
    }

    private fun closeSession(message: PartyMessage?) {
        epoch++
        heartbeat?.cancel()
        heartbeat = null
        sentSong = null
        val summary = if (message == PartyMessage.ENDED && songsHeard.isNotEmpty()) PartySummary(songsHeard.size, nowMs() - joinedAtMs) else null
        mutableReactions.value = emptyList()
        keepAlive.stop()
        mutableGuestNow.value = GuestNow()
        mutableChat.value = emptyList()
        waiting.clear()
        voice.cancelRecording()
        voice.stopPlaying()
        mutableRecording.value = false
        mutablePlayingVoice.value = null
        audio.setDucked(false)
        audio.stop()
        mutableGuestPaused.value = false
        eventsJob?.cancel()
        eventsJob = null
        transport?.close()
        transport = null
        mutableState.value = PartyState(message = message, summary = summary)
    }
}

class PartyViewModelFactory(private val application: Application) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = PartyViewModel(
        StoredPartySettings(application),
        { url -> if (url == null) NoNetworkPartyTransport() else RelayPartyTransport(url) },
        AndroidPartyAudio(),
        voice = AndroidPartyVoice(application),
        keepAlive = AndroidPartyKeepAlive(application),
        coverOf = { uri -> withContext(Dispatchers.IO) { CoverEncoder.encode(application, uri) } },
    ) as T
}
