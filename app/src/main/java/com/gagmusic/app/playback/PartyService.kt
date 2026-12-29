package com.gagmusic.app.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import com.gagmusic.app.MainActivity
import com.gagmusic.app.R
import com.gagmusic.app.data.PartyKeepAlive

/**
 * Holds the app in the foreground while a Listening Party runs, so Android neither silences a guest who
 * left the app nor puts the network to sleep. The sound itself stays with [GuestPlayer] and [AacEncoder].
 */
class PartyService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_LEAVE) {
            onLeave?.invoke()
            stopSelf()
            return START_NOT_STICKY
        }
        // Android may refuse (the app left the screen in the meantime): the session then runs without it.
        runCatching {
            val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
            ServiceCompat.startForeground(this, NOTIFICATION, notification(), type)
            lock()
        }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, "Listening Party", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_ambient_tile)
            .setContentTitle("Listening Party en cours")
            .setContentText("Toucher pour revenir à la session")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, if (hosting) "Terminer" else "Quitter",
                PendingIntent.getService(this, 1, Intent(this, PartyService::class.java).setAction(ACTION_LEAVE), PendingIntent.FLAG_IMMUTABLE)).build())
            .setOngoing(true)
            .build()
    }

    private fun lock() {
        if (wake != null) return
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gagmusic:party").apply { acquire(MAX_HELD_MS) }
        @Suppress("DEPRECATION")
        wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "gagmusic:party").apply { acquire() }
    }

    override fun onTaskRemoved(rootIntent: Intent?) = stopSelf()

    override fun onDestroy() {
        wake?.takeIf { it.isHeld }?.release()
        wifi?.takeIf { it.isHeld }?.release()
        wake = null
        wifi = null
        super.onDestroy()
    }

    internal companion object {
        const val ACTION_LEAVE = "com.gagmusic.app.PARTY_LEAVE"
        /** Set by the running session; there is one at a time. */
        var onLeave: (() -> Unit)? = null
        var hosting = false

        const val CHANNEL = "gagmusic_party"
        const val NOTIFICATION = 4712
        /** A safety net only: the lock is released when the session ends. */
        const val MAX_HELD_MS = 6 * 60 * 60 * 1000L
    }
}

class AndroidPartyKeepAlive(context: Context) : PartyKeepAlive {
    private val app = context.applicationContext

    // Called while the app is on screen, where a plain start is allowed; the service then goes foreground.
    override fun start(host: Boolean, leave: () -> Unit) {
        PartyService.hosting = host
        PartyService.onLeave = leave
        runCatching { app.startService(Intent(app, PartyService::class.java)) }
    }

    override fun stop() {
        PartyService.onLeave = null
        runCatching { app.stopService(Intent(app, PartyService::class.java)) }
    }
}
