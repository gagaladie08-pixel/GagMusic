package com.novastats.app.service

import com.novastats.app.domain.ScrobbleRules

/**
 * Machine à états d'une écoute — Kotlin pur (testable sans Android).
 *
 * Règles (Module Détection v3.0) :
 *  - Timer cumulé : le temps est conservé après une pause courte (< 10 min).
 *  - Pause longue (≥ 10 min) : la reprise démarre une NOUVELLE écoute.
 *  - Skip avant seuil : ignoré, rien de loggé.
 *  - Loop (repeat one) : chaque relecture = nouvelle écoute (détection via retour de position à ~0).
 *  - Crossfade : titre A clôturé si titre B détecté en < 10 s.
 *  - Seuil : 15 / 30 / 60 / 90 s (hot-reload).
 *
 * Robustesse (0.7.1) — le temps écouté n'est plus une simple différence d'horloge :
 *  1. **Plafond durée** : jamais plus que la durée du morceau (+ 5 s) — ou 20 min si inconnue.
 *  2. **Anti-gel** : si aucun tick / événement n'arrive pendant > 8 s (process gelé par le système,
 *     listener déconnecté…), le trou n'est pas compté ; un trou ≥ pause longue clôture l'écoute.
 *  3. **Position réelle** : quand le lecteur fournit sa position, le temps écouté est borné par
 *     l'avancée réelle de la position (+ 15 s) et un lecteur dont la position n'avance plus est traité comme en pause.
 */
class ScrobbleTracker(
    private var thresholdSec: Int = ScrobbleRules.DEFAULT_THRESHOLD_SEC,
    private val clock: () -> Long = System::currentTimeMillis
) {
    data class TrackKey(
        val title: String, val artist: String?, val album: String?, val durationMs: Long?, val sourceApp: String,
        val albumArtist: String? = null
    ) {
        val display get() = if (artist.isNullOrBlank()) title else "$artist — $title"
    }

    /** Écoute en cours. */
    data class Session(
        val key: TrackKey,
        val startedAt: Long,
        var accumulatedMs: Long = 0,
        var playingSince: Long? = null,
        var pausedAt: Long? = null,
        var validatedAt: Long? = null,
        var lastPositionMs: Long = 0,
        var lastPositionAt: Long = 0,
        val detectionSource: String,
        /** Position du lecteur au début de l'écoute (pour mesurer l'avancée réelle). */
        var startPositionMs: Long = 0,
        /** Position maximale réellement observée (lecteur) ; 0 = jamais reçue. */
        var maxPositionMs: Long = 0,
        /** Au moins une position > 0 reçue du lecteur → le plafond par position est fiable. */
        var positionKnown: Boolean = false,
        /** Dernier instant où la position réelle a avancé. */
        var positionAdvancedAt: Long = 0,
        /**
         * La position vient-elle d'une mise à jour **récente** du lecteur ?
         * Si le lecteur a cessé de publier (écran éteint, app en arrière-plan), sa position se fige : elle ne doit
         * alors plus servir de plafond ni de détection de pause, sinon le temps écouté se bloque.
         */
        var positionFresh: Boolean = true
    ) {
        /** Temps écouté brut (horloge), sans plafonds. */
        fun rawListenedMs(now: Long): Long = accumulatedMs + (playingSince?.let { now - it } ?: 0L)

        /** Temps écouté plafonné : durée du morceau, et avancée réelle de la position quand elle est fiable. */
        fun listenedMs(now: Long): Long {
            var l = ScrobbleRules.capListened(rawListenedMs(now), key.durationMs)
            // 🔇 Position périmée (lecteur muet) : on ne plafonne plus par elle, sinon le compteur se fige.
            if (positionKnown && positionFresh && maxPositionMs > startPositionMs) {
                l = l.coerceAtMost(maxPositionMs - startPositionMs + ScrobbleRules.POSITION_MARGIN_MS)
            }
            return l.coerceAtLeast(0L)
        }

        /** Position estimée dans le morceau (dernière position connue + temps écoulé si en lecture). */
        fun estimatedPositionMs(now: Long): Long {
            val p = if (playingSince != null && lastPositionAt > 0) lastPositionMs + (now - lastPositionAt) else lastPositionMs
            return key.durationMs?.let { p.coerceAtMost(it) } ?: p
        }
        val isValidated get() = validatedAt != null

        internal fun observePosition(positionMs: Long?, now: Long) {
            if (positionMs == null || positionMs < 0) return
            lastPositionMs = positionMs; lastPositionAt = now
            if (positionMs > 0) {
                if (!positionKnown) {
                    // Première position connue : on en déduit la position de départ (position − temps déjà compté)
                    positionKnown = true
                    startPositionMs = maxOf(0L, positionMs - rawListenedMs(now))
                    maxPositionMs = positionMs
                    positionAdvancedAt = now
                } else if (positionMs > maxPositionMs) {
                    maxPositionMs = positionMs
                    positionAdvancedAt = now
                }
            }
        }
    }

    sealed interface Event {
        /** Une écoute vient de dépasser le seuil : à enregistrer en base (statut CONFIRMED). */
        data class Validated(val session: Session) : Event
        /** Une écoute est terminée (changement de titre / arrêt / pause longue). */
        data class Ended(val session: Session, val listenedMs: Long, val wasValidated: Boolean) : Event
        /** Une nouvelle écoute démarre (affichage "En cours de lecture"). */
        data class Started(val session: Session) : Event
        /**
         * Trou temporel détecté (process gelé / listener déconnecté).
         * [gapMs] = durée du trou ; [recoveredMs] = part récupérée grâce à la position réelle du lecteur
         * (0 = le trou n'a pas pu être reconstitué). Le temps perdu vaut `gapMs - recoveredMs`.
         */
        data class Gap(val gapMs: Long, val session: Session, val recoveredMs: Long = 0L) : Event
        /** Rien à faire. */
        data object None : Event
    }

    var current: Session? = null
        private set

    /** Dernier instant où le tracker a eu signe de vie (tick ou événement). */
    private var lastSeenAt: Long = 0

    fun updateThreshold(sec: Int) { thresholdSec = sec }

    /** Appelé quand le player signale un nouveau titre (metadata). */
    fun onTrackChanged(
        key: TrackKey,
        isPlaying: Boolean,
        positionMs: Long? = null,
        source: String,
        positionFresh: Boolean = true
    ): List<Event> {
        val now = clock()
        val events = mutableListOf<Event>()
        val beforeSync = current
        val sameTrack = beforeSync?.key == key
        // La position du nouvel élément ne peut pas servir de preuve de reprise pour l'ancien.
        if (sameTrack) beforeSync?.positionFresh = positionFresh
        events += syncClock(now, positionMs.takeIf { sameTrack })
        val cur = current
        if (cur != null && cur.key == key) {
            // Même titre : détecter le loop (retour en début alors qu'on était avancé)
            val looped = positionFresh && positionMs != null && positionMs < 3_000 && cur.lastPositionMs > 15_000 && (cur.key.durationMs == null || cur.lastPositionMs > cur.key.durationMs / 2)
            if (!looped) { cur.observePosition(positionMs, now); return events }
            events += end(cur, now)
        } else if (cur != null) {
            events += end(cur, now) // crossfade / changement : clôture de A
        }
        val s = Session(
            key = key, startedAt = now, playingSince = if (isPlaying) now else null, pausedAt = if (isPlaying) null else now,
            lastPositionMs = positionMs?.coerceAtLeast(0L) ?: 0L, lastPositionAt = if (positionMs != null) now else 0L,
            detectionSource = source, positionFresh = positionFresh
        )
        s.observePosition(positionMs, now)
        current = s
        events += Event.Started(s)
        return events
    }

    /** Appelé quand l'état lecture/pause change. */
    fun onPlaybackStateChanged(isPlaying: Boolean, positionMs: Long? = null, positionFresh: Boolean = true): List<Event> {
        val now = clock()
        current?.positionFresh = positionFresh
        val gap = syncClock(now, positionMs)
        val cur = current ?: return gap
        cur.positionFresh = positionFresh
        cur.observePosition(positionMs, now)
        return gap + if (isPlaying) resume(cur, now) else pause(cur, now)
    }

    /**
     * Appelé périodiquement (tick ~1 s) pour valider le seuil pendant la lecture.
     * [positionMs] = position réelle du lecteur si disponible (extrapolée côté service) : sert de garde-fou.
     */
    fun onTick(positionMs: Long? = null, positionFresh: Boolean = true): List<Event> {
        val now = clock()
        // La fraîcheur décrit cette position entrante : elle doit être posée avant le rattrapage d'un trou,
        // sinon une position extrapolée alors devenue périmée peut être créditée comme preuve de lecture.
        current?.positionFresh = positionFresh
        val events = mutableListOf<Event>()
        events += syncClock(now, positionMs)
        val cur = current ?: return events
        cur.positionFresh = positionFresh
        // 🔇 Lecteur muet : sa position ne bouge plus parce qu'il ne publie plus rien (écran éteint, app en
        // arrière-plan). Ce n'est PAS une pause : on continue de compter à l'horloge, plafonné par la durée.
        if (!positionFresh) {
            // La position reste utile pour l'affichage, mais le comptage avance à l'horloge.
            cur.observePosition(positionMs, now)
            if (cur.playingSince != null && !cur.isValidated && ScrobbleRules.isValidated(cur.listenedMs(now), thresholdSec)) {
                cur.validatedAt = now
                events += Event.Validated(cur)
            }
            return events
        }
        if (positionMs != null && positionMs >= 0 && cur.positionKnown) {
            if (cur.playingSince != null && positionMs <= cur.maxPositionMs && now - cur.positionAdvancedAt > ScrobbleRules.POSITION_MARGIN_MS) {
                // Lecteur figé : la position n'avance plus depuis > 15 s alors qu'on compte → pause implicite (événement manqué)
                cur.observePosition(positionMs, now)
                events += pause(cur, maxOf(cur.positionAdvancedAt, cur.playingSince ?: now))
                return events
            }
            if (cur.playingSince == null && positionMs > cur.maxPositionMs) {
                // La position repart alors qu'on était en pause implicite → reprise
                events += resume(cur, now)
            }
        }
        val c2 = current ?: return events
        c2.observePosition(positionMs, now)
        if (c2.playingSince == null || c2.isValidated) return events
        if (ScrobbleRules.isValidated(c2.listenedMs(now), thresholdSec)) {
            c2.validatedAt = now
            events += Event.Validated(c2)
        }
        return events
    }

    /** Le player a disparu (fermé) : clôture propre. */
    fun onPlayerGone(): List<Event> {
        val now = clock()
        val gap = syncClock(now)
        val cur = current ?: return gap
        return gap + end(cur, now)
    }

    /**
     * Anti-gel : compare [now] au dernier signe de vie. Si le trou dépasse [ScrobbleRules.FREEZE_GAP_MS] pendant
     * une lecture, le temps du trou est retiré (on compte jusqu'au dernier signe de vie, puis on repart de maintenant).
     * Un trou ≥ pause longue clôture l'écoute (le lecteur a très probablement enchaîné d'autres titres sans qu'on le voie).
     */
    private fun syncClock(now: Long, positionMs: Long? = null): List<Event> {
        val last = lastSeenAt
        lastSeenAt = now
        val cur = current ?: return emptyList()
        if (last <= 0L) return emptyList()
        val gap = now - last
        if (gap <= ScrobbleRules.FREEZE_GAP_MS) return emptyList()
        val since = cur.playingSince ?: return emptyList()
        // Compter seulement jusqu'au dernier signe de vie
        cur.accumulatedMs += (last - since).coerceAtLeast(0L)
        // ♻️ Le lecteur a peut-être continué pendant le gel : sa position le prouve (ou pas).
        val recovered = recoverDuringGap(cur, gap, positionMs)
        val events = mutableListOf<Event>(Event.Gap(gap, cur, recovered))
        if (gap >= ScrobbleRules.LONG_PAUSE_MS) {
            cur.playingSince = null
            cur.pausedAt = last
            events += end(cur, last)
        } else {
            cur.playingSince = now
        }
        return events
    }

    /**
     * ♻️ Gel court / moyen : le lecteur a continué de jouer pendant que le service était figé.
     * Sa position réelle a avancé d'au moins [ScrobbleRules.RECOVER_MIN_RATIO] du trou → on crédite ce temps
     * au lieu de le jeter. Sans position (lecteur muet), ou si la position n'a pas suivi, on ne crédite rien.
     */
    private fun recoverDuringGap(cur: Session, gap: Long, positionMs: Long?): Long {
        if (gap > ScrobbleRules.RECOVER_MAX_GAP_MS) return 0L
        // Position extrapolée d'un lecteur muet : elle avance avec l'horloge, donc elle ne prouve rien.
        if (!cur.positionFresh) return 0L
        val pos = positionMs ?: return 0L
        if (cur.lastPositionAt <= 0L) return 0L
        val advanced = pos - cur.lastPositionMs
        if (advanced <= 0L) return 0L
        if (advanced < (gap * ScrobbleRules.RECOVER_MIN_RATIO).toLong()) return 0L
        var credit = minOf(gap, advanced)
        cur.key.durationMs?.takeIf { it > 0L }?.let { duration ->
            val remaining = duration - cur.lastPositionMs
            if (remaining <= 0L) return 0L
            credit = minOf(credit, remaining)
        }
        if (credit <= 0L) return 0L
        creditRecovered(credit)
        return credit
    }

    /**
     * Crédite un temps écouté reconstitué (après un gel du process) à l'écoute en cours.
     *
     * La position de départ est reculée d'autant : sinon le plafond par avancée réelle
     * (`maxPositionMs - startPositionMs`) annulerait immédiatement le crédit.
     */
    fun creditRecovered(ms: Long): Long {
        if (ms <= 0L) return 0L
        val cur = current ?: return 0L
        cur.accumulatedMs += ms
        if (cur.positionKnown) cur.startPositionMs = (cur.startPositionMs - ms).coerceAtLeast(0L)
        return ms
    }

    private fun resume(cur: Session, now: Long): List<Event> {
        if (cur.playingSince != null) return emptyList()
        val pausedAt = cur.pausedAt
        if (pausedAt != null && now - pausedAt >= ScrobbleRules.LONG_PAUSE_MS) {
            // Pause longue → nouvelle écoute du même titre
            val ended = end(cur, pausedAt)
            val s = Session(key = cur.key, startedAt = now, playingSince = now, detectionSource = cur.detectionSource)
            current = s
            return ended + Event.Started(s)
        }
        cur.playingSince = now
        cur.pausedAt = null
        return emptyList()
    }

    private fun pause(cur: Session, now: Long): List<Event> {
        val since = cur.playingSince ?: return emptyList()
        cur.accumulatedMs += now - since
        cur.playingSince = null
        cur.pausedAt = now
        return emptyList()
    }

    private fun end(cur: Session, now: Long): List<Event> {
        cur.playingSince?.let { cur.accumulatedMs += now - it; cur.playingSince = null }
        val listened = cur.listenedMs(now)
        current = null
        // Validation tardive (tick manqué)
        if (!cur.isValidated && ScrobbleRules.isValidated(listened, thresholdSec)) cur.validatedAt = now
        return listOf(Event.Ended(cur, listened, cur.isValidated))
    }
}
