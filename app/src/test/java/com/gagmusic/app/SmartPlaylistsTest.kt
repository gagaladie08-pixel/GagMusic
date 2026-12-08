package com.gagmusic.app

import com.gagmusic.app.data.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The recipes implement only what the design validated.
 *
 * Each test pins one acquired setting: the 90-day window, the 14-day silence, the 0-to-5 plays
 * range, the 30-title ceiling, the refusal to fill a list that cannot be filled, and the fact
 * that a recipe with no validated method returns nothing rather than something plausible.
 */
class SmartPlaylistsTest {
    private val zone: ZoneId = ZoneId.of("Europe/Paris")
    private val today: LocalDate = LocalDate.of(2026, 11, 27)

    private fun track(id: String, artist: String = "A", title: String = "T$id", album: String = "Al", albumId: Long = 1) =
        Track(id, title, artist, album, albumId, artist, 200_000, 0, 2020, id.toIntOrNull() ?: 1, "$id.mp3", 1, "audio/mpeg")

    private fun event(trackId: String, days: Long, hour: Int = 12): ListenEvent {
        val at = today.minusDays(days).atStartOfDay(zone).plusHours(hour.toLong()).toInstant().toEpochMilli()
        val local = Instant.ofEpochMilli(at).atZone(zone)
        return ListenEvent(0, trackId, at, zone.id, local.toLocalDate().toString(), local.hour)
    }

    private fun library(tracks: List<Track>, events: List<ListenEvent> = emptyList(), favourites: Set<String> = emptySet(),
                        albums: List<AlbumGroup> = emptyList()) =
        SmartLibrary(tracks, favourites, events, albums, today = today, zone = zone)

    // ---- Diamants Cachés -----------------------------------------------------------

    @Test
    fun `huit ecoutes exclut un titre et la fenetre est de quatorze jours`() {
        val songs = listOf(track("1"), track("2"), track("3"))
        // "1" is the most played artist's title with eight plays: above five, so excluded.
        val events = listOf(
            event("1", 0), event("2", 0), event("3", 0),
        ) + (1..8).map { event("1", 10L + it) } +
            (1..3).map { event("2", 10L + it) } +
            // Track 3 is played three times, but one of them is 5 days ago: excluded.
            listOf(event("3", 5))
        val result = SmartPlaylists.compute(SmartSpec(SmartRecipe.DIAMANTS_CACHES), library(songs, events))
        assertEquals(listOf("2"), result.tracks.map { it.id })
    }

    // ---- Retour de Flamme ----------------------------------------------------------

    @Test
    fun `cinq ecoutes il y a un a trois mois sans rien depuis quatorze jours`() {
        val songs = listOf(track("1"), track("2"))
        // Track 1: five plays between 30 and 92 days, nothing recent.
        val one = (1..5).map { event("1", 40L + it) }
        // Track 2: same, but also played 3 days ago.
        val two = (1..5).map { event("2", 40L + it) } + event("2", 3)
        val result = SmartPlaylists.compute(SmartSpec(SmartRecipe.RETOUR_DE_FLAMME), library(songs, one + two))
        assertEquals(listOf("1"), result.tracks.map { it.id })
    }

    @Test
    fun `quatre ecoutes ne suffisent pas`() {
        val songs = listOf(track("1"))
        val events = (1..4).map { event("1", 40L + it) }
        assertTrue(SmartPlaylists.compute(SmartSpec(SmartRecipe.RETOUR_DE_FLAMME), library(songs, events)).tracks.isEmpty())
    }

    // ---- Signature Nova ------------------------------------------------------------

    @Test
    fun `signature nova ne repete jamais un fichier`() {
        // A favourite that is also its artist's top title must appear once, not three times.
        val songs = listOf(track("1"), track("2"))
        val events = (1..3).map { event("1", 2L) }
        val result = SmartPlaylists.compute(
            SmartSpec(SmartRecipe.SIGNATURE_NOVA),
            library(songs, events, favourites = setOf("1")),
        )
        assertEquals(result.tracks.size, result.tracks.map { it.id }.distinct().size)
    }

    @Test
    fun `le plafond de trente titres est applique quand la recette en a un`() {
        val songs = (1..40).map { track("$it") }
        val events = songs.map { event(it.id, 1) }
        val capped = SmartPlaylists.compute(SmartSpec(SmartRecipe.SIGNATURE_NOVA, SmartParams(limit = 30)), library(songs, events))
        assertTrue("attendu 30 au plus, reçu ${capped.tracks.size}", capped.tracks.size <= 30)
    }

    // ---- Hors des Radars -----------------------------------------------------------

    @Test
    fun `trois titres au maximum par artiste`() {
        val songs = (1..6).map { track("$it", artist = "Discret") } + track("9", artist = "Populaire")
        val events = (1..20).map { event("9", 2L) }
        val result = SmartPlaylists.compute(SmartSpec(SmartRecipe.HORS_DES_RADARS), library(songs, events))
        assertEquals(3, result.tracks.count { it.artist == "Discret" })
    }

    // ---- Panorama ------------------------------------------------------------------

    @Test
    fun `un representant par sortie et le plus ecoute gagne`() {
        // Two separate editions, one of which holds two titles: the most played title represents it.
        val songs = listOf(track("1", album = "X", albumId = 1), track("2", album = "X", albumId = 1), track("3", album = "Y", albumId = 2))
        val albums = albumGroups(songs, CatalogChoices(separated = setOf(songs[0].editionKey, songs[2].editionKey)))
        val events = listOf(event("1", 1), event("2", 1), event("2", 2))
        val result = SmartPlaylists.compute(SmartSpec(SmartRecipe.PANORAMA), library(songs, events, albums = albums))
        assertEquals("une sortie, un titre", albums.size, result.tracks.size)
        // "2" is played twice against once for "1": it represents its release, and "1" is absent.
        assertEquals(listOf("2", "3").sorted(), result.tracks.map { it.id }.sorted())
    }

    @Test
    fun `un titre masque ne revient jamais dans une recette`() {
        val songs = listOf(track("1"), track("2"))
        val events = (1..5).map { event("1", 40L + it) }
        val visible = SmartPlaylists.compute(SmartSpec(SmartRecipe.RETOUR_DE_FLAMME), library(songs, events))
        val masked = SmartPlaylists.compute(
            SmartSpec(SmartRecipe.RETOUR_DE_FLAMME),
            SmartLibrary(songs, emptySet(), events, emptyList(), hidden = setOf("1")),
        )
        assertEquals(listOf("1"), visible.tracks.map { it.id })
        assertTrue("un masqué ne doit pas ressortir", masked.tracks.isEmpty())
    }

    // ---- Ce qui n'est pas validé n'est pas inventé ---------------------------------

    @Test
    fun `une recette sans methode validee ne rend rien et le dit`() {
        val songs = listOf(track("1"))
        SmartRecipe.later.forEach { recipe ->
            val result = SmartPlaylists.compute(SmartSpec(recipe), library(songs, listOf(event("1", 1))))
            assertTrue("${recipe.title} ne doit rien rendre", result.tracks.isEmpty())
            assertTrue("${recipe.title} doit expliquer", result.note.contains("pas validée"))
        }
    }

    @Test
    fun `terrain d entente refuse de generer sans deux references`() {
        val songs = listOf(track("1"), track("2", artist = "B"))
        val result = SmartPlaylists.compute(SmartSpec(SmartRecipe.TERRAIN_D_ENTENTE), library(songs))
        assertTrue(result.tracks.isEmpty())
        assertTrue(result.note.contains("références"))
    }

    @Test
    fun `la memorisation de la recette survit a un aller-retour de base`() {
        // The codec is exercised through the real database in the instrumented suite; here the
        // rule that matters is that an unknown recipe name reads back as no recipe at all.
        assertEquals(null, SmartRecipe.fromName("NOPE"))
        assertEquals(SmartRecipe.RETOUR_DE_FLAMME, SmartRecipe.fromName("RETOUR_DE_FLAMME"))
    }

    @Test
    fun `onze recettes sont implementables et six restent au concept`() {
        assertEquals(11, SmartRecipe.available.size)
        assertEquals(6, SmartRecipe.later.size)
        assertEquals(17, SmartRecipe.entries.size)
    }
}
