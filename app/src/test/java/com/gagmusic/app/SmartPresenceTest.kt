package com.gagmusic.app

import com.gagmusic.app.data.SmartReadiness
import com.gagmusic.app.data.SmartRecipe
import com.gagmusic.app.data.recipeAvailable
import com.gagmusic.app.data.recipeMissingReason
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

    private val used = SmartReadiness(playable = 40, listened = 25, listens = 120, favourites = 6, releases = 12, artists = 9)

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
            SmartRecipe.PANORAMA, SmartRecipe.CONSTELLATION, SmartRecipe.BACKSTAGE_PASS, SmartRecipe.TRIPTYQUE,
        ).forEach { assertTrue("${it.title} devrait apparaître", recipeAvailable(it, used)) }
    }

    @Test
    fun `sans favori la signature nova ne peut pas tenir sa promesse`() {
        assertFalse(recipeAvailable(SmartRecipe.SIGNATURE_NOVA, used.copy(favourites = 0)))
        // Without a favourite but with history, the recipe still has nothing of what it blends.
        assertFalse(recipeAvailable(SmartRecipe.SIGNATURE_NOVA, used.copy(listens = 0)))
    }

    @Test
    fun `panorama n apparait pas sans sortie locale`() {
        assertFalse(recipeAvailable(SmartRecipe.PANORAMA, used.copy(releases = 0)))
        assertTrue(recipeAvailable(SmartRecipe.PANORAMA, used.copy(releases = 1)))
    }

    @Test
    fun `constellation exige deux artistes pour tracer un parcours`() {
        assertFalse(recipeAvailable(SmartRecipe.CONSTELLATION, used.copy(artists = 1)))
        assertTrue(recipeAvailable(SmartRecipe.CONSTELLATION, used.copy(artists = 2)))
    }

    @Test
    fun `une recette sans methode validee n apparait jamais`() {
        SmartRecipe.later.forEach { recipe ->
            assertFalse("${recipe.title} doit rester invisible", recipeAvailable(recipe, used))
            assertTrue(recipeMissingReason(recipe, used).contains("concept"))
        }
    }

    @Test
    fun `terrain d entente attend ses deux references`() {
        // It was kept, but it cannot compute itself: showing it would demand a creation flow,
        // which is exactly what was refused.
        assertFalse(recipeAvailable(SmartRecipe.TERRAIN_D_ENTENTE, used))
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
