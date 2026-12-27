package com.gagmusic.app

import com.gagmusic.app.data.MusicRepository
import com.gagmusic.app.data.StatsBridge
import com.gagmusic.app.data.StatsInsights
import com.gagmusic.app.enrichment.*
import com.gagmusic.app.ui.theme.ThemeLink
import com.gagmusic.app.ui.theme.ThemePreferences
import com.novastats.app.data.importer.GagListenStatsImporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The application is also the Stats tab's container (database, rebuilds, workers): Nova lives inside GagMusic. */
class GagApplication : com.novastats.app.NovaStatsApp() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val repository by lazy { MusicRepository(this, applicationScope) }
    val filRouge by lazy { com.gagmusic.app.filrouge.FilRouge(this) }
    val themes by lazy { ThemePreferences(this) }
    /** Viewing preferences of the night screen, kept apart from listening preferences. */
    val ambientSettings by lazy { com.gagmusic.app.ambient.AmbientSettings(this) }
    val credentials by lazy { CredentialVault(this) }
    private val http by lazy { RemoteHttp() }
    val remote by lazy { RemoteSources(http, credentials::get) }
    val lyricPreferences by lazy { LyricPreferences(this) }
    val automaticLyrics by lazy { AutomaticLyrics(applicationScope, remote, persist = repository::saveAutomaticLyrics) }
    val automaticLibraryLyrics by lazy { AutomaticLibraryLyrics(applicationScope, remote, repository::saveAutomaticLyrics) { repository.data.value } }
    val remoteImages by lazy { RemoteImages(this, http) }
    val artistPreferences by lazy { ArtistPreferences(this) }
    val artistPortraits by lazy { PortraitCascade(applicationScope, RemotePortraitCatalog(remote), remoteImages::preparePhoto, remoteImages::previewAvailable) }
    val automaticArtists by lazy { AutomaticArtists(applicationScope, AutomaticArtistLookup(remote),
        prepare = { images -> PhotoDiscovery(remoteImages::preparePhoto).discover(images).photos },
        saveImage = remoteImages::save, discardImage = { uri -> kotlinx.coroutines.withContext(Dispatchers.IO) { runCatching { java.io.File(java.net.URI(uri)).delete() }; Unit } },
        persist = repository::saveAutomaticArtist, discoverPortraits = { request, mbid -> artistPortraits.initial(PhotoSubject(request.name, mbid)) }) }
    val translation by lazy { LocalTranslation(this) }

    private val _insights = MutableStateFlow<StatsInsights?>(null)
    /** What GagMusic reads back from Stats: listens, artist figures and photographs. Null until first read. */
    val insights: StateFlow<StatsInsights?> = _insights

    /** Stats records by itself, straight from the player: see PlaybackService. */
    val statsRecorder by lazy { com.novastats.app.HostRecorder(this) }

    /**
     * Listens older than this were counted only in GagMusic's log and are still copied from it.
     * Newer ones are recorded by Stats itself, so copying them too would count them twice.
     */
    private val directSince: Long by lazy {
        val preferences = getSharedPreferences("gagmusic_stats", MODE_PRIVATE)
        preferences.getLong("direct_since", 0L).takeIf { it > 0L }
            ?: System.currentTimeMillis().also { preferences.edit().putLong("direct_since", it).apply() }
    }

    /** No notification listening is involved: Stats is fed by GagMusic's own player. */
    override fun onCreate() {
        // Before Nova starts: GagMusic is the only source of listens, so Stats detects nothing.
        com.novastats.app.NovaHost.embedded = true
        super.onCreate()
        val cutover = directSince
        linkThemes()
        applicationScope.launch(Dispatchers.IO) {
            combine(com.novastats.app.HostStats.observe(this@GagApplication), repository.library) { listening, library ->
                listening to library.tracks
            }.conflate().collect { (listening, tracks) ->
                runCatching { StatsInsights.build(listening, tracks) }.onSuccess { _insights.value = it }
            }
        }
        // Runs at each start: idempotent, and catches songs whose length became known since.
        applicationScope.launch(Dispatchers.IO) {
            val estimated = runCatching { database.scrobbleDao().estimateHostDurations() }.getOrDefault(0)
            if (estimated > 0) runCatching { rebuilder.rebuildAll(fullBillboard = true) }
        }
        applicationScope.launch(Dispatchers.IO) {
            combine(repository.data, repository.trackById) { local, tracks -> StatsBridge.toStatsEvents(local.events.filter { it.at < cutover }, tracks) }
                .distinctUntilChanged()
                .collect { events ->
                    if (events.isEmpty()) return@collect
                    val imported = runCatching { GagListenStatsImporter(database, library).import(events) }.getOrDefault(0)
                    if (imported > 0) {
                        // Let the import settle, then recompute the charts, certifications and statuses.
                        kotlinx.coroutines.delay(1_500)
                        runCatching { rebuilder.rebuildAll(fullBillboard = true) }
                    }
                }
        }
    }

    /**
     * One theme for the whole app: the GagMusic choice wins at start-up and is copied to the Stats tab,
     * and a choice made inside the Stats tab is copied back. Each copy is skipped when both already agree,
     * so the two sides never bounce. Custom themes have no twin and stay independent.
     */
    private fun linkThemes() {
        applicationScope.launch {
            val chosen = themes.state.value.selected
            val twin = ThemeLink.novaIdFor(chosen)
            if (twin != null && settings.themeId.first() != twin) settings.chooseTheme(twin)
            // Gag -> Stats
            launch {
                themes.state.map { it.selected }.distinctUntilChanged().collect { id ->
                    val nova = ThemeLink.novaIdFor(id) ?: return@collect
                    if (settings.themeId.first() != nova) settings.chooseTheme(nova)
                }
            }
            // Stats -> Gag
            launch {
                settings.themeId.drop(1).distinctUntilChanged().collect { id ->
                    val gag = ThemeLink.gagIdFor(id) ?: return@collect
                    if (themes.state.value.selected != gag) themes.select(gag)
                }
            }
        }
    }
}
