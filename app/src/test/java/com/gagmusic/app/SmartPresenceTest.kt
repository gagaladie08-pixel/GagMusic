package com.gagmusic.app

import com.gagmusic.app.data.BURST_TARGET
import com.gagmusic.app.data.SmartPending
import com.gagmusic.app.data.SmartReadiness
import com.gagmusic.app.data.SmartRecipe
import com.gagmusic.app.data.recipeAvailable
import com.gagmusic.app.data.recipeMissingReason
import com.gagmusic.app.data.recipePendingReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A smart playlist appears by itself, or not at all.
 *
 * These tests pin the promise made to the user: nothing to create, nothing to name, and never a
 * card that opens on an empty list. A brand-new library must show nothing; a library that has
 * been listened to must show what it can honour.
 */
class SmartPresenceTest {

    private val empty = SmartReadiness()

    /** A library used long enough for every dated recipe, with a title that struck once. */
    private val used = SmartReadiness(
        playable = 40, listened = 25, listens = 120, favourites = 6, releases = 12, artists = 9,
        daysOfData = 30, bestBurst = BURST_TARGET, feats = 6,
    )

    @Test
    fun `une bibliotheque vierge n affiche aucune intelligente`() {
        SmartRecipe.available.forEach { recipe ->
            assertFalse("${recipe.title} ne doit pas apparaître", recipeAvailable(recipe, empty))
        }
    }

    @Test
    fun `une bibliotheque ecoutee affiche les recettes qu elle peut tenir`() {
        listOf(
            SmartRecipe.SIGNATURE_NOVA, SmartRecipe.DIAMANTS_CACHES, SmartRecipe.COUP_DE_FOUDRE,
            SmartRecipe.RETOUR_DE_FLAMME, SmartRecipe.RENDEZ_VOUS, SmartRecipe.HORS_DES_RADARS,
            SmartRecipe.CONSTELLATION, SmartRecipe.BACKSTAGE_PASS, SmartRecipe.TRIPTYQUE,
        ).forEach { assertTrue("${it.title} devrait apparaître", recipeAvailable(it, used)) }
    }

    @Test
    fun `signature nova attend quinze jours et dix titres sans exiger de favori`() {
        val ready = used.copy(favourites = 0, daysOfData = 15, listened = 10)
        assertTrue(recipeAvailable(SmartRecipe.SIGNATURE_NOVA, ready))
        assertFalse(recipeAvailable(SmartRecipe.SIGNATURE_NOVA, ready.copy(daysOfData = 14)))
        assertFalse(recipeAvailable(SmartRecipe.SIGNATURE_NOVA, ready.copy(listened = 9)))
    }

    @Test
    fun `panorama est abandonnee et ne rend ni carte ni liste`() {
        // Abandoned with the listener, not waiting: no card at all, not even a greyed one, and
        // no walk through the library. A recipe nobody wants must not keep a place in the tab.
        assertFalse(recipeAvailable(SmartRecipe.PANORAMA, used.copy(releases = 12)))
        assertEquals(null, recipePendingReason(SmartRecipe.PANORAMA, used))
        assertTrue(SmartRecipe.PANORAMA in SmartRecipe.later)
    }

    @Test
    fun `constellation exige un feat et pas seulement des artistes`() {
        // A library of three thousand solo titles has thousands of artists and not one bridge:
        // the card must stay away instead of opening on an empty walk.
        assertFalse(recipeAvailable(SmartRecipe.CONSTELLATION, used.copy(feats = 0)))
        assertTrue(recipeAvailable(SmartRecipe.CONSTELLATION, used.copy(feats = 1)))
        val pending = recipePendingReason(SmartRecipe.CONSTELLATION, used.copy(feats = 0)) as SmartPending.Waiting
        assertTrue(pending.reason.contains("feat"))
    }

    @Test
    fun `une recette sans methode validee n apparait jamais`() {
        SmartRecipe.later.forEach { recipe ->
            assertFalse("${recipe.title} doit rester invisible", recipeAvailable(recipe, used))
            // Not even a greyed card: a concept has nothing to promise, and a grid of them is
            // the dead screen that was removed in 0.8.10.
            assertTrue("${recipe.title} ne doit pas avoir de carte grisee", recipePendingReason(recipe, used) == null)
        }
    }

    @Test
    fun `terrain d entente attend ses deux references`() {
        // It was kept, but it cannot compute itself: showing it would demand a creation flow,
        // which is exactly what was refused.
        assertFalse(recipeAvailable(SmartRecipe.TERRAIN_D_ENTENTE, used))
    }

    // ---- Les délais et les seuils arretes avec l'utilisateur ---------------------

    @Test
    fun `diamants caches attend trente jours d ecoute`() {
        assertFalse(recipeAvailable(SmartRecipe.DIAMANTS_CACHES, used.copy(daysOfData = 29)))
        assertTrue(recipeAvailable(SmartRecipe.DIAMANTS_CACHES, used.copy(daysOfData = 30)))
        // A library with no listen at all cannot rank artists, however old it claims to be.
        assertFalse(recipeAvailable(SmartRecipe.DIAMANTS_CACHES, used.copy(listens = 0)))
    }

    @Test
    fun `rendez vous attend quinze jours d ecoute`() {
        assertFalse(recipeAvailable(SmartRecipe.RENDEZ_VOUS, used.copy(daysOfData = 14)))
        assertTrue(recipeAvailable(SmartRecipe.RENDEZ_VOUS, used.copy(daysOfData = 15)))
    }

    @Test
    fun `hors des radars attend quinze jours d ecoute`() {
        assertFalse(recipeAvailable(SmartRecipe.HORS_DES_RADARS, used.copy(daysOfData = 14)))
        assertTrue(recipeAvailable(SmartRecipe.HORS_DES_RADARS, used.copy(daysOfData = 15)))
    }

    @Test
    fun `coup de foudre attend dix ecoutes dans les quarante-huit heures`() {
        assertFalse(recipeAvailable(SmartRecipe.COUP_DE_FOUDRE, used.copy(bestBurst = 9)))
        assertTrue(recipeAvailable(SmartRecipe.COUP_DE_FOUDRE, used.copy(bestBurst = 10)))
        // A library listened to for years without a single burst is still not ready.
        assertFalse(recipeAvailable(SmartRecipe.COUP_DE_FOUDRE, used.copy(bestBurst = 0, listens = 5000)))
    }

    @Test
    fun `une carte grisee dit combien de jours il reste`() {
        val pending = recipePendingReason(SmartRecipe.DIAMANTS_CACHES, used.copy(daysOfData = 18))
        assertTrue(pending is SmartPending.Waiting)
        assertTrue((pending as SmartPending.Waiting).reason.contains("12 jour"))
        val rendez = recipePendingReason(SmartRecipe.RENDEZ_VOUS, used.copy(daysOfData = 6))
        assertTrue((rendez as SmartPending.Waiting).reason.contains("9 jour"))
    }

    @Test
    fun `une carte grisee de coup de foudre compte les ecoutes`() {
        val pending = recipePendingReason(SmartRecipe.COUP_DE_FOUDRE, used.copy(bestBurst = 7)) as SmartPending.Waiting
        assertTrue(pending.reason.contains("7"))
        assertTrue(pending.reason.contains("10"))
    }

    @Test
    fun `une recette prete n a pas de carte grisee`() {
        SmartRecipe.available.forEach { recipe ->
            if (recipeAvailable(recipe, used)) assertTrue(
                "${recipe.title} ne doit pas etre grisee",
                recipePendingReason(recipe, used) == null,
            )
        }
    }

    @Test
    fun `chaque absence est expliquee en clair`() {
        SmartRecipe.available.forEach { recipe ->
            val reason = recipeMissingReason(recipe, empty)
            assertTrue("${recipe.title} doit expliquer son absence", reason.isNotBlank())
            assertTrue("${recipe.title} ne doit pas parler technique", !reason.contains("requête") && !reason.contains("null"))
        }
    }
}
