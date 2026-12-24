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
}
