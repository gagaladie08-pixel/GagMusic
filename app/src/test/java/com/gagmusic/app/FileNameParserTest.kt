package com.gagmusic.app

import com.gagmusic.app.data.FileNameParser
import com.gagmusic.app.data.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class FileNameParserTest {
    private fun track(file: String) = Track("id", file.substringBeforeLast('.'), "Artiste inconnu", "download",
        1, "", 200_000, 0, 0, 0, file, 1, "audio/mpeg")

    private fun check(file: String, title: String, artist: String) {
        val parsed = FileNameParser.apply(track(file))
        assertEquals(title, parsed.title)
        assertEquals(artist, parsed.artist)
        assertEquals(parsed, FileNameParser.apply(parsed))
    }

    @Test fun downloadedNames() {
        check("Madonna_-_School__Official_Audio_(256k).mp3", "School", "Madonna")
        check("Madonna___Feid_-_Read_My_Lips_(256k).mp3", "Read My Lips", "Madonna, Feid")
        check("Zara_Larsson,_David_Guetta_-_On_My_Love__Official_Music_Video_(256k).mp3", "On My Love", "Zara Larsson, David Guetta")
        check("David_Guetta_ft._Zara_Larsson_-_This_One_s_For_You.mp3", "This One's For You", "David Guetta, Zara Larsson")
        check("Zara_Larsson_-_Can_t_Tame_Her_(256k).mp3", "Can't Tame Her", "Zara Larsson")
        check("Ava_Max_-_So_Am_I_[Official_Music_Video](256k).mp3", "So Am I", "Ava Max")
        check("Sans_separateur_(Live).mp3", "Sans separateur (Live)", "Artiste inconnu")
    }

    @Test fun taggedTitlesOnlyLosePromoMentions() {
        fun clean(title: String) = FileNameParser.apply(track("x.mp3").copy(title = title, artist = "A")).title
        assertEquals("School", clean("School (Official Video)"))
        assertEquals("School", clean("School [Official Music Video]"))
        assertEquals("School", clean("School - Official Audio"))
        assertEquals("School (Live)", clean("School (Live) (Official Audio)"))
        assertEquals("School (Official Remix)", clean("School (Official Remix)"))
        assertEquals("Music Video Games", clean("Music Video Games"))
    }

    @Test fun doublesKeepTheBiggestFileAndEveryReferencedOne() {
        fun copy(id: String, size: Long, duration: Long = 200_000) =
            track("$id.mp3").copy(id = id, title = "School", artist = "Madonna", size = size, durationMs = duration)
        val files = listOf(copy("small", 1), copy("big", 2, 201_000), copy("live", 1, 260_000))
        fun ids(keep: Set<String>) = FileNameParser.withoutDoubles(files, keep).map { it.id }
        assertEquals(listOf("big", "live"), ids(emptySet()))
        assertEquals(listOf("small", "live"), ids(setOf("small")))
        assertEquals(listOf("small", "big", "live"), ids(setOf("small", "big")))
    }

    @Test fun winxNames() {
        check("Winx_Club_Opening_season_4_French(256k).mp3", "Winx Club Opening season 4 French", "Winx Club")
        check("Transformation_la_magie_des_winx.mp3", "Transformation la magie des winx", "Winx Club")
    }

    @Test fun hidesPendingCopiesWithoutOriginal() {
        val pending = track("clip.mp4.vm.au").copy(durationMs = 0)
        assertEquals(emptyList<Track>(), FileNameParser.withoutCopies(listOf(pending)))
    }

    @Test fun hidesOnlyCopiesOfAnExistingFile() {
        val files = listOf("a.mp3", "a.mp3.vm.au", "b.mp3.vm.au").map(::track)
        assertEquals(listOf("a.mp3", "b.mp3.vm.au"), FileNameParser.withoutCopies(files).map { it.fileName })
    }

    @Test fun downloadLeftovers() {
        check("1da_Banton_-_No_Wahala_(Official_Video).M4A.m4a", "No Wahala", "1da Banton")
        check("La_Fouine_–_Automne__Visualizer_(128k).m4a", "Automne", "La Fouine")
        check("AYANNE_-AROUKOUTOU_(Clip_Officiel).M4A.m4a", "AROUKOUTOU", "AYANNE")
        check("Prince_de_la_ville_clip_officiel(M4A 128K).m4a", "Prince de la ville", "Artiste inconnu")
        check("Là-bas.M4A.m4a", "Là-bas", "Artiste inconnu")
        check("AD_MONTANA-ATTAQUE_[clipOfficiel](720p)_20250914_165708.mp3", "AD MONTANA-ATTAQUE", "Artiste inconnu")
        check("Malakey_-_Seh__Son_Officiel_(480p).mp3", "Seh", "Malakey")
        check("Clip_de_fin.mp3", "Clip de fin", "Artiste inconnu")
    }

    @Test fun knownArtistAtTheStart() {
        val tracks = listOf("Himra_-_Intro.mp3", "himra-cadeau.mp3", "Himrane.mp3").map { track(it).copy(id = it) }
            .map(FileNameParser::apply)
        val found = FileNameParser.withKnownArtists(tracks)
        assertEquals(listOf("Himra", "Himra", "Artiste inconnu"), found.map { it.artist })
        assertEquals(listOf("Intro", "cadeau", "Himrane"), found.map { it.title })
        assertEquals(found, FileNameParser.withKnownArtists(found))
    }

    @Test fun voiceNotes() {
        assertEquals(true, FileNameParser.isVoiceNote("PTT-20260614-WA0001.opus"))
        assertEquals(true, FileNameParser.isVoiceNote("x.opus", "/s/WhatsApp/Media/WhatsApp Voice Notes/202624/x.opus"))
        assertEquals(false, FileNameParser.isVoiceNote("AUD-20260614-WA0000.mp3", "/s/Xender/audio/AUD-20260614-WA0000.mp3"))
    }

    @Test fun versionsAreNeverErased() {
        listOf(
            "Song (Radio Edit)", "Song (Album Version)", "Song (Live from Paris)", "Song (Official Audio Sped Up)",
            "Song (Instrumental officiel)", "Song (Clip officiel version longue)", "Song (Live Clip)", "Song (Clip officiel Remix)",
        ).forEach { check("Art_-_$it.mp3", it, "Art") }
        check("Art_-_Song_Live_Clip.mp3", "Song Live", "Art")
    }

    private fun library(vararg names: String) = FileNameParser.withKnownArtists(
        FileNameParser.withReversedFixed(names.map { FileNameParser.apply(track(it).copy(id = it)) }),
    )

    @Test fun reversedNamesAreSwapped() {
        val found = library(
            "Needed_Me_-_Rihanna(0)(2).mp3", "Woo__-_Rihanna(0)(2).mp3",
            "Work__feat._Drake__-_Rihanna(0)(2).mp3", "Desperado__-_Rihanna(0)(2).mp3",
        )
        assertEquals(listOf("Needed Me", "Woo", "Work", "Desperado"), found.map { it.title })
        assertEquals(listOf("Rihanna", "Rihanna", "Rihanna, Drake", "Rihanna"), found.map { it.artist })
        assertEquals(found, FileNameParser.withReversedFixed(found))
    }

    @Test fun sharedTitlesAreNotSwapped() {
        val found = library("A_-_Intro.mp3", "B_-_Intro.mp3", "C_-_Intro.mp3")
        assertEquals(listOf("A", "B", "C"), found.map { it.artist })
    }

    @Test fun lyricVideosAndAudioTags() {
        check("Lady_Gaga_-_Judas__Audio___HD_(0).mp3", "Judas", "Lady Gaga")
        check("Lady_Gaga_-_Born_This_Way__Audio_(0).mp3", "Born This Way", "Lady Gaga")
        check("Higher(0)(2).mp3", "Higher", "Artiste inconnu")
        val found = library(
            "BLACKPINK_Lovesick_Girls_-_Intro.mp3", "BLACKPINK_-_Pretty_Savage.mp3",
            "BLACKPINK__How_You_Like_That___Color_Coded_Lyrics_Eng_Rom_Han_(0).mp3",
        )
        assertEquals("BLACKPINK", found[2].artist)
        assertEquals("How You Like That", found[2].title)
    }

    private val listed = FileNameParser.catalog(sequenceOf("Rihanna\t", "Rosé\t", "Lady Gaga\t", "Jisoo\t"))

    private fun organized(vararg names: String) =
        FileNameParser.organize(names.map { FileNameParser.apply(track(it).copy(id = it)) }, listed)

    @Test fun listedArtistsHelpSmallGroups() {
        assertEquals(listOf("Rihanna", "Rihanna"), organized("Woo_-_Rihanna.mp3", "Needed_Me_-_Rihanna.mp3").map { it.artist })
        val rose = organized("ROSÉ__On_The_Ground.mp3").single()
        assertEquals("Rosé" to "On The Ground", rose.artist to rose.title)
        assertEquals("Artiste inconnu", organized("Jisoo__X_ZAYN.mp3").single().artist)
    }

    @Test fun albumHeadsAndSpellings() {
        val found = organized("Lady_Gaga_-_The Fame - Just Dance.mp3", "Lady_GaGa_-_The Fame - Poker Face.mp3", "Lady_Gaga_-_The Fame - Telephone.mp3")
        assertEquals(listOf("Just Dance", "Poker Face", "Telephone"), found.map { it.title })
        assertEquals(listOf("Lady Gaga", "Lady Gaga", "Lady Gaga"), found.map { it.artist })
    }

    @Test fun websitesAndChannelsAreNotArtists() {
        fun tagged(artist: String, title: String = "Song") =
            FileNameParser.withoutChannelTags(
                listOf(track("x.mp3").copy(artist = artist, title = title)),
                FileNameParser.catalog(sequenceOf("Maître Gims\t", "Gazo\t")),
            ).single().let { it.artist to it.title }
        assertEquals("Dadju" to "Song", tagged("Dadju - Www.Prozik.net"))
        assertEquals("Maître Gims" to "Song", tagged("MaitreGimsVEVO"))
        assertEquals("Himra" to "Banger", tagged("Himra officiel", "HIMRA - Banger"))
        assertEquals("Gazo" to "O.G", tagged("mp3evo.com", "Gazo - O.G"))
        assertEquals("Gazo" to "Rappel", tagged("Abel Regis Officiel", "GAZO - Rappel"))
        assertEquals("Artiste inconnu" to "Song", tagged("Various Artists - Topic"))
        assertEquals("Official HIGE DANdism" to "Song", tagged("Official HIGE DANdism"))
    }
}
