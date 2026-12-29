package com.gagmusic.app

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gagmusic.app.data.*
import com.gagmusic.app.playback.AndroidPartyAudio
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray

/** What the session needs from the phone's own player and library. */
class EntentePlayer(
    val tracks: () -> List<Track>,
    val titles: () -> List<EntenteTitle>,
    val playback: () -> PlaybackUi,
    val play: (Track) -> Unit,
    val pause: () -> Unit,
    val resume: () -> Unit,
)

data class EntenteState(
    val code: String = "",
    val selfId: String = "",
    val members: List<PartyMember> = emptyList(),
    val joining: Boolean = false,
    val dj: String = "",
    val accepted: Set<String> = emptySet(),
    val list: List<EntenteEntry> = emptyList(),
    val currentId: String? = null,
    val votes: Int = 0,
    val needed: Int = 0,
    val voted: Boolean = false,
    val paused: Boolean = false,
    val finished: Boolean = false,
    val message: String? = null,
) {
    val active get() = code.isNotEmpty()
    val isDj get() = dj == selfId && selfId.isNotEmpty()
    val current get() = list.firstOrNull { ententeId(it.key) == currentId }
    fun name(id: String) = members.firstOrNull { it.id == id }?.name ?: "un absent"
}

class EntenteViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = StoredPartySettings(application)
    private val prefs = application.getSharedPreferences("gag_entente", Context.MODE_PRIVATE)
    private val audio = AndroidPartyAudio().apply { setBitrate(settings.bitrate) }

    private val mutableState = MutableStateFlow(EntenteState())
    val state = mutableState.asStateFlow()

    private val mutableLiked = MutableStateFlow(read("liked"))
    /** Titles to get later: names only, never a file. */
    val liked = mutableLiked.asStateFlow()
    private val mutableSaved = MutableStateFlow(read("saved"))
    /** The list of the last session, as "title — artist". */
    val saved = mutableSaved.asStateFlow()

    val savedName: String get() = settings.displayName

    var player: EntentePlayer? = null
    private var link: PartyTransport? = null
    private var events: Job? = null
    private var broadcast: Job? = null
    private var shares = mutableMapOf<String, List<EntenteTitle>>()
    private var skipped = false

    private fun read(key: String): List<String> = runCatching {
        val array = JSONArray(prefs.getString(key, "[]"))
        (0 until array.length()).map { array.getString(it) }
    }.getOrDefault(emptyList())

    private fun write(key: String, lines: List<String>) = prefs.edit().putString(key, JSONArray(lines).toString()).apply()

    fun like(entry: EntenteEntry) {
        val line = "${entry.title} — ${entry.artist}"
        if (line in mutableLiked.value) return
        mutableLiked.value = mutableLiked.value + line
        write("liked", mutableLiked.value)
    }

    /** Creates a session when [code] is null. The caller has already asked for consent. */
    fun enter(name: String, code: String?) {
        val current = mutableState.value
        if (current.active || current.joining) return
        val url = settings.relayUrl ?: return
        val cleanCode = code?.let { PartyRules.normalizeCode(it) }
        if (cleanCode != null && !PartyRules.isValidCode(cleanCode)) {
            mutableState.value = EntenteState(message = "Code invalide.")
            return
        }
        settings.displayName = name.trim()
        mutableState.value = EntenteState(joining = true)
        val transport = RelayPartyTransport(url, mode = "entente").also { link = it }
        viewModelScope.launch {
            val cleanName = PartyRules.cleanName(name)
            val result = if (cleanCode == null) transport.create(cleanName, "") else transport.join(cleanCode, cleanName, "")
            result.onSuccess { entry ->
                mutableState.value = EntenteState(code = entry.code, selfId = entry.selfId, members = entry.members)
                shares = mutableMapOf()
                events = viewModelScope.launch { transport.events.collect { onEvent(it) } }
                transport.setAudioListener(audio::play)
                audio.startPlaying(transport::toLocalTime)
                declare()
                transport.sendRaw(EntenteProtocol.accept())
            }.onFailure {
                transport.close()
                link = null
                mutableState.value = EntenteState(message = "Impossible de rejoindre : vérifiez le code et la connexion.")
            }
        }
    }

    /** Sends this phone's titles to the coordinator (kept here when this phone is the coordinator). */
    private fun declare() {
        val titles = player?.titles?.invoke() ?: return
        val state = mutableState.value
        val coordinator = state.members.firstOrNull { it.isHost }?.id
        if (coordinator == state.selfId) {
            shares[state.selfId] = titles
            compose()
        } else {
            link?.sendRaw(EntenteProtocol.share(titles))
        }
    }

    private fun isCoordinator(): Boolean {
        val state = mutableState.value
        return state.members.any { it.isHost && it.id == state.selfId }
    }

    /** The session starts as soon as two people have agreed. */
    private fun compose() {
        val state = mutableState.value
        if (!isCoordinator() || state.list.isNotEmpty() || shares.size < ENTENTE_MIN_PEOPLE) return
        val list = composeEntente(shares.map { EntenteShare(it.key, it.value) })
        if (list.isNotEmpty()) link?.sendRaw(EntenteProtocol.list(list))
    }

    private fun onEvent(event: PartyEvent) {
        when (event) {
            is PartyEvent.MembersChanged -> {
                val before = mutableState.value.members.firstOrNull { it.isHost }?.id
                mutableState.update { it.copy(members = event.members) }
                shares.keys.retainAll(event.members.map { it.id }.toSet())
                // A new coordinator has none of the titles yet.
                val after = event.members.firstOrNull { it.isHost }?.id
                if (before != after && mutableState.value.list.isEmpty()) declare()
            }
            is PartyEvent.TrackChanged -> {
                val id = event.info.id
                mutableState.update { it.copy(currentId = id, voted = false, votes = 0, finished = false) }
            }
            is PartyEvent.Entente -> onEntente(event.message)
            PartyEvent.Ended -> close("La session est terminée.")
            PartyEvent.Lost -> close("Connexion perdue.")
            is PartyEvent.PlaybackChanged, is PartyEvent.ChatReceived -> Unit
            // A Terrain d'Entente does not take its place back after a cut.
            PartyEvent.Reconnecting, is PartyEvent.Reconnected, is PartyEvent.HostAway, is PartyEvent.Reaction -> Unit
        }
    }

    private fun onEntente(message: EntenteMessage) {
        when (message) {
            is EntenteMessage.Dj -> djChanged(message.id)
            is EntenteMessage.Accepted -> mutableState.update { it.copy(accepted = message.ids) }
            is EntenteMessage.Share -> {
                if (!isCoordinator()) return
                val list = mutableState.value.list
                shares[message.from] = message.titles
                if (list.isEmpty()) {
                    compose()
                } else if (list.none { message.from in it.owners }) {
                    // Nothing is recomputed: the newcomer is slipped in after the current title.
                    val at = list.indexOfFirst { ententeId(it.key) == mutableState.value.currentId }
                    link?.sendRaw(EntenteProtocol.list(joinEntente(list, at, EntenteShare(message.from, message.titles))))
                }
            }
            is EntenteMessage.Songs -> {
                mutableState.update { it.copy(list = message.entries) }
                write("saved", message.entries.map { "${it.title} — ${it.artist}" })
                mutableSaved.value = read("saved")
                if (mutableState.value.isDj && broadcast?.isActive != true) startBroadcast()
            }
            is EntenteMessage.Votes -> mutableState.update { it.copy(votes = message.votes, needed = message.needed) }
            EntenteMessage.Skipped -> {
                skipped = true
                mutableState.update { it.copy(voted = false, votes = 0) }
            }
        }
    }

    private fun djChanged(id: String) {
        val wasDj = mutableState.value.isDj
        mutableState.update { it.copy(dj = id, paused = false) }
        val transport = link ?: return
        if (mutableState.value.isDj) {
            if (mutableState.value.list.isNotEmpty()) startBroadcast()
        } else {
            broadcast?.cancel()
            if (wasDj) player?.pause?.invoke()
            audio.startPlaying(transport::toLocalTime)
        }
    }

    /** This phone owns the current title: it plays it, sends the sound, then passes the turn. */
    private fun startBroadcast() {
        val transport = link ?: return
        val phone = player ?: return
        broadcast?.cancel()
        audio.startSending(transport::sendAudio)
        broadcast = viewModelScope.launch {
            skipped = false
            while (true) {
                val state = mutableState.value
                val entry = nextEntente(state.list, state.currentId, state.members.map { it.id }.toSet())
                if (entry == null) {
                    mutableState.update { it.copy(finished = true) }
                    break
                }
                if (entry.owner != state.selfId) {
                    transport.sendRaw(EntenteProtocol.handoff(entry.owner))
                    break
                }
                val id = ententeId(entry.key)
                mutableState.update { it.copy(currentId = id, voted = false, votes = 0) }
                val track = phone.tracks().firstOrNull { ententeId(ententeKey(it.title, it.artist)) == id } ?: continue
                transport.publishTrack(TrackInfo(id, entry.title, entry.artist, track.durationMs, null, "", ""))
                skipped = false
                playThrough(transport, phone, track)
                phone.pause()
                // The guests hear four seconds behind: let them finish before changing hands.
                if (!skipped) delay(PARTY_DELAY_MS)
                skipped = false
            }
        }
    }

    private suspend fun playThrough(transport: PartyTransport, phone: EntentePlayer, track: Track) {
        phone.play(track)
        delay(1_500)
        var last = 0L
        var ticks = 0
        var wasPlaying: Boolean? = null
        while (!skipped) {
            val now = phone.playback()
            if (track.durationMs > 0 && last >= track.durationMs - 2_500 &&
                (now.currentId != track.id || now.position < last - 5_000 || !now.playing)
            ) return
            if (now.currentId != track.id) {
                // Nobody changes the title during a session.
                phone.play(track)
                delay(1_000)
                continue
            }
            if (track.durationMs > 0 && now.position >= track.durationMs - 1_000) return
            last = now.position
            if (now.playing != wasPlaying || ticks++ % 6 == 0) {
                wasPlaying = now.playing
                mutableState.update { it.copy(paused = !now.playing) }
                transport.publishPlayback(PlaybackInfo(now.playing, now.position, track.durationMs))
            }
            delay(500)
        }
    }

    fun vote() {
        mutableState.update { it.copy(voted = true) }
        link?.sendRaw(EntenteProtocol.skip())
    }

    /** The broadcaster pauses the whole group; anyone else only stops their own sound. */
    fun togglePause() {
        val state = mutableState.value
        val phone = player ?: return
        val transport = link ?: return
        if (state.isDj) {
            if (phone.playback().playing) phone.pause()
            else phone.resume()
        } else if (state.paused) {
            // Back where the group is now, not where this phone stopped.
            audio.startPlaying(transport::toLocalTime)
            mutableState.update { it.copy(paused = false) }
        } else {
            audio.stop()
            mutableState.update { it.copy(paused = true) }
        }
    }

    fun leave() = close(null)

    private fun close(message: String?) {
        val wasDj = mutableState.value.isDj
        broadcast?.cancel()
        events?.cancel()
        audio.stop()
        link?.close()
        link = null
        shares = mutableMapOf()
        if (wasDj) player?.pause?.invoke()
        mutableState.value = EntenteState(message = message)
    }

    override fun onCleared() = close(null)
}
