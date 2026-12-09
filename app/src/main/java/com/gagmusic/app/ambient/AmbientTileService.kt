package com.gagmusic.app.ambient

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * The gesture Android actually permits: one tap in the quick-settings panel.
 *
 * The tile is honest about its state. It is only active when a track is playing AND words are
 * known for it, because offering a night screen that would show "no lyrics" is worse than
 * telling the user there is nothing to follow right now.
 */
class AmbientTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    private fun refresh() {
        val now = AmbientSession.now.value
        val ready = now.valid && now.playing && now.lyrics?.original?.isNotBlank() == true
        qsTile?.apply {
            state = if (ready) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = getString(com.gagmusic.app.R.string.ambient_tile_label)
            subtitle = when {
                !now.valid -> "Aucune lecture"
                !now.playing -> "Lecture en pause"
                now.lyrics?.original?.isBlank() != false -> "Pas de paroles"
                else -> now.title.take(30)
            }
            if (Build.VERSION.SDK_INT >= 29) {
                icon = Icon.createWithResource(this@AmbientTileService, com.gagmusic.app.R.drawable.ic_ambient_tile)
            }
            updateTile()
        }
    }

    /**
     * A tile runs as a service in the background, so it cannot simply call startActivity.
     *
     * It sends a PendingIntent and opts in explicitly, which is what Android 14 and 15 require.
     * On Android 16 the opt-in no longer covers this case: the launch is refused and the tile
     * says so instead of leaving the user in front of an unchanged screen. The night screen keeps
     * a door of its own that does not depend on that permission — the media notification action,
     * where the user's tap is what grants the start.
     */
    override fun onClick() {
        super.onClick()
        refresh()
        val pending = PendingIntent.getActivity(
            this, 0, AmbientActivity.intent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val launched = runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(pending, backgroundLaunch(true))
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(pending)
            }
            true
        }.getOrDefault(false)
        if (!launched) {
            // Android silently drops the start. Say it, do not pretend the screen appeared.
            qsTile?.subtitle = "Ouvrez GagMusic pour lancer la veille"
            qsTile?.updateTile()
        }
    }

    /** The explicit opt-in Android 14+ requires before a PendingIntent may start an activity. */
    private fun backgroundLaunch(allowed: Boolean): android.app.ActivityOptions {
        val options = android.app.ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= 34) {
            options.setPendingIntentBackgroundActivityStartMode(
                if (allowed) android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                else android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_DENIED,
            )
        }
        return options
    }
}
