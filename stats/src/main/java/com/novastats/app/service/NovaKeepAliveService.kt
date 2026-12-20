package com.novastats.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.novastats.app.NovaStatsApp

/**
 * Service **au premier plan** compagnon de la détection.
 *
 * Le `NotificationListenerService` seul est gelé / tué par les surcouches (MIUI, ColorOS, EMUI, One UI…) dès que
 * l'app quitte l'écran. Ce service affiche une notification discrète et silencieuse « 🎧 NovaStats veille » :
 * le process passe en priorité premier plan et devient moins susceptible d'être tué. Il ne maintient pas le CPU éveillé.
 * NovaListenerService prend un verrou CPU partiel séparé uniquement pendant une lecture active, puis le libère.
 *
 * Démarré par : le listener (à la connexion), l'app (à l'ouverture), le BootReceiver et le watchdog.
 */
class NovaKeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        DetectionState.bind(this)
        runCatching { goForeground(lastTrackText()) }.onFailure { Log.w(TAG, "startForeground impossible", it); DetectionState.error(it) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        runCatching { goForeground(intent?.getStringExtra(EXTRA_TEXT) ?: lastTrackText()) }.onFailure { Log.w(TAG, "startForeground impossible", it) }
        return START_STICKY
    }

    /**
     * L'utilisateur a balayé l'app des applications récentes.
     *
     * C'est **le** scénario « je sors de l'app et plus rien n'est compté » : Android tue alors le process juste
     * après ce callback. Plutôt que de compter sur `START_STICKY` (recréation à un moment indéterminé, parfois
     * jamais sur HiOS), on programme un réveil à +2 s qui rebranchera le listener et relancera ce service.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        DetectionState.log("App balayée des récents → relance programmée")
        runCatching { ReviveAlarms.schedule(this, ReviveAlarms.AFTER_SWIPE_MS) }
            .onFailure { Log.w(TAG, "Réveil post-balayage impossible", it) }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        DetectionState.log("Service premier plan arrêté")
        // Filet de sécurité : si le système ne nous recrée pas, le réveil le fera.
        runCatching { ReviveAlarms.schedule(this, ReviveAlarms.PERIOD_MS) }
        super.onDestroy()
    }

    private fun lastTrackText(): String = DetectionState.state.value.lastTrack?.let { "Dernier titre : $it" } ?: "Lance ta musique, je m'occupe du reste."

    private fun goForeground(text: String) {
        val notif = buildNotification(this, text)
        // Android 14+ exige un type ; avant, le type est facultatif (et `specialUse` n'existe pas)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }
    }

    companion object {
        private const val TAG = "NovaKeepAlive"
        const val NOTIFICATION_ID = 4242
        private const val EXTRA_TEXT = "text"

        fun buildNotification(context: Context, text: String): Notification {
            val open = PendingIntent.getActivity(
                context, 0, Intent().setClassName(context, "com.gagmusic.app.MainActivity").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return NotificationCompat.Builder(context, NovaStatsApp.CHANNEL_SERVICE)
                .setSmallIcon(com.novastats.app.R.drawable.ic_notification)
                .setContentTitle("🎧 NovaStats veille")
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .setSilent(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }

        /** Dernière raison de refus journalisée (évite de spammer le journal à chaque tentative). */
        private var lastRefusal: String? = null
        private var lastRefusalAt = 0L

        /**
         * Démarre (ou rafraîchit) le service premier plan.
         *
         * Depuis Android 12, un process en arrière-plan n'a **pas le droit** de démarrer un service premier plan :
         * l'appel lève `ForegroundServiceStartNotAllowedException`. On ne peut pas le contourner — seul un appui de
         * l'utilisateur (notification) ou l'ouverture de l'app l'autorise. On journalise donc le refus : sans cette
         * ligne, impossible de distinguer « service tué » de « service relancé mais refusé ».
         */
        fun start(context: Context, text: String? = null): Boolean = runCatching {
            val i = Intent(context, NovaKeepAliveService::class.java)
            if (text != null) i.putExtra(EXTRA_TEXT, text)
            ContextCompat.startForegroundService(context, i)
            lastRefusal = null
            true
        }.onFailure {
            Log.w(TAG, "Lancement refusé : ${it.javaClass.simpleName}", it)
            val reason = it.javaClass.simpleName
            val now = System.currentTimeMillis()
            if (reason != lastRefusal || now - lastRefusalAt > 60_000L) {
                lastRefusal = reason
                lastRefusalAt = now
                DetectionState.log("⚠️ Service de veille refusé par le système ($reason)")
            }
        }.getOrDefault(false)

        fun stop(context: Context) = runCatching { context.stopService(Intent(context, NovaKeepAliveService::class.java)) }
    }
}
