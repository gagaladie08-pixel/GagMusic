package com.gagmusic.app.data

import android.content.Context

/** What the Listening Party remembers between launches: the relay's address and the person's name. */
interface PartySettings {
    var relayUrl: String?
    var displayName: String
}

class MemoryPartySettings(override var relayUrl: String? = null, override var displayName: String = "") : PartySettings

class StoredPartySettings(context: Context) : PartySettings {
    private val prefs = context.getSharedPreferences("gag_party", Context.MODE_PRIVATE)

    override var relayUrl: String?
        get() = prefs.getString("relay_url", null)
        set(value) { prefs.edit().apply { if (value == null) remove("relay_url") else putString("relay_url", value) }.apply() }

    override var displayName: String
        get() = prefs.getString("name", "") ?: ""
        set(value) { prefs.edit().putString("name", value).apply() }
}
