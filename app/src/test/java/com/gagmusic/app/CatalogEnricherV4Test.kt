package com.gagmusic.app

import com.gagmusic.app.data.CatalogEnricherV4
import com.gagmusic.app.data.CatalogEnricherV4.Candidate
import com.gagmusic.app.data.CatalogEnricherV4.Status
import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogEnricherV4Test {
    private fun status(title: String, artist: String?, foundArtist: String, foundTitle: String) =
        CatalogEnricherV4.evaluate(title, artist, 200, Candidate("test", foundArtist, foundTitle, "", 200)).status

    @Test fun radioEditIsTheSameSong() {
        assertEquals(Status.HIGH, status("Jolie", "Gaulois", "Gaulois", "Jolie (Radio Edit)"))
        assertEquals(Status.HIGH, status("Jolie - Radio Edit", "Gaulois", "Gaulois", "Jolie"))
    }

    @Test fun falsePositivesStayRejected() {
        assertEquals(Status.REJECT, status("Calm Down Remix", "Rema", "Rema", "Calm Down"))
        assertEquals(Status.REJECT, status("Jolie", "Gaulois", "", "Jolie"))
        assertEquals(Status.REJECT, status("Jolie", "Ni", "Nicki Minaj", "Jolie"))
        assertEquals(Status.REJECT, status("Jolie", "Mani", "Armani White", "Jolie"))
    }
}
