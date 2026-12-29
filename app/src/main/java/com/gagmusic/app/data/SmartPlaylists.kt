package com.gagmusic.app.data

import java.time.temporal.ChronoUnit
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/**
 * A smart playlist stores a recipe, never a list of files.
 *
 * Seventeen recipes are kept by the design, but their calculation methods are **not** validated.
 * This file implements only the recipes whose acquired settings are enough to compute a result,
 * and refuses to invent the others: a recipe needing a similarity engine, lyric analysis or a
 * guided path is listed and disabled rather than simulated.
 *
 * Two rules travel with every list: no shuffle on a smart list — its order is the order its rules
 * produced — and a file never counts twice.
 */
data class SmartParams(
    /** Target size when the recipe has one; null means "everything admissible". */
    val limit: Int? = null,
    /** Free placeholders a few recipes need: a starting artist, two local references. */
    val seed: String = "",
    val second: String = "",
)

data class SmartSpec(val recipe: SmartRecipe, val params: SmartParams = SmartParams())

enum class SmartRecipe(val title: String, val summary: String, val implemented: Boolean) {
    SIGNATURE_NOVA(
        "Signature Nova",
        "Votre son du moment, 30 titres au maximum : vos piliers des 30 derniers jours, vos titres en montée et des découvertes chez les mêmes artistes. Renouvelé tous les 10 jours.",
        true,
    ),
    DIAMANTS_CACHES(
        "Diamants Cachés",
        "Chez vos 15 artistes les plus écoutés sur 45 jours : 2 titres par artiste, jamais joués ou presque. Renouvelés tous les 10 jours.",
        true,
    ),
    COUP_DE_FOUDRE(
        "Coup de Foudre",
        "Les titres écoutés au moins 10 fois en 56 heures, les plus écoutés d’abord. 30 au maximum, dès que 10 titres y sont.",
        true,
    ),
    RETOUR_DE_FLAMME(
        "Retour de Flamme",
        "Vos anciennes passions : 20 écoutes en 15 jours, puis 15 jours de silence. Un titre sort après 10 réécoutes en 15 jours.",
        true,
    ),
    RENDEZ_VOUS(
        "Rendez-Vous",
        "Vos habitudes du moment (matin, après-midi, soir ou nuit) : les titres écoutés au moins 10 jours sur 30 à ce moment-là. 25 au maximum.",
        true,
    ),
    HORS_DES_RADARS(
        "Hors des Radars",
        "Jusqu’à 10 artistes aimés puis pas écoutés depuis 30 jours, 3 titres chacun. Un artiste sort après 10 écoutes en une journée ou 40 sur 30 jours.",
        true,
    ),
    CONSTELLATION(
        "Constellation",
        "Un voyage de feat en feat depuis l’un de vos artistes du moment. 30 titres au maximum, nouveau départ tous les 10 jours.",
        true,
    ),
    BACKSTAGE_PASS(
        "Backstage Pass",
        "Les versions live, acoustiques, remixes et démos, d’abord celles des artistes que vous écoutez. 30 au maximum, 3 par artiste.",
        true,
    ),
    TERRAIN_D_ENTENTE(
        "Terrain d’Entente",
        "Deux ensembles de références : 10 titres communs, 10 du premier univers, 10 du second. Un titre commun ne compte qu’une fois.",
        true,
    ),
    TRIPTYQUE(
        "Triptyque",
        "Hier, aujourd’hui, demain : une passion délaissée, le titre du moment et une découverte du même artiste.",
        true,
    ),
    /**
     * Abandoned with the user, not waiting for anything.
     *
     * Kept in the catalogue so that a stored row or a pin never reads back as "no recipe", and so
     * that the count of seventeen entries stays honest. It shows no card at all — a greyed card
     * would promise a list nobody asked for any more.
     */
    PANORAMA(
        "Panorama",
        "Un représentant par album, EP ou mixtape local. Abandonnée avec l’utilisateur.",
        false,
    ),
    PASSERELLE("Passerelle", "Deux titres de départ et d’arrivée reliés par un artiste, un crédit ou un genre commun.", true),
    ODYSSEE_NOVA("Odyssée Nova", "25 titres en cinq actes : Prologue, Élan, Détour, Apogée, Finale.", true),
    CAMELEON("Caméléon", "Une liste qui s’ajuste après chaque « Plus comme ça » ou « Moins de ça ».", true),
    ATLAS_NOVA("Atlas Nova", "Un découpage par artistes, par albums locaux ou par genres renseignés.", true),
    RESONANCE("Résonance", "Une proximité sonore avec 1 à 3 morceaux de référence.", false),
    FIL_ROUGE("Fil Rouge", "Des titres dont les paroles développent réellement un même thème.", false),
    ;

    companion object {
        fun fromName(name: String): SmartRecipe? = entries.firstOrNull { it.name == name }
        val available: List<SmartRecipe> get() = entries.filter { it.implemented }
        val later: List<SmartRecipe> get() = entries.filterNot { it.implemented }
    }
}

/** Backstage Pass: its opening, its size, its artist cap and its calendar. */
const val BACKSTAGE_OPENING = 8
const val BACKSTAGE_SIZE = 30
const val BACKSTAGE_PER_ARTIST = 3
const val BACKSTAGE_PERIOD = 10L

/** "live" only counts where it names a version: "Live and Let Die" is not a concert. */
private val VERSION_MARK = Regex(
    "(?i)([(\\[][^)\\]]*\\blive\\b|\\s[-–—]\\s*live\\b|\\blive (at|from|in|au|à)\\b|" +
        "\\bacoustic\\b|\\bacoustique\\b|\\bunplugged\\b|remix|\\bdemo\\b|\\bin concert\\b)",
)
private val VERSION_SUFFIX = Regex("\\s*([(\\[].*|\\s[-–—]\\s.*)$")

fun isOtherVersion(track: Track): Boolean =
    VERSION_MARK.containsMatchIn(track.title) || VERSION_MARK.containsMatchIn(track.album)

/** The other versions, favourite artists first, rotating from one 10-day period to the next. */
fun backstage(
    tracks: List<Track>,
    events: List<ListenEvent>,
    today: LocalDate,
    zone: ZoneId,
    choices: CatalogChoices,
): List<Track> {
    val versions = tracks.filter { isOtherVersion(it) }
    if (versions.isEmpty()) return emptyList()
    fun ago(event: ListenEvent) =
        ChronoUnit.DAYS.between(Instant.ofEpochMilli(event.at).atZone(zone).toLocalDate(), today)
    val oldest = events.maxOfOrNull { ago(it) } ?: 0L
    val offset = if (oldest < BACKSTAGE_PERIOD) -1L else oldest % BACKSTAGE_PERIOD
    val plays = events.filter { ago(it) > offset }.groupingBy { it.trackId }.eachCount()

    fun artist(track: Track) =
        Constellation.peopleOf(track, choices).firstOrNull()?.artistNameKey() ?: track.artistKey
    fun song(track: Track) = artist(track) + "|" + track.title.replace(VERSION_SUFFIX, "").normalized()
    val byArtist = mutableMapOf<String, Int>()
    val bySong = mutableMapOf<String, Int>()
    for (track in tracks) {
        val count = plays[track.id] ?: 0
        byArtist[artist(track)] = (byArtist[artist(track)] ?: 0) + count
        bySong[song(track)] = (bySong[song(track)] ?: 0) + count
    }
    val period = oldest / BACKSTAGE_PERIOD
    val queues = versions.groupBy { artist(it) }.entries
        .sortedWith(compareByDescending<Map.Entry<String, List<Track>>> { byArtist[it.key] ?: 0 }.thenBy { it.key })
        .map { entry ->
            val sorted = entry.value.sortedWith(
                compareByDescending<Track> { bySong[song(it)] ?: 0 }.thenBy { it.title.normalized() }.thenBy { it.id },
            )
            val shift = ((period * BACKSTAGE_PER_ARTIST) % sorted.size).toInt()
            (sorted.drop(shift) + sorted.take(shift)).take(BACKSTAGE_PER_ARTIST)
        }
    // One title of each artist, then the second ones, then the third.
    return (0 until BACKSTAGE_PER_ARTIST)
        .flatMap { round -> queues.mapNotNull { it.getOrNull(round) } }
        .take(BACKSTAGE_SIZE)
}

/** Constellation: the titles that open its card, its size, its departures and its calendar. */
const val VOYAGE_OPENING = 8
const val VOYAGE_SIZE = 30
const val VOYAGE_STARTS = 5
const val VOYAGE_PERIOD = 10L

/** Depth first from one artist: each feat must bring somebody new, then the branches are walked. */
private fun walkFrom(start: String, bridges: List<Constellation.Bridge>): List<Track> {
    val heard = mutableSetOf(start)
    val path = mutableListOf<Track>()
    fun visit(name: String) {
        for (bridge in bridges) {
            if (path.size >= VOYAGE_SIZE) return
            if (name !in bridge.names) continue
            val fresh = bridge.names.filter { it !in heard }
            if (fresh.isEmpty()) continue
            heard.addAll(fresh)
            path.add(bridge.track)
            fresh.forEach { visit(it) }
        }
    }
    visit(start)
    return path
}

/**
 * One voyage, from one of the most played artists of the current 10-day period.
 * Without a favourite that leads far enough, it is the longest chain of the library.
 */
fun constellationVoyage(
    tracks: List<Track>,
    events: List<ListenEvent>,
    today: LocalDate,
    zone: ZoneId,
    choices: CatalogChoices,
): List<Track> {
    val bridges = Constellation.bridges(tracks, choices)
    if (bridges.isEmpty()) return emptyList()
    fun ago(event: ListenEvent) =
        ChronoUnit.DAYS.between(Instant.ofEpochMilli(event.at).atZone(zone).toLocalDate(), today)
    val oldest = events.maxOfOrNull { ago(it) } ?: 0L
    // Listens are read as of the day the period opened, so the voyage holds still.
    // Before the first period ends, everything heard so far counts, today included.
    val offset = if (oldest < VOYAGE_PERIOD) -1L else oldest % VOYAGE_PERIOD
    val byId = tracks.associateBy { it.id }
    val plays = mutableMapOf<String, Int>()
    for (event in events) {
        if (ago(event) - offset !in 1L..30L) continue
        val track = byId[event.trackId] ?: continue
        Constellation.peopleOf(track, choices).distinct().forEach { plays[it] = (plays[it] ?: 0) + 1 }
    }
    val linked = bridges.flatMap { it.names }.toSet()
    val ordered = bridges.sortedWith(compareBy<Constellation.Bridge> { it.track.title.normalized() }.thenBy { it.track.id })
    val voyages = plays.entries.filter { it.key in linked }
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(VOYAGE_STARTS)
        .map { walkFrom(it.key, ordered) }
        .filter { it.size >= VOYAGE_OPENING }
    if (voyages.isEmpty()) return Constellation.chains(bridges).first().tracks.take(VOYAGE_SIZE)
    return voyages[((oldest / VOYAGE_PERIOD) % voyages.size).toInt()]
}

/** Hors des Radars: what makes an artist known, forgotten, then found again. */
const val RADAR_KNOWN = 10
const val RADAR_SILENCE = 30L
const val RADAR_DAY_RETURN = 10
const val RADAR_MONTH_RETURN = 40
const val RADAR_OPENING = 3

/** Listens the artist had before it was lost, or null while it is not forgotten. [days] sorted, today 0. */
private fun forgottenWeight(days: List<Long>): Int? {
    var inside = false
    var weight = 0
    val month = ArrayDeque<Long>()
    var sameDay = 0
    for ((index, day) in days.withIndex()) {
        if (!inside && index >= RADAR_KNOWN && day - days[index - 1] >= RADAR_SILENCE) {
            inside = true
            weight = index
            month.clear()
            sameDay = 0
        }
        if (inside) {
            sameDay = if (month.lastOrNull() == day) sameDay + 1 else 1
            month.addLast(day)
            while (day - month.first() >= RADAR_SILENCE) month.removeFirst()
            if (sameDay >= RADAR_DAY_RETURN || month.size >= RADAR_MONTH_RETURN) inside = false
        }
    }
    if (!inside && days.size >= RADAR_KNOWN && -days.last() >= RADAR_SILENCE) {
        inside = true
        weight = days.size
    }
    return if (inside) weight else null
}

/** The three most played titles of each forgotten artist, the most loved artist first. */
fun forgottenArtists(
    tracks: List<Track>,
    events: List<ListenEvent>,
    today: LocalDate,
    zone: ZoneId,
    choices: CatalogChoices,
): List<List<Track>> {
    val days = events.groupBy({ it.trackId }, {
        -ChronoUnit.DAYS.between(Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate(), today)
    })
    return tracks
        .groupBy { Constellation.peopleOf(it, choices).firstOrNull()?.artistNameKey() ?: it.artistKey }
        .filterKeys { it.isNotBlank() && it !in NOT_A_PERSON }
        .mapNotNull { (name, titles) ->
            val weight = forgottenWeight(titles.flatMap { days[it.id].orEmpty() }.sorted()) ?: return@mapNotNull null
            val best = titles.sortedWith(
                compareByDescending<Track> { days[it.id]?.size ?: 0 }.thenBy { it.title.normalized() },
            ).take(HORS_DES_RADARS_TITLES)
            Triple(name, weight, best)
        }
        .sortedWith(compareByDescending<Triple<String, Int, List<Track>>> { it.second }.thenBy { it.first })
        .map { it.third }
}

/** The four moments of a day, and the titles each needs before its card opens. */
enum class Moment(val label: String, val from: Int, val until: Int, val opening: Int) {
    MATIN("Matin", 5, 12, 5),
    APRES_MIDI("Après-midi", 12, 18, 8),
    SOIR("Soir", 18, 23, 8),
    NUIT("Nuit", 23, 5, 5),
}

fun momentOf(hour: Int): Moment = when (hour) {
    in 5..11 -> Moment.MATIN
    in 12..17 -> Moment.APRES_MIDI
    in 18..22 -> Moment.SOIR
    else -> Moment.NUIT
}

/** Rendez-Vous: days of presence asked over thirty, titles per artist, size of the list. */
const val RENDEZ_REQUIRED = 10
const val RENDEZ_PER_ARTIST = 2
const val RENDEZ_SIZE = 25

/** The titles that keep their appointment at this moment, the most faithful first. */
fun rendezVous(
    tracks: List<Track>,
    events: List<ListenEvent>,
    today: LocalDate,
    moment: Moment,
    choices: CatalogChoices,
): List<Track> {
    val days = mutableMapOf<String, MutableSet<LocalDate>>()
    val last = mutableMapOf<String, Long>()
    for (event in events) {
        if (momentOf(event.localHour) != moment) continue
        val date = LocalDate.parse(event.localDate)
        // A night that runs past midnight is still the night of the day before.
        val day = if (event.localHour < Moment.NUIT.until) date.minusDays(1) else date
        if (ChronoUnit.DAYS.between(day, today) !in 0L..29L) continue
        days.getOrPut(event.trackId) { mutableSetOf() }.add(day)
        last[event.trackId] = maxOf(last[event.trackId] ?: 0L, event.at)
    }
    val perArtist = mutableMapOf<String, Int>()
    return tracks.filter { (days[it.id]?.size ?: 0) >= RENDEZ_REQUIRED }
        .sortedWith(
            compareByDescending<Track> { days.getValue(it.id).size }
                .thenByDescending { last.getValue(it.id) }
                .thenBy { it.id },
        )
        .filter { track ->
            val artist = Constellation.peopleOf(track, choices).firstOrNull()?.artistNameKey() ?: track.artistKey
            val used = perArtist[artist] ?: 0
            perArtist[artist] = used + 1
            used < RENDEZ_PER_ARTIST
        }
        .take(RENDEZ_SIZE)
}

/** Retour de Flamme: a passion, a silence, a return, and the size of the list. */
const val FLAME_PASSION = 20
const val FLAME_RETURN = 10
const val FLAME_DAYS = 15L
const val FLAME_OPENING = 8
const val FLAME_PER_ARTIST = 2
const val FLAME_SIZE = 30

/** The titles of Retour de Flamme today, and whether its card is open. */
data class FlameState(val tracks: List<Track>, val open: Boolean)

/** One stay of a title in the list: [enter] included, [exit] excluded. Today is day 0. */
private data class Flame(val track: Track, val artist: String, val enter: Long, val exit: Long,
                         val strength: Int, val silentSince: Long)

private fun flames(track: Track, artist: String, days: List<Long>): List<Flame> {
    val stays = mutableListOf<Flame>()
    val returns = ArrayDeque<Long>()
    var start = 0
    var strength = 0
    var silentSince = 0L
    var enter: Long? = null
    for ((index, day) in days.withIndex()) {
        if (enter == null && strength > 0 && day - days[index - 1] >= FLAME_DAYS) {
            silentSince = days[index - 1]
            enter = silentSince + FLAME_DAYS
            returns.clear()
        }
        val since = enter
        if (since != null) {
            returns.addLast(day)
            while (day - returns.first() >= FLAME_DAYS) returns.removeFirst()
            if (returns.size >= FLAME_RETURN) {
                stays.add(Flame(track, artist, since, day, strength, silentSince))
                enter = null
                strength = 0
                start = index + 1
            }
        } else {
            while (day - days[start] >= FLAME_DAYS) start++
            val count = index - start + 1
            if (count >= FLAME_PASSION) strength = maxOf(strength, count)
        }
    }
    if (enter == null && strength > 0 && -days.last() >= FLAME_DAYS) {
        silentSince = days.last()
        enter = silentSince + FLAME_DAYS
    }
    enter?.let { stays.add(Flame(track, artist, it, Long.MAX_VALUE, strength, silentSince)) }
    return stays
}

/**
 * The card opens once [FLAME_OPENING] titles are in, and stays open while one is left.
 * The whole past is replayed from the listens, so nothing has to be stored.
 */
fun flameState(
    tracks: List<Track>,
    events: List<ListenEvent>,
    today: LocalDate,
    zone: ZoneId,
    choices: CatalogChoices,
): FlameState {
    val days = events.groupBy({ it.trackId }, {
        -ChronoUnit.DAYS.between(Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate(), today)
    })
    val stays = tracks.flatMap { track ->
        val played = days[track.id]?.sorted() ?: return@flatMap emptyList()
        val artist = Constellation.peopleOf(track, choices).firstOrNull()?.artistNameKey() ?: track.artistKey
        flames(track, artist, played)
    }
    fun inside(day: Long) = stays.filter { it.enter <= day && day < it.exit }
    var open = false
    for (day in stays.flatMap { listOf(it.enter, it.exit) }.filter { it <= 0 }.distinct().sorted()) {
        val count = inside(day).groupingBy { it.artist }.eachCount().values.fold(0) { total, n -> total + minOf(n, FLAME_PER_ARTIST) }
        if (count >= FLAME_OPENING) open = true
        if (count == 0) open = false
    }
    val perArtist = mutableMapOf<String, Int>()
    val now = inside(0)
        .sortedWith(compareByDescending<Flame> { it.strength }.thenBy { it.silentSince }.thenBy { it.track.id })
        .filter { flame ->
            val used = perArtist[flame.artist] ?: 0
            perArtist[flame.artist] = used + 1
            used < FLAME_PER_ARTIST
        }
    return FlameState(now.map { it.track }, open)
}

/** Diamants Cachés: its artists, its titles and its calendar. */
const val DIAMONDS_ARTISTS = 15
const val DIAMONDS_PER_ARTIST = 2
const val DIAMONDS_MAX_PLAYS = 2
const val DIAMONDS_PERIOD = 10L

/** Signature Nova: its size, its three groups, its artist cap and its calendar. */
const val SIGNATURE_SIZE = 30
const val SIGNATURE_PILLARS = 15
const val SIGNATURE_RISING = 9
const val SIGNATURE_DOORS = 6
const val SIGNATURE_PER_ARTIST = 3
const val SIGNATURE_DAYS = 15L
const val SIGNATURE_PERIOD = 10L

/** Artists Hors des Radars keeps, and titles taken from each of them. */
const val HORS_DES_RADARS_ARTISTS = 10
const val HORS_DES_RADARS_TITLES = 3
/** A constellation never runs past this many bridges, and never over one body of listeners. */
const val CONSTELLATION_TITLES = 100
/**
 * Credits that name a collection, not a person: a "Various Artists" bridge would connect the
 * whole library to itself and make every constellation meaningless.
 */
internal val NOT_A_PERSON = setOf("artistes divers", "various artists", "artiste inconnu", "unknown artist")

/** Everything a recipe needs, gathered once. */
data class SmartLibrary(
    val tracks: List<Track>,
    val favourites: Set<String>,
    val events: List<ListenEvent>,
    val albums: List<AlbumGroup>,
    /** Tracks hidden from the whole application. A recipe never brings one back. */
    val hidden: Set<String> = emptySet(),
    val today: LocalDate = LocalDate.now(),
    val zone: ZoneId = ZoneId.systemDefault(),
    /**
     * How the catalogue reads credits: a hand-corrected split, a separated edition, a named
     * release. Constellation needs it because "is this title a feat" is answered on the same
     * credits the artist cards show, never on a second, private reading.
     */
    val choices: CatalogChoices = CatalogChoices(),
    /**
     * The hour the recipes are read at, in [zone].
     *
     * Rendez-Vous is the only one that depends on it: it serves the slot of the day the
     * listener is in. Injected rather than read inside the computation, so the rule can be
     * tested at eight in the morning without waiting for eight in the morning.
     */
    val localHour: Int = LocalTime.now(zone).hour,
)

/** One recipe applied to a library. The list is ordered as its rules produced it. */
data class SmartResult(val recipe: SmartRecipe, val tracks: List<Track>, val note: String = "")

/**
 * How many distinct tracks a recipe yields on a library, without building its cards.
 *
 * Kept out of the view model so the presence rule can be tested on its own, with a real
 * library and no Android: it answers the one question the screen asks of a recipe before
 * deciding to draw anything.
 */
fun holdCount(recipe: SmartRecipe, library: SmartLibrary): Int =
    SmartPlaylists.compute(SmartSpec(recipe), library).tracks.size

/**
 * Constellation: a walk from feat to feat.
 *
 * The listener's rule, in their own example: Rain on Me (Gaga, Ariana) leads to Side to Side
 * (Ariana, Nicki), which leads to Fly (Nicki, Rihanna), and so on. A feat of three or more is a
 * crossroads — every new name it names opens its own path, which is why the list branches.
 *
 * Two things are enforced without exception:
 * - **a bridge always brings at least one name never heard in the chain.** That is the rule the
 *   listener stated ("an artist already found may not appear again") in the only form that also
 *   allows branching: a known artist may serve as a crossroads, never be discovered twice.
 * - **a file is never played twice**, and a solo title is never a bridge.
 */
object Constellation {
    /** One playable title credited to two or more people. */
    class Bridge(val track: Track, val names: List<String>)

    private fun person(name: String): String = name.artistNameKey()

    private fun isPerson(key: String): Boolean = key.isNotBlank() && key !in NOT_A_PERSON

    /**
     * Every title that can carry the walk, credited the way the artist cards read it.
     *
     * The same credits are used for the whole recipe, built once: `forTrack` parses and splits
     * a tag, and doing it per comparison is what froze the app on a large library.
     */
    fun bridges(tracks: List<Track>, choices: CatalogChoices = CatalogChoices()): List<Bridge> {
        // The split is told which names the library already knows, so "A, B" becomes two people
        // exactly as the artist cards show them — never a second, private reading.
        val known = tracks.flatMap { track -> listOf(track.artist) + track.credits.map { it.name } }
            .map { person(it) }.toSet()
        return tracks.mapNotNull { track ->
            val names = ArtistCredits.forTrack(track, choices, known)
                // The title itself: "Emotion (feat. Destiny's Child)" is a real feat even when
                // the artist tag names one person. Only the bracketed part is read, so a song
                // called "Feather" never becomes a guest.
                .map { person(it.name) } + featInTitle(track.title)
            val people = names.filter(::isPerson).distinct()
            if (people.size >= 2) Bridge(track, people) else null
        }
    }

    /** The people a title names, exactly as [bridges] reads them. */
    fun peopleOf(track: Track, choices: CatalogChoices = CatalogChoices()): List<String> =
        ArtistCredits.forTrack(track, choices).map { person(it.name) } + featInTitle(track.title)

    private val bracketed = Regex("(?i)[\\(\\[]\\s*(?:feat\\.?|ft\\.?|featuring|avec)\\s+([^\\)\\]]+)[\\)\\]]")
    private val guestCut = Regex("(?i)\\s+(?:feat\\.?|ft\\.?|featuring|avec)\\s+")

    /**
     * Names written in the title, never the whole title.
     *
     * A file whose title is "Song feat. X" but whose tag lost the guest is a real bridge; a file
     * called "Talk" must not become one. Only the words after `feat.` are read, and the title
     * itself is split on the same separators a credit is (a guest list "X, Y" is two people).
     */
    fun featInTitle(title: String): List<String> {
        val inside = bracketed.find(title)?.groupValues?.get(1)
        val tail = guestCut.split(title, limit = 2).takeIf { it.size == 2 }?.get(1)
        val raw = inside ?: tail ?: return emptyList()
        // The guest list is cut on the same separators a credit is ("X & Y" is two people), and
        // cleaned the way an artist name is: the title carries raw text, not a credit object.
        return ArtistCredits.parse(raw).map { person(it.name) }
    }

    /** One chain as the listener asked to hear it: down to the end, then back up the branches. */
    class Chain(val tracks: List<Track>, val artists: Int)

    private class Walk(val bridges: List<Bridge>) {
        val heard = LinkedHashSet<String>()
        val used = HashSet<String>()
        val path = mutableListOf<Track>()

        /** Names of a bridge that the chain has never heard yet. */
        fun fresh(bridge: Bridge): List<String> = bridge.names.filter { it !in heard }

        /** The artist a bridge is taken from: the bearer already in the chain, if there is one. */
        fun carrier(bridge: Bridge): String? = bridge.names.firstOrNull { it in heard }
    }

    /**
     * The chains of one library, longest first.
     *
     * A library is not a single network: dozens of duos lead nowhere else, and one lone chain
     * would throw them away — the listener asked for all of them, longest first.
     *
     * The split is on **artists actually connected**, never on what a greedy walk failed to
     * consume: a title whose two names are both already found is not an island, it is a bridge
     * that brings nobody new, and making it a list of its own would present a name twice.
     */
    fun chains(bridges: List<Bridge>): List<Chain> {
        val parent = HashMap<String, String>()
        fun root(name: String): String {
            // Path compression, iterative: a component can hold hundreds of names.
            var current = name
            while (parent[current] != current) current = parent[current] ?: current
            var walk = name
            while (parent[walk] != walk) { val next = parent[walk] ?: walk; parent[walk] = current; walk = next }
            return parent[current] ?: current
        }
        fun link(a: String, b: String) {
            val ra = root(a)
            val rb = root(b)
            if (ra != rb) parent[ra] = rb
        }
        bridges.forEach { bridge ->
            bridge.names.forEach { if (it !in parent) parent[it] = it }
            bridge.names.drop(1).forEach { link(bridge.names.first(), it) }
        }
        val groups = bridges.groupBy { root(it.names.first()) }.values
        val out = groups.mapNotNull { group -> bestChain(group)?.let { Chain(it.path.toList(), it.heard.size) } }
            .filter { it.tracks.isNotEmpty() }
        // Longest first, then a fixed order: the same library always yields the same playlist,
        // and a list that reorders itself on every opening looks broken.
        return out.sortedWith(compareByDescending<Chain> { it.tracks.size }.thenByDescending { it.artists })
    }

    /**
     * The best chain a set of bridges can give, by trying every starting point.
     *
     * Starting from the most-listened title is what a greedy walk does, and it was measured to
     * halve the result on the listener's own example (three titles instead of six). Every artist
     * that carries a bridge is therefore tried; the one that travels furthest wins, and a tie
     * keeps the first in a stable order.
     */
    private fun bestChain(bridges: List<Bridge>): Walk? {
        // Indexed once per component: a linear scan per step would make a few thousand titles
        // quadratic, which is what froze the playlists tab in 0.8.13.
        val at = HashMap<String, MutableList<Bridge>>()
        bridges.forEach { bridge -> bridge.names.forEach { at.getOrPut(it) { mutableListOf() } += bridge } }
        val seeds = bridges.flatMap { it.names }.distinct().sorted()
        var best: Walk? = null
        seeds.forEach { seed ->
            val walk = Walk(bridges).also { w ->
                w.heard += seed
                // Forward first: the walk follows one new name at a time, and never turns back
                // by itself. Every crossroads it leaves is remembered in `heard`.
                descends(w, at, seed)
                // Then back up, most recent first: the listener asked for "down to the end, then
                // up again". A name is only worth resuming while it can still reach somebody new.
                var rounds = 0
                while (rounds++ < w.heard.size + 1 && w.heard.any { name -> opens(w, at, name) }) {
                    val next = w.heard.lastOrNull { name -> opens(w, at, name) } ?: break
                    val before = w.path.size
                    descends(w, at, next)
                    if (w.path.size == before) break
                }
            }
            if (best == null || walk.path.size > best.path.size) best = walk
        }
        return best
    }

    /** True when a bridge can still be taken from this name and brings somebody new. */
    private fun opens(w: Walk, at: Map<String, MutableList<Bridge>>, name: String): Boolean =
        at[name].orEmpty().any { bridge -> bridge.track.id !in w.used && w.fresh(bridge).isNotEmpty() }

    /**
     * Down one branch to its end: from [from], take a fresh bridge while one exists.
     *
     * A two-step look keeps a three-artist feat from gulping the chain: a bridge whose only
     * partners are all dead ends is passed over when a bridge that leads on is available. That
     * single check was measured to turn two titles into six on the listener's own example.
     */
    private fun descends(w: Walk, at: Map<String, MutableList<Bridge>>, from: String) {
        var cursor = from
        var guard = 0
        while (guard++ < 10_000) {
            val options = at[cursor].orEmpty().filter { bridge ->
                bridge.track.id !in w.used && w.fresh(bridge).isNotEmpty()
            }
            if (options.isEmpty()) return
            val chosen = options.maxByOrNull { bridge ->
                // The walk only follows ONE name — the first new one — so the look-ahead is read
                // there. Counting every name of a trio made the trio win over a duo that led on,
                // and that was measured to cut a four-title chain down to three.
                val next = w.fresh(bridge).firstOrNull()
                val ahead = next?.let { name ->
                    at[name].orEmpty().count { other -> other.track.id !in w.used && other !== bridge && w.fresh(other).isNotEmpty() }
                } ?: 0
                // Then a quiet preference for a two-person feat: a trio reads like a reunion, a
                // duo reads like a conversation.
                ahead * 10 + if (bridge.names.size == 2) 1 else 0
            } ?: return
            // Read once, BEFORE the names are marked as heard: the walk continues from the first
            // new name, and the others wait as crossroads on other paths.
            val brought = w.fresh(chosen)
            val step = brought.firstOrNull() ?: return
            w.used += chosen.track.id
            w.path += chosen.track
            // This line is the whole rule: every name the bridge brings becomes "already found",
            // and no later step may present it again. Without it the freshness test never fails,
            // and the walk loops on itself — 100 titles of the same three files.
            w.heard += brought
            cursor = step
        }
    }
}

object SmartPlaylists {

    /** Days between an instant's local calendar day and today, in the phone's zone. */
    private fun LocalDate.daysBefore(at: Long, zone: ZoneId): Long =
        java.time.temporal.ChronoUnit.DAYS.between(Instant.ofEpochMilli(at).atZone(zone).toLocalDate(), this)

    /** Distinct tracks, never the same file twice, in the order the groups were given. */
    private fun unique(vararg groups: List<Track>): List<Track> {
        val seen = mutableSetOf<String>()
        // `flatten` has no overload for an array of lists: flatMap says the same thing.
        return groups.flatMap { it }.filter { track -> seen.add(track.id) }
    }

    private fun playsOf(library: SmartLibrary): Map<String, Int> =
        library.events.groupingBy { it.trackId }.eachCount()

    private fun historyOf(library: SmartLibrary): Map<String, List<Long>> =
        library.events.groupBy { it.trackId }.mapValues { (_, events) -> events.map { it.at } }

    /**
     * Diamants Cachés: two quiet titles from each of the 15 favourite artists.
     *
     * Favourites are read over 45 days, the last 30 counting double. As for Signature Nova,
     * the list is read as of the start of the current 10-day period.
     */
    private fun hiddenGems(all: List<Track>, library: SmartLibrary): List<Track> {
        fun ago(event: ListenEvent) = library.today.daysBefore(event.at, library.zone)
        val oldest = library.events.maxOfOrNull { ago(it) } ?: return emptyList()
        // The day of the first listen is day 1.
        val opening = DIAMONDS_DAYS - 1L
        if (oldest < opening) return emptyList()
        val period = (oldest - opening) / DIAMONDS_PERIOD
        val offset = (oldest - opening) % DIAMONDS_PERIOD
        val ages = library.events.groupBy({ it.trackId }, { ago(it) - offset })
            .mapValues { (_, days) -> days.filter { it >= 1 } }

        fun artist(track: Track) =
            Constellation.peopleOf(track, library.choices).firstOrNull()?.artistNameKey() ?: track.artistKey
        val byArtist = all.groupBy { artist(it) }.filterKeys { it.isNotBlank() && it !in NOT_A_PERSON }
        val scores = byArtist.mapValues { (_, tracks) ->
            var score = 0
            for (track in tracks) {
                val days = ages[track.id].orEmpty()
                // A listen of the last 30 days is in both counts, so it weighs double.
                score += days.count { it <= 45 } + days.count { it <= 30 }
            }
            score
        }
        val favourites = scores.filterValues { it > 0 }.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(DIAMONDS_ARTISTS).map { it.key }

        // Never played first, then once, then twice; each group rotates from period to period.
        val picks = favourites.map { name ->
            val quiet = byArtist.getValue(name).filter { ages[it.id].orEmpty().size <= DIAMONDS_MAX_PLAYS }
                .sortedWith(compareBy<Track> { it.title.normalized() }.thenBy { it.id })
                .groupBy { ages[it.id].orEmpty().size }.toSortedMap()
            quiet.values.flatMap { group ->
                val shift = ((period * DIAMONDS_PER_ARTIST) % group.size).toInt()
                group.drop(shift) + group.take(shift)
            }.take(DIAMONDS_PER_ARTIST)
        }
        // One title of each artist, then the second ones.
        return (0 until DIAMONDS_PER_ARTIST).flatMap { round -> picks.mapNotNull { it.getOrNull(round) } }
    }

    /**
     * Signature Nova: 15 pillars, 9 rising titles, 6 doors, three titles per artist.
     *
     * The list is read as of the start of the current 10-day period, so it holds still for
     * the whole period. The first period opens 15 days after the first listen.
     */
    private fun signatureNova(all: List<Track>, library: SmartLibrary): List<Track> {
        fun ago(event: ListenEvent) = library.today.daysBefore(event.at, library.zone)
        val oldest = library.events.maxOfOrNull { ago(it) } ?: return emptyList()
        // The day of the first listen is day 1.
        val opening = SIGNATURE_DAYS - 1
        if (oldest < opening) return emptyList()
        val period = (oldest - opening) / SIGNATURE_PERIOD
        // Days between today and the day this period opened.
        val offset = (oldest - opening) % SIGNATURE_PERIOD
        // Age of each listen seen from that day: 1 is the day before; later listens are ignored.
        val ages = library.events.groupBy({ it.trackId }, { ago(it) - offset })
            .mapValues { (_, days) -> days.filter { it >= 1 } }
        fun count(track: Track, range: LongRange) = ages[track.id].orEmpty().count { it in range }
        val baseDays = (minOf(30L, oldest - offset) - SIGNATURE_PERIOD).coerceAtLeast(1)

        val recent = all.associate { it.id to count(it, 1L..SIGNATURE_PERIOD) }
        val month = all.associate { it.id to count(it, 1L..30L) }
        val ranked = all.filter { month.getValue(it.id) > 0 }
            .sortedByDescending { month.getValue(it.id) + recent.getValue(it.id) }
        val rise = ranked.associate { track ->
            val before = month.getValue(track.id) - recent.getValue(track.id)
            track.id to recent.getValue(track.id).toDouble() / SIGNATURE_PERIOD - before.toDouble() / baseDays
        }
        val rising = ranked.filter { recent.getValue(it.id) >= 2 && rise.getValue(it.id) > 0 }
            .sortedByDescending { rise.getValue(it.id) }

        // A feat counts for its first credited artist.
        fun artist(track: Track) =
            Constellation.peopleOf(track, library.choices).firstOrNull()?.artistNameKey() ?: track.artistKey
        val rank = ranked.map { artist(it) }.distinct().withIndex().associate { it.value to it.index }
        val unexplored = all.filter { artist(it) in rank && ages[it.id].orEmpty().size <= 1 }
            .sortedWith(compareBy({ ages[it.id].orEmpty().size }, { rank.getValue(artist(it)) }, { it.id }))
        // Rotated at each period so the same doors are not offered twice in a row.
        val shift = if (unexplored.isEmpty()) 0 else ((period * SIGNATURE_DOORS) % unexplored.size).toInt()
        val doorPool = unexplored.drop(shift) + unexplored.take(shift)

        val taken = mutableSetOf<String>()
        val perArtist = mutableMapOf<String, Int>()
        fun pick(pool: List<Track>, wanted: Int, cap: Int): List<Track> {
            val out = mutableListOf<Track>()
            for (track in pool) {
                if (out.size >= wanted) break
                val who = artist(track)
                if (track.id in taken || (perArtist[who] ?: 0) >= cap) continue
                taken.add(track.id)
                perArtist[who] = (perArtist[who] ?: 0) + 1
                out.add(track)
            }
            return out
        }

        val pillars = pick(ranked, SIGNATURE_PILLARS, SIGNATURE_PER_ARTIST).toMutableList()
        val climbers = pick(rising, SIGNATURE_RISING, SIGNATURE_PER_ARTIST)
        val doors = pick(doorPool, SIGNATURE_DOORS, SIGNATURE_PER_ARTIST)
        // Missing places go to more pillars; the artist cap only loosens when nothing else fits.
        val rest = ranked + doorPool
        var cap = SIGNATURE_PER_ARTIST
        while (taken.size < SIGNATURE_SIZE) {
            pillars += pick(rest, SIGNATURE_SIZE - taken.size, cap)
            if (rest.all { it.id in taken }) break
            cap++
        }

        // Five pillars, three climbers, two doors in every ten; then keep one artist apart.
        val queues = listOf(pillars, climbers, doors).map { ArrayDeque(it) }
        val mixed = mutableListOf<Track>()
        while (queues.any { it.isNotEmpty() }) {
            for (slot in intArrayOf(0, 1, 0, 2, 0, 1, 0, 2, 0, 1)) queues[slot].removeFirstOrNull()?.let(mixed::add)
        }
        val ordered = mutableListOf<Track>()
        while (mixed.isNotEmpty()) {
            val last = ordered.lastOrNull()?.let { artist(it) }
            val next = mixed.indexOfFirst { artist(it) != last }.coerceAtLeast(0)
            ordered.add(mixed.removeAt(next))
        }
        return ordered
    }

    fun compute(spec: SmartSpec, library: SmartLibrary): SmartResult {
        // Enforced here as well as in the caller: no recipe can surface a hidden file.
        val all = playableTracks(library.tracks, library.hidden)
        // Looked up once, never scanned: a linear search per listen event is what made the
        // screen stop answering on a library of a few thousand titles.
        val byId = all.associateBy { it.id }
        val plays = playsOf(library)
        val history = historyOf(library)
        val limit = spec.params.limit
        fun List<Track>.cap() = if (limit != null && limit > 0) take(limit) else this

        return when (spec.recipe) {
            SmartRecipe.SIGNATURE_NOVA -> {
                val result = signatureNova(all, library)
                SmartResult(spec.recipe, result.cap(), "Votre son du moment, renouvelé tous les 10 jours.")
            }

            SmartRecipe.DIAMANTS_CACHES -> {
                val result = hiddenGems(all, library)
                SmartResult(spec.recipe, result.cap(),
                    "Les titres discrets de vos artistes préférés, renouvelés tous les 10 jours.")
            }

            SmartRecipe.COUP_DE_FOUDRE -> {
                // The best 56 hours of each title, anywhere in the history.
                val bursts = crushBursts(library.events)
                val hits = all.filter { it.id in bursts }
                    .sortedWith(
                        compareByDescending<Track> { bursts.getValue(it.id).listens }
                            .thenByDescending { bursts.getValue(it.id).at }
                            .thenBy { it.id },
                    )
                val open = hits.size >= CRUSH_TITLES
                SmartResult(spec.recipe, if (open) hits.take(spec.params.limit ?: CRUSH_SIZE) else emptyList(),
                    if (open) "Vos titres les plus réécoutés en 56 heures."
                    else "${hits.size} titre(s) sur $CRUSH_TITLES écouté(s) au moins $BURST_TARGET fois en 56 heures.")
            }

            SmartRecipe.RETOUR_DE_FLAMME -> {
                val state = flameState(all, library.events, library.today, library.zone, library.choices)
                SmartResult(spec.recipe, if (state.open) state.tracks.take(spec.params.limit ?: FLAME_SIZE) else emptyList(),
                    if (state.open) "Vos anciennes passions à rallumer."
                    else "${state.tracks.size} titre(s) sur $FLAME_OPENING.")
            }

            SmartRecipe.RENDEZ_VOUS -> {
                val moment = momentOf(library.localHour)
                val found = rendezVous(all, library.events, library.today, moment, library.choices)
                val open = found.size >= moment.opening
                SmartResult(spec.recipe, if (open) found.take(spec.params.limit ?: RENDEZ_SIZE) else emptyList(),
                    "${moment.label} · ${moment.from} h – ${moment.until} h")
            }

            SmartRecipe.HORS_DES_RADARS -> {
                val found = forgottenArtists(all, library.events, library.today, library.zone, library.choices)
                val open = found.size >= RADAR_OPENING
                val result = if (open) found.take(HORS_DES_RADARS_ARTISTS).flatten() else emptyList()
                SmartResult(spec.recipe, result.cap(),
                    if (open) "Des artistes que vous avez perdus de vue."
                    else "${found.size} artiste(s) sur $RADAR_OPENING.")
            }

            SmartRecipe.CONSTELLATION -> {
                val result = constellationVoyage(all, library.events, library.today, library.zone, library.choices)
                val artists = result.flatMap { Constellation.peopleOf(it, library.choices) }.distinct().size
                SmartResult(spec.recipe, result.cap(),
                    if (result.isEmpty()) "Aucun feat dans votre bibliothèque : elle relie des artistes, et un titre solo n’est pas un pont."
                    else "Votre constellation · ${result.size} feat(s) · $artists artiste(s)")
            }

            SmartRecipe.BACKSTAGE_PASS -> {
                val result = backstage(all, library.events, library.today, library.zone, library.choices)
                SmartResult(spec.recipe, result.cap(), "Les autres versions de vos morceaux.")
            }

            SmartRecipe.TERRAIN_D_ENTENTE -> {
                val first = all.filter { it.id == spec.params.seed || it.artistKey == spec.params.seed }
                val second = all.filter { it.id == spec.params.second || it.artistKey == spec.params.second }
                if (first.isEmpty() || second.isEmpty()) {
                    SmartResult(spec.recipe, emptyList(), "Choisissez deux références locales avant de générer cette liste.")
                } else {
                    val oneArtists = first.map { it.artistKey }.toSet()
                    val twoArtists = second.map { it.artistKey }.toSet()
                    val one = all.filter { it.artistKey in oneArtists }
                    val two = all.filter { it.artistKey in twoArtists }
                    val common = all.filter { it.artistKey in oneArtists && it.artistKey in twoArtists }
                    val result = unique(common, one, two).take(30)
                    SmartResult(spec.recipe, result,
                        if (common.isEmpty()) "Aucun point commun fiable : revoyez les références plutôt que de mélanger."
                        else "${common.size} titre(s) commun(s), ${one.size} et ${two.size} dans chaque univers.")
                }
            }

            SmartRecipe.TRIPTYQUE -> {
                val found = triptychs(all, library.events, library.today, library.zone, library.choices)
                SmartResult(spec.recipe, found.flatten().cap(),
                    if (found.isEmpty()) "Aucun trio pour l’instant." else "${found.size} triptyque(s) : hier, aujourd’hui, demain.")
            }

            SmartRecipe.ODYSSEE_NOVA -> SmartResult(spec.recipe, odyssey(all, library, spec.params.seed),
                "Prologue, Élan, Détour, Apogée, Finale.")

            SmartRecipe.CAMELEON -> SmartResult(spec.recipe, chameleon(all, library, spec.params.second),
                "Réagissez avec 👍 ou 👎 sous chaque titre.")

            SmartRecipe.ATLAS_NOVA -> SmartResult(spec.recipe,
                atlasOrder(atlasTracks(all, library.choices), emptySet(), library.events.groupingBy { it.trackId }.eachCount()),
                "Votre bibliothèque à explorer, territoire par territoire.")

            SmartRecipe.PASSERELLE -> {
                val parts = spec.params.second.split('|')
                val found = passage(all, library, spec.params.seed, parts[0], parts.getOrNull(1)?.toIntOrNull() ?: 0)
                SmartResult(spec.recipe, found.tracks,
                    if (found.tracks.isEmpty()) "Aucun chemin entre ces deux titres." else found.links.joinToString("\n"))
            }

            // A kept recipe whose method is not validated returns nothing and says why. It is
            // never approximated: a plausible list would be worse than no list.
            else -> SmartResult(spec.recipe, emptyList(),
                "Recette retenue au niveau du concept. Sa méthode de calcul n’est pas validée : aucun résultat n’est inventé.")
        }
    }

    /** What a new list needs before it can be saved, in the order the tour asks for it. */
    fun missing(spec: SmartSpec): String? = when (spec.recipe) {
        SmartRecipe.TERRAIN_D_ENTENTE ->
            if (spec.params.seed.isBlank() || spec.params.second.isBlank()) "Deux références locales sont nécessaires." else null
        else -> null
    }

    fun newId(): String = "smart:${java.util.UUID.randomUUID()}"
}
