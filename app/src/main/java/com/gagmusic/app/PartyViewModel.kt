package com.gagmusic.app

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gagmusic.app.data.NoNetworkPartyTransport
import com.gagmusic.app.data.NoPartyAudio
import com.gagmusic.app.data.PartyAudio
import com.gagmusic.app.data.PartyEntry
import com.gagmusic.app.data.PartyEvent
import com.gagmusic.app.data.PartyFullException
import com.gagmusic.app.data.PartyInvalidCodeException
import com.gagmusic.app.data.PartyMessage
import com.gagmusic.app.data.PartyNotFoundException
import com.gagmusic.app.data.PartyRole
import com.gagmusic.app.data.PartyRules
import com.gagmusic.app.data.PartySession
import com.gagmusic.app.data.PartySettings
import com.gagmusic.app.data.PartyState
import com.gagmusic.app.data.PartyTransport
import com.gagmusic.app.data.RelayPartyTransport
import com.gagmusic.app.data.RelayUrl
import com.gagmusic.app.data.StoredPartySettings
import com.gagmusic.app.playback.AndroidPartyAudio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State of the Listening Party tab. It lives apart from [MainViewModel] so the library code stays untouched.
 *
 * [transportFor] builds the link for one session from the saved relay address (null when none is set).
 * [injectedScope] is only for tests; the app uses the view model's own scope.
 */
class PartyViewModel(
    private val settings: PartySettings,
    private val transportFor: (relayUrl: String?) -> PartyTransport,
    private val audio: PartyAudio = NoPartyAudio,
    private val injectedScope: CoroutineScope? = null,
) : ViewModel() {
    private val scope: CoroutineScope by lazy { injectedScope ?: viewModelScope }
    private val mutableState = MutableStateFlow(PartyState())
    val state: StateFlow<PartyState> = mutableState.asStateFlow()

    private val mutableRelayUrl = MutableStateFlow(settings.relayUrl)
    /** The saved relay address, or null while none is set. */
    val relayUrl: StateFlow<String?> = mutableRelayUrl.asStateFlow()

    val savedName: String get() = settings.displayName

    private var transport: PartyTransport? = null
    private var eventsJob: Job? = null

    /** Saves what the user pasted; an empty field forgets the address. False when it cannot be an address. */
    fun saveRelayUrl(input: String): Boolean {
        if (input.isBlank()) {
            settings.relayUrl = null
            mutableRelayUrl.value = null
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

    fun create(name: String) {
        scope.launch { createNow(name) }
    }

    fun join(rawCode: String, name: String) {
        scope.launch { joinNow(rawCode, name) }
    }

    internal suspend fun createNow(name: String) {
        if (busy()) return
        val cleaned = PartyRules.cleanName(name)
        settings.displayName = name.trim()
        mutableState.value = PartyState(joining = true)
        val link = transportFor(mutableRelayUrl.value).also { transport = it }
        link.create(cleaned)
            .onSuccess { enter(link, it, PartyRole.HOST) }
            .onFailure { failed(link, it) }
    }

    internal suspend fun joinNow(rawCode: String, name: String) {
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
        link.join(code, cleaned)
            .onSuccess { enter(link, it, PartyRole.GUEST) }
            .onFailure { failed(link, it) }
    }

    fun leave() = closeSession(null)

    fun dismissMessage() = mutableState.update { it.copy(message = null) }

    override fun onCleared() = closeSession(null)

    private fun busy() = mutableState.value.session != null || mutableState.value.joining

    private fun enter(link: PartyTransport, entry: PartyEntry, role: PartyRole) {
        mutableState.value = PartyState(session = PartySession(entry.code, role, entry.members))
        eventsJob = scope.launch { link.events.collect { onEvent(it) } }
        if (role == PartyRole.HOST) {
            audio.startSending(link::sendAudio)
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
                is PartyInvalidCodeException -> PartyMessage.INVALID_CODE
                else -> PartyMessage.UNREACHABLE
            },
        )
    }

    private fun onEvent(event: PartyEvent) {
        when (event) {
            is PartyEvent.MembersChanged -> mutableState.update { current ->
                val session = current.session
                if (session == null) current else current.copy(session = session.copy(members = event.members))
            }
            PartyEvent.Ended -> closeSession(PartyMessage.ENDED)
            PartyEvent.Lost -> closeSession(PartyMessage.CONNECTION_LOST)
        }
    }

    private fun closeSession(message: PartyMessage?) {
        audio.stop()
        eventsJob?.cancel()
        eventsJob = null
        transport?.close()
        transport = null
        mutableState.value = PartyState(message = message)
    }
}

class PartyViewModelFactory(private val application: Application) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = PartyViewModel(
        StoredPartySettings(application),
        { url -> if (url == null) NoNetworkPartyTransport() else RelayPartyTransport(url) },
        AndroidPartyAudio(),
    ) as T
}
