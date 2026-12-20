package com.novastats.app.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log

/**
 * ⏰ Réveils de secours de la détection.
 *
 * Le chien de garde ([Watchdog]) tournait uniquement via WorkManager, or WorkManager est **différé** en veille
 * (Doze) et en « app standby » : c'est-à-dire exactement quand l'app est en arrière-plan, donc quand HiOS la gèle.
 * Une alarme `setAndAllowWhileIdle` traverse Doze : elle ne garantit pas la seconde, mais elle garantit que le
 * contrôle aura bien lieu, même app fermée.
 *
 * Trois usages :
 *  - **sonde** 90 s après une sortie de l'app ([AFTER_BACKGROUND_MS]) : elle écrit dans le journal si le service
 *    est encore vivant, figé ou mort — c'est la preuve dont on a besoin pour diagnostiquer un gel ;
 *  - reprise **2 s après** un balayage de l'app des récents ([AFTER_SWIPE_MS]) ;
 *  - relance périodique de secours ([PERIOD_MS]), en complément du Watchdog.
 *
 * Si le service ne revient pas, [ReviveReceiver] poste une notification de relance en un appui
 * ([DetectionAlert]) : l'appui de l'utilisateur est la seule exemption qui autorise un démarrage de service
 * premier plan depuis l'arrière-plan.
 */
object ReviveAlarms {
    private const val TAG = "NovaReviveAlarms"
    const val ACTION_REVIVE = "com.novastats.app.action.REVIVE"

    /** Appui sur le bouton « Relancer la détection » de la notification de secours. */
    const val ACTION_TAP = "com.novastats.app.action.REVIVE_TAP"

    const val EXTRA_PROBE = "probe"

    /** Contrôle périodique (aligné sur le Watchdog). */
    const val PERIOD_MS = 15 * 60_000L

    /** Après un balayage des récents : on repart vite, avant que le système ne tue définitivement le process. */
    const val AFTER_SWIPE_MS = 2_000L

    /** Après une sortie de l'app : sonde de diagnostic. */
    const val AFTER_BACKGROUND_MS = 90_000L

    /** Codes distincts : sinon, rouvrir l'app (qui reprogramme la chaîne) annulait la sonde de 90 s. */
    private const val RC_CHAIN = 7331
    private const val RC_PROBE = 7332

    fun schedule(context: Context, delayMs: Long = PERIOD_MS, probe: Boolean = false) {
        val am = runCatching { context.getSystemService(AlarmManager::class.java) }.getOrNull() ?: return
        val at = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(1_000L)
        runCatching { am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pendingIntent(context, probe)) }
            .onFailure { Log.w(TAG, "Programmation du réveil impossible", it) }
    }

    /** 🧪 Sonde : 90 s après la sortie de l'app, écrire dans le journal ce qu'il reste du service. */
    fun probe(context: Context) = schedule(context, AFTER_BACKGROUND_MS, probe = true)

    fun cancel(context: Context) {
        val am = runCatching { context.getSystemService(AlarmManager::class.java) }.getOrNull() ?: return
        runCatching { am.cancel(pendingIntent(context, false)) }
        runCatching { am.cancel(pendingIntent(context, true)) }
    }

    /** Réveil suivant : à appeler après chaque contrôle pour entretenir la chaîne. */
    fun chain(context: Context) = schedule(context, PERIOD_MS)

    private fun pendingIntent(context: Context, probe: Boolean): PendingIntent {
        val intent = Intent(context, ReviveReceiver::class.java)
            .setAction(ACTION_REVIVE)
            .putExtra(EXTRA_PROBE, probe)
        return PendingIntent.getBroadcast(
            context,
            if (probe) RC_PROBE else RC_CHAIN,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

/**
 * Reçoit le réveil programmé par [ReviveAlarms] ou l'appui sur la notification de relance.
 *
 * Ne fait rien de coûteux : c'est un contrôle, pas un calcul.
 */
class ReviveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val app = context.applicationContext
        runCatching { DetectionState.bind(app) }
        when (action) {
            ReviveAlarms.ACTION_TAP -> onUserTap(app)
            ReviveAlarms.ACTION_REVIVE -> onAlarm(app, probe = intent.getBooleanExtra(ReviveAlarms.EXTRA_PROBE, false))
        }
    }

    /** Appui sur « Relancer la détection » : action utilisateur ⇒ le service premier plan peut démarrer. */
    private fun onUserTap(app: Context) {
        DetectionState.log("🛰️ Relance demandée depuis la notification")
        runCatching { Watchdog.revive(app, "notification de relance") }
            .onFailure { Log.w("NovaRevive", "Relance impossible", it) }
        DetectionAlert.cancel(app)
        ReviveAlarms.chain(app)
    }

    private fun onAlarm(app: Context, probe: Boolean) {
        val before = ServiceHealth.load(app)
        val gapSec = if (before.lastHeartbeat <= 0L) -1 else (System.currentTimeMillis() - before.lastHeartbeat) / 1000
        runCatching { Watchdog.check(app, "réveil programmé") }
            .onFailure { Log.w("NovaRevive", "Contrôle impossible", it) }
        // Filet : si le listener est vivant mais que le service premier plan a été tué, on le relance.
        runCatching { NovaKeepAliveService.start(app) }
        val status = runCatching { Watchdog.status(app) }.getOrNull()

        // 🧾 Trace systématique : c'est elle qui prouve que l'alarme a bien été reçue (ou pas du tout).
        if (status != null) {
            com.novastats.app.util.CrashJournal.diag(
                app, "⏰ RÉVEIL",
                "${if (probe) "sonde 90s" else "périodique"} · connecté=${status.connected} · " +
                    "battement=${if (gapSec >= 0) "${gapSec}s" else "jamais"} · permission=${status.permission} · " +
                    "batterie_exempt=${status.batteryExempt} · notifs=${NotificationAccess.canPost(app)}"
            )
        }

        when {
            status == null -> Unit
            probe && !status.asleep -> DetectionState.log(
                "🧪 Sonde 90 s : service vivant (battement ${if (gapSec >= 0) "il y a ${gapSec}s" else "inconnu"})"
            )
            probe -> DetectionState.log(
                "🧪 Sonde 90 s : service ${if (!status.connected) "déconnecté" else "figé"} " +
                    "(battement ${if (gapSec >= 0) "il y a ${gapSec}s" else "inconnu"}) → relance"
            )
            else -> Unit
        }

        if (status != null && status.asleep) {
            // La relance automatique n'a pas suffi : on demande un appui (seule exemption autorisant un
            // démarrage de service premier plan depuis l'arrière-plan sur Android 12+).
            val lastSeen = ServiceHealth.ago(System.currentTimeMillis() - status.heartbeatAgeMs)
            DetectionAlert.notify(
                app,
                if (!status.connected) "Le service de détection n'est plus connecté depuis $lastSeen."
                else "Aucun signe de vie du service depuis $lastSeen."
            )
        } else {
            DetectionAlert.cancel(app)
        }

        ReviveAlarms.chain(app)
    }
}
