package com.gagmusic.app.data

import java.util.Locale

/** Original credits remain in Track.artist. These associations only affect GagMusic's index. */
data class ArtistCredit(val name: String, val mbid: String = "") {
    val id: String get() = if (validMusicId(mbid)) "mbid:${mbid.lowercase(Locale.ROOT)}" else name.artistNameKey()
}
fun validMusicId(value: String): Boolean = value.matches(Regex("[a-fA-F0-9]{8}(-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}"))
/**
 * The grouping key of a name, invisible characters already removed.
 *
 * This is where the duplication actually was: `normalized()` calls `trim()`, which stops at
 * U+0020, so `"\uFEFFBeyoncé"` and `"Beyoncé"` produced two different keys while displaying the
 * same text. Cleaning the *displayed* name was not enough — a card is a key, and the key had
 * to be clean too.
 */
fun String.artistNameKey(): String = withoutInvisible().normalized().replace(Regex("\\s+"), " ")

object ArtistCredits {
    private val featuring = Regex("(?i)\\s+(?:feat\\.?|ft\\.?|featuring)\\s+")
    /**
     * Names that contain a separator and must never be split: the separator is part of
     * the name. Extendable without touching the splitting logic.
     */
    private val protected = setOf(
        "ac/dc", "+/-", "earth, wind & fire", "tyler, the creator", "and/or",
        "simon & garfunkel", "hall & oates", "tears for fears", "the cure",
        "crosby, stills & nash", "crosby, stills, nash & young", "emerson, lake & palmer",
        "blood, sweat & tears", "t & sugah", "miles & miles", "kool & the gang",
        "manny, mike & lalo", "the mamas & the papas", "ikimono-gakari",
    )
    /** Separators Namida also uses by default: `&`, `,`, `;`, `//`, ` ft. `, ` x `. */
    private val andSeparator = Regex("\\s+&\\s+")
    private val xSeparator = Regex("\\s+[xX]\\s+")
    /** The same list the splitter uses, so the diagnostic never contradicts the catalog. */
    fun protectedNames(): Set<String> = protected
    /** Ceiling shared with the manual editor and the database: one credit never exceeds it. */
    const val MAX_CREDITS = 16
    /** Repeated separators that never occur inside a single artist name ("A // B", "A;;B"). */
    private val repeatedSeparator = Regex("\\s*(?:/\\s*/|;\\s*;|&\\s*&)\\s*")
    /**
     * Splits a credit into participants the way a human reads it.
     *
     * The separator itself is the signal, not a pre-existing artist list: `Beyoncé, J Balvin`
     * is two artists even on the very first scan, and dropping the "already known" condition
     * is what keeps them from producing two separate cards. The names in [protected] are the
     * exception, because their separator is part of the name (Earth, Wind & Fire).
     *
     * A single letter is only accepted as a participant when the library already knows it
     * ("A & B" with both indexed), otherwise "A, B" stays whole.
     *
     * Guest lists above eight names used to defeat every separator at once, because the
     * acceptance test capped the split at eight participants. The cap is now
     * [MAX_CREDITS], the same ceiling the catalog edit dialog and the database enforce.
     */
    fun parse(raw: String, knownNames: Set<String> = emptySet()): List<ArtistCredit> {
        val value = raw.trim().take(1000)
        if (value.isBlank()) return emptyList()
        if (value.artistNameKey() in protected) return listOf(ArtistCredit(value))
        val explicit = value.replace(featuring, ";").replace(repeatedSeparator, ";")
            .split(';', '\u0000').map { it.trim() }.filter { it.isNotBlank() }
        return explicit.flatMap { part -> candidates(part, knownNames).map { ArtistCredit(it) } }
            .distinctBy { it.id }.take(MAX_CREDITS)
    }

    /**
     * Every plausible reading of one credit, then the one that explains the most people.
     *
     * The old code tried the separators in a fixed order and stopped at the first that
     * worked, so "A, B & C" was cut on `&` first and produced the card "A, B" next to "C" —
     * an aggregation, the exact defect splitting is supposed to remove. Picking the reading
     * with the most participants fixes that case and leaves every single-artist string
     * alone, because the empty reading wins ties.
     */
    private fun candidates(part: String, knownNames: Set<String>): List<String> {
        if (part.artistNameKey() in protected) return listOf(part)
        fun pieces(parts: List<String>) = parts.map(String::trim).filter { it.isNotBlank() }
        fun accepted(parts: List<String>, knownMatch: Boolean = false): Boolean =
            parts.size in 2..MAX_CREDITS && parts.all { it.length > 1 || it.artistNameKey() in knownNames } &&
                (!knownMatch || parts.any { it.artistNameKey() in knownNames })
        val slash = pieces(part.split('/'))
        // "Rihanna/ Drake" is a list too; only a slash glued on both sides can belong to a name.
        val slashOk = accepted(slash) && (part.contains("/ ") || slash.any { it.artistNameKey() in knownNames })
        val x = pieces(part.split(xSeparator))
        // ` x ` is only a join when one side is already a known artist, otherwise
        // "Malcolm X" and "X Ambassadors" would be cut in half.
        val readings = listOfNotNull(
            slash.takeIf { slashOk },
            pieces(part.split(andSeparator)).takeIf { accepted(it) },
            pieces(part.split(',')).takeIf { accepted(it) },
            x.takeIf { accepted(it, knownMatch = true) },
        )
        val best = readings.maxByOrNull { it.size } ?: return listOf(part)
        if (best.size <= 1) return listOf(part)
        // "Calvin Harris, Dua Lipa & Young Thug" is cut on the comma first, which leaves
        // "Dua Lipa & Young Thug" in one piece: a split that stops halfway is the very
        // aggregation being removed, so each piece is read again until nothing splits.
        return best.flatMap { piece -> if (piece == part) listOf(piece) else candidates(piece, knownNames) }
    }
    fun mayBeMultiple(raw: String): Boolean = raw.artistNameKey() !in protected &&
        (featuring.containsMatchIn(raw) || raw.any { it == ';' || it == '\u0000' || it == '/' || it == ',' } ||
            andSeparator.containsMatchIn(raw))
    /**
     * Credits of one track, whether they come from the file tags or from its single artist
     * string.
     *
     * A tag usually stores every participant in **one** `ARTISTS`/`ARTIST` value
     * ("Rihanna, Drake"), and using that value verbatim was exactly why duplicate cards
     * such as "Rihanna, Drake" appeared while a hand-written "Beyoncé, J Balvin" was
     * split. Both paths now go through [parse]; the MusicBrainz id is only kept when the
     * entry was not split, because a single id cannot describe two people.
     */
    /**
     * `forTrack` is called from the hot paths — `sameRecording` does it twice per comparison, and a
     * comparison happens for every pair of a large album group. Recomputing the split each time is
     * what made the library freeze on startup. The result only depends on the track's own strings
     * and on the known-name set, so it is cached per (tag, credit, known-set identity) with a
     * bounded map: a library has a few thousand distinct tags, never millions.
     */
    private val trackCache = java.util.concurrent.ConcurrentHashMap<String, List<ArtistCredit>>()
    private const val TRACK_CACHE_LIMIT = 20_000

    fun forTrack(track: Track, choices: CatalogChoices = CatalogChoices(), knownNames: Set<String> = emptySet()): List<ArtistCredit> {
        choices.artists[track.id]?.let { return it }
        // The known-name set is part of the answer ("A, B" splits only once both are indexed), so it
        // must be part of the key. Its *size* is not enough: two different sets of the same size
        // would collide and return another library's split.
        val cacheKey = track.artist + '\u0000' + track.credits.joinToString("\u0001") { it.name + '\u0002' + it.mbid } +
            '\u0003' + knownNames.hashCode()
        trackCache[cacheKey]?.let { return it }
        return compute(track, knownNames).also { computed ->
            if (trackCache.size > TRACK_CACHE_LIMIT) trackCache.clear()
            trackCache[cacheKey] = computed
        }
    }

    private fun compute(track: Track, knownNames: Set<String>): List<ArtistCredit> {
        // "Nakamura, Aya" has to be recognised BEFORE the comma is read as a separator: the
        // splitter would otherwise return two artists, "Nakamura" and "Aya", which look like
        // two cards and hide the reversed name entirely.
        fun credit(credit: ArtistCredit): List<ArtistCredit> {
            val raw = credit.name
            val swapped = swappedPersonName(raw)
            if (swapped != null && swapped.artistNameKey() in knownNames) return listOf(ArtistCredit(swapped))
            val parts = parse(raw, knownNames)
            // An untouched credit keeps its MusicBrainz id; a split one must drop it, because a
            // single id cannot describe two people. That rule predates this change and stays.
            return if (parts.size <= 1) listOf(credit.copy(name = raw.withoutInvisible())) else parts
        }
        val fromTags = track.credits.flatMap { credit(it) }.distinctBy { it.id }
        return fromTags.ifEmpty { credit(ArtistCredit(track.artist)) }
    }
}

enum class ReleaseKind(val label: String) {
    ALBUM("Album"), EP("EP"), MIXTAPE("Mixtape"), SINGLE("Single"), COMPILATION("Compilation"), UNKNOWN("Type à préciser");
    companion object {
        fun fromTag(raw: String): ReleaseKind {
            val tokens = raw.lowercase(Locale.ROOT).split(Regex("[;/,\\u0000]+| / ")).map(String::trim)
            return when {
                tokens.any { it in setOf("mixtape", "mixtape/street", "street") } || raw.contains("mixtape/street", true) -> MIXTAPE
                "compilation" in tokens -> COMPILATION
                "ep" in tokens -> EP
                "single" in tokens -> SINGLE
                "album" in tokens -> ALBUM
                else -> UNKNOWN
            }
        }
    }
}

data class AlbumFamily(val id: String, val editions: Set<String>, val original: String, val representative: String = original)
data class CatalogChoices(
    val artists: Map<String, List<ArtistCredit>> = emptyMap(),
    val families: Map<String, AlbumFamily> = emptyMap(),
    val kinds: Map<String, ReleaseKind> = emptyMap(),
    val recordings: Map<String, String> = emptyMap(),
    val separated: Set<String> = emptySet(),
    /**
     * A title written here replaces the one in the tags, and nothing else.
     *
     * `DestinÃŠe` is UTF-8 read as Windows-1252, and the pair `ÃŠ` is not a valid UTF-8 sequence,
     * so no repair can recover the `É`: only the reader knows it. The file itself is never
     * rewritten — GagMusic does not write into your audio — and the key is the edition, so a
     * rename cannot merge two releases that the tags keep apart.
     *
     * Each entry is JSON: `shown` is the title to display, `known` the tag title it replaces. The
     * second half is what lets a correction outlive an edit of the files.
     */
    val names: Map<String, String> = emptyMap(),
    /** Tag title → correction, so a new edition key still finds the title the reader wrote. */
    val knownNames: Map<String, String> = emptyMap(),
)
/**
 * One card per artist **name**, with every MusicBrainz id seen on the way kept aside.
 *
 * The card used to be keyed by `mbid:<uuid>` when a tag carried one, so a library holding
 * two different ids for the same spelling (a renamed artist, a duplicate MusicBrainz entry,
 * a sloppy tagger) produced two cards both labelled "Aya Nakamura". A name is what the user
 * reads and searches; an external id is only a hint for the biography and the portrait, so
 * [mbid] is the id seen on the most files, and [ambiguousMbid] says "several ids, the pick
 * is a majority, not a certainty".
 */
data class ArtistGroup(val id: String, val name: String, val tracks: List<Track>, val mbid: String = "",
                       val legacyId: String = name.artistNameKey(), val inheritLegacy: Boolean = true,
                       val ids: List<String> = emptyList(), val ambiguousMbid: Boolean = false,
                       /** Spellings found in the files, kept raw so the diagnostic can show them. */
                       val spellings: List<String> = emptyList())
/** The title chosen for an edition, read from the stored JSON, or null when none was written. */
internal fun CatalogChoices.shownName(edition: String, tagTitle: String): String? {
    val raw = names[edition] ?: knownNames[tagTitle]?.let { names[it] } ?: return null
    val shown = runCatching { org.json.JSONObject(raw).optString("shown") }.getOrNull()
        ?: raw.takeIf { !it.startsWith("{") }
    return shown?.takeIf { it.isNotBlank() }
}
data class AlbumEdition(val id: String, val name: String, val artist: String, val tracks: List<Track>, val kind: ReleaseKind,
                        val artistCredits: List<ArtistCredit> = emptyList(),
                        /** Written by hand for this edition; `name` keeps the value from the tags. */
                        val customName: String? = null) {
    val displayName: String get() = customName ?: name
    val artwork: String? get() = (tracks.firstOrNull { it.displayCover != null } ?: tracks.firstOrNull())?.artwork
    val releaseGroupId: String get() = tracks.map { it.releaseGroupId.lowercase(Locale.ROOT) }.distinct().singleOrNull()?.takeIf(::validMusicId).orEmpty()
    val year: Int get() = tracks.map { it.originalYear.takeIf { year -> year in 1000..2999 } ?: it.year.takeIf { year -> year in 1000..2999 } ?: 0 }.filter { it > 0 }.minOrNull() ?: 0
}
data class AlbumGroup(val id: String, val name: String, val artist: String, val tracks: List<Track>,
                      val editions: List<AlbumEdition>, val originalId: String, val representativeId: String,
                      val kind: ReleaseKind, val familyId: String? = null, val automaticFamily: Boolean = false, val groupingReason: String = "") {
    val representative: AlbumEdition get() = editions.first { it.id == representativeId }
    val artwork: String? get() = representative.artwork
    fun containsEdition(id: String): Boolean = editions.any { it.id == id }
    fun containsTrack(id: String): Boolean = editions.any { edition -> edition.tracks.any { it.id == id } }
    val year: Int get() = editions.first { it.id == originalId }.year
}
enum class CatalogSort(val label: String) {
    NAME_ASC("Nom A → Z"),
    NAME_DESC("Nom Z → A"),
    MOST_PLAYS("Nombre d’écoutes → moins d’écoutes"),
    LEAST_PLAYS("Moins d’écoutes → plus d’écoutes"),
    MOST_TRACKS("Plus de titres → moins de titres"),
    FEWEST_TRACKS("Moins de titres → plus de titres"),
    LONGEST("Plus long → plus court"),
    SHORTEST("Plus court → plus long"),
    NEWEST("Plus récent → plus ancien"),
    OLDEST("Plus ancien → plus récent"),
    ARTIST_ASC("Artiste A → Z"),
    ARTIST_DESC("Artiste Z → A");

    val usesPlays: Boolean get() = this == MOST_PLAYS || this == LEAST_PLAYS
}

/** The figures only some indexes can provide; an index leaves out what it does not know. */
class SortKeys<T>(
    val plays: (T) -> Int = { 0 },
    val duration: (T) -> Long = { 0L },
    val year: (T) -> Int = { 0 },
    val artist: (T) -> String = { "" },
)

fun <T> sortCatalog(values: List<T>, sort: CatalogSort, name: (T) -> String, count: (T) -> Int,
                    keys: SortKeys<T> = SortKeys()): List<T> {
    val alpha = compareBy<T> { name(it).normalized() }.thenBy { name(it) }
    val byArtist = compareBy<T> { keys.artist(it).normalized() }
    val order = when (sort) {
        CatalogSort.NAME_ASC -> alpha
        CatalogSort.NAME_DESC -> alpha.reversed()
        CatalogSort.MOST_PLAYS -> compareByDescending<T> { keys.plays(it) }.then(alpha)
        CatalogSort.LEAST_PLAYS -> compareBy<T> { keys.plays(it) }.then(alpha)
        CatalogSort.MOST_TRACKS -> compareByDescending(count).then(alpha)
        CatalogSort.FEWEST_TRACKS -> compareBy(count).then(alpha)
        CatalogSort.LONGEST -> compareByDescending<T> { keys.duration(it) }.then(alpha)
        CatalogSort.SHORTEST -> compareBy<T> { keys.duration(it) }.then(alpha)
        // An unknown year (0) always closes the list, in both directions.
        CatalogSort.NEWEST -> compareByDescending<T> { keys.year(it) }.then(alpha)
        CatalogSort.OLDEST -> compareBy<T> { keys.year(it).takeIf { year -> year > 0 } ?: Int.MAX_VALUE }.then(alpha)
        CatalogSort.ARTIST_ASC -> byArtist.then(alpha)
        CatalogSort.ARTIST_DESC -> byArtist.reversed().then(alpha)
    }
    return values.sortedWith(order)
}

/** How the library answers "one card per credit, or one card per tag value?" */
enum class ArtistSplit(val label: String) {
    /** Tags and strings are cut on `&`, `,`, `;`, `//`, ` feat. `, ` x ` — Namida's default. */
    SMART("Découper les crédits"),
    /** Every track keeps exactly the artist string written in its tag. */
    TAG("Garder le tag tel quel"),
}

fun artistGroups(tracks: List<Track>, choices: CatalogChoices = CatalogChoices(),
                 split: ArtistSplit = ArtistSplit.SMART): List<ArtistGroup> {
    val eligible = tracks.filter { it.playable }.distinctBy { it.id }
    val known = eligible.map { it.artist.artistNameKey() }.toSet()
    // The preference has to be honoured here and not only in the settings row: this is the
    // single place where a track becomes one or several artist cards.
    val parsed = eligible.associateWith {
        when (split) {
            ArtistSplit.TAG -> listOf(ArtistCredit(choices.artists[it.id]?.joinToString(", ") { credit -> credit.name } ?: it.artist))
            ArtistSplit.SMART -> ArtistCredits.forTrack(it, choices, known)
        }
    }
    // Every id met for one spelling, most common first: the majority id is a better hint than
    // dropping all of them, and the card stays unique whatever the tags contain.
    val idsByName = parsed.values.flatten().filter { validMusicId(it.mbid) }.groupBy { it.name.artistNameKey() }
        .mapValues { (_, values) -> values.map { it.mbid.lowercase(Locale.ROOT) }
            .groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key } }
    val credits = linkedMapOf<String, ArtistCredit>()
    val groups = linkedMapOf<String, MutableList<Track>>()
    val seenIds = linkedMapOf<String, MutableList<String>>()
    val spellings = linkedMapOf<String, MutableSet<String>>()
    // The raw spellings live on the Track (a tag), never on the cleaned credit, so they are
    // recovered from the file itself instead of being lost during cleanup.
    //
    // Indexed ONCE, by key. The first version ran `rawSpellings.filter { it.artistNameKey() == key }`
    // inside the track loop: that is tracks × credits × distinct spellings normalisations, millions
    // of NFC passes on a real library, which froze the app on the database screen and ended in an
    // ANR. One pass here, O(1) lookups below.
    val spellingsByKey: Map<String, List<String>> = eligible
        .flatMap { track -> listOf(track.artist) + track.credits.map { credit -> credit.name } }
        .filter { it.isNotBlank() }.distinct()
        .groupBy { it.artistNameKey() }
    parsed.forEach { (track, artists) -> artists.forEach { value ->
        // The name is the identity. An id never splits a card, it only annotates it.
        val rawKey = value.name.artistNameKey()
        val swapped = swappedPersonName(value.name)
        // "Nakamura, Aya" and "Aya Nakamura" are one person written two ways. Calling the cards
        // "Aya Nakamura" and "Aya Nakamura" while keeping them apart is what the user saw, so a
        // swapped "Last, First" joins the natural spelling when that spelling already exists.
        val key = if (swapped != null && swapped.artistNameKey() in known) swapped.artistNameKey() else rawKey
        // The credit name has to be cleaned BEFORE it is stored: the first version cleaned it only
        // when building the ArtistGroup, so the first card of a spelling could keep the BOM and
        // display "\uFEFFBeyoncé" while its key was clean — one card, but the wrong label.
        val artist = ArtistCredit(value.name.withoutInvisible())
        credits.putIfAbsent(key, artist)
        groups.getOrPut(key) { mutableListOf() }.add(track)
        // Every raw spelling that maps to this key, so the diagnostic can still show the BOM.
        spellingsByKey[key]?.let { found -> spellings.getOrPut(key) { linkedSetOf() }.addAll(found) }
        if (validMusicId(value.mbid)) seenIds.getOrPut(key) { mutableListOf() }.add(value.mbid.lowercase(Locale.ROOT))
    } }
    return groups.map { (key, songs) ->
        val credit = credits.getValue(key)
        val found = idsByName[key].orEmpty().ifEmpty { seenIds[key].orEmpty().distinct() }
        // The stored spelling may carry invisible characters; showing them raw is what made
        // two identical-looking cards with two different initials ("AN" and "N").
        ArtistGroup(key, credit.name.withoutInvisible(), songs.distinctBy { it.id }, found.firstOrNull().orEmpty(),
            inheritLegacy = found.size <= 1, ids = found, ambiguousMbid = found.size > 1,
            spellings = spellings[key].orEmpty().toList())
    }.sortedBy { it.name.normalized() }
}
/**
 * "Nakamura, Aya" read as "Aya Nakamura", or null when the string is not that shape.
 *
 * Deliberately conservative: exactly one comma, two non-empty parts, and neither side may be a
 * protected band name. It answers "is there another way to write this name", never "rename it".
 */
fun swappedPersonName(raw: String): String? {
    val value = raw.trim()
    if (value.count { it == ',' } != 1 || value.artistNameKey() in ArtistCredits.protectedNames()) return null
    val (last, first) = value.split(',').map { it.trim() }
    if (last.isBlank() || first.isBlank()) return null
    val swapped = "$first $last"
    // A single letter on either side is an initial, not a name to reorder.
    if (last.length < 2 || first.length < 2) return null
    return swapped
}

/**
 * The releases of [group], split the way an artist page should read: albums and EPs are
 * the main body, singles and mixtapes form a second block, and every release the artist
 * only appears on is a participation, not a release of their own.
 *
 * The old page grouped everything by `kind.label` and mixed participations in with the
 * rest; a participation is identified by the artist credit, not by the release type.
 */
data class ArtistCatalog(
    val albums: List<AlbumGroup>,
    val singles: List<AlbumGroup>,
    val participations: List<AlbumGroup>,
) {
    val releases: List<AlbumGroup> get() = albums + singles
    val firstYear: Int? get() = releases.mapNotNull { it.year.takeIf { year -> year in 1000..2999 } }.minOrNull()
    val lastYear: Int? get() = releases.mapNotNull { it.year.takeIf { year -> year in 1000..2999 } }.maxOrNull()
}

fun artistCatalog(group: ArtistGroup, allAlbums: List<AlbumGroup>): ArtistCatalog {
    val ids = group.tracks.map { it.id }.toSet()
    val mine = allAlbums.filter { album -> album.editions.any { edition -> edition.tracks.any { it.id in ids } } }
    /**
     * The main artist is the one the album file names first: on `A/B`, the record is `A`'s.
     *
     * The page's own names (the card id and the display name) are compared too, so an artist whose
     * main credit is written slightly differently — an invisible character, a doubled space — is
     * still recognised as the owner of the record.
     */
    fun mainArtistIs(edition: AlbumEdition): Boolean {
        val first = ArtistCredits.parse(edition.artist).firstOrNull()?.name?.artistNameKey() ?: return false
        return first == group.legacyId || first == group.name.artistNameKey()
    }
    /**
     * A release belongs to the page when this artist is the main artist of **one** of its editions.
     *
     * The old rule required *every* edition to carry this artist among its credits: one reissue
     * credited differently pushed the whole album into "Participations", out of the block where
     * its siblings were listed — which is why the releases the reader wanted to group were no
     * longer on screen together. Asking about the main artist answers the real question ("is this
     * record mine?"), and lets one edition of a family be the one that proves it.
     */
    fun participates(album: AlbumGroup): Boolean = !album.editions.any { edition -> mainArtistIs(edition) }
    val (parts, releases) = mine.partition(::participates)
    return ArtistCatalog(
        albums = releases.filter { it.kind !in setOf(ReleaseKind.SINGLE, ReleaseKind.MIXTAPE) }.sortedBy { it.name.normalized() },
        singles = releases.filter { it.kind in setOf(ReleaseKind.SINGLE, ReleaseKind.MIXTAPE) }.sortedBy { it.name.normalized() },
        participations = parts.sortedBy { it.name.normalized() },
    )
}

fun artistNote(group: ArtistGroup, data: LocalData): ArtistNote = data.artists[group.id]
    // A merged card is keyed by its own name, so legacyId == id: reading it twice would hide
    // the "this is a fallback profile" distinction MainViewModel relies on.
    ?: data.artists[group.legacyId]?.takeIf { group.inheritLegacy && group.legacyId != group.id } ?: ArtistNote()

/** One title alone is not proof: the record must say "Single" or carry the name of its song. */
private fun looksLikeSingle(editions: List<AlbumEdition>, track: Track): Boolean {
    val marked = Regex("(?i)(?:\\s[—–-]\\s*|[(\\[]\\s*)single\\s*[)\\]]?\\s*$")
    val song = track.title.replace(Regex("(?i)\\s*[(\\[](?:feat|ft)\\b[^)\\]]*[)\\]]"), "")
    if (editions.any { marked.containsMatchIn(it.name) }) return true
    // A "Deluxe" or "Japan Version" names a whole album, even when only its title song is here.
    if (editions.any { AlbumFamilies.baseTitle(it.name) != AlbumFamilies.titleKey(it.name) }) return false
    return editions.any { AlbumFamilies.baseTitle(it.name) == AlbumFamilies.baseTitle(song) }
}

/** Edition relationships are local; recording identity remains separate from album title matching. */
fun albumGroups(tracks: List<Track>, choices: CatalogChoices = CatalogChoices()): List<AlbumGroup> {
    val eligible = tracks.filter { it.playable && it.shownAlbum.isNotEmpty() }.distinctBy { it.id }
    fun nativeAlbumArtists(track: Track): String? = track.albumCredits.map { it.mbid.lowercase(Locale.ROOT) }
        .takeIf { ids -> ids.isNotEmpty() && ids.all(::validMusicId) }?.sorted()?.joinToString("+")
    val sources = eligible.groupBy { it.editionKey }.flatMap { (id, songs) ->
        val identities = songs.mapNotNull(::nativeAlbumArtists).distinct()
        if (identities.size <= 1) listOf(id to songs)
        else songs.groupBy { nativeAlbumArtists(it) ?: "unidentified:${it.id}" }.map { (artist, files) -> "$id:album-artists:$artist" to files }
    }
    // Without an album-artist tag, each track artist is used instead, so every duet or "feat."
    // became a one-track "single" of its own. Such fragments of one title join under the first
    // credited artist, keeping that artist's usual edition id so choices made on it survive.
    val handMade = choices.separated + choices.families.values.flatMap { it.editions }
    fun untaggedKey(id: String, songs: List<Track>): String? {
        if (id in handMade || id.startsWith("unidentified-album:")) return null
        if (songs.any { it.albumArtist.isNotBlank() || it.nativeAlbumArtist.isNotBlank() || validMusicId(it.releaseId) }) return null
        val main = ArtistCredits.parse(songs.first().artist).firstOrNull()?.name ?: return null
        return "${AlbumFamilies.baseTitle(songs.first().album)}\n${main.artistNameKey()}"
    }
    val joined = sources.groupBy { (id, songs) -> untaggedKey(id, songs) ?: id }.values.flatMap { related ->
        if (related.size == 1) listOf(Triple(related.first().first, related.first().second, null as String?))
        // Identical titles become one edition; other spellings stay editions of the same artist.
        else related.groupBy { it.second.first().album.normalized() }.values.map { parts ->
            val largest = parts.maxByOrNull { it.second.size }!!.second.first()
            val main = ArtistCredits.parse(largest.artist).first().name
            val id = if (parts.size == 1) parts.first().first else "${largest.albumId}:${main.normalized()}"
            Triple(id, parts.flatMap { it.second }, main as String?)
        }
    }
    val editions = joined.map { (id, songs, mainArtist) ->
        val tagged = songs.map { it.releaseKind }.filter { it != ReleaseKind.UNKNOWN }.distinct().singleOrNull() ?: ReleaseKind.UNKNOWN
        val artist = mainArtist ?: songs.first().catalogAlbumArtist
        val nativeCredits = songs.map { it.albumCredits }.filter { it.isNotEmpty() }.distinct().singleOrNull()
        AlbumEdition(id, songs.first().album, artist,
            songs.sortedWith(compareBy<Track> { it.discNumber }.thenBy { it.number }.thenBy { it.title.normalized() }.thenBy { it.id }),
            choices.kinds[id] ?: choices.kinds[songs.first().albumKey] ?: tagged,
            nativeCredits ?: ArtistCredits.parse(artist),
            choices.shownName(id, songs.first().album)?.takeIf { it.isNotBlank() && it != songs.first().album })
    }
    return AlbumFamilies.group(editions, choices).map { bucket ->
        val versions = bucket.editions
        val family = bucket.family
        // A release the reader separated is not the same record as the one next to it, even
        // when their titles match. Without this, the separation would be recorded and then
        // ignored the moment the titles agreed — the very case it was made for.
        val separated = versions.size == 1 && versions.first().id in choices.separated
        val ordered = versions.sortedWith(compareBy<AlbumEdition> { if (AlbumFamilies.isRequestedOriginal(it)) 0 else 1 }
            .thenBy { it.year.takeIf { year -> year > 0 } ?: Int.MAX_VALUE }
            .thenBy { if (AlbumFamilies.baseTitle(it.name) != AlbumFamilies.titleKey(it.name)) 1 else 0 }
            .thenBy { it.name.normalized() }.thenBy { it.id })
        val original = ordered.firstOrNull { it.id == family?.original } ?: ordered.first()
        val representative = ordered.firstOrNull { it.id == family?.representative } ?: original
        val sourceOrder = listOf(original) + ordered.filterNot { it.id == original.id }
        // Every pair of tracks in the group was compared with `sameRecording`, which itself runs
        // `forTrack` twice. A 1500-track group therefore meant ~1.1 million full credit parses on
        // startup — the freeze and the ANR. Tracks whose recording identity cannot be compared
        // (no shared id, ISRC or duration) are now grouped by a cheap signature first, so only the
        // genuinely ambiguous ones reach the expensive comparator.
        val unique = mutableListOf<Track>()
        // Hash index, not a full scan: candidates are looked up by signature, and only the few
        // tracks that share a title and an artist reach the expensive comparison.
        val candidates = HashMap<String, MutableList<Track>>()
        sourceOrder.flatMap { it.tracks }.forEach { track ->
            val signature = cheapSignature(track)
            val sameBucket = candidates.getOrPut(signature) { mutableListOf() }
            if (sameBucket.none { durationsNear(it, track) && sameRecording(it, track, choices) }) {
                unique += track
                sameBucket += track
            }
        }
        val kinds = ordered.map { it.kind }.filter { it != ReleaseKind.UNKNOWN }.distinct()
        // The card shows the name of the edition it displays: a title corrected by hand must
        // appear, and a corrected original must not be hidden behind an uncorrected reissue.
        AlbumGroup(bucket.id, (ordered.firstOrNull { it.customName != null } ?: representative).displayName,
            representative.artist, unique, ordered, original.id, representative.id,
            choices.kinds[bucket.id] ?: AlbumFamilies.requestedKind(ordered)
                // One track is a single: no album holds one song, and twelve rows saying "type à
                // préciser" made the row unreadable for a fact the catalogue already has. The kind
                // menu still overrides this in both directions.
                // Only when the tags said nothing: a file tagged EP stays an EP, and a kind
                // chosen in the menu still wins.
                ?: if (kinds.isEmpty() && unique.size == 1 && ordered.all { it.tracks.size == 1 } && !separated &&
                    representative.name.isNotBlank() && AlbumFamilies.titleKey(representative.name) !in AlbumFamilies.nameless &&
                    looksLikeSingle(ordered, unique.single())) ReleaseKind.SINGLE
                else if (kinds.size == 1) kinds.first() else if (ordered.size == 1) representative.kind else ReleaseKind.UNKNOWN,
            family?.id, family == null && (ordered.size > 1 || bucket.id != representative.id), bucket.reason)
    }.sortedBy { it.name.normalized() }
}
/**
 * A cheap, necessary condition for two files to be the same recording.
 *
 * `sameRecording` needs the same title, the same artists and a duration within two seconds. This
 * signature captures those three in a few string operations, without any credit parsing, so a
 * caller can skip the pairs that cannot possibly match.
 */
private fun cheapSignature(track: Track): String =
    track.title.normalized() + '|' + track.artist.artistNameKey()

/** True when two durations are close enough for `sameRecording` to still accept them. */
private fun durationsNear(first: Track, second: Track): Boolean =
    kotlin.math.abs(first.durationMs - second.durationMs) <= 2000

fun sameRecording(first: Track, second: Track, choices: CatalogChoices): Boolean {
    if (first.id == second.id) return true
    val explicit = choices.recordings[first.id]
    if (first.id in choices.recordings || second.id in choices.recordings) return explicit != null && explicit == choices.recordings[second.id] && !explicit.startsWith("distinct:")
    // Native recording identity is useful only when title/credits/version and duration also agree.
    val id = first.recordingId.takeIf(::validMusicId)
    val sameId = id != null && id.equals(second.recordingId, true)
    val sameIsrc = first.isrc.matches(Regex("[A-Z]{2}[A-Z0-9]{3}[0-9]{7}")) && first.isrc == second.isrc
    if (!sameId && !sameIsrc) return false
    val structuredNames = (first.credits + second.credits + choices.artists[first.id].orEmpty() + choices.artists[second.id].orEmpty()).map { it.name.artistNameKey() }.toSet()
    val firstArtists = ArtistCredits.forTrack(first, choices, structuredNames)
    val secondArtists = ArtistCredits.forTrack(second, choices, structuredNames)
    // Two ids for one spelling used to mean "no identity at all", which made two copies of the
    // same recording look distinct. The most frequent one is the best available answer.
    val idsByName = (firstArtists + secondArtists).filter { validMusicId(it.mbid) }.groupBy { it.name.artistNameKey() }
        .mapValues { (_, credits) -> credits.map { it.mbid.lowercase(Locale.ROOT) }.groupingBy { it }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).first().key }
    fun identities(artists: List<ArtistCredit>): List<String> = artists.map { artist ->
        if (artist.mbid.isBlank()) idsByName[artist.name.artistNameKey()]?.let { artist.copy(mbid = it).id } ?: artist.id else artist.id
    }.sorted()
    return (sameId || sameIsrc) && first.title.normalized() == second.title.normalized() &&
        identities(firstArtists) == identities(secondArtists) &&
        kotlin.math.abs(first.durationMs - second.durationMs) <= 2000
}
fun validateFamily(family: AlbumFamily, choices: CatalogChoices) {
    require(family.id.isNotBlank() && family.editions.size in 2..100 && family.original in family.editions && family.representative in family.editions)
    require(choices.families.values.none { it.id != family.id && it.editions.any(family.editions::contains) }) { "Une édition appartient déjà à un autre regroupement. Séparez-le d’abord." }
}

/**
 * Artist and album groups, derived once per (tracks, choices) pair.
 *
 * Both `GagApp` and `CatalogScreens` need the same lists; computing them twice on every
 * library change doubled the cost for no benefit. Equality of the inputs is enough to
 * reuse the result, and `Track`/`CatalogChoices` are data classes, so this is stable.
 */
data class CatalogIndex(
    val artists: List<ArtistGroup> = emptyList(),
    val albums: List<AlbumGroup> = emptyList(),
) {
    companion object {
        fun of(tracks: List<Track>, choices: CatalogChoices,
               split: ArtistSplit = ArtistSplit.SMART): CatalogIndex =
            CatalogIndex(artistGroups(tracks, choices, split), albumGroups(tracks, choices))
    }
}

/**
 * The artists index, sorted. "Nombre d'écoutes" is the one order that is this app's own: the
 * history is already on the device, so the artists actually listened to come first. A track
 * counts its plays; an artist counts the plays of all their tracks. Unplayed artists keep
 * their alphabetical order after the played ones rather than a random one.
 */
fun sortArtists(values: List<ArtistGroup>, sort: CatalogSort, counts: Map<String, Int>): List<ArtistGroup> =
    sortArtistsBy(values, sort) { group -> group.tracks.sumOf { counts.getOrDefault(it.id, 0) } }

/** The same orders, with the listen figure supplied per artist card. */
fun sortArtistsBy(values: List<ArtistGroup>, sort: CatalogSort, plays: (ArtistGroup) -> Int): List<ArtistGroup> =
    sortCatalog(values, sort, { it.name }, { it.tracks.size },
        SortKeys(plays = plays, duration = { group -> group.tracks.sumOf { it.durationMs } }))

/**
 * The view of an index, cycling through one control: rows, two columns, three, four, rows.
 *
 * Asking for four columns directly and asking for it by stepping through two and three are
 * the same request, so the loop is the honest model: 0 means rows, and [next] always wraps.
 */
object GridView {
    val steps: List<Int> = listOf(0, 2, 3, 4)
    /**
     * The next step, wrapping from four columns back to rows. An unknown stored value (an old
     * preference, a hand-edited file) returns to the rows instead of freezing the button on a
     * state the screen cannot draw.
     */
    fun next(columns: Int): Int {
        val index = steps.indexOf(columns)
        if (index < 0) return 0
        return steps[(index + 1) % steps.size]
    }
    /** The next step as a function value, so the UI reads like "on tap, cycle". */
    fun step(columns: Int): (Int) -> Int = { next(it) }
}
