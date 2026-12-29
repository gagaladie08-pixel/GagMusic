package com.gagmusic.app.filrouge

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.gagmusic.app.GagApplication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val CHANNEL = "filrouge"
private val writing = Mutex()

@SuppressLint("MissingPermission")
private fun notify(context: Context, id: Int, text: String, done: Int = 0, total: Int = 0) {
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return
    if (Build.VERSION.SDK_INT >= 26) {
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Fil Rouge", NotificationManager.IMPORTANCE_LOW))
    }
    val builder = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_notify_sync)
        .setContentTitle("Fil Rouge")
        .setContentText(text)
        .setOnlyAlertOnce(true)
    if (total > 0 && done < total) builder.setProgress(total, done, false)
    NotificationManagerCompat.from(context).notify(id, builder.build())
}

/** Reads the library's lyrics. Android may stop it after a while: it resumes where it was. */
class AnalysisWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as GagApplication
        val model = app.filRouge.active
        // The process may just have been started for this work: wait for the library.
        withTimeoutOrNull(30_000) {
            app.repository.localDataReady.first { it }
            app.repository.library.first { it.tracks.isNotEmpty() }
        } ?: return Result.retry()
        return try {
            var count = 0
            app.filRouge.analyzeLibrary(model) { done, total ->
                count = total
                setProgress(workDataOf("done" to done, "total" to total))
                notify(app, 4201, "Analyse des paroles : $done / $total", done, total)
            }
            notify(app, 4201, "Analyse terminée : $count chanson(s).")
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            notify(app, 4201, "Analyse interrompue : ${error.message ?: "erreur"}")
            Result.failure(workDataOf("error" to (error.message ?: "erreur")))
        }
    }
}

/** Downloads one model, resuming a partial file after a network cut. */
class ModelDownloadWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    private val client = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext as GagApplication
        val model = EmbedModel.valueOf(inputData.getString("model") ?: return@withContext Result.failure())
        val directory = app.filRouge.directory(model).apply { mkdirs() }
        try {
            // A replaced download may still be writing: two writers would mix up one file.
            writing.withLock {
                model.files.forEachIndexed { index, file ->
                    val target = File(directory, file.name)
                    if (file.matches(target)) return@forEachIndexed
                    target.delete()
                    fetch(model.url(file.path), target, "${model.label} · fichier ${index + 1}/${model.files.size}")
                    if (!file.matches(target)) {
                        target.delete()
                        throw IOException("Fichier abîmé pendant le téléchargement")
                    }
                }
            }
            notify(app, 4202, "${model.label} est prêt.")
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            if (runAttemptCount < 5) Result.retry()
            else Result.failure(workDataOf("error" to (error.message ?: "réseau indisponible")))
        }
    }

    private suspend fun fetch(url: String, target: File, label: String) = withContext(Dispatchers.IO) {
        val part = File(target.path + ".part")
        val have = part.length()
        val request = Request.Builder().url(url).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
        client.newCall(request).execute().use { response ->
            if (response.code == 416) { part.delete(); throw IOException("Reprise refusée, nouveau départ") }
            if (!response.isSuccessful) throw IOException("Erreur ${response.code} du serveur")
            val body = response.body ?: throw IOException("Réponse vide")
            val resumed = response.code == 206
            val length = body.contentLength()
            val total = if (length < 0) -1L else length + if (resumed) have else 0L
            if (total > 0 && applicationContext.filesDir.usableSpace < length + 50_000_000) throw IOException("Espace insuffisant sur le téléphone")
            var written = if (resumed) have else 0L
            var shown = -1
            FileOutputStream(part, resumed).use { output ->
                val input = body.byteStream()
                val buffer = ByteArray(128 * 1024)
                while (true) {
                    ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    written += read
                    val percent = if (total > 0) (written * 100 / total).toInt() else 0
                    if (percent != shown) {
                        shown = percent
                        setProgress(workDataOf("percent" to percent, "label" to label))
                        notify(applicationContext, 4202, "Téléchargement $label : $percent %", percent, 100)
                    }
                }
            }
            if (total > 0 && written != total) throw IOException("Fichier incomplet")
            if (!part.renameTo(target)) throw IOException("Impossible d’enregistrer le modèle")
        }
    }
}
