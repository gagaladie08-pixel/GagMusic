package com.novastats.app.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.novastats.app.NovaStatsApp
import com.novastats.app.R
import com.novastats.app.util.CrashJournal

/**
 * 🛰️ Notification de secours quand la détection est réellement coupée.
 *
 * Pourquoi une notification et pas seulement une alarme : depuis Android 12, un process en arrière-plan
 * **n'a pas le droit** de démarrer un service premier plan (`ForegroundServiceStartNotAllowedException`).
 * Une alarme peut donc réveiller l'app… sans pouvoir relancer le service qui la protège du gel.
 *
 * Il existe une exemption légale : **une action de l'utilisateur sur une notification**. Cette notification
 * porte donc un bouton « Relancer la détection » : un seul appui suffit à rebrancher le listener et à
 * relancer le service premier plan, sans ouvrir l'application.
 *
 * Limitée à une notification toutes les 30 min pour ne pas harceler — sauf [notify] appelée depuis l'écran
 * de diagnostic (test manuel), qui force l'envoi.
 *
 * **Chaque décision est journalisée** (📣 ALERTE dans le journal d'audit) : sans cela, une notification qui
 * n'apparaît pas est indiagnosticable — on ne sait pas si l'alarme n'a pas sonné, si la permission manque,
 * ou si le canal est bloqué.
 */
object DetectionAlert {

    private const val NOTIFICATION_ID = 4343
    private const val PREFS = "nova_detection_alert"
    private const val K_LAST = "last_posted"
    private const val MIN_INTERVAL_MS = 30 * 60_000L

    /** Raison du dernier refus d'affichage, pour l'écran de diagnostic. */
    @Volatile
    var lastOutcome: String? = null
        private set

    /** Poste la notification de relance. [force] ignore le délai anti-spam (test manuel). */
    fun notify(context: Context, reason: String, force: Boolean = false) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong(K_LAST, 0L) < MIN_INTERVAL_MS) {
            outcome(app, "ignorée (moins de 30 min depuis la précédente)")
            return
        }
        if (!NotificationAccess.canPost(app)) {
            val why = if (!NotificationAccess.hasRuntimePermission(app)) "permission POST_NOTIFICATIONS refusée"
            else "notifications de l'app désactivées"
            outcome(app, "impossible : $why")
            return
        }
        runCatching {
            val nm = NotificationManagerCompat.from(app)
            val tap = PendingIntent.getBroadcast(
                app,
                1,
                Intent(app, ReviveReceiver::class.java).setAction(ReviveAlarms.ACTION_TAP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(app, NovaStatsApp.CHANNEL_ALERT)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("🛰️ Détection coupée")
                .setContentText(reason)
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        "$reason\n\nTouche « Relancer la détection » : la détection repart sans ouvrir l'app."
                    )
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ERROR)
                .setAutoCancel(true)
                .setContentIntent(tap)
                .addAction(0, "Relancer la détection", tap)
                .build()
            nm.notify(NOTIFICATION_ID, notification)
            prefs.edit().putLong(K_LAST, now).apply()
            outcome(app, "envoyée ($reason)")
            DetectionState.log("🛰️ Notification de relance envoyée ($reason)")
        }.onFailure { outcome(app, "échec d'envoi : ${it.javaClass.simpleName}") }
    }

    fun cancel(context: Context) {
        runCatching { NotificationManagerCompat.from(context.applicationContext).cancel(NOTIFICATION_ID) }
    }

    private fun outcome(app: Context, message: String) {
        lastOutcome = message
        CrashJournal.diag(app, "📣 ALERTE", message)
    }
}
