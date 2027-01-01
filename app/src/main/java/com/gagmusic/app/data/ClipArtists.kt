package com.gagmusic.app.data

/** What the Artists tab of GagTube needs to know about one clip. */
data class ClipCredit(
    val id: Long,
    /** As written on the clip: several artists are separated by commas, the first one owns the clip. */
    val artists: String,
    val statsTitle: String,
)

/** An artist of the clips: their own ones, and those where another artist comes first. */
data class ClipArtist(val key: String, val name: String, val own: List<Long>, val guest: List<Long>) {
    val all: List<Long> get() = own + guest
}

/** The listen key of a clip, the same for two videos of one song: Stats cannot tell them apart. */
fun clipListenKey(title: String, artists: String): Pair<String, String> =
    ClipRules.normalize(title) to ClipRules.normalize(artists.substringBefore(','))

/** Every credited artist, with the clips in the order they were given. A clip without artist is left out. */
fun clipArtists(clips: List<ClipCredit>): List<ClipArtist> {
    val names = LinkedHashMap<String, String>()
    val own = HashMap<String, MutableList<Long>>()
    val guest = HashMap<String, MutableList<Long>>()
    clips.forEach { clip ->
        clip.artists.split(',').map(String::trim)
            // Names made of signs only would all normalize to nothing: they keep their own writing.
            .map { it to ClipRules.normalize(it).ifEmpty { it.lowercase() } }
            .filter { it.first.isNotEmpty() }
            .distinctBy { it.second }
            .forEachIndexed { position, (name, key) ->
                names.putIfAbsent(key, name)
                (if (position == 0) own else guest).getOrPut(key) { mutableListOf() }.add(clip.id)
            }
    }
    return names.map { (key, name) -> ClipArtist(key, name, own[key].orEmpty(), guest[key].orEmpty()) }
}

/** The viewer's history with one artist: views, rank among the clips' artists, first and last time. */
data class ClipStory(val views: Int, val rank: Int, val firstMs: Long, val lastMs: Long)

fun clipStory(
    artist: ClipArtist,
    all: List<ClipArtist>,
    keys: Map<Long, Pair<String, String>>,
    listens: Map<Pair<String, String>, List<Long>>,
): ClipStory? {
    val times = artist.all.mapNotNull(keys::get).distinct().flatMap { listens[it].orEmpty() }
    if (times.isEmpty()) return null
    return ClipStory(times.size, 1 + all.count { clipArtistViews(it, keys, listens) > times.size }, times.min(), times.max())
}

/** The artist's listens in [range] (all of them without one), one video of a song or several. */
fun clipArtistViews(
    artist: ClipArtist,
    keys: Map<Long, Pair<String, String>>,
    listens: Map<Pair<String, String>, List<Long>>,
    range: LongRange? = null,
): Int = artist.all.mapNotNull(keys::get).distinct().sumOf { key ->
    val times = listens[key].orEmpty()
    if (range == null) times.size else times.count { it in range }
}
