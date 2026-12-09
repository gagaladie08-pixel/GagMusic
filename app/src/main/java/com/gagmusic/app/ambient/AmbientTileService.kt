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
            icon = Icon.createWithResource(this@AmbientTileService, com.gagmusic.app.R.drawable.ic_ambient_tile)
            // `subtitle` was added in API 29: below that the tile simply has no second line,
            // which is a cosmetic absence, not a broken screen.
            if (Build.VERSION.SDK_INT >= 29) {
                subtitle = when {
                    !now.valid -> "Aucune lecture"
                    !now.playing -> "Lecture en pause"
                    now.lyrics?.original?.isBlank() != false -> "Pas de paroles"
                    else -> now.title.take(30)
                }
            }
            updateTile()
        }
    }

    /**
     * A tile runs as a service in the background, so it cannot simply call startActivity.
     *
     * The system provides one path for exactly this case: [startActivityAndCollapse] with a
     * PendingIntent, which the user's tap on the tile authorises. If the system still refuses,
     * the tile says so instead of leaving the user in front of an unchanged screen — and the
     * night screen keeps another door, the action in the media notification.
     */
    override fun onClick() {
        super.onClick()
        refresh()
        val pending = PendingIntent.getActivity(
            this, 0, AmbientActivity.intent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val launched = runCatching {
            // Android 14 added the PendingIntent form and made the Intent form throw; both are
            // needed because the minimum supported version is 8.
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(pending)
            else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(Intent(this, AmbientActivity::class.java))
            }
            true
        }.getOrDefault(false)
        if (!launched) {
            // Android silently drops the start. Say it, do not pretend the screen appeared.
            if (Build.VERSION.SDK_INT >= 29) qsTile?.subtitle = "Ouvrez GagMusic pour lancer la veille"
            qsTile?.updateTile()
        }
    }
}
