package com.novastats.app.util

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 🧯 Journal des plantages **et** 🔎 journal d'audit (deux fichiers séparés).
 *
 * - `crash_journal.txt` : exceptions non rattrapées (fermeture brutale) et erreurs non fatales notées par
 *   l'app, avec la trace complète. C'est ce qu'il faut coller quand l'app se ferme toute seule.
 * - `audit_journal.txt` : traces de diagnostic du recalcul (`RebuildAudit`), **sans** pile d'appels.
 *   Avant 0.22.80 elles allaient dans le journal des plantages sous la forme
 *   `java.lang.RuntimeException: …` : illisibles, alarmantes, et elles finissaient par évincer les vrais
 *   plantages (fichier limité à 40 Ko, 12 lignes écrites à chaque recalcul).
 *
 * Les deux sont lisibles / copiables / effaçables depuis Réglages → Service & diagnostic.
 */
object CrashJournal {
    private const val FILE = "crash_journal.txt"
    private const val AUDIT_FILE = "audit_journal.txt"
    private const val MAX_CHARS = 40_000
    private const val AUDIT_MAX_CHARS = 12_000
    private const val SEPARATOR = "=== "
    @Volatile private var installed = false

    fun install(ctx: Context) {
        if (installed) return
        installed = true
        val app = ctx.applicationContext
        // 🧹 Migration : les anciennes lignes d'audit (qui polluaient le journal des plantages) sont retirées.
        runCatching { purgeLegacyAudit(app) }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { append(app, "💥 PLANTAGE · thread ${thread.name}", e) }
            previous?.uncaughtException(thread, e)
        }
    }

    /** Erreur non fatale (rattrapée) mais utile au diagnostic : trace complète. */
    fun note(ctx: Context, tag: String, e: Throwable) { runCatching { append(ctx.applicationContext, "⚠️ $tag", e) } }

    /**
     * Trace de diagnostic **compacte** (aucune pile, juste le point d'appel).
     * C'est le bon canal pour « le recalcul a atteint telle étape » : ce n'est pas une erreur.
     */
    fun diag(ctx: Context, tag: String, message: String) = runCatching {
        val app = ctx.applicationContext
        val caller = callerFrame()
        val entry = header(app) + "$tag · $message" + (caller?.let { "\n         appelé par $it" } ?: "") + "\n\n"
        appendRolling(File(app.filesDir, AUDIT_FILE), entry, AUDIT_MAX_CHARS)
    }

    private fun append(ctx: Context, title: String, e: Throwable) {
        val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
        appendRolling(File(ctx.filesDir, FILE), header(ctx) + "$title\n$sw\n", MAX_CHARS)
    }

    /** En-tête commun aux deux journaux : date, version, appareil. */
    private fun header(ctx: Context): String {
        val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.FRANCE).format(Date())
        return "$SEPARATOR$stamp · v$version · Android ${android.os.Build.VERSION.SDK_INT} · " +
            "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n"
    }

    /** Écrit en tête du fichier et tronque : on garde les entrées les plus récentes. */
    private fun appendRolling(file: File, entry: String, maxChars: Int) {
        val old = if (file.exists()) file.readText() else ""
        val merged = entry + old
        file.writeText(if (merged.length > maxChars) merged.take(maxChars) else merged)
    }

    /** Première frame hors journalisation : donne l'origine exacte d'une ligne d'audit. */
    private fun callerFrame(): String? = runCatching {
        Throwable().stackTrace.firstOrNull { frame ->
            !frame.className.startsWith("com.novastats.app.util.CrashJournal") &&
                !frame.className.startsWith("com.novastats.app.util.RebuildAudit")
        }?.let { "${it.className.substringAfterLast('.')}.${it.methodName} (${it.fileName}:${it.lineNumber})" }
    }.getOrNull()

    /**
     * Retire les entrées « 🔎 AUDIT » de l'ancien journal des plantages.
     * Une entrée commence par `=== ` : on découpe en blocs et on ne garde que les vrais plantages.
     */
    private fun purgeLegacyAudit(ctx: Context) {
        val f = File(ctx.filesDir, FILE)
        if (!f.exists()) return
        val text = f.readText()
        if (!text.contains("🔎 AUDIT")) return
        val blocks = text.split(SEPARATOR).drop(1)
        val kept = blocks.filterNot { it.contains("🔎 AUDIT") }
        f.writeText(kept.joinToString("") { SEPARATOR + it })
    }

    fun read(ctx: Context): String = runCatching { file(ctx).takeIf { it.exists() }?.readText() }.getOrNull().orEmpty()
    fun clear(ctx: Context) { runCatching { file(ctx).delete() } }

    /** Dernières lignes du journal d'audit contenant [tag] (les plus récentes d'abord), pour l'écran de diagnostic. */
    fun auditLines(ctx: Context, tag: String, limit: Int = 6): List<String> =
        readAudit(ctx)
            .split(SEPARATOR)
            .drop(1)
            .filter { it.contains(tag) }
            .take(limit)
            .map { block -> block.lines().filter { it.isNotBlank() }.joinToString(" · ").take(220) }

    fun readAudit(ctx: Context): String =
        runCatching { File(ctx.applicationContext.filesDir, AUDIT_FILE).takeIf { it.exists() }?.readText() }.getOrNull().orEmpty()

    fun clearAudit(ctx: Context) { runCatching { File(ctx.applicationContext.filesDir, AUDIT_FILE).delete() } }

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)
}
