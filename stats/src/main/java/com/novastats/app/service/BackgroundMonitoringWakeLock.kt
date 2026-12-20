package com.novastats.app.service

import android.content.Context
import android.os.PowerManager
import android.util.Log

/**
 * Verrou distinct du verrou de lecture : maintient le CPU éveillé pendant que NovaStats est en arrière-plan,
 * y compris avant le démarrage du premier morceau. Android libère automatiquement le verrou si le processus meurt.
 */
object BackgroundMonitoringWakeLock {
    private const val TAG = "NovaBackgroundLock"
    private const val LOCK_TAG = "NovaStats:BackgroundMonitoring"

    @Volatile
    private var wakeLock: PowerManager.WakeLock? = null

    @Synchronized
    fun acquire(context: Context) {
        runCatching {
            val lock = wakeLock ?: context.applicationContext
                .getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, LOCK_TAG)
                .apply { setReferenceCounted(false) }
                .also { wakeLock = it }
            if (!lock.isHeld) {
                lock.acquire()
                DetectionState.log("🔋 Surveillance arrière-plan : verrou CPU pris (attente du prochain morceau)")
                Log.i(TAG, "Background monitoring wake lock acquired")
            }
        }.onFailure {
            Log.w(TAG, "Could not acquire background monitoring wake lock", it)
            DetectionState.error(it)
        }
    }

    @Synchronized
    fun release(reason: String) {
        val lock = wakeLock ?: return
        if (lock.isHeld) {
            runCatching { lock.release() }
                .onSuccess {
                    DetectionState.log("🔋 Verrou de surveillance libéré : $reason")
                    Log.i(TAG, "Background monitoring wake lock released: $reason")
                }
                .onFailure {
                    Log.w(TAG, "Could not release background monitoring wake lock", it)
                    DetectionState.error(it)
                }
        }
        wakeLock = null
    }
}
