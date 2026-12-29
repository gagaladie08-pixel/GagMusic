package com.gagmusic.app.data

/**
 * When a smart playlist exists, and why it does not yet.
 *
 * The user's rule, taken literally: smart playlists are not created and not named. They carry
 * the name of their recipe and appear by themselves as soon as their conditions are met — and
 * disappear again when those conditions no longer hold.
 *
 * A recipe that is not ready is not hidden either: the playlists screen shows it greyed, with
 * the reason in plain words ("dans 12 jours", "7 écoutes sur 10"). A greyed card is only
 * written for a verified recipe: a recipe still at concept level gets none, exactly as the
 * user asked — showing a list of concepts is the dead screen of 0.8.10.
 *
 * Kept pure so every threshold is testable without a database.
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
    /** Days between the oldest validated listen and today, capped at the window read. */
    val daysOfData: Int = 0,
    /** Titles listened to at least [BURST_TARGET] times within 56 hours. */
    val crushes: Int = 0,
    /** Titles in Retour de Flamme today, and whether its card is open. */
    val flames: Int = 0,
    val flamesOpen: Boolean = false,
    /** Titles keeping their appointment at the current moment, and how many open the card. */
    val meetings: Int = 0,
    val meetingsNeeded: Int = 8,
    /** Artists loved, then not heard for thirty days. */
    val forgotten: Int = 0,
    /** Titles of the current Constellation voyage. */
    val voyage: Int = 0,
    /** Titles Backstage Pass can serve today. */
    val versions: Int = 0,
    /** Trios Triptyque shows today. */
    val triptychs: Int = 0,
    val odyssey: Int = 0,
    val chameleon: Int = 0,
    val passage: Int = 0,
    /** Titles credited to two people or more: what a constellation travels on. */
    val feats: Int = 0,
    /** Titles held by an Atlas Nova territory. */
    val atlas: Int = 0,
)

/** Days of history a recipe needs before it can even be counted. */
const val DIAMONDS_DAYS = 30
const val RENDEZ_VOUS_DAYS = 15
/** Hors des Radars reads a month of listening before calling an artist forgotten. */
const val HORS_DES_RADARS_DAYS = 30
/** Distinct titles Signature Nova needs before it is worth showing. */
const val SIGNATURE_MIN_TITLES = 10
/** Coup de Foudre: listens within one window, titles needed to open, size of the list. */
const val BURST_TARGET = 10
const val BURST_WINDOW_MS = 56L * 60 * 60 * 1000
const val CRUSH_TITLES = 10
const val CRUSH_SIZE = 30

/** The most listens a title got inside one window, and when that run ended. */
data class Burst(val listens: Int, val at: Long)

/** Every title that reached [BURST_TARGET], with its best window. */
fun crushBursts(events: List<ListenEvent>): Map<String, Burst> =
    events.groupBy { it.trackId }.mapNotNull { (id, plays) ->
        val times = plays.map { it.at }.sorted()
        var first = 0
        var best = Burst(0, 0L)
        for (last in times.indices) {
            while (times[last] - times[first] > BURST_WINDOW_MS) first++
            val count = last - first + 1
            if (count >= best.listens) best = Burst(count, times[last])
        }
        if (best.listens >= BURST_TARGET) id to best else null
    }.toMap()

/**
 * True when [recipe] has everything it needs to produce something on this library.
 *
 * Each threshold is the smallest quantity the recipe genuinely *reads*, never a taste about the
 * result. The two dated recipes wait for the history they measure; a burst recipe waits for
 * its burst. Nothing is shown ready rather than showing a card that would open on an empty list.
 */
fun recipeAvailable(recipe: SmartRecipe, readiness: SmartReadiness): Boolean = when (recipe) {
    SmartRecipe.SIGNATURE_NOVA -> readiness.daysOfData >= SIGNATURE_DAYS && readiness.listened >= SIGNATURE_MIN_TITLES
    SmartRecipe.DIAMANTS_CACHES -> readiness.listens > 0 && readiness.daysOfData >= DIAMONDS_DAYS
    SmartRecipe.COUP_DE_FOUDRE -> readiness.crushes >= CRUSH_TITLES
    SmartRecipe.RETOUR_DE_FLAMME -> readiness.flamesOpen
    SmartRecipe.RENDEZ_VOUS -> readiness.listens > 0 && readiness.daysOfData >= RENDEZ_VOUS_DAYS &&
        readiness.meetings >= readiness.meetingsNeeded
    SmartRecipe.HORS_DES_RADARS -> readiness.daysOfData >= HORS_DES_RADARS_DAYS && readiness.forgotten >= RADAR_OPENING
    SmartRecipe.CONSTELLATION -> readiness.voyage >= VOYAGE_OPENING
    SmartRecipe.BACKSTAGE_PASS -> readiness.versions >= BACKSTAGE_OPENING
    // Two references must be chosen: it cannot appear on its own, only once its settings exist.
    SmartRecipe.TERRAIN_D_ENTENTE -> false
    SmartRecipe.TRIPTYQUE -> readiness.triptychs > 0
    SmartRecipe.ODYSSEE_NOVA -> readiness.odyssey > 0
    SmartRecipe.CAMELEON -> readiness.chameleon >= 10
    SmartRecipe.PASSERELLE -> readiness.passage > 0
    SmartRecipe.ATLAS_NOVA -> readiness.atlas > 0
    // A recipe whose method is not validated never gets a card, greyed or not.
    else -> false
}

/** A recipe that is not ready yet, or not ready at all: what to tell about it. */
sealed interface SmartPending {
    /** The user has to listen more, and the sentence says for how long or how much. */
    data class Waiting(val reason: String) : SmartPending
    /** The recipe needs a choice the user has not made (two references for Terrain d'Entente). */
    data class NeedsChoice(val reason: String) : SmartPending
}

/**
 * Why a card is greyed, written in the second person and naming what is missing.
 *
 * The awaited duration is computed from what the library already holds, so the sentence counts
 * down instead of repeating "not enough data": a number that moves is what makes waiting
 * believable, a sentence that never changes looks like a bug.
 */
fun recipePendingReason(recipe: SmartRecipe, readiness: SmartReadiness): SmartPending? = when {
    // A recipe that is ready has nothing to explain, whatever its counters say: the two
    // questions are answered in one place so a card can never be both ready and greyed.
    recipeAvailable(recipe, readiness) -> null
    else -> pendingReasonOf(recipe, readiness)
}

private fun pendingReasonOf(recipe: SmartRecipe, readiness: SmartReadiness): SmartPending? = when (recipe) {
    SmartRecipe.DIAMANTS_CACHES -> {
        val left = DIAMONDS_DAYS - readiness.daysOfData
        when {
            readiness.listens == 0 -> SmartPending.Waiting("Écoutez de la musique : il lui faut 30 jours d’écoute pour choisir vos artistes.")
            left > 0 -> SmartPending.Waiting("Encore $left jour(s) d’écoute : elle se fonde sur les 30 derniers jours.")
            else -> SmartPending.Waiting("Aucun titre à proposer pour l’instant.")
        }
    }
    SmartRecipe.SIGNATURE_NOVA -> {
        val left = SIGNATURE_DAYS - readiness.daysOfData
        SmartPending.Waiting(
            when {
                readiness.listens == 0 -> "Écoutez de la musique : il lui faut 15 jours d’écoute."
                left > 0 -> "Dans $left jour(s) : elle attend 15 jours de données."
                else -> "${readiness.listened} titre(s) écouté(s) sur $SIGNATURE_MIN_TITLES."
            },
        )
    }
    SmartRecipe.RENDEZ_VOUS -> {
        val left = RENDEZ_VOUS_DAYS - readiness.daysOfData
        when {
            readiness.listens == 0 -> SmartPending.Waiting("Écoutez de la musique : elle apprend à quelle heure revient chaque titre.")
            left > 0 -> SmartPending.Waiting("Encore $left jour(s) d’écoute avant de connaître vos rendez-vous.")
            else -> SmartPending.Waiting("${readiness.meetings} titre(s) sur ${readiness.meetingsNeeded} : $RENDEZ_REQUIRED jours d’écoute sur 30 à ce moment de la journée.")
        }
    }
    SmartRecipe.COUP_DE_FOUDRE -> SmartPending.Waiting(
        "${readiness.crushes} titre(s) sur $CRUSH_TITLES : il faut $BURST_TARGET écoutes d’un titre en 56 heures.",
    )
    SmartRecipe.RETOUR_DE_FLAMME -> SmartPending.Waiting(
        "${readiness.flames} titre(s) sur $FLAME_OPENING : $FLAME_PASSION écoutes en $FLAME_DAYS jours, puis $FLAME_DAYS jours sans l’écouter.",
    )
    SmartRecipe.BACKSTAGE_PASS -> SmartPending.Waiting(
        "${readiness.versions} autre(s) version(s) sur $BACKSTAGE_OPENING : live, acoustique, remix ou démo.",
    )
    SmartRecipe.TRIPTYQUE -> SmartPending.Waiting(
        "Il attend un artiste : un titre délaissé après $TRIPTYCH_PASSION écoutes, puis un autre écouté chaque jour pendant $TRIPTYCH_WINDOW jours.",
    )
    SmartRecipe.ODYSSEE_NOVA -> SmartPending.Waiting("Elle attend 30 jours d’écoute et au moins 3 titres pour chacun des cinq actes.")
    SmartRecipe.CAMELEON -> SmartPending.Waiting("${readiness.chameleon} titre(s) sur 10 écoutés 3 fois, après 15 jours d’écoute.")
    SmartRecipe.PASSERELLE -> SmartPending.Waiting("Aucun chemin pour l’instant : il faut des feats reliés et un titre oublié depuis 30 jours.")
    SmartRecipe.CONSTELLATION -> SmartPending.Waiting(
        if (readiness.feats == 0 && readiness.playable > 0)
            "Aucun feat dans votre bibliothèque : elle relie deux artistes, et un titre solo n’est pas un pont."
        else "${readiness.voyage} titre(s) enchaîné(s) sur $VOYAGE_OPENING : il lui faut plus de feats reliés.",
    )
    SmartRecipe.HORS_DES_RADARS -> {
        val left = HORS_DES_RADARS_DAYS - readiness.daysOfData
        SmartPending.Waiting(
            when {
                readiness.listens == 0 -> "Écoutez de la musique : elle cherche les artistes que vous avez perdus de vue."
                left > 0 -> "Encore $left jour(s) d’écoute avant de pouvoir perdre un artiste de vue."
                else -> "${readiness.forgotten} artiste(s) sur $RADAR_OPENING sans écoute depuis $RADAR_SILENCE jours."
            },
        )
    }
    SmartRecipe.TERRAIN_D_ENTENTE -> SmartPending.NeedsChoice("Cette recette demande deux artistes à relier : elle n’apparaît pas d’elle-même.")
    // A verified recipe that simply has nothing to show right now.
    else -> if (recipe.implemented) SmartPending.Waiting("Rien à proposer pour l’instant : elle attend encore de la matière.") else null
}

/**
 * What to do for a recipe that is still absent, in one sentence.
 *
 * Kept for the screens that only need the sentence; the greyed card uses [recipePendingReason]
 * so it can also explain a choice.
 */
fun recipeMissingReason(recipe: SmartRecipe, readiness: SmartReadiness): String =
    when (val pending = recipePendingReason(recipe, readiness)) {
        is SmartPending.Waiting -> pending.reason
        is SmartPending.NeedsChoice -> pending.reason
        null -> "Recette retenue au niveau du concept : sa méthode de calcul n’est pas validée, donc elle n’apparaît pas."
    }
