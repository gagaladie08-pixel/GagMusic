package com.novastats.app.data.image

import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.disk.DiskCache
import java.io.File

/**
 * 🖼️ Cache **persistant** des pochettes et photos.
 *
 * Les images (pochettes d'albums, photos d'artistes) ne sont pas stockées en base : la base ne garde qu'une **URL**
 * (`cover_url`, `photo_url`). À l'affichage, c'est Coil qui télécharge l'image puis la conserve en cache pour
 * pouvoir la remontrer sans réseau.
 *
 * Or, par défaut, Coil 2 écrit ce cache dans `cacheDir` (dossier « cache » de l'app) :
 *  - Android le vide quand le stockage est bas, et HiOS / Phone Master le nettoie régulièrement
 *    (« Nettoyage automatique », optimisation d'espace) ;
 *  - conséquence : **plus une seule pochette visible hors connexion**, alors que la base est intacte.
 *
 * On déplace donc le cache dans `filesDir` (données de l'app, jamais nettoyées automatiquement : seules
 * « Effacer les données » et la désinstallation les suppriment), et on désactive le respect des en-têtes
 * `Cache-Control` pour que les CDN qui interdisent le cache (`no-store`) soient mis en cache quand même.
 *
 * Utilisé par [com.novastats.app.NovaStatsApp.newImageLoader] : un seul loader pour toute l'app.
 */
object ImageCache {

    private const val DIR = "image_cache"

    /** Plafond du cache : au-delà, Coil évince les images les moins récemment vues. */
    private const val MAX_BYTES = 200L * 1024 * 1024

    fun dir(context: Context): File = File(context.applicationContext.filesDir, DIR)

    /** Loader partagé : cache disque persistant + cache mémoire par défaut. */
    fun buildLoader(context: Context): ImageLoader {
        val app = context.applicationContext
        return ImageLoader.Builder(app)
            .diskCache {
                DiskCache.Builder()
                    .directory(dir(app))
                    .maxSizeBytes(MAX_BYTES)
                    .build()
            }
            // Les en-têtes « no-store » / « Vary: * » de certains CDN empêcheraient sinon toute mise en cache.
            .respectCacheHeaders(false)
            .crossfade(true)
            .build()
    }

    /** Taille occupée sur le disque (octets) — pour l'afficher dans Réglages → Données. */
    fun sizeBytes(context: Context): Long = runCatching {
        dir(context).walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }.getOrDefault(0L)

    /**
     * Vide le cache : les images seront retéléchargées au prochain affichage.
     * Passe par l'API du loader (ne supprime pas le dossier sous ses pieds).
     */
    @OptIn(ExperimentalCoilApi::class)
    fun clear(context: Context) {
        runCatching { Coil.imageLoader(context.applicationContext).diskCache?.clear() }
    }

    /** Taille lisible : « 34,2 Mo » / « 812 Ko ». */
    fun formatSize(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> String.format(java.util.Locale.FRANCE, "%.1f Go", bytes / (1024.0 * 1024 * 1024))
        bytes >= 1024L * 1024 -> String.format(java.util.Locale.FRANCE, "%.1f Mo", bytes / (1024.0 * 1024))
        bytes >= 1024L -> "${bytes / 1024} Ko"
        else -> "$bytes o"
    }
}
