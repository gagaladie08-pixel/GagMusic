package com.gagmusic.app

import android.app.Application
import android.content.ContextWrapper
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommands
import com.gagmusic.app.playback.PlaybackService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.UUID
import java.util.concurrent.ExecutionException

/**
 * Verifies PlaybackService.onConnect access rules:
 * - NovaStats (com.novastats.app) connects with read-only metadata/current-item commands and no control commands,
 * - GagMusic's own process and trusted system controllers keep full default commands,
 * - every other untrusted external package is rejected.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28], application = Application::class)
class PlaybackConnectionPolicyTest {
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private val ownUid = 10_100
    private val externalUid = 10_200

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        player = ExoPlayer.Builder(context).build()
        session = MediaSession.Builder(context, player)
            .setId("test-${UUID.randomUUID()}")
            .setCallback(PlaybackService.sessionCallback(ownUid))
            .build()
    }

    @After
    fun tearDown() {
        session.release()
        player.release()
    }

    private fun controllerInfo(packageName: String, uid: Int = externalUid, trusted: Boolean = false): MediaSession.ControllerInfo =
        MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            packageName,
            /* pid = */ 4_200,
            uid,
            /* libraryVersion = */ 1_006_000_100,
            /* interfaceVersion = */ 6,
            trusted,
            Bundle.EMPTY,
        )

    private fun contextAsPackage(packageName: String) = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
        override fun getPackageName(): String = packageName
    }

    @Test
    fun novaStatsConnectsWithMetadataAndCurrentItemReadOnlyWithoutControlCommands() {
        val callback = PlaybackService.sessionCallback(ownUid)
        for (trusted in listOf(false, true)) {
            val result = callback.onConnect(session, controllerInfo(PlaybackService.NOVASTATS_PACKAGE, trusted = trusted))
            assertTrue("NovaStats connection must be accepted (trusted=$trusted)", result.isAccepted)
            assertEquals(SessionCommands.EMPTY, result.availableSessionCommands)
            assertTrue(result.availablePlayerCommands.contains(Player.COMMAND_GET_CURRENT_MEDIA_ITEM))
            assertTrue(result.availablePlayerCommands.contains(Player.COMMAND_GET_METADATA))
            assertEquals(2, result.availablePlayerCommands.size())

            val forbiddenControls = listOf(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_STOP,
                Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_MEDIA_ITEM,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD,
                Player.COMMAND_SET_SPEED_AND_PITCH,
                Player.COMMAND_SET_SHUFFLE_MODE,
                Player.COMMAND_SET_REPEAT_MODE,
                Player.COMMAND_GET_TIMELINE,
                Player.COMMAND_SET_PLAYLIST_METADATA,
                Player.COMMAND_SET_MEDIA_ITEM,
                Player.COMMAND_CHANGE_MEDIA_ITEMS,
                Player.COMMAND_SET_VOLUME,
                Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
                Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
                Player.COMMAND_SET_AUDIO_ATTRIBUTES,
                Player.COMMAND_SET_VIDEO_SURFACE,
                Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS,
                Player.COMMAND_RELEASE,
            )
            for (command in forbiddenControls) {
                assertFalse("NovaStats must not receive command $command", result.availablePlayerCommands.contains(command))
            }
        }
    }

    @Test
    fun novaStatsMediaControllerReadsMetadataAndStateWithoutBeingAbleToControlPlayback() {
        val item = MediaItem.Builder()
            .setMediaId("track-42")
            .setUri("content://media/external/audio/media/42")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle("Étoile filante")
                    .setArtist("Artiste Test")
                    .setAlbumTitle("Album Test")
                    .build()
            )
            .build()
        player.setMediaItem(item)
        ShadowLooper.idleMainLooper()

        val future = MediaController.Builder(contextAsPackage(PlaybackService.NOVASTATS_PACKAGE), session.token).buildAsync()
        ShadowLooper.idleMainLooper()
        val controller = future.get()
        try {
            assertTrue(controller.isConnected)
            assertTrue(controller.isCommandAvailable(Player.COMMAND_GET_CURRENT_MEDIA_ITEM))
            assertTrue(controller.isCommandAvailable(Player.COMMAND_GET_METADATA))
            assertFalse(controller.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
            assertFalse(controller.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
            assertFalse(controller.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS))

            assertEquals("track-42", controller.currentMediaItem?.mediaId)
            assertEquals("Étoile filante", controller.mediaMetadata.title?.toString())
            assertEquals("Artiste Test", controller.mediaMetadata.artist?.toString())
            assertEquals("Album Test", controller.mediaMetadata.albumTitle?.toString())
            assertEquals(player.playbackState, controller.playbackState)
            assertEquals(player.isPlaying, controller.isPlaying)

            controller.play()
            ShadowLooper.idleMainLooper()
            assertFalse("NovaStats must not be able to start playback", player.playWhenReady)
        } finally {
            controller.release()
            ShadowLooper.idleMainLooper()
        }
    }

    @Test
    fun otherUntrustedAppsRemainRejectedIncludingLookalikePackages() {
        val callback = PlaybackService.sessionCallback(ownUid)
        val intruders = listOf(
            "com.other.music",
            "com.novastats.app.fake",
            "fake.com.novastats.app",
            "com.novastats",
        )
        for (pkg in intruders) {
            val result = callback.onConnect(session, controllerInfo(pkg, uid = externalUid, trusted = false))
            assertFalse("Untrusted package $pkg must be rejected", result.isAccepted)
            assertEquals(0, result.availablePlayerCommands.size())
            assertEquals(SessionCommands.EMPTY, result.availableSessionCommands)
        }

        val rejectedFuture = MediaController.Builder(contextAsPackage("com.other.music"), session.token).buildAsync()
        ShadowLooper.idleMainLooper()
        try {
            rejectedFuture.get()
            fail("Untrusted external MediaController should have been rejected")
        } catch (expected: ExecutionException) {
            assertTrue(expected.cause is SecurityException)
        } finally {
            MediaController.releaseFuture(rejectedFuture)
        }
    }

    @Test
    fun ownProcessAndTrustedSystemControllersKeepDefaultCommands() {
        val callback = PlaybackService.sessionCallback(ownUid)

        val ownResult = callback.onConnect(session, controllerInfo("com.gagmusic.app", uid = ownUid, trusted = false))
        assertTrue(ownResult.isAccepted)
        assertEquals(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS, ownResult.availableSessionCommands)
        assertEquals(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS, ownResult.availablePlayerCommands)

        val systemResult = callback.onConnect(session, controllerInfo("com.android.systemui", uid = externalUid, trusted = true))
        assertTrue(systemResult.isAccepted)
        assertEquals(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS, systemResult.availableSessionCommands)
        assertEquals(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS, systemResult.availablePlayerCommands)
    }
}
