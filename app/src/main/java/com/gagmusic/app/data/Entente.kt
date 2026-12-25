package com.gagmusic.app.data

/**
 * Terrain d'Entente: the common playlist of two to five people.
 *
 * Only titles, artists and listen counts travel between participants, never a file.
 * Everything here is pure, so the session, the relay and the screen can be built on it.
 */

const val ENTENTE_MIN_PEOPLE = 2
const val ENTENTE_MAX_PEOPLE = 5
const val ENTENTE_PER_PERSON = 12
const val ENTENTE_PER_QUARTER = ENTENTE_PER_PERSON / 4
const val ENTENTE_PER_ARTIST = 2

/** One title as a participant declares it; [plays] counts the last 30 days. */
data class EntenteTitle(val title: String, val artist: String, val plays: Int)

data class EntenteShare(val person: String, val titles: List<EntenteTitle>)

enum class EntentePart { FAVORIS_COMMUNS, SIGNATURE, DECOUVERTE, TERRAIN_COMMUN }

/** [owners] can all broadcast it; [owner] is the one whose turn it is. */
data class EntenteEntry(
    val key: String,
    val title: String,
    val artist: String,
    val owners: List<String>,
    val owner: String,
    val part: EntentePart,
)

private val NOISE = Regex("(?i)\\.(mp3|m4a|flac|ogg|wav|opus)$|[(\\[]\\s*(official|clip)[^)\\]]*[)\\]]|\\b(feat|ft)\\b\\.?[^()\\[\\]-]*")

private fun clean(text: String) =
    text.replace(NOISE, " ").normalized().lowercase().filter { it.isLetterOrDigit() }

/** Same artist and same title, however the file spells it. Live and remix stay apart. */
fun ententeKey(title: String, artist: String): String = clean(artist) + "|" + clean(title)

private class Known(val key: String, val title: String, val artist: String) {
    val plays = linkedMapOf<String, Int>()
    val total get() = plays.values.sum()
}

private fun gather(shares: List<EntenteShare>): List<Known> {
    val known = linkedMapOf<String, Known>()
    for (share in shares) {
        for (item in share.titles) {
            val key = ententeKey(item.title, item.artist)
            val entry = known.getOrPut(key) { Known(key, item.title, item.artist) }
            entry.plays[share.person] = maxOf(entry.plays[share.person] ?: 0, item.plays)
        }
    }
    return known.values.toList()
}

private class Builder(val people: List<String>) {
    val entries = mutableListOf<EntenteEntry>()
    private val used = mutableSetOf<String>()
    private val perArtist = mutableMapOf<String, Int>()
    private val given = people.associateWith { 0 }.toMutableMap()

    fun fits(item: Known, person: String) =
        item.key !in used && (given[person] ?: 0) < ENTENTE_PER_PERSON &&
            (perArtist[person + "|" + clean(item.artist)] ?: 0) < ENTENTE_PER_ARTIST

    fun add(item: Known, person: String, part: EntentePart) {
        used.add(item.key)
        val artist = person + "|" + clean(item.artist)
        perArtist[artist] = (perArtist[artist] ?: 0) + 1
        given[person] = (given[person] ?: 0) + 1
        entries.add(EntenteEntry(item.key, item.title, item.artist, item.plays.keys.toList(), person, part))
    }

    /** A title several people own goes to whoever has broadcast the least so far. */
    fun common(pool: List<Known>, wanted: Int, part: EntentePart) {
        var count = 0
        for (item in pool) {
            if (count >= wanted) return
            val person = item.plays.keys.filter { it in given && fits(item, it) }
                .minByOrNull { given.getValue(it) } ?: continue
            add(item, person, part)
            count++
        }
    }

    /** One title per person in turn, up to [wanted] each. */
    fun turns(pools: Map<String, List<Known>>, wanted: Int, part: EntentePart) {
        repeat(wanted) {
            for (person in people) {
                pools[person].orEmpty().firstOrNull { fits(it, person) }?.let { add(it, person, part) }
            }
        }
    }

    fun count(person: String) = given[person] ?: 0
}

private fun signatures(known: List<Known>, person: String) =
    known.filter { (it.plays[person] ?: 0) > 0 }
        .sortedWith(compareByDescending<Known> { it.plays[person] ?: 0 }.thenBy { it.key })

/** What only [person] owns, first by artists the others know too. */
private fun discoveries(known: List<Known>, person: String): List<Known> {
    val shared = known.filter { item -> item.plays.keys.any { it != person } }.map { clean(it.artist) }.toSet()
    return known.filter { it.plays.keys.size == 1 && person in it.plays }
        .sortedWith(
            compareByDescending<Known> { clean(it.artist) in shared }
                .thenByDescending { it.plays[person] ?: 0 }
                .thenBy { it.key },
        )
}

/** The list of a new session. Empty with fewer than two people. */
fun composeEntente(shares: List<EntenteShare>): List<EntenteEntry> {
    val present = shares.distinctBy { it.person }.take(ENTENTE_MAX_PEOPLE)
    if (present.size < ENTENTE_MIN_PEOPLE) return emptyList()
    val people = present.map { it.person }
    val known = gather(present)
    val builder = Builder(people)
    val common = known.filter { it.plays.size >= 2 }
    val quarter = ENTENTE_PER_QUARTER * people.size

    builder.common(
        common.filter { it.total > 0 }.sortedWith(compareByDescending<Known> { it.total }.thenBy { it.key }),
        quarter, EntentePart.FAVORIS_COMMUNS,
    )
    builder.common(common.sortedWith(compareBy<Known> { it.total }.thenBy { it.key }), quarter, EntentePart.TERRAIN_COMMUN)
    builder.turns(people.associateWith { signatures(known, it) }, ENTENTE_PER_QUARTER, EntentePart.SIGNATURE)
    builder.turns(people.associateWith { discoveries(known, it) }, ENTENTE_PER_QUARTER, EntentePart.DECOUVERTE)

    // Missing common titles are replaced, half signatures and half discoveries.
    val spare = people.associateWith { signatures(known, it) }
    val fresh = people.associateWith { discoveries(known, it) }
    var before = -1
    while (builder.entries.size != before) {
        before = builder.entries.size
        builder.turns(spare, 1, EntentePart.SIGNATURE)
        builder.turns(fresh, 1, EntentePart.DECOUVERTE)
    }

    // Favourites first, then signatures, discoveries and the common ground, owners alternating.
    return listOf(
        EntentePart.FAVORIS_COMMUNS, EntentePart.SIGNATURE, EntentePart.DECOUVERTE, EntentePart.TERRAIN_COMMUN,
    ).flatMap { part -> alternate(builder.entries.filter { it.part == part }) }
}

private fun alternate(entries: List<EntenteEntry>): List<EntenteEntry> {
    val queues = entries.groupBy { it.owner }.values.map { ArrayDeque(it) }
    val out = mutableListOf<EntenteEntry>()
    while (queues.any { it.isNotEmpty() }) {
        queues.forEach { queue -> queue.removeFirstOrNull()?.let(out::add) }
    }
    return out
}

/**
 * Someone joins: nothing is recomputed. Their titles are slipped in after the current one,
 * and they become an owner of the titles they also have.
 */
fun joinEntente(list: List<EntenteEntry>, current: Int, newcomer: EntenteShare): List<EntenteEntry> {
    val known = gather(listOf(newcomer))
    val theirs = known.map { it.key }.toSet()
    val updated = list.map {
        if (it.key in theirs && newcomer.person !in it.owners) it.copy(owners = it.owners + newcomer.person) else it
    }
    val present = list.map { it.key }.toSet()
    val builder = Builder(listOf(newcomer.person))
    val free = known.filter { it.key !in present }
    val pool = signatures(free, newcomer.person) + discoveries(free, newcomer.person)
    for (item in pool) {
        if (builder.count(newcomer.person) >= ENTENTE_PER_PERSON) break
        if (builder.fits(item, newcomer.person)) builder.add(item, newcomer.person, EntentePart.DECOUVERTE)
    }
    val cut = (current + 1).coerceIn(0, updated.size)
    val rest = updated.drop(cut)
    val added = builder.entries
    val mixed = mutableListOf<EntenteEntry>()
    for (i in 0 until maxOf(rest.size, added.size)) {
        added.getOrNull(i)?.let(mixed::add)
        rest.getOrNull(i)?.let(mixed::add)
    }
    return updated.take(cut) + mixed
}

/** What can still play: a title needs one of its owners in the room. */
fun ententeQueue(list: List<EntenteEntry>, present: Set<String>): List<EntenteEntry> =
    list.mapNotNull { entry ->
        val here = entry.owners.filter { it in present }
        when {
            here.isEmpty() -> null
            entry.owner in here -> entry
            else -> entry.copy(owner = here.first())
        }
    }

/** A skip needs more than half of the people present. */
fun skipPasses(votes: Set<String>, present: Set<String>): Boolean =
    votes.count { it in present } * 2 > present.size

/** The relay cuts a track id at this length. */
fun ententeId(key: String): String = key.take(200)

/** The next title that can play after [afterId] (from the start when null). */
fun nextEntente(list: List<EntenteEntry>, afterId: String?, present: Set<String>): EntenteEntry? {
    val done = if (afterId == null) -1 else list.indexOfFirst { ententeId(it.key) == afterId }
    return ententeQueue(list.drop(done + 1), present).firstOrNull()
}
