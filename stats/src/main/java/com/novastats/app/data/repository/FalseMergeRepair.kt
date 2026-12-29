package com.novastats.app.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.novastats.app.NovaStatsApp
import com.novastats.app.data.db.NovaDatabase
import com.novastats.app.data.db.entity.EditHistoryEntity
import com.novastats.app.domain.TitleNormalizer
import java.io.File
import kotlin.math.abs

/**
 * 🩹 Défait les fusions faites par les anciennes listes de numéros de [LibraryCleanup].
 *
 * Ces listes avaient été relevées sur UNE base précise ; ailleurs, les mêmes numéros désignaient des
 * chansons sans rapport (« Dai Dai » fusionnée dans « Fashion! »). Les numéros ci-dessous ne servent
 * qu'à RECONNAÎTRE ces opérations : rien n'est défait si les deux titres se ressemblent.
 * Les écoutes retrouvent leur titre grâce aux valeurs brutes envoyées par le lecteur.
 */
object FalseMergeRepair {
    private val VERSION_LINKS = listOf(
        932L to 115L, 1218L to 903L, 102L to 930L, 1117L to 1020L, 1162L to 1154L,
        1163L to 1157L, 1300L to 968L, 1228L to 508L, 805L to 1229L, 500L to 910L,
        479L to 501L, 655L to 482L, 503L to 639L, 1294L to 795L, 635L to 457L,
        973L to 1069L, 1216L to 254L, 231L to 1068L, 1124L to 1043L, 412L to 1014L,
        527L to 1103L, 1266L to 797L, 1301L to 1025L
    )
    private val TRACK_MERGES = listOf(
        809L to 1164L, 1288L to 1036L, 47L to 1139L, 1009L to 398L, 1115L to 849L,
        412L to 1014L, 527L to 1103L, 231L to 1068L, 1175L to 1068L, 973L to 1069L,
        1003L to 336L, 898L to 1137L, 100L to 1141L, 445L to 1188L, 65L to 1140L,
        1277L to 1273L, 109L to 1197L, 1283L to 1196L, 98L to 1136L, 259L to 1146L,
        145L to 1150L, 1122L to 894L, 97L to 1135L, 480L to 1151L, 1005L to 340L,
        1085L to 734L, 416L to 1143L, 1024L to 444L, 1019L to 434L, 897L to 1043L,
        1117L to 1020L, 1296L to 1237L, 1297L to 1239L
    )
    private val ALBUM_MERGES = listOf(
        410L to 267L, 413L to 267L, 401L to 108L
    )

    private const val PREFS = "library_repairs"
    private const val DONE = "false_merges_v1"
    private const val SAME_RUN_MS = 10 * 60 * 1000L
    const val BACKUP_NAME = "avant-reparation-fusions.db"

    data class Report(val versionLinks: Int, val merges: Int, val plays: Int, val skipped: Int) {
        val changed get() = versionLinks + merges + plays > 0
    }

    /** Une seule fois par installation ; la base est copiée avant toute écriture. */
    suspend fun run(app: NovaStatsApp) {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(DONE, false)) return
        backup(app, app.database)
        val report = repair(app.database, app.library)
        if (report.changed) app.rebuilder.rebuildAll(fullBillboard = true)
        prefs.edit().putBoolean(DONE, true).apply()
    }

    private suspend fun backup(context: Context, db: NovaDatabase) {
        val target = File(context.filesDir, "backups/$BACKUP_NAME")
        if (target.exists()) return // la première copie est la seule prise avant réparation
        target.parentFile?.mkdirs()
        val source = context.getDatabasePath(NovaDatabase.NAME)
        db.withTransaction { // aucune écriture concurrente pendant la copie
            val wal = File(source.path + "-wal")
            if (wal.exists()) wal.copyTo(File(target.path + "-wal"), overwrite = true)
            val partial = File(target.path + ".tmp")
            source.copyTo(partial, overwrite = true)
            check(partial.renameTo(target)) { "Copie de la base impossible" }
        }
    }

    /** Deux libellés du même morceau : identiques une fois les « (…) », « […] » et « - … » retirés. */
    internal fun related(a: String, b: String): Boolean {
        fun stem(t: String) = TitleNormalizer.normalizeKey(t.substringBefore('(').substringBefore('[').substringBefore(" - "))
            .ifEmpty { TitleNormalizer.normalizeKey(t) }
        return stem(a) == stem(b)
    }

    /** Les formes sous lesquelles un même libellé brut peut se présenter. */
    private fun keys(title: String) = setOf(
        TitleNormalizer.normalizeKey(title),
        TitleNormalizer.normalizeKey(TitleNormalizer.normalizeTitle(title).title)
    ) - ""

    internal suspend fun repair(db: NovaDatabase, library: LibraryRepository): Report {
        library.clearCaches()
        try { return db.withTransaction {
            val history = db.editorDao().historyList()
            val links = detachFalseVersions(db, history)
            val corrections = db.editorDao().allCorrections()

            fun falseOperations(entity: String, pairs: List<Pair<Long, Long>>) = history.filter { e ->
                val before = e.before
                val after = e.after
                e.type == DataEditorManager.Type.MERGE && e.entityType == entity && before != null && after != null &&
                    (e.entityId to e.extraData?.toLongOrNull()) in pairs && !related(before, after)
            }

            // Titres : les règles « ancien titre → titre absorbant » mémorisées par ces fusions
            val merges = falseOperations("TRACK", TRACK_MERGES)
            val targets = TRACK_MERGES.filter { (from, _) -> db.trackDao().getById(from) == null }
                .mapNotNull { (_, into) -> db.trackDao().getById(into)?.title }.toSet()
            // L'historique est limité à 50 entrées : la même salve permet de retrouver les règles restantes
            val suspects = corrections.filter { c ->
                c.correctionType == "TITLE" && !related(c.originalValue, c.correctedValue) &&
                    (c.correctedValue in targets || merges.any { it.after == c.correctedValue })
            }
            val badRules = suspects.filter { c ->
                merges.any { abs(it.createdAt - c.createdAt) < SAME_RUN_MS } ||
                    // Sans historique : la salve automatique crée des règles vers plusieurs titres en quelques minutes
                    suspects.filter { abs(it.createdAt - c.createdAt) < SAME_RUN_MS }.map { it.correctedValue }.distinct().size >= 3
            }
            badRules.forEach { db.editorDao().deleteCorrection(it.originalValue, it.correctionType) }
            val titleKeys = (badRules.map { it.originalValue } + merges.mapNotNull { it.before }).flatMap(::keys).toSet()

            // Albums
            val albumMerges = falseOperations("ALBUM", ALBUM_MERGES)
            albumMerges.forEach { m ->
                corrections.filter { it.correctionType == "ALBUM" && it.correctedValue == m.after && !related(it.originalValue, it.correctedValue) && abs(m.createdAt - it.createdAt) < SAME_RUN_MS }
                    .forEach { db.editorDao().deleteCorrection(it.originalValue, it.correctionType) }
            }
            val albumKeys = albumMerges.mapNotNull { it.before }.map(TitleNormalizer::normalizeKey).toSet()
            val falseTargets = (merges.mapNotNull { it.after } + badRules.map { it.correctedValue }).toSet()
            val falseTargetIds = merges.mapNotNull { it.extraData?.toLongOrNull() }.toSet()

            // Les versions du titre absorbé l'avaient suivi sous la mauvaise racine
            for (rootId in falseTargetIds) {
                val root = db.trackDao().getById(rootId) ?: continue
                db.trackDao().versionsOf(rootId).filter { !related(it.title, root.title) }
                    .forEach { db.trackDao().setVersionLink(it.trackId, null, it.isRemix) }
            }
            library.clearCaches() // les règles supprimées ne doivent plus s'appliquer

            var plays = 0
            var skipped = 0
            val movedArtists = HashMap<Long, MutableSet<Long>>()
            val movedAlbums = HashMap<Long, MutableSet<Long>>()
            val rows = if (titleKeys.isEmpty() && albumKeys.isEmpty()) emptyList() else db.scrobbleDao().allForRepair()
            for (row in rows) {
                val rawTitle = row.rawTitle ?: continue
                val rawArtist = row.rawArtist ?: continue
                val current = db.trackDao().getById(row.trackId) ?: continue
                val absorbed = current.trackId in falseTargetIds || current.title in falseTargets
                val wrongTitle = absorbed && keys(rawTitle).any { it in titleKeys } && !related(rawTitle, current.title)
                val wrongAlbum = row.rawAlbum?.let { TitleNormalizer.normalizeKey(it) in albumKeys } == true
                if (!wrongTitle && !wrongAlbum) continue
                val resolved = library.resolve(rawTitle, rawArtist, row.rawAlbum)
                val albumId = resolved.albumIdAt(row.startedAt)
                if (resolved.trackId != row.trackId) {
                    // UNIQUE(track_id, started_at) : en cas de collision, l'écoute reste où elle est, sans rien effacer
                    if (db.scrobbleDao().findByTrackAndStart(resolved.trackId, row.startedAt) != null) { skipped++; continue }
                    movedArtists.getOrPut(row.trackId) { mutableSetOf() }.addAll(resolved.artistIds)
                    row.albumId?.let { movedAlbums.getOrPut(row.trackId) { mutableSetOf() }.add(it) }
                } else if (albumId == row.albumId) continue
                db.scrobbleDao().moveScrobbles(listOf(row.scrobbleId), resolved.trackId, resolved.primaryArtistId, albumId)
                if (wrongAlbum && albumId != null) db.trackDao().setAlbum(resolved.trackId, albumId)
                plays++
            }
            removeBorrowedLinks(db, movedArtists, movedAlbums)

            val result = Report(links, merges.size + albumMerges.size, plays, skipped)
            if (result.changed) db.editorDao().insertEdit(
                EditHistoryEntity(
                    type = "REPAIR", entityType = "SYSTEM", entityId = 0L,
                    after = "${result.merges} fausse(s) fusion(s) et ${result.versionLinks} faux lien(s) défaits · ${result.plays} écoute(s) rendue(s)" +
                        if (skipped > 0) " · $skipped laissée(s) en place" else ""
                )
            )
            db.editorDao().trimTo50()
            result
        } } finally { library.clearCaches() }
    }

    private suspend fun detachFalseVersions(db: NovaDatabase, history: List<EditHistoryEntity>): Int {
        var detached = 0
        for ((versionId, listedRootId) in VERSION_LINKS) {
            val version = db.trackDao().getById(versionId) ?: continue
            val rootId = version.originalTrackId ?: continue
            val root = db.trackDao().getById(rootId) ?: continue
            val entry = history.firstOrNull {
                it.type == DataEditorManager.Type.LINK_VERSION && it.entityId == versionId && it.after == listedRootId.toString()
            }
            if ((rootId != listedRootId && entry == null) || related(version.title, root.title)) continue
            val extra = entry?.extraData.orEmpty().split(';').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            db.trackDao().setVersionLink(versionId, null, extra["wasRemix"] == "1")
            // Ses propres versions l'avaient suivie vers la mauvaise racine
            extra["children"].orEmpty().split(',').mapNotNull { it.toLongOrNull() }.forEach { childId ->
                val child = db.trackDao().getById(childId)
                if (child?.originalTrackId == rootId && related(child.title, version.title)) db.trackDao().setVersionLink(childId, versionId, child.isRemix)
            }
            detached++
        }
        return detached
    }

    /** Retire des titres absorbants les artistes et albums venus avec les écoutes qu'on vient de leur reprendre. */
    private suspend fun removeBorrowedLinks(db: NovaDatabase, artists: Map<Long, Set<Long>>, albums: Map<Long, Set<Long>>) {
        for ((trackId, borrowed) in artists) {
            val track = db.trackDao().getById(trackId) ?: continue
            val remaining = db.scrobbleDao().allOfTrack(trackId)
            if (remaining.isNotEmpty() && remaining.all { it.rawArtist == null }) continue
            val ownNames = (remaining.mapNotNull { it.rawArtist }.flatMap(TitleNormalizer::splitArtists) +
                remaining.mapNotNull { it.rawTitle }.flatMap { TitleNormalizer.normalizeTitle(it).featuredArtists })
                .map(TitleNormalizer::normalizeKey).toSet()
            for (artistId in borrowed) {
                if (artistId == track.artistId || remaining.any { it.artistId == artistId }) continue
                val name = db.artistDao().getById(artistId)?.name ?: continue
                if (TitleNormalizer.normalizeKey(name) !in ownNames) db.trackLinkDao().removeArtistCredit(trackId, artistId)
            }
            albums[trackId].orEmpty().filter { id -> id != track.albumId && remaining.none { it.albumId == id } }
                .forEach { db.trackLinkDao().unlinkTrackAlbum(trackId, it) }
        }
    }
}
