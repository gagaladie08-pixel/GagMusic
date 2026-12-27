package com.gagmusic.app

import com.gagmusic.app.data.MusicRepository
import com.gagmusic.app.data.StatsBridge
import com.gagmusic.app.enrichment.*
import com.gagmusic.app.ui.theme.ThemePreferences
import com.novastats.app.data.importer.GagListenStatsImporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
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

    /** GagMusic owns each listen; the Stats tab receives them here, with no notification listening involved. */
    override fun onCreate() {
        super.onCreate()
        applicationScope.launch(Dispatchers.IO) {
            combine(repository.data, repository.trackById) { local, tracks -> StatsBridge.toStatsEvents(local.events, tracks) }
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
}
