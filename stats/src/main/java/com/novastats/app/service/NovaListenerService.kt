package com.novastats.app.service

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.novastats.app.NovaStatsApp
import com.novastats.app.data.db.entity.NowPlayingEntity
import com.novastats.app.data.db.entity.ScrobbleEntity
import com.novastats.app.data.db.entity.ScrobbleStatus
import com.novastats.app.domain.ReviewRules
import com.novastats.app.domain.ScrobbleRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Service de détection NovaStats.
 *
 *  Source principale : MediaSession (via MediaSessionManager — nécessite l'accès NotificationListener).
 *  Fallback          : notifications média (extras du template MediaStyle).
 *  Whitelist         : vide = toutes les apps média sont suivies ; sinon seules les apps listées.
 *  Diagnostic        : tout est journalisé dans [DetectionState] (Réglages → Diagnostic détection).
 */
class NovaListenerService : NotificationListenerService() {

    private val tag = "NovaListener"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** Room writes triggered by separate MediaSession callbacks must never race or reorder. */
    private val persistenceMutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val tracker = ScrobbleTracker()
    private var tickJob: Job? = null
    private var sessionGoneJob: Job? = null
    private var sessionGoneGeneration = 0
    private var lastActiveSessionsPollMs = 0L
    private var backgroundMonitoringEnabled = true
    /** Maintient le CPU éveillé uniquement pendant une lecture active, écran éteint compris. */
    private var playbackWakeLock: PowerManager.WakeLock? = null
    private var playbackWakeLockAcquiredAt = 0L
    private var controllers = emptyMap<String, MediaController>()
    private val callbacks = HashMap<String, MediaController.Callback>()
    private var whitelist: Set<String> = emptySet()
    private var blacklistArtists: Set<String> = emptySet()
    private var blacklistKeywords: Set<String> = emptySet()
    private var filterLongTracks = true
    private var activePackage: String? = null

    /* ---- ♻️ Récupération du temps perdu pendant un gel (voir FrozenRecovery) ---- */
    /** Le repère de gel n'est évalué qu'une fois par connexion du listener. */
    private var recoveryChecked = false
    private var pendingRecoveryMs = 0L
    private var pendingRecoveryKey: ScrobbleTracker.TrackKey? = null

    /* ---- 🔇 Fraîcheur du lecteur (position réellement publiée ?) ---- */
    /** Dernier titre pour lequel on a déjà signalé un lecteur muet (évite de spammer le journal). */
    private var staleLoggedFor: String? = null

    /* ---- 💾 Écritures allégées de now_playing ---- */
    private var lastNowPlayingWrite = 0L
    private var lastNowPlayingSig: String? = null

    private val app get() = application as NovaStatsApp
    private lateinit var sessionManager: MediaSessionManager
    private val component by lazy { ComponentName(this, NovaListenerService::class.java) }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list -> bindControllers(list.orEmpty()) }

    override fun onCreate() {
        super.onCreate()
        sessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        DetectionState.bind(this)
        DetectionState.log("Service créé")
        scope.launch {
            launch {
                app.settings.backgroundMonitoringWakeLock.collect { enabled ->
                    backgroundMonitoringEnabled = enabled
                    mainHandler.post { if (enabled) refreshSessions() }
                }
            }
            launch { app.settings.thresholdSec.collect { tracker.updateThreshold(it); DetectionState.log("Seuil : ${it}s") } }
            launch { app.settings.blacklistArtists.collect { blacklistArtists = it.map { a -> a.trim().lowercase() }.toSet() } }
            launch { app.settings.filterLongTracks.collect { filterLongTracks = it } }
            launch { app.settings.blacklistKeywords.collect { blacklistKeywords = it.map { k -> k.trim().lowercase() }.filter { k -> k.isNotEmpty() }.toSet() } }
            launch {
                app.settings.whitelist.collect {
                    whitelist = it
                    DetectionState.log(if (it.isEmpty()) "Whitelist : toutes les apps" else "Whitelist : ${it.size} app(s)")
                    mainHandler.post { refreshSessions() }
                }
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.i(tag, "Listener connecté")
        DetectionState.connected(true)
        ServiceHealth.connected(this, true)
        DetectionState.log("Accès aux notifications : connecté")
        // Service premier plan compagnon : empêche le gel du process quand l'app n'est plus à l'écran
        NovaKeepAliveService.start(this)
        // Nouvelle connexion : on retentera une récupération du temps perdu au premier titre vu
        recoveryChecked = false
        pendingRecoveryMs = 0L
        pendingRecoveryKey = null
        runCatching {
            sessionManager.addOnActiveSessionsChangedListener(sessionsListener, component, mainHandler)
            DetectionState.mediaSessionAvailable(true)
            refreshSessions()
        }.onFailure {
            Log.w(tag, "MediaSession indisponible, fallback notifications", it)
            DetectionState.mediaSessionAvailable(false)
            DetectionState.error(it)
            DetectionState.log("MediaSession indisponible → fallback notifications")
        }
        // Rejouer les notifications média déjà affichées
        runCatching { activeNotifications?.forEach { onNotificationPosted(it) } }
        startTicker()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        DetectionState.connected(false)
        ServiceHealth.connected(this, false)
        DetectionState.log("Accès aux notifications : déconnecté → demande de reconnexion")
        runCatching { sessionManager.removeOnActiveSessionsChangedListener(sessionsListener) }
        cancelPendingPlayerGone()
        unbindAll()
        tickJob?.cancel()
        // On ne recevra plus d'événements : clôture propre de l'écoute en cours (sinon son chrono continuerait à tourner)
        activePackage = null
        handle(tracker.onPlayerGone())
        syncPlaybackWakeLock()
        BackgroundMonitoringWakeLock.release("listener déconnecté — détection indisponible")
        requestRebind(component)
    }

    override fun onDestroy() {
        DetectionState.connected(false)
        ServiceHealth.connected(this, false)
        DetectionState.log("Service détruit")
        cancelPendingPlayerGone()
        unbindAll()
        tickJob?.cancel()
        // Arrête d'abord les écritures du scope; la clôture finale est alors persistée sans concurrence.
        scope.cancel()
        val finalEvents = tracker.onPlayerGone()
        releasePlaybackWakeLock()
        BackgroundMonitoringWakeLock.release("service détruit")
        if (finalEvents.isNotEmpty()) runCatching {
            kotlinx.coroutines.runBlocking(Dispatchers.IO) { kotlinx.coroutines.withTimeout(3_000) { handleNow(finalEvents) } }
        }
        super.onDestroy()
    }

    /* ---------------- MediaSession (source principale) ---------------- */

    private fun refreshSessions(reconcileExisting: Boolean = false) {
        runCatching { bindControllers(sessionManager.getActiveSessions(component), reconcileExisting) }
            .onFailure { DetectionState.error(it) }
    }

    private fun isAllowed(pkg: String) = pkg != GAGMUSIC_PACKAGE && (whitelist.isEmpty() || pkg in whitelist)

    /** Blacklist artistes (nom exact, insensible à la casse) et mots-clés (contenus dans le titre ou l'artiste : podcast, épisode…). */
    private fun isBlacklisted(title: String, artist: String?): Boolean {
        val a = artist?.trim()?.lowercase()
        if (a != null && a in blacklistArtists) return true
        val hay = (title + " " + (artist ?: "")).lowercase()
        return blacklistKeywords.any { hay.contains(it) }
    }

    private fun bindControllers(list: List<MediaController>, reconcileExisting: Boolean = false) {
        val wanted = list.filter { isAllowed(it.packageName) }.associateBy { it.packageName }
        val ignored = list.map { it.packageName }.filterNot { isAllowed(it) }
        DetectionState.sessions(wanted.keys.toList(), ignored)

        // Une app peut remplacer sa MediaSession sans changer de package. Réattacher aussi dans ce cas.
        controllers.forEach { (pkg, oldController) ->
            val replacement = wanted[pkg]
            val tokenChanged = replacement != null && replacement.sessionToken != oldController.sessionToken
            if (replacement == null || tokenChanged) {
                callbacks.remove(pkg)?.let { runCatching { oldController.unregisterCallback(it) } }
                DetectionState.log(if (replacement == null) "Session fermée : $pkg" else "Session renouvelée : $pkg")
                if (pkg == activePackage && replacement == null) {
                    activePackage = null
                    schedulePlayerGone("session $pkg disparue")
                }
            }
        }

        wanted.forEach { (pkg, controller) ->
            val existing = controllers[pkg]
            val needsAttach = existing == null || existing.sessionToken != controller.sessionToken
            if (needsAttach) {
                if (existing == null) DetectionState.log("Session détectée : $pkg")
                val callback = object : MediaController.Callback() {
                    override fun onMetadataChanged(metadata: MediaMetadata?) { onSession(pkg, metadata, controller.playbackState) }
                    override fun onPlaybackStateChanged(state: PlaybackState?) { onSession(pkg, controller.metadata, state) }
                    override fun onSessionDestroyed() {
                        DetectionState.log("Session détruite : $pkg")
                        // Une ancienne session peut signaler sa destruction après que le lecteur en a créé une nouvelle.
                        if (controllers[pkg]?.sessionToken == controller.sessionToken && pkg == activePackage) {
                            activePackage = null
                            schedulePlayerGone("session $pkg détruite")
                        }
                    }
                }
                controller.registerCallback(callback, mainHandler)
                callbacks[pkg] = callback
                onSession(pkg, controller.metadata, controller.playbackState)
            } else if (reconcileExisting) {
                // Relecture périodique des états : certains lecteurs changent leur session sans envoyer le callback attendu.
                // Ne réinjecte pas les vieilles sessions en pause des autres lecteurs.
                val state = controller.playbackState
                if (state?.state == PlaybackState.STATE_PLAYING || tracker.current?.key?.sourceApp == pkg) {
                    onSession(pkg, controller.metadata, state)
                }
            }
        }
        controllers = wanted
    }

    /** Un remplacement très bref de MediaSession ne doit pas clore une écoute à 0 seconde. */
    private fun schedulePlayerGone(reason: String) {
        val expectedKey = tracker.current?.key ?: return
        sessionGoneJob?.cancel()
        val generation = ++sessionGoneGeneration
        DetectionState.log("⏳ $reason — attente ${SESSION_REPLACEMENT_GRACE_MS / 1000}s d'une session de remplacement")
        sessionGoneJob = scope.launch(Dispatchers.Main) {
            delay(SESSION_REPLACEMENT_GRACE_MS)
            if (generation == sessionGoneGeneration && tracker.current?.key == expectedKey && activePackage == null) {
                handle(tracker.onPlayerGone())
                syncPlaybackWakeLock()
                DetectionState.log("Aucune session de remplacement — écoute clôturée")
            }
            if (generation == sessionGoneGeneration) sessionGoneJob = null
        }
    }

    private fun cancelPendingPlayerGone() {
        sessionGoneGeneration++
        sessionGoneJob?.cancel()
        sessionGoneJob = null
    }

    private fun unbindAll() {
        controllers.forEach { (pkg, c) -> callbacks.remove(pkg)?.let { runCatching { c.unregisterCallback(it) } } }
        controllers = emptyMap()
    }

    private fun onSession(packageName: String, metadata: MediaMetadata?, state: PlaybackState?) {
        if (packageName == GAGMUSIC_PACKAGE) return // GagMusic's durable listen ledger is imported by GagApplication.
        try {
            if (metadata == null) {
                DetectionState.log("$packageName : pas de métadonnées (état ${stateName(state)})")
                return
            }
            val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
                ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.takeIf { it.isNotBlank() }
            if (title == null) {
                DetectionState.log("$packageName : pas de titre dans les métadonnées (état ${stateName(state)})")
                return
            }
            val isPlaying = state?.state == PlaybackState.STATE_PLAYING
            // Multi-players : premier arrivé prioritaire, switch seulement si l'actif est en pause
            if (activePackage != null && activePackage != packageName) {
                val activeState = controllers[activePackage]?.playbackState?.state
                if (activeState == PlaybackState.STATE_PLAYING) return
            }
            if (isPlaying) activePackage = packageName

            val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            val durationMs = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION).takeIf { it > 0 }
            val tooLong = filterLongTracks && durationMs != null && durationMs > 10 * 60_000L
            if (isBlacklisted(title, artist) || tooLong) {
                if (tracker.current != null) {
                    handle(tracker.onPlayerGone())
                    syncPlaybackWakeLock()
                    DetectionState.log(if (tooLong) "⏭️ > 10 min ignoré (filtre) : $title" else "⛔ Blacklist : $title — ${artist ?: ""}")
                }
                return
            }
            val key = ScrobbleTracker.TrackKey(
                title = title,
                artist = artist,
                album = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM),
                durationMs = durationMs,
                sourceApp = packageName,
                albumArtist = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            )
            cancelPendingPlayerGone()
            val position = realPosition(state)
            // ♻️ Premier titre vu après une reconnexion : y a-t-il eu un gel récupérable ?
            if (!recoveryChecked && isPlaying) evaluateFrozenRecovery(key, packageName, position)
            if (tracker.current?.key != key) {
                DetectionState.lastTrack(key.display)
                DetectionState.log("▶ ${key.display} [$packageName] ${stateName(state)}")
            }
            // onTrackChanged gère aussi le même titre (mise à jour de position + détection de loop)
            val fresh = playerFresh(state)
            if (isPlaying) notePlayerSilence(key, state)
            val events = tracker.onTrackChanged(key, isPlaying, position, source = "MEDIA_SESSION", positionFresh = fresh) +
                tracker.onPlaybackStateChanged(isPlaying, position, positionFresh = fresh)
            applyPendingRecovery()
            syncPlaybackWakeLock()
            handle(events)
        } catch (t: Throwable) {
            Log.e(tag, "onSession", t)
            DetectionState.error(t)
        }
    }

    /**
     * ♻️ Compare la position actuelle du lecteur au dernier repère laissé par le service (voir [FrozenRecovery]).
     * Un crédit n'est retenu que si le titre, l'artiste, le lecteur et l'avancée de position concordent.
     */
    private fun evaluateFrozenRecovery(key: ScrobbleTracker.TrackKey, sourceApp: String, positionMs: Long?) {
        recoveryChecked = true
        val mark = FrozenRecovery.load(this) ?: return
        val decision = FrozenRecovery.evaluate(
            mark = mark, title = key.title, artist = key.artist, sourceApp = sourceApp,
            positionMs = positionMs, durationMs = key.durationMs, nowElapsed = SystemClock.elapsedRealtime()
        )
        if (!decision.recovered) {
            if (decision.gapMs >= ScrobbleRules.FREEZE_GAP_MS) {
                DetectionState.log("🧊 Trou de ${decision.gapMs / 1000}s non récupérable : ${decision.reason}")
            }
            return
        }
        pendingRecoveryMs = decision.creditMs
        pendingRecoveryKey = key
        DetectionState.log("♻️ Gel de ${decision.gapMs / 1000}s — ${decision.creditMs / 1000}s récupérables (${decision.reason})")
    }

    /** Crédite le temps reconstitué à l'écoute qui vient de démarrer, une seule fois. */
    private fun applyPendingRecovery() {
        val expected = pendingRecoveryKey ?: return
        val credit = pendingRecoveryMs
        pendingRecoveryKey = null
        pendingRecoveryMs = 0L
        val cur = tracker.current ?: return
        if (cur.key != expected) return
        if (credit > 0L && tracker.creditRecovered(credit) > 0L) {
            DetectionState.log("♻️ ${credit / 1000}s récupérées (le lecteur a continué pendant le gel)")
        }
    }

    /**
     * 🔇 Le lecteur publie-t-il encore sa position ?
     *
     * `PlaybackState.lastPositionUpdateTime` est en `elapsedRealtime` : il n'avance que lorsque le lecteur
     * republie son état. Beaucoup de lecteurs (dont Namida) cessent de le faire quand l'écran s'éteint ou que
     * l'app passe en arrière-plan. Sans ce test, NovaStats croyait que la lecture était en pause et **cessait de
     * compter** — exactement le symptôme « dès que je sors de l'appli, plus rien n'est compté ».
     */
    private fun playerFresh(state: PlaybackState?): Boolean {
        state ?: return false
        val last = state.lastPositionUpdateTime
        if (last <= 0L) return false
        val age = SystemClock.elapsedRealtime() - last
        // Un état en pause peut légitimement ne plus être rafraîchi : seule la lecture compte ici.
        return age <= ScrobbleRules.PLAYER_STALE_MS
    }

    /** Journalise une seule fois par titre le passage en « lecteur muet », avec l'âge de la dernière position. */
    private fun notePlayerSilence(key: ScrobbleTracker.TrackKey, state: PlaybackState?) {
        val age = state?.lastPositionUpdateTime?.let { SystemClock.elapsedRealtime() - it } ?: -1L
        if (age < 0 || age > ScrobbleRules.PLAYER_STALE_MS) {
            val id = "${key.sourceApp}|${key.display}"
            if (staleLoggedFor != id) {
                staleLoggedFor = id
                DetectionState.playerSilent(true)
                DetectionState.log(
                    "🔇 Lecteur muet (position non rafraîchie depuis ${if (age < 0) "jamais" else "${age / 1000}s"}) " +
                        "— comptage à l'horloge : ${key.display}"
                )
            }
        } else if (staleLoggedFor != null) {
            DetectionState.log("🔊 Lecteur de nouveau audible (position fraîche) : ${key.display}")
            staleLoggedFor = null
            DetectionState.playerSilent(false)
        }
    }

    private fun stateName(state: PlaybackState?) = when (state?.state) {
        PlaybackState.STATE_PLAYING -> "PLAYING"
        PlaybackState.STATE_PAUSED -> "PAUSED"
        PlaybackState.STATE_STOPPED -> "STOPPED"
        PlaybackState.STATE_BUFFERING -> "BUFFERING"
        null -> "NO_STATE"
        else -> "STATE_${state.state}"
    }

    /* ---------------- Notifications (fallback) ---------------- */

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            if (controllers.containsKey(sbn.packageName)) return // déjà couvert par MediaSession
            if (!isAllowed(sbn.packageName)) return
            val extras = sbn.notification.extras ?: return
            val template = extras.getString("android.template") ?: ""
            val hasMediaSession = extras.containsKey("android.mediaSession")
            if (!template.contains("MediaStyle") && !hasMediaSession) return
            val title = extras.getCharSequence("android.title")?.toString()?.takeIf { it.isNotBlank() } ?: return
            val artist = extras.getCharSequence("android.text")?.toString()
            if (isBlacklisted(title, artist)) return
            val key = ScrobbleTracker.TrackKey(title, artist, null, null, sbn.packageName)
            if (tracker.current?.key == key) return
            DetectionState.lastTrack(key.display)
            DetectionState.log("▶ ${key.display} [${sbn.packageName}] via notification")
            // Sans état de lecture fiable, on suppose "en lecture" tant que la notification est présente.
            handle(tracker.onTrackChanged(key, isPlaying = true, source = "NOTIFICATION"))
            syncPlaybackWakeLock()
        } catch (t: Throwable) {
            Log.e(tag, "onNotificationPosted", t)
            DetectionState.error(t)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (tracker.current?.key?.sourceApp == sbn.packageName && !controllers.containsKey(sbn.packageName)) {
            DetectionState.log("Notification retirée : ${sbn.packageName} — attente d'une session de remplacement")
            activePackage = null
            schedulePlayerGone("notification de ${sbn.packageName} retirée")
        }
    }

    /* ---------------- Ticker (validation du seuil) ---------------- */

    /**
     * Position réelle du lecteur : position annoncée + temps écoulé depuis sa mise à jour (× vitesse) si en lecture.
     * `lastPositionUpdateTime` est en elapsedRealtime, insensible aux gels du process de NovaStats.
     * null si le lecteur ne fournit pas de position.
     */
    private fun realPosition(state: PlaybackState?): Long? {
        state ?: return null
        val p = state.position
        if (p < 0) return null
        if (state.state != PlaybackState.STATE_PLAYING) return p
        val speed = if (state.playbackSpeed > 0f) state.playbackSpeed else 1f
        val elapsed = (android.os.SystemClock.elapsedRealtime() - state.lastPositionUpdateTime).coerceAtLeast(0L)
        return p + (elapsed * speed).toLong()
    }

    /** Le lecteur actif publie-t-il encore sa position ? (voir [playerFresh]) */
    private fun activeFresh(): Boolean {
        val pkg = tracker.current?.key?.sourceApp ?: return true
        val c = controllers[pkg] ?: return true
        return playerFresh(c.playbackState)
    }

    /** Position réelle du lecteur actif (pour le garde-fou du ticker). */
    private fun activePosition(): Long? {
        val pkg = tracker.current?.key?.sourceApp ?: return null
        val c = controllers[pkg] ?: return null
        return runCatching { realPosition(c.playbackState) }.getOrNull()
    }

    /**
     * Garde le CPU éveillé pendant une écoute réelle : le service au premier plan protège le processus,
     * mais ne garantit pas à lui seul que le CPU exécutera le ticker quand l'écran s'éteint.
     * Le bail expire automatiquement après 10 min et est renouvelé toutes les 5 min par le ticker.
     */
    private fun syncPlaybackWakeLock() {
        val shouldHold = tracker.current?.playingSince != null
        val existing = playbackWakeLock
        if (!shouldHold) {
            if (existing?.isHeld == true) {
                runCatching { existing.release() }
                    .onFailure { Log.w(tag, "Libération du verrou CPU impossible", it); DetectionState.error(it) }
                DetectionState.log("🔋 Verrou CPU libéré (aucune lecture active)")
            }
            playbackWakeLock = null
            playbackWakeLockAcquiredAt = 0L
            return
        }

        val now = SystemClock.elapsedRealtime()
        val isHeld = existing?.isHeld == true
        val shouldRenew = isHeld && now - playbackWakeLockAcquiredAt >= PLAYBACK_WAKE_LOCK_RENEW_MS
        if (isHeld && !shouldRenew) return

        runCatching {
            if (isHeld) existing?.release()
            val lock = existing ?: getSystemService(PowerManager::class.java).newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "$packageName:NovaStatsPlayback"
            ).apply { setReferenceCounted(false) }
            lock.acquire(PLAYBACK_WAKE_LOCK_TIMEOUT_MS)
            playbackWakeLock = lock
            playbackWakeLockAcquiredAt = now
            DetectionState.log(if (isHeld) "🔋 Verrou CPU renouvelé (lecture active)" else "🔋 Verrou CPU actif (lecture active)")
        }.onFailure {
            Log.e(tag, "Verrou CPU indisponible", it)
            DetectionState.error(it)
            DetectionState.log("⚠️ Verrou CPU indisponible : ${it.javaClass.simpleName}")
        }
    }

    private fun releasePlaybackWakeLock() {
        val lock = playbackWakeLock
        playbackWakeLock = null
        playbackWakeLockAcquiredAt = 0L
        if (lock?.isHeld == true) {
            runCatching { lock.release() }
                .onFailure { Log.w(tag, "Libération du verrou CPU impossible", it); DetectionState.error(it) }
            DetectionState.log("🔋 Verrou CPU libéré (service arrêté)")
        }
    }

    /**
     * Ticker 1 s — sur le **thread principal**, comme les callbacks MediaSession : le tracker n'est ainsi jamais
     * touché par deux threads à la fois (plus de course entre un tick et un changement de titre).
     */
    private fun startTicker() {
        tickJob?.cancel()
        tickJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                delay(1_000)
                val elapsedNow = SystemClock.elapsedRealtime()
                if (backgroundMonitoringEnabled && elapsedNow - lastActiveSessionsPollMs >= ACTIVE_SESSION_REFRESH_MS) {
                    lastActiveSessionsPollMs = elapsedNow
                    // Certains lecteurs (dont Namida) peuvent remplacer leur MediaSession sans callback fiable.
                    // Le verrou arrière-plan permet au ticker de retrouver l'état publié par Android.
                    refreshSessions(reconcileExisting = true)
                }
                val observed = tracker.current
                val controller = observed
                    ?.takeIf { it.playingSince != null }
                    ?.let { controllers[it.key.sourceApp] }
                if (observed != null && observed.playingSince != null && controller != null) {
                    // Le lecteur peut cesser d'envoyer des callbacks quand l'écran s'éteint :
                    // vérifier la fraîcheur depuis le ticker pour que le diagnostic reflète aussi ce cas.
                    notePlayerSilence(observed.key, runCatching { controller.playbackState }.getOrNull())
                } else if (staleLoggedFor != null) {
                    staleLoggedFor = null
                    DetectionState.playerSilent(false)
                }
                val tickEvents = tracker.onTick(positionMs = activePosition(), positionFresh = activeFresh())
                syncPlaybackWakeLock()
                handle(tickEvents)
                ServiceHealth.heartbeat(this@NovaListenerService)
                val cur = tracker.current
                if (cur != null) {
                    val now = System.currentTimeMillis()
                    // Instantané pris sur le thread principal, persisté hors thread principal
                    val snap = NowPlayingEntity(
                        trackId = null, rawTitle = cur.key.title, rawArtist = cur.key.artist, rawAlbum = cur.key.album, startedAt = cur.startedAt,
                        progressMs = cur.listenedMs(now), positionMs = cur.estimatedPositionMs(now), durationMs = cur.key.durationMs,
                        isPlaying = cur.playingSince != null, sourceApp = cur.key.sourceApp,
                        scrobbleStatus = if (cur.isValidated) "VALIDATED" else "PENDING"
                    )
                    // ♻️ Repère laissé avant un éventuel gel : titre + position réelle (écrit au plus toutes les 5 s)
                    FrozenRecovery.mark(
                        this@NovaListenerService, cur.key.title, cur.key.artist, cur.key.sourceApp,
                        snap.positionMs, cur.startedAt
                    )
                    // Allègement : on n'écrit en base que si quelque chose change, ou toutes les 2 s pour la progression.
                    // L'ancien upsert chaque seconde réveillait Room en permanence — du travail que le tueur de mémoire adore.
                    val elapsed = SystemClock.elapsedRealtime()
                    val sig = "${cur.key}|${snap.scrobbleStatus}|${snap.isPlaying}"
                    val periodicDue = snap.isPlaying && elapsed - lastNowPlayingWrite >= NOW_PLAYING_EVERY_MS
                    if (sig != lastNowPlayingSig || periodicDue) {
                        lastNowPlayingSig = sig
                        lastNowPlayingWrite = elapsed
                        scope.launch(Dispatchers.Main.immediate) { runCatching { persistNowPlaying(snap) }.onFailure { e -> DetectionState.error(e) } }
                    }
                }
            }
        }
    }

    /* ---------------- Persistance ---------------- */

    private fun handle(events: List<ScrobbleTracker.Event>) {
        if (events.isEmpty()) return
        // Tous les appels proviennent du thread principal : démarrer ici conserve leur ordre
        // avant que les suspendus Room ne s'entrelacent sur IO.
        scope.launch(Dispatchers.Main.immediate) { handleNow(events) }
    }

    private suspend fun handleNow(events: List<ScrobbleTracker.Event>) = persistenceMutex.withLock {
        for ((eventIndex, e) in events.withIndex()) {
            try {
                when (e) {
                    is ScrobbleTracker.Event.Started -> updateNowPlaying(e.session)
                    is ScrobbleTracker.Event.Validated -> {
                        DetectionState.log("✅ Validé : ${e.session.key.display}")
                        persist(e.session, ended = false)
                    }
                    is ScrobbleTracker.Event.Ended -> {
                        if (e.wasValidated) persist(e.session, ended = true)
                        else DetectionState.log("⏭ Skip avant seuil (${e.listenedMs / 1000}s) : ${e.session.key.display}")
                        // Changement direct A→B : ne publie pas un état vide entre l'ancienne fin et le nouveau départ.
                        val startedLaterInBatch = events.drop(eventIndex + 1).any { it is ScrobbleTracker.Event.Started }
                        val newerSessionAlreadyActive = tracker.current?.let { it !== e.session } == true
                        if (!startedLaterInBatch && !newerSessionAlreadyActive) {
                            app.database.nowPlayingDao().upsert(NowPlayingEntity(scrobbleStatus = "IDLE"))
                        }
                    }
                    is ScrobbleTracker.Event.Gap -> {
                        ServiceHealth.recordGap(this@NovaListenerService, e.gapMs)
                        if (e.recoveredMs > 0L) {
                            val lost = (e.gapMs - e.recoveredMs) / 1000
                            DetectionState.log(
                                "🧊 Trou de ${e.gapMs / 1000}s : ${e.recoveredMs / 1000}s récupérées (position du lecteur), " +
                                    "${if (lost > 0) "$lost s perdues" else "rien de perdu"} : ${e.session.key.display}"
                            )
                        } else {
                            DetectionState.log("🧊 Trou de ${e.gapMs / 1000}s non compté (service gelé / déconnecté) : ${e.session.key.display}")
                        }
                    }
                    ScrobbleTracker.Event.None -> Unit
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.e(tag, "handle $e", failure)
                DetectionState.error(failure)
            }
        }
    }

    private suspend fun updateNowPlaying(s: ScrobbleTracker.Session) {
        val now = System.currentTimeMillis()
        writeNowPlaying(
            NowPlayingEntity(
                trackId = null,
                rawTitle = s.key.title, rawArtist = s.key.artist, rawAlbum = s.key.album, startedAt = s.startedAt,
                progressMs = s.listenedMs(now), positionMs = s.estimatedPositionMs(now), durationMs = s.key.durationMs,
                isPlaying = s.playingSince != null, sourceApp = s.key.sourceApp,
                scrobbleStatus = if (s.isValidated) "VALIDATED" else "PENDING"
            )
        )
    }

    private suspend fun persistNowPlaying(snap: NowPlayingEntity) = persistenceMutex.withLock {
        writeNowPlaying(snap)
    }

    /** Caller owns [persistenceMutex], except the final onDestroy drain which runs after scope cancellation. */
    private suspend fun writeNowPlaying(snap: NowPlayingEntity) {
        val trackId = if (snap.scrobbleStatus == "VALIDATED") app.library.peekTrackId(snap.rawTitle ?: return, snap.rawArtist ?: "Artiste inconnu") else null
        app.database.nowPlayingDao().upsert(snap.copy(trackId = trackId))
    }

    /**
     * Enregistre / met à jour l'écoute en base. La clé d'unicité (track_id + started_at) évite les doublons
     * entre l'événement Validated et l'événement Ended.
     */
    private suspend fun persist(s: ScrobbleTracker.Session, ended: Boolean) {
        val artistRaw = s.key.artist ?: "Artiste inconnu"
        // L'album du lecteur reste en rawAlbum pour diagnostic; il ne crée ni ne remplace un rattachement d'album.
        val resolved = app.library.resolve(
            rawTitleIn = s.key.title,
            rawArtistsIn = artistRaw,
            rawAlbumIn = s.key.album,
            durationMs = s.key.durationMs,
            albumArtist = s.key.albumArtist,
            useReaderAlbum = false
        )
        val now = System.currentTimeMillis()
        val listened = s.listenedMs(now)
        // ⚠️ À corriger — score par source : MediaSession 100 · Notification complète 70 · incomplète 50 ;
        // titre / artiste « Unknown » → 50 max. Score < 70 → needs_review (sauf valeur déjà confirmée par l'utilisateur).
        val review = ReviewRules.evaluate(s.key.title, s.key.artist, s.detectionSource)
        val confirmed = review.reason != null && app.library.isConfirmed("TITLE", s.key.title) && (s.key.artist.isNullOrBlank() || app.library.isConfirmed("ARTIST", s.key.artist))
        val entity = ScrobbleEntity(
            trackId = resolved.trackId, artistId = resolved.primaryArtistId, albumId = resolved.albumIdAt(s.startedAt),
            startedAt = s.startedAt, validatedAt = s.validatedAt, endedAt = if (ended) now else null,
            durationListenedMs = listened, sourceApp = s.key.sourceApp, detectionSource = s.detectionSource,
            confidenceScore = if (confirmed) 100 else review.score,
            status = ScrobbleStatus.CONFIRMED,
            needsReview = review.score < 70 && !confirmed, reviewReason = if (confirmed) null else review.reason,
            rawTitle = s.key.title, rawArtist = s.key.artist, rawAlbum = s.key.album
        )
        val id = app.database.scrobbleDao().insert(entity)
        if (id == -1L) {
            // Déjà inséré à la validation → mise à jour de la durée / fin
            app.database.scrobbleDao().findByTrackAndStart(resolved.trackId, s.startedAt)?.let {
                app.database.scrobbleDao().update(it.copy(durationListenedMs = listened, endedAt = if (ended) now else it.endedAt))
            }
        }
        if (ended) {
            DetectionState.log("💾 Enregistré (${listened / 1000}s) : ${s.key.display}")
            // 🎉 Micro-événement : toute première écoute → mission « Premier Scrobble » accomplie
            if (app.database.scrobbleDao().countConfirmed() == 1) {
                runCatching { AchievementNotifier.firstScrobble(this, s.key.display) }
                runCatching { NovaAwardsUnlockWorker.schedule(this@NovaListenerService, s.startedAt) }
            }
            scheduleRebuild()
        }
    }

    private var rebuildJob: Job? = null

    /**
     * Recalcul des stats **regroupé** : plusieurs écoutes qui se terminent à quelques secondes d'intervalle
     * (fin de morceau + dégel, rafale d'événements…) ne déclenchent qu'un seul recalcul, 12 s après la dernière.
     * Le recalcul complet par écoute était la principale charge CPU du service en arrière-plan.
     */
    private fun scheduleRebuild() {
        rebuildJob?.cancel()
        val application = app
        val context = applicationContext
        // Le recalcul survit à la destruction/recréation du service : sinon la clôture finale pouvait écrire
        // l'écoute puis annuler le seul recalcul avec scope.cancel(), laissant l'interface dérivée périmée.
        rebuildJob = application.launchIoTask {
            delay(REBUILD_DEBOUNCE_MS)
            try {
                val news = application.rebuilder.rebuildAll(fullBillboard = false)
                com.novastats.app.util.runCatchingCancellable { AchievementNotifier.notify(context, news) }
                    .onFailure { DetectionState.error(it) }
                EnrichmentWorker.enqueue(context)
                // 🤖 Synchro agent (temporaire) : miroir complet vers le Gist, au plus une fois / 10 min.
                com.novastats.app.util.runCatchingCancellable { AgentSync.autoPush(application) }
            } catch (t: kotlinx.coroutines.CancellationException) {
                throw t
            } catch (t: Throwable) {
                Log.e(tag, "rebuild", t); DetectionState.error(t)
            }
        }
    }

    companion object {
        /**
         * Écriture de la ligne « en cours de lecture » au plus toutes les 2 s, et **uniquement en lecture** :
         * en pause, la ligne ne change plus, donc plus aucune écriture Room (l'app peut dormir).
         */
        private const val GAGMUSIC_PACKAGE = "com.gagmusic.app"
        private const val NOW_PLAYING_EVERY_MS = 2_000L
        private const val ACTIVE_SESSION_REFRESH_MS = 15_000L
        private const val SESSION_REPLACEMENT_GRACE_MS = 3_000L
        private const val PLAYBACK_WAKE_LOCK_TIMEOUT_MS = 10 * 60_000L
        private const val PLAYBACK_WAKE_LOCK_RENEW_MS = 5 * 60_000L

        /** Regroupement des recalculs : un cycle complet par rafale d'écoutes, pas un par écoute. */
        private const val REBUILD_DEBOUNCE_MS = 12_000L

        /** L'utilisateur a-t-il accordé l'accès aux notifications à NovaStats ? */
        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            return flat.split(":").any { ComponentName.unflattenFromString(it)?.packageName == context.packageName }
        }
    }
}
