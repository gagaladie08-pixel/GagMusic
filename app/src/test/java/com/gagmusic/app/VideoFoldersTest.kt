package com.gagmusic.app

import com.gagmusic.app.data.Video
import com.gagmusic.app.data.videoFolders
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoFoldersTest {
    private fun video(id: Long, folder: String) = Video(id, "$id.mp4", folder, 1_000L)

    @Test fun foldersKeepTheOrderOfTheNewestVideo() {
        val folders = videoFolders(listOf(video(1, "DCIM/Camera"), video(2, "Movies"), video(3, "DCIM/Camera")))
        assertEquals(listOf("Caméra", "Movies"), folders.map { it.name })
        assertEquals(listOf(1L, 3L), folders.first().videos.map { it.id })
    }

    @Test fun sameNameInTwoPlacesStaysTwoFolders() {
        val folders = videoFolders(listOf(video(1, "A/Sent"), video(2, "B/Sent"), video(3, "")))
        assertEquals(listOf("Sent", "Sent", "Stockage interne"), folders.map { it.name })
    }
}
