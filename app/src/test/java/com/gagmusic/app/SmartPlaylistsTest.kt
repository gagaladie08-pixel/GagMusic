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
 * Each test pins one acquired setting: the 30-day window, the 14-day silence, the 0-to-5 plays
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
                        albums: List<AlbumGroup> = emptyList(), hour: Int = 9) =
        SmartLibrary(tracks, favourites, events, albums, today = today, zone = zone, localHour = hour)

    /** A feat: one file, two artists in its tag, the split being the app's own reading. */
    private fun feat(id: String, title: String, vararg artists: String): Track =
        track(id, artists.first(), title).copy(
            // The tag keeps the whole list, as a real file does, and the split credits are the
            // ones the catalogue derives from it.
            artist = artists.joinToString(", "),
            credits = artists.map { ArtistCredit(it) },
        )

    // ---- Diamants Cachés -----------------------------------------------------------

    private fun gems(songs: List<com.gagmusic.app.data.Track>, events: List<ListenEvent>) =
        SmartPlaylists.compute(SmartSpec(SmartRecipe.DIAMANTS_CACHES), library(songs, events)).tracks

    // One old listen of a title by an artist outside the library opens the history.
    private val history = listOf(event("absent", 29))

    @Test
    fun `diamants caches prend deux titres discrets par artiste prefere`() {
        val songs = (1..20).flatMap { a -> (1..4).map { track("${a * 10 + it}", "Artiste $a") } }
        val events = history + (1..20).flatMap { a -> List(21 - a) { event("${a * 10 + 1}", 5) } }
        val result = gems(songs, events)
        assertEquals(30, result.size)
        assertEquals(15, result.map { it.artist }.distinct().size)
        assertTrue(result.groupBy { it.artist }.values.all { it.size == 2 })
        assertTrue(result.none { it.artist == "Artiste 20" })
    }

    @Test
    fun `un titre ecoute trois fois n est plus un diamant`() {
        val songs = listOf(track("1"), track("2"))
        val result = gems(songs, history + List(3) { event("1", 5) })
        assertEquals(listOf("2"), result.map { it.id })
    }

    @Test
    fun `diamants caches attend trente jours de donnees`() {
        val songs = listOf(track("1"), track("2"))
        assertTrue(gems(songs, listOf(event("1", 28))).isEmpty())
        assertEquals(2, gems(songs, listOf(event("1", 29))).size)
    }

    // ---- Coup de Foudre ------------------------------------------------------------

    /** [count] listens of one title, one every [step] hours, starting 20 days ago. */
    private fun run(id: String, count: Int, step: Int = 5) =
        (0 until count).map { event(id, 20L, hour = it * step) }

    private fun crush(songs: List<com.gagmusic.app.data.Track>, events: List<ListenEvent>) =
        SmartPlaylists.compute(SmartSpec(SmartRecipe.COUP_DE_FOUDRE), library(songs, events)).tracks.map { it.id }

    @Test
    fun `coup de foudre s ouvre a dix titres et classe par ecoutes`() {
        val songs = (1..12).map { track("$it") }
        val nine = (1..9).flatMap { run("$it", 10) }
        assertTrue(crush(songs, nine).isEmpty())
        // "11" is spread over more than 56 hours each ten listens: it stays out.
        val result = crush(songs, nine + run("10", 11) + run("11", 12, step = 7))
        assertEquals(10, result.size)
        assertEquals("10", result.first())
        assertTrue("11" !in result)
    }

    @Test
    fun `coup de foudre s arrete a trente titres`() {
        val songs = (1..35).map { track("$it") }
        assertEquals(30, crush(songs, songs.flatMap { run(it.id, 10) }).size)
    }

    // ---- Rendez-Vous ---------------------------------------------------------------

    private fun mornings(id: String, count: Int, hour: Int = 8) =
        (1..count).map { event(id, it.toLong(), hour = hour) }

    private fun rendez(songs: List<com.gagmusic.app.data.Track>, events: List<ListenEvent>, hour: Int) =
        SmartPlaylists.compute(SmartSpec(SmartRecipe.RENDEZ_VOUS), library(songs, events, hour = hour)).tracks.map { it.id }

    private fun players(count: Int) = (1..count).map { track("$it", "Artiste $it") }

    @Test
    fun `rendez vous exige dix jours differents`() {
        val songs = players(6)
        val five = (1..5).flatMap { mornings("$it", 10) }
        // Ten listens on one morning are one day only.
        val once = List(10) { event("6", 1, hour = 8) }
        assertEquals(5, rendez(songs, five + once, 8).size)
        assertTrue(rendez(songs, (1..4).flatMap { mornings("$it", 10) } + mornings("5", 9), 8).isEmpty())
    }

    @Test
    fun `rendez vous s ouvre a huit titres le soir et ne sert que le moment courant`() {
        val songs = players(8)
        val seven = (1..7).flatMap { mornings("$it", 10, hour = 20) }
        assertTrue(rendez(songs, seven, 20).isEmpty())
        val eight = seven + mornings("8", 10, hour = 20)
        assertEquals(8, rendez(songs, eight, 20).size)
        assertTrue(rendez(songs, eight, 8).isEmpty())
    }

    @Test
    fun `la nuit continue apres minuit`() {
        val songs = players(5)
        // Five evenings at 23 h, then five other nights at 1 h the next morning.
        val events = (1..5).flatMap { id ->
            (1..5).map { event("$id", it.toLong(), hour = 23) } + (6..10).map { event("$id", it.toLong(), hour = 25) }
        }
        assertEquals(5, rendez(songs, events, 23).size)
    }

    @Test
    fun `rendez vous garde deux titres par artiste et vingt-cinq au plus`() {
        val songs = (1..40).map { track("$it", "Artiste ${it % 20}") }
        val result = rendez(songs, songs.flatMap { mornings(it.id, 10) }, 8)
        assertEquals(25, result.size)
        val artists = songs.associate { it.id to it.artist }
        assertTrue(result.groupBy { artists[it] }.values.all { it.size <= 2 })
    }

    // ---- Retour de Flamme ----------------------------------------------------------

    private fun passion(id: String, age: Long = 40, count: Int = 20) = List(count) { event(id, age) }

    private fun flame(songs: List<com.gagmusic.app.data.Track>, events: List<ListenEvent>) =
        SmartPlaylists.compute(SmartSpec(SmartRecipe.RETOUR_DE_FLAMME), library(songs, events)).tracks.map { it.id }

    private fun solo(count: Int) = (1..count).map { track("$it", "Artiste $it") }

    @Test
    fun `retour de flamme s ouvre a huit titres delaisses`() {
        val songs = solo(8)
        val seven = (1..7).flatMap { passion("$it") }
        assertTrue(flame(songs, seven).isEmpty())
        assertEquals(8, flame(songs, seven + passion("8")).size)
        assertTrue("dix-neuf ecoutes", flame(songs, seven + passion("8", count = 19)).isEmpty())
        assertTrue("silence trop court", flame(songs, seven + passion("8", age = 14)).isEmpty())
    }

    @Test
    fun `un titre sort apres dix reecoutes et la carte reste ouverte`() {
        val songs = solo(8)
        val events = (1..8).flatMap { passion("$it") }
        assertEquals(8, flame(songs, events + passion("1", age = 1, count = 9)).size)
        val after = flame(songs, events + passion("1", age = 1, count = 10))
        assertEquals(7, after.size)
        assertTrue("1" !in after)
    }

    @Test
    fun `retour de flamme garde deux titres par artiste et trente au plus`() {
        val songs = (1..80).map { track("$it", "Artiste ${it % 20}") }
        val result = flame(songs, songs.flatMap { passion(it.id) })
        assertEquals(30, result.size)
        val artists = songs.associate { it.id to it.artist }
        assertTrue(result.groupBy { artists[it] }.values.all { it.size <= 2 })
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

    private fun nova(songs: List<com.gagmusic.app.data.Track>, events: List<ListenEvent>) =
        SmartPlaylists.compute(SmartSpec(SmartRecipe.SIGNATURE_NOVA), library(songs, events)).tracks

    @Test
    fun `signature nova tient trente titres et trois par artiste`() {
        val songs = (1..100).map { track("$it", artist = "Artiste ${it % 20}") }
        val events = songs.take(60).map { event(it.id, 20) }
        val result = nova(songs, events)
        assertEquals(30, result.size)
        assertTrue(result.groupBy { it.artist }.values.all { it.size <= 3 })
    }

    @Test
    fun `un artiste dominant ne prend que trois places`() {
        val songs = (1..20).map { track("$it", artist = "Dominant") } +
            (21..80).map { track("$it", artist = "Artiste ${it % 15}") }
        val events = (1..20).flatMap { id -> List(9) { event("$id", 8) } } + (21..80).map { event("$it", 20) }
        assertEquals(3, nova(songs, events).count { it.artist == "Dominant" })
    }

    @Test
    fun `signature nova n existe pas avant le quinzieme jour`() {
        val songs = (1..12).map { track("$it", artist = "Artiste $it") }
        assertTrue(nova(songs, songs.map { event(it.id, 13) }).isEmpty())
        // Day 15: today is the first day of the first period.
        assertEquals(12, nova(songs, songs.map { event(it.id, 14) }).size)
    }

    @Test
    fun `signature nova ne bouge pas pendant sa periode`() {
        val songs = (1..50).map { track("$it", artist = "Artiste ${it % 20}") }
        val old = songs.take(30).map { event(it.id, 20) }
        // Listens made after the period opened do not change the list.
        val later = old + List(8) { event("45", 1) }
        assertEquals(nova(songs, old).map { it.id }, nova(songs, later).map { it.id })
    }

    // ---- Hors des Radars -----------------------------------------------------------

    private fun loved(id: String, count: Int = 10, age: Long = 50) = List(count) { event(id, age) }

    private fun radar(songs: List<com.gagmusic.app.data.Track>, events: List<ListenEvent>) =
        SmartPlaylists.compute(SmartSpec(SmartRecipe.HORS_DES_RADARS), library(songs, events)).tracks.map { it.id }

    private fun voices(count: Int) = (1..count).map { track("$it", artist = "Voix $it") }

    @Test
    fun `hors des radars s ouvre a trois artistes oublies`() {
        val songs = voices(3)
        val two = loved("1") + loved("2")
        assertTrue(radar(songs, two + loved("3", count = 9)).isEmpty())
        assertTrue("silence trop court", radar(songs, two + loved("3", age = 29)).isEmpty())
        assertEquals(3, radar(songs, two + loved("3")).size)
    }

    @Test
    fun `dix ecoutes en une journee font sortir l artiste`() {
        val songs = voices(4)
        val events = (1..4).flatMap { loved("$it") }
        assertEquals(4, radar(songs, events + loved("1", count = 9, age = 1)).size)
        assertEquals(listOf("2", "3", "4"), radar(songs, events + loved("1", count = 10, age = 1)).sorted())
    }

    @Test
    fun `quarante ecoutes sur trente jours font sortir l artiste`() {
        val songs = voices(4)
        val events = (1..4).flatMap { loved("$it") }
        val spread = (1..8).flatMap { day -> loved("1", count = 5, age = day.toLong()) }
        assertEquals(3, radar(songs, events + spread).size)
        assertEquals(4, radar(songs, events + spread.drop(1)).size)
    }

    @Test
    fun `dix artistes au plus et trois titres chacun`() {
        val songs = (1..60).map { track("$it", artist = "Voix ${it % 12}") }
        val result = radar(songs, songs.flatMap { loved(it.id, count = 2) })
        assertEquals(30, result.size)
    }

    // ---- Constellation --------------------------------------------------------------

    @Test
    fun `la constellation suit le trajet du feat au feat`() {
        // The listener's own example, shortened: Gaga/Ari, then Ari/Nicki, then Nicki/Riri.
        // Each title must be credited to two people, and the chain must walk through them.
        val songs = listOf(
            feat("1", "Rain on Me", "Lady Gaga", "Ariana Grande"),
            feat("2", "Side to Side", "Ariana Grande", "Nicki Minaj"),
            feat("3", "Fly", "Nicki Minaj", "Rihanna"),
            track("4", "Umbrella", "Rihanna"),              // solo : jamais un pont
            feat("5", "Nulle part", "Rihanna", "SZA"),
        )
        val result = SmartPlaylists.compute(SmartSpec(SmartRecipe.CONSTELLATION), library(songs))
        // Everything is reachable, so every feat is played, and the solo title never is.
        assertEquals(4, result.tracks.size)
        assertTrue("Umbrella n a rien a faire la", result.tracks.none { it.id == "4" })
        assertTrue(result.note.contains("constellation"))
    }

    @Test
    fun `un feat a trois ouvre deux chemins`() {
        // Nicki meets both Jessie J and Riri in one title; the branch that leaves Nicki and the
        // one that comes back to her must both be played.
        // Ari/Nicki is played by both of them, so Nicki carries Ari's step as well: the trio then
        // only has Jessie J left to open, and the branch is the difference being pinned here.
        val songs = listOf(
            feat("1", "Ari/Nicki", "Ariana Grande", "Nicki Minaj"),
            feat("2", "Bang Bang", "Ariana Grande", "Nicki Minaj", "Jessie J"),
            feat("3", "Price Tag", "Jessie J", "B.o.B"),
            feat("4", "Fly", "Nicki Minaj", "Rihanna"),
        )
        val result = SmartPlaylists.compute(SmartSpec(SmartRecipe.CONSTELLATION), library(songs))
        assertEquals(4, result.tracks.size)
    }

    @Test
    fun `un titre solo n est jamais un pont`() {
        val songs = listOf(track("1", "Halo", "Beyonce"), track("2", "Umbrella", "Rihanna"))
        val result = SmartPlaylists.compute(SmartSpec(SmartRecipe.CONSTELLATION), library(songs))
        assertEquals(0, result.tracks.size)
        assertTrue(result.note.contains("Aucun feat"))
    }

    @Test
    fun `le nom ecrit dans le titre est lu, le titre seul ne fait pas un pont`() {
        // "Emotion (feat. Destiny's Child)" is credited to one person in its tag, and the guest
        // is written in the title: the name is read, but one person is not a bridge — a bridge
        // needs the two of them, which is exactly what was asked.
        assertEquals(listOf("destiny's child"), Constellation.featInTitle("Emotion (feat. Destiny's Child)"))
        assertEquals(emptyList<String>(), Constellation.featInTitle("Feather"))
        // Written outside brackets, the guest is read too.
        assertEquals(listOf("x"), Constellation.featInTitle("Song feat. X"))

        // Read in the title, then combined with the tag: the same file, credited to Mariah and
        // to the guest, is a bridge — the title was the only place the second name was written.
        val guestInTitle = track("1", "Mariah Carey", "Emotion (feat. Destiny's Child)")
        assertEquals(listOf("destiny's child"), Constellation.bridges(listOf(guestInTitle)).single().names.drop(1))
        // A title with no guest in it never becomes a bridge, however it is tagged.
        val plain = track("2", "Mariah Carey", "Feather")
        assertEquals(0, Constellation.bridges(listOf(plain)).size)
    }

    @Test
    fun `sans ecoute la constellation prend la plus longue chaine`() {
        val songs = listOf(
            feat("1", "A/B", "Alpha", "Bravo"),
            feat("2", "B/C", "Bravo", "Charlie"),
            feat("3", "C/D", "Charlie", "Delta"),
            feat("4", "X/Y", "Xray", "Yankee"),
        )
        val result = SmartPlaylists.compute(SmartSpec(SmartRecipe.CONSTELLATION), library(songs))
        assertEquals(listOf("1", "2", "3"), result.tracks.map { it.id })
    }

    @Test
    fun `la constellation part d un artiste ecoute`() {
        // Two chains of eight; only the second one is listened to.
        fun chain(prefix: String) = (1..8).map {
            feat("$prefix$it", "$prefix$it", "$prefix artiste $it", "$prefix artiste ${it + 1}")
        }
        val songs = chain("A") + chain("B")
        val result = SmartPlaylists.compute(SmartSpec(SmartRecipe.CONSTELLATION), library(songs, listOf(event("B1", 1))))
        assertEquals(8, result.tracks.size)
        assertTrue(result.tracks.all { it.id.startsWith("B") })
    }

    @Test
    fun `un feat qui ne relie que des noms deja trouves ne se joue jamais`() {
        // After A/L (Alpha, Lola) and then L/M (Lola, Mike), the chain has heard Alpha, Lola and
        // Mike. The A/M title now names two people already found: it brings nobody new, so the
        // rule keeps it out even though both its artists are in the walk.
        val songs = listOf(
            feat("1", "A/L", "Alpha", "Lola"),
            feat("2", "L/M", "Lola", "Mike"),
            feat("3", "A/M", "Alpha", "Mike"),   // les deux noms sont deja connus
        )
        val result = SmartPlaylists.compute(SmartSpec(SmartRecipe.CONSTELLATION), library(songs))
        assertTrue("ce feat n amene personne de neuf", result.tracks.none { it.id == "3" })
        assertEquals(2, result.tracks.size)
    }

    @Test
    fun `un titre masque ne revient jamais dans une recette`() {
        val songs = solo(9)
        val events = (1..9).flatMap { passion("$it") }
        val masked = SmartPlaylists.compute(
            SmartSpec(SmartRecipe.RETOUR_DE_FLAMME),
            SmartLibrary(songs, emptySet(), events, emptyList(), hidden = setOf("1"), today = today, zone = zone),
        )
        assertEquals(9, flame(songs, events).size)
        assertEquals("un masque ne doit pas ressortir", (2..9).map { "$it" }.toSet(), masked.tracks.map { it.id }.toSet())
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
    fun `dix recettes sont implementables, sept au concept, aucune n est oubliee`() {
        // Panorama left the tenable recipes with the listener, not by accident: it is counted
        // with the concepts so that its name still reads back, and so that the catalogue keeps
        // its seventeen entries instead of silently losing one.
        assertEquals(10, SmartRecipe.available.size)
        assertEquals(7, SmartRecipe.later.size)
        assertEquals(17, SmartRecipe.entries.size)
        assertEquals(SmartRecipe.PANORAMA, SmartRecipe.fromName("PANORAMA"))
    }

    // ---- Backstage Pass ------------------------------------------------------------

    private fun stage(songs: List<com.gagmusic.app.data.Track>, events: List<ListenEvent> = emptyList()) =
        SmartPlaylists.compute(SmartSpec(SmartRecipe.BACKSTAGE_PASS), library(songs, events)).tracks.map { it.id }

    @Test
    fun `live ne compte que comme mention de version`() {
        val songs = listOf(
            track("1", artist = "Voix 1").copy(title = "Live and Let Die"),
            track("2", artist = "Voix 2").copy(title = "Long Live"),
            track("3", artist = "Voix 3").copy(title = "Halo (Live)"),
            track("4", artist = "Voix 4").copy(title = "Halo - Live"),
            track("5", artist = "Voix 5").copy(title = "Halo Live at Wembley"),
            track("6", artist = "Voix 6").copy(title = "Halo (Unplugged)"),
        )
        assertEquals(listOf("3", "4", "5", "6"), stage(songs).sorted())
    }

    @Test
    fun `backstage garde trois titres par artiste et trente au plus`() {
        val songs = (1..80).map { track("$it", artist = "Voix ${it % 16}").copy(title = "Titre $it (Remix)") }
        val result = stage(songs)
        assertEquals(30, result.size)
        val artists = songs.associate { it.id to it.artist }
        assertTrue(result.groupBy { artists[it] }.values.all { it.size <= 3 })
    }

    @Test
    fun `backstage met l artiste ecoute en tete`() {
        val songs = listOf(
            track("1", artist = "Alpha").copy(title = "Un (Live)"),
            track("2", artist = "Zulu").copy(title = "Deux (Live)"),
        )
        assertEquals("2", stage(songs, listOf(event("2", 1))).first())
    }

}
