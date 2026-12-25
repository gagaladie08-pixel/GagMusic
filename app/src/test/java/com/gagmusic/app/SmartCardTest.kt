package com.gagmusic.app

import com.gagmusic.app.data.SmartLibrary
import com.gagmusic.app.data.SmartPlaylists
import com.gagmusic.app.data.SmartRecipe
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.recipeAvailable
import com.gagmusic.app.data.holdCount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * A recipe with no result is a card that opens on nothing.
 *
 * The screen used to decide from the ingredients alone: a library with one heart and one
 * listen showed "Retour de Flamme" even when the recipe found no title to put in it — the
 * "0 titres" card the reader saw. These tests pin the rule that closes that hole: what counts
 * is what the recipe actually yields, computed before any card is drawn.
 */
class SmartCardTest {
    private val zone: ZoneId = ZoneId.of("Europe/Paris")
    private val today: LocalDate = LocalDate.of(2026, 11, 27)

    private fun track(id: String, artist: String = "A", album: String = "Al") =
        Track(id, "T$id", artist, album, 1, artist, 200_000, 0, 2020, id.toIntOrNull() ?: 1, "$id.mp3", 1, "audio/mpeg")

    private fun library(tracks: List<Track>) =
        SmartLibrary(tracks, emptySet(), emptyList(), emptyList(), today = today, zone = zone)

    @Test
    fun `un ingredient present ne suffit pas si la recette ne rend rien`() {
        // One local title is enough for "Backstage Pass" to be available as a recipe, but no
        // title claims a live or acoustic version: the card must not be drawn at all.
        val songs = listOf(track("1", "A"), track("2", "B"))
        val books = library(songs)
        assertTrue("la recette a bien de quoi travailler", recipeAvailable(SmartRecipe.BACKSTAGE_PASS, readinessOf(songs).copy(versions = 8)))
        assertEquals("mais elle ne rend aucun titre", 0, holdCount(SmartRecipe.BACKSTAGE_PASS, books))
    }

    @Test
    fun `une recette qui rend des titres les compte`() {
        val songs = listOf(track("1").copy(title = "T1 (Live)"), track("2"))
        val count = holdCount(SmartRecipe.BACKSTAGE_PASS, library(songs))
        assertEquals(1, count)
    }

    @Test
    fun `un fichier masque ne reapparait dans aucune recette`() {
        // The live title is the only one that qualifies, and it is hidden: nothing is left.
        val songs = listOf(track("1").copy(title = "T1 (Live)"), track("2"))
        val books = SmartLibrary(songs, emptySet(), emptyList(), emptyList(), setOf("1"), today = today, zone = zone)
        assertEquals(0, holdCount(SmartRecipe.BACKSTAGE_PASS, books))
    }

    @Test
    fun `une liste vide de titres ne compte pour aucune recette`() {
        val books = library(emptyList())
        SmartRecipe.available.forEach { recipe ->
            assertEquals("${recipe.title} ne peut rien rendre", 0, holdCount(recipe, books))
        }
    }

    @Test
    fun `une recette au concept ne rend jamais de titre meme avec une grande bibliotheque`() {
        val songs = (1..40).map { track("$it", "Artiste $it") }
        val books = library(songs)
        SmartRecipe.later.forEach { recipe ->
            assertEquals("${recipe.title} reste au concept", 0, holdCount(recipe, books))
        }
    }

    /** The readiness of a library read the same way the view model reads it. */
    private fun readinessOf(songs: List<Track>) = com.gagmusic.app.data.SmartReadiness(
        playable = songs.size,
        listened = 0,
        listens = 0,
        favourites = 0,
        releases = 0,
        artists = songs.map { it.artistKey }.distinct().size,
    )

    @Test
    fun `les ingredients suffisent mais le resultat est vide, donc pas de carte`() {
        // The counters say Retour de Flamme is open, but on this library nothing was ever
        // a passion, so the recipe renders nothing: the screen
        // must not draw a card for it, whatever its counters say.
        val songs = listOf(track("1"))
        val readiness = com.gagmusic.app.data.SmartReadiness(playable = 1, listened = 1, listens = 3, artists = 1, flamesOpen = true)
        assertTrue("les ingredients sont bien la", recipeAvailable(SmartRecipe.RETOUR_DE_FLAMME, readiness))
        assertEquals("mais rien a ecouter", 0, holdCount(SmartRecipe.RETOUR_DE_FLAMME, library(songs)))
    }
}
