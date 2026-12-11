package com.gagmusic.app.data

/**
 * When a smart playlist exists.
 *
 * The user's rule, taken literally: smart playlists are not created and not named. They carry
 * the name of their recipe and appear by themselves as soon as their conditions are met — and
 * disappear again when those conditions no longer hold. There is nothing to save, nothing to
 * delete, and no "empty playlist" to clean up.
 *
 * Kept pure so the one decision that governs the whole screen is testable without a database.
 */

/** What a library can offer a recipe, computed once per library change. */
data class SmartReadiness(
    /** Tracks that can be played: permission granted, not hidden, long enough. */
    val playable: Int = 0,
    /** Distinct tracks with at least one validated listen. */
    val listened: Int = 0,
    /** Validated listens, all tracks together. */
    val listens: Int = 0,
    /** Favourited tracks. */
    val favourites: Int = 0,
    /** Local releases after edition regrouping; zero when the library has no album at all. */
    val releases: Int = 0,
    /** Distinct artists with at least one track. */
    val artists: Int = 0,
)

/**
 * True when [recipe] has everything it needs to produce something on this library.
 *
 * Each threshold is the smallest quantity the recipe genuinely *reads*, never a taste about the
 * result: Signature Nova needs one favourite and some history, Diamants Cachés needs artists
 * with listens, Panorama needs releases, and a two-universe recipe cannot exist with one artist.
 * Nothing is shown rather than showing a card that would open on an empty list.
 */
fun recipeAvailable(recipe: SmartRecipe, readiness: SmartReadiness): Boolean = when (recipe) {
    SmartRecipe.SIGNATURE_NOVA -> readiness.favourites > 0 && readiness.listens > 0
    SmartRecipe.DIAMANTS_CACHES -> readiness.listens > 0 && readiness.listened > 0
    SmartRecipe.COUP_DE_FOUDRE -> (readiness.favourites > 0 || readiness.listens > 0) && readiness.playable > 0
    SmartRecipe.RETOUR_DE_FLAMME -> readiness.listens > 0
    SmartRecipe.RENDEZ_VOUS -> readiness.listens > 0
    SmartRecipe.HORS_DES_RADARS -> readiness.artists > 0 && readiness.listens > 0
    SmartRecipe.PANORAMA -> readiness.releases > 0
    SmartRecipe.CONSTELLATION -> readiness.artists > 1
    SmartRecipe.BACKSTAGE_PASS -> readiness.playable > 0
    // Two references must be chosen: it cannot appear on its own, only once its settings exist.
    SmartRecipe.TERRAIN_D_ENTENTE -> false
    SmartRecipe.TRIPTYQUE -> readiness.artists > 0 && readiness.listens > 0
    // A recipe whose method is not validated is never "available": it would open on nothing.
    else -> false
}

/**
 * What to do for a recipe that is still absent.
 *
 * Written in the second person and naming the missing ingredient, never a technical count: the
 * screen says "add one track to your hearts", not "favourites = 0".
 *
 * The branch is always on whether the library has *any* evidence at all, because the same
 * recipe can be missing for a different reason on a library that is already used.
 */
fun recipeMissingReason(recipe: SmartRecipe, readiness: SmartReadiness): String = when (recipe) {
    SmartRecipe.SIGNATURE_NOVA ->
        if (readiness.favourites == 0) "Ajoutez un morceau au cœur : la recette part de vos favoris."
        else "Écoutez quelques morceaux un peu : elle mêle favoris, habitués et titres moins explorés."
    SmartRecipe.DIAMANTS_CACHES ->
        if (readiness.listens == 0) "Écoutez de la musique un moment : elle cherche parmi vos artistes les plus écoutés."
        else "Aucun artiste n’a encore assez d’écoutes pour être interrogé."
    SmartRecipe.COUP_DE_FOUDRE ->
        if (readiness.playable == 0) "Aucun titre local disponible pour l’instant."
        else "Mettez un morceau au cœur, ou écoutez-en quelques-uns : elle part de vos goûts."
    SmartRecipe.RETOUR_DE_FLAMME -> "Écoutez de la musique : elle retrouve ce que vous écoutiez il y a un à trois mois."
    SmartRecipe.RENDEZ_VOUS -> "Écoutez à différentes heures : elle apprend ce qui revient à la même heure que maintenant."
    SmartRecipe.HORS_DES_RADARS ->
        if (readiness.artists == 0) "Aucun artiste dans la bibliothèque pour l’instant."
        else "Écoutez de la musique : elle met en avant les artistes que vous délaissez."
    SmartRecipe.PANORAMA -> "Aucune sortie locale à représenter : il faut au moins un album, un EP ou un single."
    SmartRecipe.CONSTELLATION -> "Il faut au moins deux artistes, avec un crédit commun vérifié, pour tracer un parcours."
    SmartRecipe.BACKSTAGE_PASS -> "Aucun titre local dont les métadonnées déclarent une version live, acoustique ou remix."
    SmartRecipe.TERRAIN_D_ENTENTE -> "Cette recette demande deux artistes à relier : elle n’apparaît pas d’elle-même."
    SmartRecipe.TRIPTYQUE -> "Écoutez de la musique : un trio demande un favori, un titre rare et un jamais joué du même artiste."
    else -> "Recette retenue au niveau du concept : sa méthode de calcul n’est pas validée, donc elle n’apparaît pas."
}
