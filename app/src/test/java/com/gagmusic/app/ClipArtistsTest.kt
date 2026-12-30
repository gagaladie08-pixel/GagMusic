package com.gagmusic.app

import com.gagmusic.app.data.ClipCredit
import com.gagmusic.app.data.clipArtistViews
import com.gagmusic.app.data.clipArtists
import com.gagmusic.app.data.clipListenKey
import com.gagmusic.app.data.clipStory
import com.gagmusic.app.data.ClipStory
import org.junit.Assert.assertEquals
import org.junit.Test

class ClipArtistsTest {
    private val clips = listOf(
        ClipCredit(1, "Beyoncé, Shakira", "Beautiful Liar"),
        ClipCredit(2, "beyonce", "Halo"),
        ClipCredit(3, "Shakira", "Loca"),
        ClipCredit(4, "", "Unknown"),
    )

    @Test fun `the first artist owns the clip and the others take part`() {
        val artists = clipArtists(clips).associateBy { it.name }
        assertEquals(setOf("Beyoncé", "Shakira"), artists.keys)
        assertEquals(listOf(1L, 2L), artists.getValue("Beyoncé").own)
        assertEquals(listOf(3L), artists.getValue("Shakira").own)
        assertEquals(listOf(1L), artists.getValue("Shakira").guest)
    }

    @Test fun `two videos of one song count its listens once`() {
        val copies = listOf(ClipCredit(1, "Beyoncé", "Halo"), ClipCredit(2, "Beyoncé", "Halo"))
        val keys = copies.associate { it.id to clipListenKey(it.statsTitle, it.artists) }
        val listens = mapOf(clipListenKey("Halo", "Beyoncé") to listOf(10L, 20L, 30L))
        val artist = clipArtists(copies).single()
        assertEquals(3, clipArtistViews(artist, keys, listens))
        assertEquals(2, clipArtistViews(artist, keys, listens, 15L..40L))
    }

    @Test fun `the story of an artist gives its rank and its first and last views`() {
        val artists = clipArtists(clips)
        val keys = clips.associate { it.id to clipListenKey(it.statsTitle, it.artists) }
        val listens = mapOf(
            clipListenKey("Loca", "Shakira") to listOf(5L, 9L),
            clipListenKey("Halo", "Beyoncé") to listOf(1L),
        )
        val beyonce = artists.first { it.name == "Beyoncé" }
        assertEquals(ClipStory(1, 2, 1L, 1L), clipStory(beyonce, artists, keys, listens))
        assertEquals(null, clipStory(beyonce, artists, keys, emptyMap()))
    }
}
