package com.gagmusic.app

import com.gagmusic.app.data.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * A title written by hand must change what is read, and nothing else.
 *
 * `DestinÃŠe` is UTF-8 read as Windows-1252 and no repair can recover the `É`, so the fiche lets
 * the reader write it. That correction must not rename the file, must not merge two releases the
 * tags keep apart, and must survive closing the app.
 */
class AlbumDisplayNameTest {
    private fun track(id: String, album: String, albumId: Long = 7) = Track(
        id = id, title = "Titre $id", artist = "DNK", album = album, albumId = albumId, albumArtist = "DNK",
        durationMs = 180_000, dateAdded = 0, year = 2020, number = id.toIntOrNull() ?: 1, fileName = "$id.mp3",
        size = 1, mimeType = "audio/mpeg",
    )

    /** What the database writes: the title to display, and the tag title it replaces. */
    private fun stored(shown: String, known: String) =
        org.json.JSONObject().put("shown", shown).put("known", known).toString()

    @Test
    fun `a correction is displayed instead of the tag value`() {
        val songs = listOf(track("1", "DestinÃŠe Supremacy"), track("2", "DestinÃŠe Supremacy"))
        val edition = albumGroups(songs).single().editions.single()
        val corrected = albumGroups(songs, CatalogChoices(names = mapOf(edition.id to stored("Destinée Supremacy", "DestinÃŠe Supremacy")))).single()
        assertEquals("Destinée Supremacy", corrected.name)
        // The tag value is still there, so "Rétablir" has something to restore.
        assertEquals("DestinÃŠe Supremacy", corrected.representative.name)
        assertEquals("DestinÃŠe Supremacy", edition.name)
    }

    @Test
    fun `correcting both names to the same title is the reader's own fusion`() {
        // Different albums, different ids, no shared release group: two releases, before and after.
        val songs = listOf(track("1", "DestinÃŠe Supremacy", 1), track("2", "Destinee Supremacy", 2))
        assertEquals(2, albumGroups(songs).size)
        val choices = CatalogChoices(
            names = albumGroups(songs).flatMap { it.editions }.associate { it.id to stored("Destinée Supremacy", it.name) },
            knownNames = mapOf("DestinÃŠe Supremacy" to "one", "Destinee Supremacy" to "two"),
        )
        // Naming both releases the same thing, with the same main artist, is a decision the
        // reader took by typing: the two rows become one. Correcting only one merges nothing.
        val renamed = albumGroups(songs, choices)
        assertEquals(1, renamed.size)
        assertEquals("Destinée Supremacy", renamed.single().name)
        assertEquals(2, renamed.single().editions.size)
    }

    @Test
    fun `correcting only one of two names merges nothing`() {
        // The two titles must differ by more than an accent: accents are normalised away before
        // any comparison, so "Destinée" and "Destinee" are the same title on purpose.
        val songs = listOf(track("1", "DestinÃŠe Supremacy", 1), track("2", "Destinee Supremacy II", 2))
        val first = albumGroups(songs).first { it.representative.name.startsWith("Destin") }
        // The tag title is what the database records as `known`, and the edition is the one the
        // card shows: correcting that one must leave the other row alone.
        val choices = CatalogChoices(names = mapOf(first.representative.id to stored("Destinée Supremacy", first.representative.name)))
        val renamed = albumGroups(songs, choices)
        assertEquals(2, renamed.size)
        assertEquals(listOf("Destinee Supremacy II", "Destinée Supremacy"), renamed.map { it.name }.sorted())
    }

    @Test
    fun `a blank correction falls back to the file`() {
        val songs = listOf(track("1", "DestinÃŠe Supremacy"))
        val edition = albumGroups(songs).single().editions.single()
        val group = albumGroups(songs, CatalogChoices(names = mapOf(edition.id to stored("", "DestinÃŠe Supremacy")))).single()
        assertEquals("DestinÃŠe Supremacy", group.name)
        assertNotEquals("", group.name)
    }
}
