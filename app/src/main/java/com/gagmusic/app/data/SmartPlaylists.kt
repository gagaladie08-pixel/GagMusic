package com.gagmusic.app.data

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
        "30 titres maximum : 10 favoris, 10 souvent écoutés, 10 moins explorés d’artistes familiers. Écoutes récentes sur 30 jours, jamais le même fichier deux fois.",
        true,
    ),
    DIAMANTS_CACHES(
        "Diamants Cachés",
        "Chez vos 15 artistes les plus écoutés sur 30 jours : leurs titres les moins écoutés, les jamais lancés compris. 50 titres au maximum, recalculés à chaque ouverture.",
        true,
    ),
    COUP_DE_FOUDRE(
        "Coup de Foudre",
        "Les titres que vous avez réécoutés au moins 10 fois dans les 48 heures qui ont suivi leur première écoute, les plus réécoutés d’abord. 50 au maximum.",
        true,
    ),
    RETOUR_DE_FLAMME(
        "Retour de Flamme",
        "Au moins 5 écoutes il y a 1 à 3 mois, et plus rien depuis 14 jours.",
        true,
    ),
    RENDEZ_VOUS(
        "Rendez-Vous",
        "Le rendez-vous du moment : quatre créneaux de 6 heures, et les titres qui reviennent dans celui-ci au moins un jour sur trois, sur 30 jours. 25 au maximum.",
        true,
    ),
    HORS_DES_RADARS(
        "Hors des Radars",
        "Jusqu’à 10 artistes parmi les moins écoutés sur 30 jours, 3 titres maximum par artiste. Seuls les artistes déjà écoutés au moins une fois, puis délaissés, entrent ; à égalité, tous les ex æquo sont gardés.",
        true,
    ),
    PANORAMA(
        "Panorama",
        "Un représentant par album, EP ou mixtape local, éditions regroupées comptées une seule fois : le plus écouté, sinon le premier de l’album.",
        true,
    ),
    CONSTELLATION(
        "Constellation",
        "Un parcours à partir d’un artiste, 10 titres au maximum, sans revenir sur un artiste déjà visité.",
        true,
    ),
    BACKSTAGE_PASS(
        "Backstage Pass",
        "Les versions live, acoustiques et remixes que les métadonnées déclarent.",
        true,
    ),
    TERRAIN_D_ENTENTE(
        "Terrain d’Entente",
        "Deux ensembles de références : 10 titres communs, 10 du premier univers, 10 du second. Un titre commun ne compte qu’une fois.",
        true,
    ),
    TRIPTYQUE(
        "Triptyque",
        "Pour chaque artiste : un titre apprécié, un discret, un jamais joué. Seuls les trios complets sont gardés.",
        true,
    ),
    PASSERELLE("Passerelle", "Deux titres de départ et d’arrivée reliés par un artiste, un crédit ou un genre commun.", false),
    ODYSSEE_NOVA("Odyssée Nova", "25 titres en cinq actes : Prologue, Élan, Détour, Apogée, Finale.", false),
    CAMELEON("Caméléon", "Une liste qui s’ajuste après chaque « Plus comme ça » ou « Moins de ça ».", false),
    ATLAS_NOVA("Atlas Nova", "Un découpage par artistes, par albums locaux ou par genres renseignés.", false),
    RESONANCE("Résonance", "Une proximité sonore avec 1 à 3 morceaux de référence.", false),
    FIL_ROUGE("Fil Rouge", "Des titres dont les paroles développent réellement un même thème.", false),
    ;

    companion object {
        fun fromName(name: String): SmartRecipe? = entries.firstOrNull { it.name == name }
        val available: List<SmartRecipe> get() = entries.filter { it.implemented }
        val later: List<SmartRecipe> get() = entries.filterNot { it.implemented }
    }
}

/** Artists Hors des Radars keeps, and titles taken from each of them. */
const val HORS_DES_RADARS_ARTISTS = 10
const val HORS_DES_RADARS_TITLES = 3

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
                val familiar = all.filter { track ->
                    history[track.id].orEmpty().any { library.today.daysBefore(it, library.zone) in 0..30 }
                }.groupingBy { it.artistKey }.eachCount().entries
                    .sortedByDescending { it.value }.take(8).map { it.key }.toSet()
                val favourites = all.filter { it.id in library.favourites }
                val known = all.filter { it.artistKey in familiar }.sortedByDescending { plays[it.id] ?: 0 }
                val least = known.sortedBy { plays[it.id] ?: 0 }
                val result = unique(favourites, known, least)
                SmartResult(spec.recipe, result.cap(),
                    "${favourites.size} favori(s), ${known.size} souvent écouté(s), ${least.size} moins exploré(s).")
            }

            SmartRecipe.DIAMANTS_CACHES -> {
                // The fifteen artists actually played over the last 30 days: a current taste,
                // not a two-year-old ranking. Then their least played titles — a title never
                // launched counts, and that is exactly what a hidden gem is.
                val top = library.events.filter { library.today.daysBefore(it.at, library.zone) in 0..30 }
                    .mapNotNull { event -> byId[event.trackId]?.artistKey }
                    .filter { it.isNotBlank() }
                    .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
                    .take(15).map { it.key }.toSet()
                val result = all.filter { it.artistKey in top }
                    // Least played first, then a fixed order so the same library always gives
                    // the same list: an order that moves on its own would look like a bug.
                    .sortedWith(compareBy<Track> { plays[it.id] ?: 0 }.thenBy { it.artistKey }.thenBy { it.title.normalized() })
                SmartResult(spec.recipe, result.take(spec.params.limit ?: 50),
                    if (top.isEmpty()) "Aucun artiste écouté sur 30 jours : cette recette n’a rien à interroger."
                    else "${top.size} artiste(s) parmi les plus écoutés sur 30 jours · ${result.size} titre(s) à explorer.")
            }

            SmartRecipe.COUP_DE_FOUDRE -> {
                // The burst, not the total: the ten listens that follow the first one, within
                // forty-eight hours. A title played once a week for a year is a habit; a title
                // played ten times in two days is what struck the listener.
                val windowMs = 48L * 60 * 60 * 1000
                val firstSeen = mutableMapOf<String, Long>()
                val burst = mutableMapOf<String, Int>()
                history.forEach { (id, times) ->
                    val start = times.minOrNull() ?: return@forEach
                    firstSeen[id] = start
                    burst[id] = times.count { it - start in 0..windowMs }
                }
                val hits = all.mapNotNull { track -> burst[track.id]?.takeIf { it >= 10 }?.let { track to it } }
                    .sortedWith(
                        compareByDescending<Pair<Track, Int>> { it.second }
                            .thenByDescending { firstSeen[it.first.id] ?: 0L },
                    )
                    .map { it.first }
                SmartResult(spec.recipe, hits.take(spec.params.limit ?: 50),
                    if (hits.isEmpty()) "Aucun titre n’a encore été écouté dix fois dans les 48 h qui ont suivi sa découverte."
                    else "${hits.size} titre(s) écouté(s) dix fois ou plus dans leurs 48 premières heures.")
            }

            SmartRecipe.RETOUR_DE_FLAMME -> {
                val result = all.filter { track ->
                    val times = history[track.id].orEmpty()
                    times.count { library.today.daysBefore(it, library.zone) in 30..92 } >= 5 &&
                        times.none { library.today.daysBefore(it, library.zone) <= 14 }
                }
                SmartResult(spec.recipe, result.cap())
            }

            SmartRecipe.RENDEZ_VOUS -> {
                // Four slots of six hours, on the phone's clock. What is looked for is fidelity,
                // never volume: a title has to come back on one day out of three. Counting
                // listens instead is what Coup de Foudre does — the two must not say the same.
                val slot = library.localHour.coerceIn(0, 23) / 6
                val from = slot * 6
                val until = from + 6
                // Days of data, capped at the thirty-day window: a library read on its first
                // day cannot ask a title to come back ten times.
                val oldest = library.events.maxOfOrNull { library.today.daysBefore(it.at, library.zone) } ?: -1L
                val availableDays = (oldest + 1).coerceIn(0L, 30L)
                val required = ((availableDays + 2) / 3).toInt().coerceAtLeast(1)
                val days = mutableMapOf<String, MutableSet<String>>()
                val playsThere = mutableMapOf<String, Int>()
                library.events.forEach { event ->
                    if (event.localHour !in from until until) return@forEach
                    if (library.today.daysBefore(event.at, library.zone) !in 0..30) return@forEach
                    if (byId[event.trackId] == null) return@forEach
                    days.getOrPut(event.trackId) { mutableSetOf() }.add(event.localDate)
                    playsThere[event.trackId] = (playsThere[event.trackId] ?: 0) + 1
                }
                val result = days.entries
                    .filter { (_, seen) -> seen.size >= required }
                    .sortedWith(
                        compareByDescending<Map.Entry<String, MutableSet<String>>> { it.value.size }
                            .thenByDescending { playsThere[it.key] ?: 0 },
                    )
                    .mapNotNull { (id, _) -> byId[id] }
                SmartResult(spec.recipe, result.take(spec.params.limit ?: 25),
                    "${from} h – ${until} h · au moins un jour sur trois" +
                        if (availableDays > 0) " ($required jour(s) sur $availableDays)" else "")
            }

            SmartRecipe.HORS_DES_RADARS -> {
                // The thirty-day window, not the whole history: an artist heard twice a week
                // two years ago is not a current habit. "Hors des radars" is a title you
                // listened to and then lost sight of, so an artist never launched at all is
                // not a forgotten one — it was never there — and stays out.
                val recent = library.events.filter { library.today.daysBefore(it.at, library.zone) in 0..30 }
                val playsRecent = recent.groupingBy { it.trackId }.eachCount()
                val perArtist = all.filter { it.artistKey.isNotBlank() }.groupBy { it.artistKey }
                val ranked = perArtist.entries
                    // An artist is read here only if one of its titles was played once in the
                    // window: that is the only way an artist can "fall off the radar".
                    .filter { (_, tracks) -> tracks.any { (playsRecent[it.id] ?: 0) > 0 } }
                    .map { (artist, tracks) -> artist to tracks.sumOf { playsRecent[it.id] ?: 0 } }
                    .sortedWith(compareBy<Pair<String, Int>> { it.second }.thenBy { it.first })
                val wanted = HORS_DES_RADARS_ARTISTS
                // A tie at the tenth rank is kept whole rather than cut by library order: the
                // card must not settle by chance what the recipe promised to report.
                val frontier = ranked.take(wanted).lastOrNull()?.second
                val chosen = if (frontier == null) emptyList()
                else ranked.takeWhile { it.second < frontier } + ranked.filter { it.second == frontier }
                val extra = (chosen.size - wanted).coerceAtLeast(0)
                val result = chosen.flatMap { (artist, _) ->
                    perArtist[artist].orEmpty()
                        // Least played first, then a fixed order: the same library always
                        // gives the same list, and a title never launched here is included.
                        .sortedWith(compareBy<Track> { playsRecent[it.id] ?: 0 }.thenBy { it.title.normalized() })
                        .take(HORS_DES_RADARS_TITLES)
                }
                SmartResult(spec.recipe, result,
                    when {
                        chosen.isEmpty() -> "Aucun artiste écouté sur 30 jours : elle a besoin d’un artiste à perdre de vue."
                        else -> "${chosen.size} artiste(s) parmi les moins écoutés sur 30 jours · ${result.size} titre(s) à redécouvrir." +
                            if (extra > 0) " Égalité au seuil : ${chosen.size} artistes gardés au lieu de $wanted, plutôt que de trancher." else ""
                    })
            }

            SmartRecipe.PANORAMA -> {
                // One representative per release, and the regrouped editions count once because
                // the album list is already the grouped one.
                // The representative is the most played title; on a tie the earliest track wins,
                // so the same album always yields the same title instead of a moving one.
                val result = library.albums.mapNotNull { album ->
                    album.tracks.sortedWith(
                        compareByDescending<Track> { plays[it.id] ?: 0 }.thenBy { if (it.number > 0) it.number else Int.MAX_VALUE },
                    ).firstOrNull()
                }
                SmartResult(spec.recipe, result.cap(),
                    "${library.albums.size} sortie(s) locale(s), éditions regroupées comptées une fois.")
            }

            SmartRecipe.CONSTELLATION -> {
                val seed = spec.params.seed.takeIf { it.isNotBlank() }
                    ?: all.sortedByDescending { plays[it.id] ?: 0 }.firstOrNull()?.artistKey.orEmpty()
                val visited = mutableSetOf(seed)
                val picked = mutableListOf<Track>()
                picked += all.filter { it.artistKey == seed }.sortedByDescending { plays[it.id] ?: 0 }.take(3)
                var frontier = seed
                while (picked.size < 10) {
                    // A neighbour is an artist actually credited on a file with the previous one:
                    // a collaboration is read, never guessed.
                    val next = all.firstOrNull { track ->
                        track.artistKey.isNotBlank() && track.artistKey !in visited &&
                            ArtistCredits.forTrack(track, CatalogChoices()).any { it.name.artistNameKey() == frontier }
                    } ?: break
                    visited += next.artistKey
                    picked += all.filter { it.artistKey == next.artistKey }
                        .sortedByDescending { plays[it.id] ?: 0 }.take(2)
                    frontier = next.artistKey
                }
                val result = picked.distinctBy { it.id }.take(10)
                SmartResult(spec.recipe, result,
                    if (result.size < 10) "Parcours arrêté à ${result.size} : plus aucun crédit commun vérifié ne mène ailleurs."
                    else "10 titres, ${visited.size} artiste(s) visité(s).")
            }

            SmartRecipe.BACKSTAGE_PASS -> {
                // "Identified reliably" means the tags say so. Nothing is guessed from audio, and
                // no file is merged or renamed.
                val marker = Regex("(?i)(\\blive\\b|\\bacoustic\\b|\\bacoustique\\b|remix|\\bdemo\\b|in concert)")
                val result = all.filter { marker.containsMatchIn(it.title) || marker.containsMatchIn(it.album) }
                SmartResult(spec.recipe, result.cap(), "${result.size} version(s) déclarée(s) par les métadonnées.")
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
                val groups = all.groupBy { it.artistKey }
                val result = groups.flatMap { (_, tracks) ->
                    val loved = tracks.firstOrNull { it.id in library.favourites }
                    val rare = tracks.firstOrNull { (plays[it.id] ?: 0) in 1..2 }
                    val never = tracks.firstOrNull { (plays[it.id] ?: 0) == 0 }
                    if (loved != null && rare != null && never != null) listOf(loved, rare, never) else emptyList()
                }
                SmartResult(spec.recipe, result.cap(),
                    if (result.isEmpty()) "Aucun trio complet : il faut, pour un même artiste, un favori, un titre écouté rarement et un jamais joué."
                    else "${result.size / 3} trio(s) complet(s) sur ${groups.size} artiste(s).")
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
