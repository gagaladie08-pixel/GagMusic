package com.gagmusic.app

import com.gagmusic.app.data.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EntenteTest {
    private fun own(prefix: String, count: Int) =
        (1..count).map { EntenteTitle("$prefix titre $it", "$prefix artiste $it", it) }

    private val common = (1..20).map { EntenteTitle("Commun $it", "Groupe $it", it) }
    private val alice = EntenteShare("Alice", common + own("a", 20))
    private val bob = EntenteShare("Bob", common + own("b", 20))

    @Test
    fun `douze titres par personne en quatre quarts`() {
        val list = composeEntente(listOf(alice, bob))
        assertEquals(24, list.size)
        assertEquals(mapOf("Alice" to 12, "Bob" to 12), list.groupingBy { it.owner }.eachCount())
        EntentePart.values().forEach { part -> assertEquals(part.name, 6, list.count { it.part == part }) }
        assertEquals(EntentePart.FAVORIS_COMMUNS, list.first().part)
        assertEquals(24, list.map { it.key }.distinct().size)
    }

    @Test
    fun `sans titre commun les signatures et les decouvertes remplacent`() {
        val list = composeEntente(listOf(EntenteShare("Alice", own("a", 30)), EntenteShare("Bob", own("b", 30))))
        assertEquals(24, list.size)
        assertTrue(list.none { it.part == EntentePart.FAVORIS_COMMUNS })
    }

    @Test
    fun `une personne seule n a pas de liste`() {
        assertTrue(composeEntente(listOf(alice)).isEmpty())
    }

    @Test
    fun `le meme titre est reconnu et le live reste a part`() {
        assertEquals(ententeKey("Halo (Official Video).mp3", "Beyoncé"), ententeKey("halo", "Beyonce"))
        assertNotEquals(ententeKey("Halo (Live)", "Beyonce"), ententeKey("Halo", "Beyonce"))
    }

    @Test
    fun `un arrivant s ajoute apres le titre en cours sans recalcul`() {
        val list = composeEntente(listOf(alice, bob))
        val joined = joinEntente(list, 3, EntenteShare("Chloe", own("c", 20)))
        assertEquals(36, joined.size)
        assertEquals(list.take(4).map { it.key }, joined.take(4).map { it.key })
        assertEquals("Chloe", joined[4].owner)
    }

    @Test
    fun `les titres d un absent sortent sauf s ils sont partages`() {
        val list = composeEntente(listOf(alice, bob))
        val queue = ententeQueue(list, setOf("Alice"))
        assertTrue(queue.all { it.owner == "Alice" })
        assertEquals(list.count { "Alice" in it.owners }, queue.size)
    }

    @Test
    fun `le titre suivant saute les absents et finit avec la liste`() {
        val list = composeEntente(listOf(alice, bob))
        val both = setOf("Alice", "Bob")
        assertEquals(list[0], nextEntente(list, null, both))
        assertEquals(list[1].key, nextEntente(list, ententeId(list[0].key), both)?.key)
        assertEquals(null, nextEntente(list, ententeId(list.last().key), both))
        assertEquals("Alice", nextEntente(list, null, setOf("Alice"))?.owner)
    }

    @Test
    fun `passer demande plus de la moitie`() {
        assertTrue(!skipPasses(setOf("a"), setOf("a", "b")))
        assertTrue(skipPasses(setOf("a", "b"), setOf("a", "b", "c")))
        assertTrue(!skipPasses(setOf("a", "b"), setOf("a", "b", "c", "d")))
    }
}
