package com.novastats.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.novastats.app.domain.NotificationPreferenceRules
import com.novastats.app.domain.ScrobbleRules
import com.novastats.app.ui.theme.NovaThemes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "nova_settings")

/** Paramètres utilisateur (onglet ⚙️). Hot-reload : le service observe ces flows. */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_id")
        val THRESHOLD = intPreferencesKey("scrobble_threshold_sec")
        val WHITELIST = stringSetPreferencesKey("whitelist_apps")
        val BLACKLIST_ARTISTS = stringSetPreferencesKey("blacklist_artists")
        val BLACKLIST_KEYWORDS = stringSetPreferencesKey("blacklist_keywords")
        val FILTER_LONG_TRACKS = booleanPreferencesKey("filter_long_tracks")
        val TRACK_MUTED = booleanPreferencesKey("track_when_muted")
        val WATCHDOG = booleanPreferencesKey("watchdog_enabled")
        val BACKGROUND_MONITORING_WAKE_LOCK = booleanPreferencesKey("background_monitoring_wake_lock")
        val FIRST_LAUNCH_DONE = booleanPreferencesKey("first_launch_done")
        val AUTO_ENRICH = booleanPreferencesKey("auto_enrich")
        val ENRICH_WIFI_ONLY = booleanPreferencesKey("enrich_wifi_only")
        val GOOGLE_QUOTA_DAY = stringPreferencesKey("google_quota_day")
        val GOOGLE_QUOTA_COUNT = intPreferencesKey("google_quota_count")
        val NOTIF_DISABLED = stringSetPreferencesKey("notif_disabled")
        val AUTO_BACKUP = booleanPreferencesKey("auto_backup")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val HAPTICS = booleanPreferencesKey("haptics")
        val ONBOARDING_REDUCED_MOTION = booleanPreferencesKey("onboarding_reduced_motion")
        val ONBOARDING_SOUNDS = booleanPreferencesKey("onboarding_sound_effects")
        val FONT_SCALE = intPreferencesKey("font_scale_pct")
        val DYNAMIC_ICON = booleanPreferencesKey("dynamic_icon")
        val COMPACT_ROWS = booleanPreferencesKey("compact_rows")
        val AWARDS_REVEALED = stringSetPreferencesKey("awards_revealed_years")
        val STREAK_TIERS_ANNOUNCED = stringSetPreferencesKey("streak_tiers_announced")
        val SIMULTANEOUS_ANNOUNCED = stringSetPreferencesKey("simultaneous_records_announced")
        val SWEEP_ANNOUNCED = stringSetPreferencesKey("podium_sweep_announced")
        val MULTI_CHART_ANNOUNCED = stringSetPreferencesKey("multi_chart_milestones_announced")
        val MULTI_CHART_BOOTSTRAP_DATE = stringPreferencesKey("multi_chart_bootstrap_date")
        val AWARDS_UNLOCK_NOTIFIED = booleanPreferencesKey("awards_unlock_notified")
        val FIRST_SCROBBLE_NOTIFIED = booleanPreferencesKey("first_scrobble_notified")
        val AGENT_SYNC = booleanPreferencesKey("agent_sync")
        val AGENT_TOKEN = stringPreferencesKey("agent_token")
        val AGENT_GIST_ID = stringPreferencesKey("agent_gist_id")
        val AGENT_LAST_SYNC = longPreferencesKey("agent_last_sync")
    }

    /** Clés des notifications réelles de l'app (toutes actives par défaut, chacune désactivable séparément). */
    object Notif {
        const val CERT_SILVER = "CERT_SILVER"; const val CERT_GOLD = "CERT_GOLD"; const val CERT_PLATINUM = "CERT_PLATINUM"; const val CERT_DIAMOND = "CERT_DIAMOND"
        const val CERT_MULTIPLIERS = "CERT_MULTIPLIERS"
        const val P_STAR = "P_STAR"; const val P_SUPERSTAR = "P_SUPERSTAR"; const val P_MEGASTAR = "P_MEGASTAR"; const val P_LEGENDE = "P_LEGENDE"; const val P_MYTHIQUE = "P_MYTHIQUE"
        const val HOF = "HOF"
        const val WEEKLY_CHARTS = "WEEKLY_CHARTS"
        const val FIRST_SCROBBLE = "FIRST_SCROBBLE"
        const val REVIEW = "REVIEW"
        const val AWARDS_UNLOCK = "AWARDS_UNLOCK"
        val ALL = listOf(
            CERT_SILVER, CERT_GOLD, CERT_PLATINUM, CERT_DIAMOND, CERT_MULTIPLIERS,
            P_STAR, P_SUPERSTAR, P_MEGASTAR, P_LEGENDE, P_MYTHIQUE, HOF,
            WEEKLY_CHARTS, FIRST_SCROBBLE, REVIEW, AWARDS_UNLOCK
        )
    }

    /**
     * Apps musicales connues (proposées dans l'écran Whitelist).
     * Par défaut la whitelist est VIDE = toutes les apps média sont suivies.
     */
    val knownMusicApps = linkedMapOf(
        "com.spotify.music" to "Spotify",
        "com.google.android.apps.youtube.music" to "YouTube Music",
        "com.google.android.youtube" to "YouTube",
        "com.apple.android.music" to "Apple Music",
        "deezer.android.app" to "Deezer",
        "com.afmobi.boomplayer" to "Boomplay",
        "com.aspiro.tidal" to "Tidal",
        "com.amazon.mp3" to "Amazon Music",
        "com.soundcloud.android" to "SoundCloud",
        "com.audiomack" to "Audiomack",
        "com.shazam.android" to "Shazam",
        "com.maxmpz.audioplayer" to "Poweramp",
        "com.samsung.android.app.music.chn" to "Samsung Music",
        "com.sec.android.app.music" to "Samsung Music",
        "com.miui.player" to "Mi Music",
        "com.transsion.tpen" to "Vishaplayer",
        "com.transsion.music" to "Boomplayer (Transsion)",
        "org.videolan.vlc" to "VLC"
    )

    val themeId: Flow<String> = context.dataStore.data.map { it[Keys.THEME] ?: NovaThemes.DEFAULT.id }
    val thresholdSec: Flow<Int> = context.dataStore.data.map { it[Keys.THRESHOLD] ?: ScrobbleRules.DEFAULT_THRESHOLD_SEC }
    val whitelist: Flow<Set<String>> = context.dataStore.data.map { it[Keys.WHITELIST] ?: emptySet() }
    val blacklistArtists: Flow<Set<String>> = context.dataStore.data.map { it[Keys.BLACKLIST_ARTISTS] ?: emptySet() }
    val blacklistKeywords: Flow<Set<String>> = context.dataStore.data.map { it[Keys.BLACKLIST_KEYWORDS] ?: setOf("podcast", "episode", "épisode") }
    val filterLongTracks: Flow<Boolean> = context.dataStore.data.map { it[Keys.FILTER_LONG_TRACKS] ?: true }
    val trackWhenMuted: Flow<Boolean> = context.dataStore.data.map { it[Keys.TRACK_MUTED] ?: false }
    val watchdogEnabled: Flow<Boolean> = context.dataStore.data.map { it[Keys.WATCHDOG] ?: true }
    /** Activé par défaut pour renforcer la détection écran éteint; désactivable si la batterie baisse. */
    val backgroundMonitoringWakeLock: Flow<Boolean> = context.dataStore.data.map { it[Keys.BACKGROUND_MONITORING_WAKE_LOCK] ?: true }
    val firstLaunchDone: Flow<Boolean> = context.dataStore.data.map { it[Keys.FIRST_LAUNCH_DONE] ?: false }

    suspend fun setTheme(id: String) = context.dataStore.edit { it[Keys.THEME] = id }

    /** Same as [setTheme] but returns nothing, so other modules need no DataStore dependency to call it. */
    suspend fun chooseTheme(id: String) { setTheme(id) }
    suspend fun setThreshold(sec: Int) {
        require(sec in ScrobbleRules.ALLOWED_THRESHOLDS_SEC)
        context.dataStore.edit { it[Keys.THRESHOLD] = sec }
    }
    suspend fun setWhitelist(apps: Set<String>) = context.dataStore.edit { it[Keys.WHITELIST] = apps }
    suspend fun setWhitelistApp(packageName: String, allowed: Boolean) = context.dataStore.edit { prefs ->
        val current = prefs[Keys.WHITELIST] ?: emptySet()
        prefs[Keys.WHITELIST] = if (allowed) current + packageName else current - packageName
    }
    suspend fun setBlacklistArtists(v: Set<String>) = context.dataStore.edit { it[Keys.BLACKLIST_ARTISTS] = v }
    suspend fun setBlacklistKeywords(v: Set<String>) = context.dataStore.edit { it[Keys.BLACKLIST_KEYWORDS] = v }
    suspend fun setFilterLongTracks(v: Boolean) = context.dataStore.edit { it[Keys.FILTER_LONG_TRACKS] = v }
    suspend fun setTrackWhenMuted(v: Boolean) = context.dataStore.edit { it[Keys.TRACK_MUTED] = v }
    suspend fun setWatchdog(v: Boolean) = context.dataStore.edit { it[Keys.WATCHDOG] = v }
    suspend fun setBackgroundMonitoringWakeLock(v: Boolean) = context.dataStore.edit { it[Keys.BACKGROUND_MONITORING_WAKE_LOCK] = v }
    suspend fun setFirstLaunchDone() = context.dataStore.edit { it[Keys.FIRST_LAUNCH_DONE] = true }
    /** Rejoue l'introduction (Réglages → Apparence / À propos). */
    suspend fun replayOnboarding() = context.dataStore.edit { it[Keys.FIRST_LAUNCH_DONE] = false }

    /* ---- Nova Awards ---- */
    /** Années dont la cérémonie de révélation (cartes une par une) a déjà été jouée. */
    val awardsRevealedYears: Flow<Set<String>> = context.dataStore.data.map { it[Keys.AWARDS_REVEALED] ?: emptySet() }
    suspend fun markAwardsRevealed(year: Int) = context.dataStore.edit { it[Keys.AWARDS_REVEALED] = (it[Keys.AWARDS_REVEALED] ?: emptySet()) + year.toString() }
    /** 🔥 Paliers de séries d'écoute déjà annoncés (clé « CAT:id:palier ») — chaque palier ne se célèbre qu'une fois. */
    val streakTiersAnnounced: Flow<Set<String>> = context.dataStore.data.map { it[Keys.STREAK_TIERS_ANNOUNCED] ?: emptySet() }
    suspend fun markStreakTierAnnounced(key: String) = context.dataStore.edit { it[Keys.STREAK_TIERS_ANNOUNCED] = (it[Keys.STREAK_TIERS_ANNOUNCED] ?: emptySet()) + key }
    /** 🎯 Records de simultanéité déjà annoncés (cérémonie « le chart est à moi ») — chaque #1 ne se célèbre qu'une fois. */
    val simultaneousAnnounced: Flow<Set<String>> = context.dataStore.data.map { it[Keys.SIMULTANEOUS_ANNOUNCED] ?: emptySet() }
    suspend fun markSimultaneousAnnounced(keys: Set<String>) = context.dataStore.edit { it[Keys.SIMULTANEOUS_ANNOUNCED] = (it[Keys.SIMULTANEOUS_ANNOUNCED] ?: emptySet()) + keys }
    /** 🧹 Records de balayage déjà annoncés (cérémonie « Balayage ! ») — chaque #1 ne se célèbre qu'une fois. */
    val sweepAnnounced: Flow<Set<String>> = context.dataStore.data.map { it[Keys.SWEEP_ANNOUNCED] ?: emptySet() }
    suspend fun markSweepAnnounced(keys: Set<String>) = context.dataStore.edit { it[Keys.SWEEP_ANNOUNCED] = (it[Keys.SWEEP_ANNOUNCED] ?: emptySet()) + keys }
    /** 🌐 Paliers Multi-Chart déjà célébrés — amorçage silencieux pour éviter les annonces rétroactives. */
    val multiChartAnnounced: Flow<Set<String>> = context.dataStore.data.map { it[Keys.MULTI_CHART_ANNOUNCED] ?: emptySet() }
    suspend fun markMultiChartAnnounced(keys: Set<String>) = context.dataStore.edit { it[Keys.MULTI_CHART_ANNOUNCED] = (it[Keys.MULTI_CHART_ANNOUNCED] ?: emptySet()) + keys }
    val multiChartBootstrapDate: Flow<String?> = context.dataStore.data.map { it[Keys.MULTI_CHART_BOOTSTRAP_DATE] }
    suspend fun setMultiChartBootstrapDate(iso: String) = context.dataStore.edit { it[Keys.MULTI_CHART_BOOTSTRAP_DATE] = iso }
    val awardsUnlockNotified: Flow<Boolean> = context.dataStore.data.map { it[Keys.AWARDS_UNLOCK_NOTIFIED] ?: false }
    suspend fun markAwardsUnlockNotified() = context.dataStore.edit { it[Keys.AWARDS_UNLOCK_NOTIFIED] = true }

    /** Réservation atomique : le même déblocage ne peut pas être annoncé deux fois après un redémarrage. */
    suspend fun claimAwardsUnlockNotification(): Boolean {
        var claimed = false
        context.dataStore.edit { prefs ->
            if (prefs[Keys.AWARDS_UNLOCK_NOTIFIED] != true) {
                prefs[Keys.AWARDS_UNLOCK_NOTIFIED] = true
                claimed = true
            }
        }
        return claimed
    }

    suspend fun claimFirstScrobbleNotification(): Boolean {
        var claimed = false
        context.dataStore.edit { prefs ->
            if (prefs[Keys.FIRST_SCROBBLE_NOTIFIED] != true) {
                prefs[Keys.FIRST_SCROBBLE_NOTIFIED] = true
                claimed = true
            }
        }
        return claimed
    }

    /* ---- Notifications ---- */
    /** Notifications désactivées (toutes actives par défaut). */
    val disabledNotifications: Flow<Set<String>> = context.dataStore.data.map { it[Keys.NOTIF_DISABLED] ?: emptySet() }

    suspend fun setNotificationEnabled(key: String, enabled: Boolean) = context.dataStore.edit {
        val disabled = NotificationPreferenceRules.setEnabled(it[Keys.NOTIF_DISABLED] ?: emptySet(), key, enabled)
        if (disabled.isEmpty()) it.remove(Keys.NOTIF_DISABLED) else it[Keys.NOTIF_DISABLED] = disabled
    }

    /** Met à jour les catégories en une seule transaction DataStore (évite 15 écritures sur « Tout activer »). */
    suspend fun setAllNotificationsEnabled(enabled: Boolean) = context.dataStore.edit {
        val disabled = NotificationPreferenceRules.setAllEnabled(
            it[Keys.NOTIF_DISABLED] ?: emptySet(),
            Notif.ALL,
            enabled
        )
        if (disabled.isEmpty()) it.remove(Keys.NOTIF_DISABLED) else it[Keys.NOTIF_DISABLED] = disabled
    }

    /* ---- Premium / avancé ---- */
    val autoBackup: Flow<Boolean> = context.dataStore.data.map { it[Keys.AUTO_BACKUP] ?: false }
    val lastBackupAt: Flow<Long?> = context.dataStore.data.map { it[Keys.LAST_BACKUP_AT] }
    val haptics: Flow<Boolean> = context.dataStore.data.map { it[Keys.HAPTICS] ?: true }
    val onboardingReducedMotion: Flow<Boolean> = context.dataStore.data.map { it[Keys.ONBOARDING_REDUCED_MOTION] ?: false }
    val onboardingSoundEffects: Flow<Boolean> = context.dataStore.data.map { it[Keys.ONBOARDING_SOUNDS] ?: true }
    /** 🔠 Taille du texte en % (80…140, pas de 10) — appliquée à toute l'app via LocalDensity.fontScale. */
    val fontScalePct: Flow<Int> = context.dataStore.data.map { it[Keys.FONT_SCALE] ?: 100 }
    suspend fun setFontScalePct(pct: Int) = context.dataStore.edit { it[Keys.FONT_SCALE] = pct.coerceIn(FONT_MIN, FONT_MAX) }
    suspend fun setAutoBackup(v: Boolean) = context.dataStore.edit { it[Keys.AUTO_BACKUP] = v }

    /* ---- 🤖 Synchro agent (temporaire — sera retirée) ---- */
    val agentSync: Flow<Boolean> = context.dataStore.data.map { it[Keys.AGENT_SYNC] ?: false }
    val agentToken: Flow<String?> = context.dataStore.data.map { it[Keys.AGENT_TOKEN] }
    val agentGistId: Flow<String?> = context.dataStore.data.map { it[Keys.AGENT_GIST_ID] }
    val agentLastSync: Flow<Long?> = context.dataStore.data.map { it[Keys.AGENT_LAST_SYNC] }
    suspend fun setAgentSync(v: Boolean) = context.dataStore.edit { it[Keys.AGENT_SYNC] = v }
    suspend fun setAgentToken(v: String) = context.dataStore.edit { it[Keys.AGENT_TOKEN] = v }
    suspend fun setAgentGistId(v: String) = context.dataStore.edit { it[Keys.AGENT_GIST_ID] = v }
    suspend fun setAgentLastSync(v: Long) = context.dataStore.edit { it[Keys.AGENT_LAST_SYNC] = v }
    suspend fun setLastBackupAt(v: Long) = context.dataStore.edit { it[Keys.LAST_BACKUP_AT] = v }
    suspend fun setHaptics(v: Boolean) = context.dataStore.edit { it[Keys.HAPTICS] = v }
    suspend fun setOnboardingReducedMotion(v: Boolean) = context.dataStore.edit { it[Keys.ONBOARDING_REDUCED_MOTION] = v }
    suspend fun setOnboardingSoundEffects(v: Boolean) = context.dataStore.edit { it[Keys.ONBOARDING_SOUNDS] = v }
    /** Icône du launcher qui suit le thème (bascule d'activity-alias, appliquée quand l'app passe en arrière-plan). */
    val dynamicIcon: Flow<Boolean> = context.dataStore.data.map { it[Keys.DYNAMIC_ICON] ?: true }
    suspend fun setDynamicIcon(v: Boolean) = context.dataStore.edit { it[Keys.DYNAMIC_ICON] = v }

    /* ---- Enrichissement APIs ---- */
    val autoEnrich: Flow<Boolean> = context.dataStore.data.map { it[Keys.AUTO_ENRICH] ?: true }
    val enrichWifiOnly: Flow<Boolean> = context.dataStore.data.map { it[Keys.ENRICH_WIFI_ONLY] ?: false }
    suspend fun setAutoEnrich(v: Boolean) = context.dataStore.edit { it[Keys.AUTO_ENRICH] = v }
    suspend fun setEnrichWifiOnly(v: Boolean) = context.dataStore.edit { it[Keys.ENRICH_WIFI_ONLY] = v }

    /** Quota YouTube Data API (dernier recours) : 10 000 unités/jour = 100 recherches — on s'arrête à [GOOGLE_DAILY_CAP]. */
    suspend fun tryConsumeGoogleQuota(today: String): Boolean {
        var allowed = false
        context.dataStore.edit { p ->
            val count = if (p[Keys.GOOGLE_QUOTA_DAY] == today) p[Keys.GOOGLE_QUOTA_COUNT] ?: 0 else 0
            if (count < GOOGLE_DAILY_CAP) {
                allowed = true
                p[Keys.GOOGLE_QUOTA_DAY] = today
                p[Keys.GOOGLE_QUOTA_COUNT] = count + 1
            }
        }
        return allowed
    }

    companion object {
        const val FONT_MIN = 80; const val FONT_MAX = 140; const val FONT_STEP = 10
        const val GOOGLE_DAILY_CAP = 80
    }
}
