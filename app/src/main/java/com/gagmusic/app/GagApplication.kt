package com.gagmusic.app

import android.app.Application
import com.gagmusic.app.data.MusicRepository
import com.gagmusic.app.enrichment.*
import com.gagmusic.app.ui.theme.ThemePreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class GagApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val repository by lazy { MusicRepository(this, applicationScope) }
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
}
