package com.gagmusic.app.data

/**
 * Atlas Nova: the library cut into territories, with what is still to be explored.
 * Pure rules only; storage is in [AtlasStore], drawing in AtlasScreen.
 */
const val ATLAS_MIN_TITLES = 6
const val ATLAS_MIN_ALBUM = 2

enum class AtlasKind(val label: String, val minimum: Int) {
    ARTIST("Artistes", ATLAS_MIN_TITLES), ALBUM("Albums", ATLAS_MIN_ALBUM), GENRE("Genres", ATLAS_MIN_TITLES)
}

data class Territory(
    val id: String,
    val name: String,
    val artwork: String?,
    /** Unexplored first, then by listens: the more a title was heard, the lower it sits. */
    val tracks: List<Track>,
    val explored: Int,
) {
    val conquered: Boolean get() = explored == tracks.size
}

/** A title is explored when half of it was heard, or when it was in the history before Atlas. */
fun atlasExplored(events: List<ListenEvent>, half: Set<String>, since: Long): Set<String> =
    events.filter { it.at < since }.mapTo(HashSet(half)) { it.trackId }

fun atlasOrder(tracks: List<Track>, explored: Set<String>, plays: Map<String, Int>): List<Track> =
    tracks.sortedWith(
        compareBy<Track> { it.id in explored }.thenBy { plays[it.id] ?: 0 }
            .thenBy { it.album.normalized() }.thenBy { it.discNumber }.thenBy { it.number }.thenBy { it.title.normalized() },
    )

/**
 * Territories of one kind, least explored first, conquered last.
 * [groups] is (id, name, tracks) as the catalogue already reads them.
 */
fun atlasTerritories(
    kind: AtlasKind,
    groups: List<Triple<String, String, List<Track>>>,
    explored: Set<String>,
    plays: Map<String, Int>,
): List<Territory> = groups.mapNotNull { (id, name, raw) ->
    val tracks = raw.distinctBy { it.id }
    if (tracks.size < kind.minimum) null
    else Territory(id, name, tracks.first().artwork, atlasOrder(tracks, explored, plays), tracks.count { it.id in explored })
}.sortedWith(
    compareBy<Territory> { it.conquered }.thenBy { it.explored.toDouble() / it.tracks.size }.thenBy { it.name.normalized() },
)

/** What the card of the playlists screen holds: every title of an artist or album territory. */
fun atlasTracks(tracks: List<Track>, choices: CatalogChoices): List<Track> {
    val index = CatalogIndex.of(tracks, choices)
    return (index.artists.filter { it.tracks.size >= ATLAS_MIN_TITLES }.flatMap { it.tracks } +
        index.albums.filter { it.tracks.size >= ATLAS_MIN_ALBUM }.flatMap { it.tracks }).distinctBy { it.id }
}
