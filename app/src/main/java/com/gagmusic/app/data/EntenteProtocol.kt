package com.gagmusic.app.data

import org.json.JSONArray
import org.json.JSONObject

/** What the relay says that only concerns a Terrain d'Entente. */
sealed interface EntenteMessage {
    data class Dj(val id: String) : EntenteMessage
    data class Accepted(val ids: Set<String>) : EntenteMessage
    data class Share(val from: String, val titles: List<EntenteTitle>) : EntenteMessage
    data class Songs(val entries: List<EntenteEntry>) : EntenteMessage
    data class Votes(val votes: Int, val needed: Int) : EntenteMessage
    object Skipped : EntenteMessage
}

object EntenteProtocol {
    fun share(titles: List<EntenteTitle>): String = JSONObject().put("t", "share").put(
        "titles", JSONArray(titles.map { JSONObject().put("title", it.title).put("artist", it.artist).put("plays", it.plays) }),
    ).toString()

    fun list(entries: List<EntenteEntry>): String = JSONObject().put("t", "list").put(
        "entries", JSONArray(entries.map {
            JSONObject().put("key", it.key).put("title", it.title).put("artist", it.artist)
                .put("owners", JSONArray(it.owners)).put("owner", it.owner).put("part", it.part.name)
        }),
    ).toString()

    fun accept(): String = JSONObject().put("t", "accept").toString()
    fun skip(): String = JSONObject().put("t", "skip").toString()
    fun handoff(to: String): String = JSONObject().put("t", "handoff").put("to", to).toString()

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    private fun JSONArray.strings() = (0 until length()).map { getString(it) }

    fun parse(json: JSONObject): EntenteMessage? = when (json.optString("t")) {
        "dj" -> EntenteMessage.Dj(json.getString("id"))
        "accepted" -> EntenteMessage.Accepted(json.getJSONArray("ids").strings().toSet())
        "share" -> EntenteMessage.Share(json.getString("from"), json.getJSONArray("titles").objects().map {
            EntenteTitle(it.optString("title"), it.optString("artist"), it.optInt("plays"))
        })
        "list" -> EntenteMessage.Songs(json.getJSONArray("entries").objects().map {
            EntenteEntry(
                it.getString("key"), it.optString("title"), it.optString("artist"), it.getJSONArray("owners").strings(),
                it.optString("owner"), EntentePart.values().firstOrNull { part -> part.name == it.optString("part") }
                    ?: EntentePart.DECOUVERTE,
            )
        })
        "skipVotes" -> EntenteMessage.Votes(json.optInt("votes"), json.optInt("needed"))
        "skipped" -> EntenteMessage.Skipped
        else -> null
    }
}
