package com.gagmusic.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gagmusic.app.data.NoNetworkPartyTransport
import com.gagmusic.app.data.PartyFullException
import com.gagmusic.app.data.PartyMessage
import com.gagmusic.app.data.PartyRole
import com.gagmusic.app.data.PartyRules
import com.gagmusic.app.data.PartySession
import com.gagmusic.app.data.PartyState
import com.gagmusic.app.data.PartyTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/** State of the Listening Party tab. It lives apart from [MainViewModel] so the library code stays untouched. */
class PartyViewModel(private val transport: PartyTransport) : ViewModel() {
    constructor() : this(NoNetworkPartyTransport())

    private val mutableState = MutableStateFlow(PartyState())
    val state: StateFlow<PartyState> = mutableState.asStateFlow()

    /** Whether phones can really reach each other. False until a real transport exists. */
    val isNetworkReady: Boolean get() = transport.isConnected

    fun create(name: String, random: Random = Random.Default) {
        if (mutableState.value.session != null) return
        mutableState.value = PartyState(session = PartyRules.hostSession(PartyRules.generateCode(random), name))
    }

    fun join(rawCode: String, name: String) {
        viewModelScope.launch { joinNow(rawCode, name) }
    }

    internal suspend fun joinNow(rawCode: String, name: String) {
        if (mutableState.value.session != null || mutableState.value.joining) return
        val code = PartyRules.normalizeCode(rawCode)
        if (!PartyRules.isValidCode(code)) {
            mutableState.value = PartyState(message = PartyMessage.INVALID_CODE)
            return
        }
        mutableState.value = PartyState(joining = true)
        transport.join(code, PartyRules.cleanName(name))
            .onSuccess { members -> mutableState.value = PartyState(session = PartySession(code, PartyRole.GUEST, members)) }
            .onFailure { error ->
                val message = if (error is PartyFullException) PartyMessage.SESSION_FULL else PartyMessage.UNREACHABLE
                mutableState.value = PartyState(message = message)
            }
    }

    fun leave() {
        transport.close()
        mutableState.value = PartyState()
    }

    fun dismissMessage() = mutableState.update { it.copy(message = null) }

    override fun onCleared() {
        transport.close()
    }
}
