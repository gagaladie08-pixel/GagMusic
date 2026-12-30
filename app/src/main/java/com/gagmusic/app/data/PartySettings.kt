package com.gagmusic.app.data

import android.content.Context

/** What the Listening Party remembers between launches: the relay's address and the person's name. */
interface PartySettings {
    var relayUrl: String?
    var displayName: String
    var voiceAutoPlay: Boolean
    var bitrate: Int
}

class MemoryPartySettings(override var relayUrl: String? = null, override var displayName: String = "",
    override var voiceAutoPlay: Boolean = true, override var bitrate: Int = PARTY_DEFAULT_BITRATE) : PartySettings

/** The GagMusic relay, used until another address is typed. */
const val DEFAULT_RELAY_URL = "wss://gagmusic-relay.onrender.com"

class StoredPartySettings(context: Context) : PartySettings {
    private val prefs = context.getSharedPreferences("gag_party", Context.MODE_PRIVATE)

    override var relayUrl: String?
        get() = prefs.getString("relay_url", null) ?: DEFAULT_RELAY_URL
        set(value) { prefs.edit().apply { if (value == null) remove("relay_url") else putString("relay_url", value) }.apply() }

    override var displayName: String
        get() = prefs.getString("name", "") ?: ""
        set(value) { prefs.edit().putString("name", value).apply() }

    override var voiceAutoPlay: Boolean
        get() = prefs.getBoolean("voice_auto", true)
        set(value) { prefs.edit().putBoolean("voice_auto", value).apply() }

    override var bitrate: Int
        get() = prefs.getInt("bitrate", PARTY_DEFAULT_BITRATE).takeIf { it in PARTY_BITRATES } ?: PARTY_DEFAULT_BITRATE
        set(value) { prefs.edit().putInt("bitrate", value).apply() }
}
