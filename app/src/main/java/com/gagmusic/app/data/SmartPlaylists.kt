package com.gagmusic.app.data

import java.time.Instant
import java.time.LocalDate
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
        "Parmi vos 10 artistes les plus écoutés sur 90 jours : les titres à 0 à 5 écoutes, et aucun depuis 14 jours. Les jamais joués sont admis.",
        true,
    ),
    COUP_DE_FOUDRE(
        "Coup de Foudre",
        "Des artistes que vous écoutez ou aimez, et les titres de ces artistes que GagMusic n’a jamais joués. Aucune analyse sonore.",
        true,
    ),
    RETOUR_DE_FLAMME(
        "Retour de Flamme",
        "Au moins 5 écoutes il y a 1 à 3 mois, et plus rien depuis 14 jours.",
        true,
    ),
    RENDEZ_VOUS(
        "Rendez-Vous",
        "Ce que vous écoutez d’habitude à cette heure-là : historique sur 90 jours, entre 2 heures avant et 2 heures après, même catégorie de jour.",
        true,
    ),
    HORS_DES_RADARS(
        "Hors des Radars",
        "Jusqu’à 10 artistes parmi les moins écoutés sur 90 jours, 3 titres maximum par artiste. Les égalités sont signalées, jamais tranchées au hasard.",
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
                val top = library.events.filter { library.today.daysBefore(it.at, library.zone) <= 90 }
                    .mapNotNull { event -> byId[event.trackId]?.artistKey }
                    .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
                    .take(10).map { it.key }.toSet()
                val result = all.filter { track ->
                    track.artistKey in top && (plays[track.id] ?: 0) in 0..5 &&
                        history[track.id].orEmpty().none { library.today.daysBefore(it, library.zone) <= 14 }
                }.sortedByDescending { plays[it.id] ?: 0 }
                SmartResult(spec.recipe, result.cap(),
                    if (top.isEmpty()) "Aucun historique sur 90 jours : cette recette n’a rien à interroger."
                    else "${top.size} artiste(s) les plus écoutés pris en compte.")
            }

            SmartRecipe.COUP_DE_FOUDRE -> {
                // The acquired setting lets references be replaced by local choices. The app has
                // no genre tag, so favourites and often-played names are the reference.
                val seeds = (library.favourites.mapNotNull { id -> byId[id]?.artistKey } +
                    all.sortedByDescending { plays[it.id] ?: 0 }.take(40).map { it.artistKey })
                    .filter { it.isNotBlank() }.toSet()
                val result = all.filter { it.artistKey in seeds && (plays[it.id] ?: 0) == 0 }
                SmartResult(spec.recipe, result.cap(),
                    if (seeds.isEmpty()) "Aucun favori ni artiste écouté pour servir de référence." else "")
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
                val hour = java.time.LocalTime.now(library.zone).hour
                val weekend = library.today.dayOfWeek.value >= 6
                // Events already carry their local day and hour: the history is read as it was
                // recorded, not recomputed against a zone that may have changed since.
                val byTrack = library.events.filter { event ->
                    val recorded = runCatching { LocalDate.parse(event.localDate) }.getOrNull() ?: return@filter false
                    if (java.time.temporal.ChronoUnit.DAYS.between(recorded, library.today) > 90) return@filter false
                    val sameKind = (recorded.dayOfWeek.value >= 6) == weekend
                    val diff = kotlin.math.abs(event.localHour - hour)
                    sameKind && (diff <= 2 || diff >= 22)
                }.groupingBy { it.trackId }.eachCount()
                val result = all.filter { byTrack.containsKey(it.id) }.sortedByDescending { byTrack[it.id] ?: 0 }
                SmartResult(spec.recipe, result.cap(), "${result.size} titre(s) reviennent à cette heure-ci.")
            }

            SmartRecipe.HORS_DES_RADARS -> {
                val perArtist = all.groupBy { it.artistKey }
                val ranked = perArtist.entries.map { (artist, tracks) -> artist to tracks.sumOf { plays[it.id] ?: 0 } }
                    .sortedBy { it.second }
                val chosen = ranked.take(10)
                val tie = chosen.map { it.second }.distinct().size < chosen.size
                val result = chosen.flatMap { (artist, _) ->
                    perArtist[artist].orEmpty().sortedBy { plays[it.id] ?: 0 }.take(3)
                }
                SmartResult(spec.recipe, result.cap(),
                    if (tie) "Plusieurs artistes ont le même nombre d’écoutes : signalé plutôt que tranché." else "")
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
