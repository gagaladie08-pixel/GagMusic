package com.gagmusic.app.filrouge

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.gagmusic.app.GagApplication
import com.gagmusic.app.data.LocalData
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.playableTracks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** The lyrics Fil Rouge reads: the saved original first, then the one found automatically. */
fun lyricsText(track: Track, data: LocalData): String =
    data.lyrics[track.id]?.original?.takeIf { it.isNotBlank() } ?: data.automaticLyrics[track.id]?.forTrack(track)?.original.orEmpty()

data class Coverage(val analyzed: Int, val withLyrics: Int, val withoutLyrics: Int)

class FilRouge(private val app: GagApplication) {
    private val preferences = app.getSharedPreferences("gagmusic_filrouge", Context.MODE_PRIVATE)
    private val store = FilRougeStore(app)
    private val lock = Mutex()
    private var embedder: Embedder? = null
    private val _threads = MutableStateFlow<List<FilThread>>(emptyList())
    val threads = _threads.asStateFlow()

    var active: EmbedModel
        get() = EmbedModel.entries.firstOrNull { it.name == preferences.getString("model", null) } ?: EmbedModel.E5_SMALL
        set(value) { preferences.edit().putString("model", value.name).apply() }
    var mobileData: Boolean
        get() = preferences.getBoolean("mobile_data", false)
        set(value) { preferences.edit().putBoolean("mobile_data", value).apply() }

    fun directory(model: EmbedModel) = File(app.filesDir, "filrouge/${model.folder}")
    fun installed(model: EmbedModel) = model.files.all { File(directory(model), it.name).length() == it.size }

    fun download(model: EmbedModel) {
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setInputData(workDataOf("model" to model.name))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (mobileData) NetworkType.CONNECTED else NetworkType.UNMETERED).build())
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork(downloadWork(model), ExistingWorkPolicy.REPLACE, request)
    }

    suspend fun remove(model: EmbedModel) = withContext(Dispatchers.IO) {
        WorkManager.getInstance(app).cancelUniqueWork(downloadWork(model))
        lock.withLock {
            if (embedder?.model == model) { embedder?.close(); embedder = null }
            directory(model).deleteRecursively()
            store.forget(model)
        }
    }

    fun analyzeInBackground() {
        WorkManager.getInstance(app).enqueueUniqueWork(ANALYSIS_WORK, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<AnalysisWorker>().build())
    }

    /** Loading a model is slow and heavy, so one stays in memory. Always call with [lock] held. */
    private fun loaded(model: EmbedModel): Embedder {
        embedder?.let { if (it.model == model) return it }
        embedder?.close()
        embedder = null
        check(installed(model)) { "Téléchargez d’abord le modèle ${model.label}." }
        return try {
            Embedder(model, directory(model)).also { embedder = it }
        } catch (error: Exception) {
            // Damaged files are removed, so that the screen offers the download again.
            val damaged = model.files.filterNot { it.matches(File(directory(model), it.name)) }
            damaged.forEach { File(directory(model), it.name).delete() }
            if (damaged.isEmpty()) throw error
            throw IllegalStateException("Le modèle ${model.label} était abîmé : téléchargez-le de nouveau.")
        }
    }

    private fun library(): List<Track> = playableTracks(app.repository.library.value.tracks, app.repository.data.value.hidden)

    private fun hash(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Reads one song's lyrics if they are new or have changed. */
    private suspend fun analyze(model: EmbedModel, track: Track, text: String, known: Map<String, String>) {
        val hash = hash(text)
        if (known[track.id] == hash) return
        lock.withLock {
            val engine = loaded(model)
            val passages = passagesOf(text).map { Passage(it, engine.passage(it.replace('\n', ' '))) }
            store.save(model, track.id, hash, passages)
        }
    }

    suspend fun coverage(): Coverage = withContext(Dispatchers.IO) {
        val data = app.repository.data.value
        val tracks = library()
        val known = store.analyzed(active)
        val sung = tracks.filter { lyricsText(it, data).isNotBlank() }
        Coverage(sung.count { it.id in known }, sung.size, tracks.size - sung.size)
    }

    suspend fun analyzeLibrary(model: EmbedModel, progress: suspend (Int, Int) -> Unit) = withContext(Dispatchers.Default) {
        val data = app.repository.data.value
        val sung = library().mapNotNull { track -> lyricsText(track, data).takeIf { it.isNotBlank() }?.let { track to it } }
        val known = store.analyzed(model)
        sung.forEachIndexed { index, (track, text) ->
            currentCoroutineContext().ensureActive()
            try {
                analyze(model, track, text, known)
            } catch (error: CancellationException) {
                throw error
            } catch (error: IllegalStateException) {
                throw error
            } catch (error: Exception) {
                android.util.Log.w("FilRouge", "Analyse impossible pour un morceau", error)
            }
            progress(index + 1, sung.size)
        }
    }

    private fun score(model: EmbedModel, query: FloatArray, seed: String?): List<ThreadTrack> {
        val live = library().mapTo(HashSet()) { it.id }
        val best = HashMap<String, ThreadTrack>()
        store.forEachPassage(model) { track, passage ->
            if (track !in live) return@forEachPassage
            val value = dot(query, passage.vector)
            if (value > (best[track]?.score ?: -2f)) best[track] = ThreadTrack(track, excerptOf(passage.text), value)
        }
        return selectResults(best.values.toList(), model.margin, seed)
    }

    /** Creates a thread from what has been analysed so far; [refresh] completes it later. */
    suspend fun pull(name: String, theme: String, seed: String? = null): FilThread = withContext(Dispatchers.Default) {
        val model = active
        val query = lock.withLock { loaded(model).query(theme) }
        val results = score(model, query, seed)
        check(results.isNotEmpty()) { "Aucune chanson analysée pour l’instant : lancez l’analyse des paroles." }
        val now = System.currentTimeMillis()
        val thread = FilThread(UUID.randomUUID().toString(), name.trim().take(60), theme.trim(), model, results, now, now, false)
        store.saveThread(thread)
        reload()
        thread
    }

    suspend fun refresh(thread: FilThread) = withContext(Dispatchers.Default) {
        val model = active
        val query = lock.withLock { loaded(model).query(thread.theme) }
        val results = score(model, query, null)
        if (results.isNotEmpty()) save(thread.copy(model = model, tracks = results))
    }

    suspend fun themesOf(track: Track): List<Theme> = withContext(Dispatchers.Default) {
        val model = active
        val text = lyricsText(track, app.repository.data.value)
        check(text.isNotBlank()) { "Cette chanson n’a pas de paroles : elle est exclue du Fil Rouge." }
        analyze(model, track, text, store.analyzed(model))
        lock.withLock {
            val engine = loaded(model)
            val verses = ArrayList<FloatArray>()
            store.forEachPassage(model, track.id) { _, passage -> verses += passage.vector }
            check(verses.isNotEmpty()) { "Paroles trop courtes pour en tirer un thème." }
            val scores = THEMES.map { theme ->
                val query = engine.query(theme.description)
                theme to verses.map { dot(query, it) }.sortedDescending().take(2).average().toFloat()
            }
            chooseThemes(scores, model.margin / 2)
        }
    }

    suspend fun reload() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val (old, kept) = store.threads().partition { it.expired(now) }
        old.forEach { store.deleteThread(it.id) }
        _threads.value = kept
    }

    suspend fun save(thread: FilThread) = withContext(Dispatchers.IO) { store.saveThread(thread); reload() }
    suspend fun delete(thread: FilThread) = withContext(Dispatchers.IO) { store.deleteThread(thread.id); reload() }
    suspend fun listened(thread: FilThread) = save(thread.copy(listenedAt = System.currentTimeMillis()))

    companion object {
        const val ANALYSIS_WORK = "filrouge-analyse"
        fun downloadWork(model: EmbedModel) = "filrouge-telechargement-${model.folder}"
    }
}
