package com.novastats.app.service

import android.content.Context
import android.os.SystemClock
import com.novastats.app.domain.ScrobbleRules

/**
 * ♻️ Récupération du temps écouté pendant un **gel du process**.
 *
 * Quand HiOS / Android gèle NovaStats, le service ne reçoit plus aucun événement : sans reconstruction, les
 * secondes écoutées pendant le gel sont simplement **jetées** (voir `Event.Gap`). Or le lecteur, lui, n'est pas
 * forcément gelé : sa `MediaSession` reste la source de vérité et expose une position qui a continué d'avancer.
 *
 * Principe :
 *  1. le ticker du service laisse un **repère** toutes les 5 s (titre, artiste, lecteur, position estimée,
 *     instant `elapsedRealtime` — insensible aux changements d'heure et aux gels) ;
 *  2. au réveil (reconnexion du listener), on compare la position actuelle du lecteur à ce repère ;
 *  3. si la position a avancé d'au moins [ScrobbleRules.RECOVER_MIN_RATIO] du trou, le titre a réellement joué
 *     pendant le gel → on crédite la durée, plafonnée par la fin du morceau.
 *
 * Le verdict ([evaluate]) est une fonction **pure** : testable sans Android.
 * Rien n'est inventé : si le titre, l'artiste, le lecteur ou la position ne concordent pas, le crédit est nul.
 */
object FrozenRecovery {

    private const val PREFS = "nova_frozen_clock"
    private const val K_ELAPSED = "at_elapsed"
    private const val K_TITLE = "title"
    private const val K_ARTIST = "artist"
    private const val K_SOURCE = "source"
    private const val K_POSITION = "position"
    private const val K_STARTED_AT = "started_at"

    /** Écriture disque au plus toutes les 5 s : c'est aussi la précision maximale du repère. */
    private const val WRITE_EVERY_MS = 5_000L

    /** Repère laissé par le service avant un éventuel gel. */
    data class Mark(
        val atElapsed: Long,
        val title: String,
        val artist: String?,
        val sourceApp: String,
        val positionMs: Long,
        val startedAt: Long
    )

    /**
     * Résultat d'une tentative de récupération.
     *
     * @property creditMs secondes réellement récupérables (0 = rien de sûr à créditer)
     * @property gapMs    durée totale du trou mesurée
     * @property reason   explication courte, journalisée pour que l'utilisateur comprenne
     */
    data class Decision(val creditMs: Long, val gapMs: Long, val reason: String) {
        val recovered get() = creditMs > 0
    }

    private var lastWrite = 0L

    fun load(context: Context): Mark? {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val at = p.getLong(K_ELAPSED, 0L)
        val title = p.getString(K_TITLE, null)?.takeIf { it.isNotBlank() } ?: return null
        if (at <= 0L) return null
        return Mark(
            atElapsed = at,
            title = title,
            artist = p.getString(K_ARTIST, null),
            sourceApp = p.getString(K_SOURCE, null).orEmpty(),
            positionMs = p.getLong(K_POSITION, 0L),
            startedAt = p.getLong(K_STARTED_AT, 0L)
        )
    }

    /** Laisse un repère (au plus une écriture toutes les 5 s). */
    fun mark(
        context: Context,
        title: String,
        artist: String?,
        sourceApp: String,
        positionMs: Long,
        startedAt: Long,
        elapsed: Long = SystemClock.elapsedRealtime()
    ) {
        if (title.isBlank() || elapsed - lastWrite < WRITE_EVERY_MS) return
        lastWrite = elapsed
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(K_ELAPSED, elapsed)
            .putString(K_TITLE, title)
            .putString(K_ARTIST, artist)
            .putString(K_SOURCE, sourceApp)
            .putLong(K_POSITION, positionMs.coerceAtLeast(0L))
            .putLong(K_STARTED_AT, startedAt)
            .apply()
    }

    fun clear(context: Context) {
        lastWrite = 0L
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    /**
     * Décide du crédit à accorder après un trou de [gapMs].
     *
     * @param mark      dernier repère connu (null = aucune donnée, on ne récupère rien)
     * @param positionMs position actuelle annoncée par le lecteur (null = lecteur muet, rien de vérifiable)
     * @param durationMs durée du morceau si connue (plafond pour ne pas déborder sur le titre suivant)
     */
    fun evaluate(
        mark: Mark?,
        title: String,
        artist: String?,
        sourceApp: String,
        positionMs: Long?,
        durationMs: Long?,
        nowElapsed: Long
    ): Decision {
        if (mark == null || mark.atElapsed <= 0L) return Decision(0, 0, "aucun repère avant le gel")
        val gap = nowElapsed - mark.atElapsed
        if (gap < ScrobbleRules.FREEZE_GAP_MS) return Decision(0, gap, "pas de trou réel")
        if (gap > ScrobbleRules.RECOVER_MAX_GAP_MS) {
            return Decision(0, gap, "trou de ${gap / 1000}s trop long pour être reconstitué")
        }
        if (!same(title, mark.title) || !same(artist, mark.artist)) {
            return Decision(0, gap, "le titre a changé pendant le gel")
        }
        if (mark.sourceApp.isNotBlank() && !same(sourceApp, mark.sourceApp)) {
            return Decision(0, gap, "le lecteur actif a changé")
        }
        val pos = positionMs ?: return Decision(0, gap, "le lecteur ne donne pas sa position")
        val advanced = pos - mark.positionMs
        if (advanced <= 0L) return Decision(0, gap, "la position du lecteur n'a pas avancé")
        if (advanced < (gap * ScrobbleRules.RECOVER_MIN_RATIO).toLong()) {
            return Decision(0, gap, "le lecteur a sauté des titres (position +${advanced / 1000}s sur ${gap / 1000}s)")
        }
        var credit = minOf(gap, advanced)
        if (durationMs != null && durationMs > 0L) {
            val remaining = durationMs - mark.positionMs
            if (remaining <= 0L) return Decision(0, gap, "le morceau était déjà fini")
            credit = minOf(credit, remaining)
        }
        if (credit <= 0L) return Decision(0, gap, "aucune seconde créditable")
        return Decision(credit, gap, "position du lecteur +${advanced / 1000}s pendant le gel")
    }

    private fun same(a: String?, b: String?): Boolean =
        a?.trim()?.lowercase().orEmpty() == b?.trim()?.lowercase().orEmpty()
}
