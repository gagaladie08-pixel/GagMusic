package com.novastats.app.data.repository

import androidx.room.Room
import com.novastats.app.data.db.NovaDatabase
import com.novastats.app.data.db.entity.EditHistoryEntity
import com.novastats.app.data.db.entity.ScrobbleEntity
import com.novastats.app.data.db.entity.ScrobbleStatus
import com.novastats.app.data.db.entity.TrackArtistEntity
import com.novastats.app.data.db.entity.UserCorrectionEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class FalseMergeRepairTest {
    private lateinit var db: NovaDatabase
    private lateinit var library: LibraryRepository

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), NovaDatabase::class.java).allowMainThreadQueries().build()
        library = LibraryRepository(db)
    }

    @After fun close() = db.close()

    private suspend fun play(trackId: Long, artistId: Long, at: Long, title: String, artist: String) = db.scrobbleDao().insert(
        ScrobbleEntity(trackId = trackId, artistId = artistId, startedAt = at, status = ScrobbleStatus.CONFIRMED, rawTitle = title, rawArtist = artist)
    )

    @Test fun `seuls des libelles du meme morceau se ressemblent`() {
        assertTrue(FalseMergeRepair.related("Messy (From F1 The Movie)", "Messy"))
        assertTrue(FalseMergeRepair.related("yes, and", "yes, and?"))
        assertTrue(FalseMergeRepair.related("Video Phone (Extended", "Video Phone"))
        assertFalse(FalseMergeRepair.related("Dai Dai", "Fashion!"))
        assertFalse(FalseMergeRepair.related("Back 2 back", "State Of Grace (Taylor's Version)"))
    }

    @Test fun `une fausse fusion rend les ecoutes et les artistes au titre absorbe`() = runBlocking {
        val fashion = library.resolve("Fashion!", "Lady Gaga", null)
        play(fashion.trackId, fashion.primaryArtistId, 1_000, "Fashion!", "Lady Gaga")
        // État laissé par la fusion 1003 → 336 : écoute et invités passés sur « Fashion! », règle mémorisée
        val guests = library.resolve("Autre", "Shakira, Burna Boy", null).artistIds
        guests.forEach { db.trackLinkDao().insertTrackArtist(TrackArtistEntity(trackId = fashion.trackId, artistId = it, isPrimary = false)) }
        play(fashion.trackId, fashion.primaryArtistId, 2_000, "Dai Dai", "Shakira, Burna Boy")
        db.editorDao().insertEdit(EditHistoryEntity(type = "MERGE", entityType = "TRACK", entityId = 1003L, before = "Dai Dai", after = "Fashion!", extraData = "336"))
        db.editorDao().upsertCorrection(UserCorrectionEntity(originalValue = "Dai Dai", correctedValue = "Fashion!", correctionType = "TITLE"))

        val report = FalseMergeRepair.repair(db, library)

        assertEquals(1, report.plays)
        assertEquals(listOf("Fashion!"), db.scrobbleDao().allOfTrack(fashion.trackId).map { it.rawTitle })
        assertEquals(listOf(fashion.primaryArtistId), db.trackLinkDao().artistIdsForTrack(fashion.trackId))
        assertTrue(db.editorDao().allCorrections().isEmpty())
        val again = library.resolve("Dai Dai", "Shakira, Burna Boy", null)
        assertNotEquals(fashion.trackId, again.trackId)
        assertEquals("Dai Dai", db.trackDao().getById(again.trackId)?.title)
        assertEquals(1, db.scrobbleDao().allOfTrack(again.trackId).size)
        assertEquals(0, FalseMergeRepair.repair(db, library).plays)
    }

    @Test fun `une fusion faite a la main n est pas touchee`() = runBlocking {
        val target = library.resolve("Fashion!", "Lady Gaga", null)
        play(target.trackId, target.primaryArtistId, 1_000, "Dai Dai", "Shakira")
        db.editorDao().insertEdit(EditHistoryEntity(type = "MERGE", entityType = "TRACK", entityId = 5_000L, before = "Dai Dai", after = "Fashion!", extraData = "5001"))
        db.editorDao().upsertCorrection(UserCorrectionEntity(originalValue = "Dai Dai", correctedValue = "Fashion!", correctionType = "TITLE"))

        assertFalse(FalseMergeRepair.repair(db, library).changed)
        assertEquals(1, db.editorDao().allCorrections().size)
    }

    @Test fun `un faux lien de version est detache`() = runBlocking {
        // Les numéros 500 → 910 de la liste tombent ici sur deux chansons sans rapport
        val artist = library.resolve("Amorce", "XLOV", null).primaryArtistId
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO tracks (track_id, title, title_raw, artist_id, is_remix, original_track_id, play_count, total_duration_ms, current_streak, best_streak, confidence_score, needs_review, acoustid_resolved, created_at) " +
                "VALUES (910, 'Red', 'Red', $artist, 0, NULL, 0, 0, 0, 0, 100, 0, 0, 0), (500, 'EXTANCY', 'EXTANCY', $artist, 1, 910, 0, 0, 0, 0, 100, 0, 0, 0)"
        )

        assertEquals(1, FalseMergeRepair.repair(db, library).versionLinks)
        assertNull(db.trackDao().getById(500L)?.originalTrackId)
    }
}
