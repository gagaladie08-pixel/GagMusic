package com.gagmusic.app.enrichment

import android.content.Context
import com.gagmusic.app.data.LrcParser
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.MlKit
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.Mutex
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

const val AUTO_MIXED_LANGUAGE = "__mixed__"
private const val PACK_MODEL_TIMEOUT_MS = 5 * 60 * 1000L

data class TranslationLanguage(val code: String, val frenchName: String)
enum class PackDownloadPhase { IDLE, DOWNLOADING, READY, FAILED, DELETING }
data class PackDownloadState(
    val phase: PackDownloadPhase = PackDownloadPhase.IDLE,
    val sourceCode: String = "",
    val sourceName: String = "",
    val currentModelCode: String = "",
    val completedModels: Int = 0,
    val totalModels: Int = 0,
    val note: String = "",
)

data class TranslationResult(
    val text: String,
    val translatedLines: Int,
    val unchangedLines: Int,
    val note: String = "",
)

/** Keeps the original LRC prefixes and never manufactures French word timings. */
data class TranslationSegment(val prefix: String, val content: String, val translate: Boolean)
class TranslationPlan(original: String) {
    val segments: List<TranslationSegment>
    val contents: List<String> get() = segments.filter { it.translate }.map { it.content }
    init {
        require(original.isNotBlank() && original.length <= 20_000) { "Cette version traduit des textes de 20 000 caractères maximum, sans les tronquer." }
        val prefix = Regex("^((?:\\[\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?])+)(.*)$")
        val tag = Regex("^\\[[A-Za-z]+:.*]$")
        segments = original.replace("\r\n", "\n").split('\n').map { raw ->
            val line = LrcParser.withoutWordTags(raw)
            val match = prefix.matchEntire(line)
            when {
                match != null -> TranslationSegment(match.groupValues[1], match.groupValues[2], match.groupValues[2].isNotBlank())
                tag.matches(line) || line.isBlank() -> TranslationSegment("", line, false)
                else -> TranslationSegment("", line, true)
            }
        }
        require(contents.isNotEmpty() && contents.size <= 500) { "Aucun texte traduisible, ou plus de 500 lignes." }
    }
    fun render(translations: Map<String, String>): String = renderBySegment(
        segments.mapIndexedNotNull { index, segment -> translations[segment.content]?.let { index to it } }.toMap(),
    )
    fun renderBySegment(translations: Map<Int, String>, unchanged: Set<Int> = emptySet()): String =
        segments.mapIndexed { index, segment ->
            if (!segment.translate || index in unchanged) segment.prefix + segment.content
            else {
                val text = translations[index] ?: throw RemoteFailure("Traduction incomplète. L’original reste intact.")
                val plain = LrcParser.withoutWordTags(text.replace('\n', ' ').replace('\r', ' ').replace(Regex("\\[\\d{1,3}:\\d{2}[^]]*]"), "")).trim()
                require(plain.isNotBlank()) { "Segment de traduction vide." }
                segment.prefix + plain
            }
        }.joinToString("\n")
}

/** ML Kit is initialized only by a consented pack action or translation request, never at startup. */
class LocalTranslation(private val context: Context) {
    private val preferences = context.getSharedPreferences("local_translation_packs_v1", Context.MODE_PRIVATE)
    @Volatile private var initialized = false
    val activated: Boolean get() = initialized
    private val _downloadedLanguages = MutableStateFlow(readSavedPackLanguages())
    val downloadedLanguages = _downloadedLanguages.asStateFlow()
    private val _packDownload = MutableStateFlow(PackDownloadState())
    val packDownload = _packDownload.asStateFlow()
    /** Prevent duplicate taps or refresh/delete races from starting overlapping Play Services work. */
    private val packOperationMutex = Mutex()

    companion object {
        /** The set comes from ML Kit itself; French is the fixed target, not a source pack row. */
        fun supportedLanguages(): List<TranslationLanguage> = TranslateLanguage.getAllLanguages()
            .filter { it != TranslateLanguage.FRENCH }
            .map { code -> TranslationLanguage(code, Locale.forLanguageTag(code).getDisplayLanguage(Locale.FRENCH).ifBlank { code }) }
            .distinctBy { it.code }
            .sortedWith(compareBy<TranslationLanguage> { it.frenchName.lowercase(Locale.FRENCH) }.thenBy { it.code })
    }

    private fun readSavedPackLanguages(): Set<String> = preferences.getStringSet("ready_languages", emptySet()).orEmpty().toSet()
    private fun persistLanguage(code: String) {
        val next = _downloadedLanguages.value + code
        preferences.edit().putStringSet("ready_languages", next).apply()
        _downloadedLanguages.value = next
    }
    private fun initialize() {
        if (!initialized) synchronized(this) { if (!initialized) { MlKit.initialize(context); initialized = true } }
    }
    private fun checkSource(source: String) {
        require(source == AUTO_MIXED_LANGUAGE || supportedLanguages().any { it.code == source }) { "Choisissez une langue prise en charge par ML Kit." }
        require(source != TranslateLanguage.FRENCH) { "Les paroles sont déjà en français." }
    }
    private fun modelCodes(source: String): List<String> = listOf(source, TranslateLanguage.FRENCH)
        .filter { it != AUTO_MIXED_LANGUAGE && it != TranslateLanguage.ENGLISH }
        .distinct()

    suspend fun downloaded(source: String): Boolean {
        checkSource(source)
        initialize()
        val installed = RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java).waitForTask()
            .mapTo(HashSet()) { it.language }
        val wanted = if (source == AUTO_MIXED_LANGUAGE) _downloadedLanguages.value.flatMap(::modelCodes).toSet() else modelCodes(source).toSet()
        return wanted.isNotEmpty() && wanted.all { it in installed }
    }

    /** Download is initiated only from Settings. ML Kit exposes task completion, not byte-level progress. */
    suspend fun download(source: String, wifiOnly: Boolean) {
        checkSource(source)
        require(source != AUTO_MIXED_LANGUAGE) { "Choisissez les langues à télécharger séparément dans les paramètres." }
        val language = supportedLanguages().first { it.code == source }
        if (!packOperationMutex.tryLock()) throw RemoteFailure("Une opération de pack est déjà en cours. Attendez sa fin avant de réessayer.")
        _packDownload.value = PackDownloadState(PackDownloadPhase.DOWNLOADING, source, language.frenchName,
            note = "Préparation du pack · vérification des modèles ML Kit…")
        try {
            initialize()
            val modelsToInstall = modelCodes(source)
            val manager = RemoteModelManager.getInstance()
            val existing = manager.getDownloadedModels(TranslateRemoteModel::class.java).waitForTask().mapTo(HashSet()) { it.language }
            val missing = modelsToInstall.filterNot { it in existing }
            val conditions = DownloadConditions.Builder().apply { if (wifiOnly) requireWifi() }.build()
            var completed = modelsToInstall.size - missing.size
            _packDownload.value = _packDownload.value.copy(completedModels = completed, totalModels = modelsToInstall.size,
                note = "ML Kit ne fournit pas le nombre d’octets restant ; progression par modèles.")
            for (modelCode in missing) {
                coroutineContext.ensureActive()
                _packDownload.value = _packDownload.value.copy(currentModelCode = modelCode,
                    note = "Téléchargement du modèle ${completed + 1}/${modelsToInstall.size} · volume réel non communiqué par ML Kit.")
                // Bound each wait so a lost Play Services download cannot leave the Settings UI spinning indefinitely.
                withTimeout(PACK_MODEL_TIMEOUT_MS) {
                    manager.download(TranslateRemoteModel.Builder(modelCode).build(), conditions).waitForTask()
                }
                completed++
                _packDownload.value = _packDownload.value.copy(completedModels = completed,
                    currentModelCode = "", note = "Modèle ${completed}/${modelsToInstall.size} prêt.")
            }
            persistLanguage(source)
            _packDownload.value = PackDownloadState(PackDownloadPhase.READY, source, language.frenchName,
                completedModels = modelsToInstall.size, totalModels = modelsToInstall.size, note = "Pack prêt hors ligne.")
        } catch (timeout: TimeoutCancellationException) {
            val modelCode = _packDownload.value.currentModelCode.ifBlank { "inconnu" }
            val message = "ML Kit n’a pas confirmé le modèle $modelCode après 5 minutes. Vérifiez Google Play Services et la connexion, puis actualisez avant de réessayer. ML Kit ne permet pas de mesurer ni d’arrêter sûrement le transfert en cours."
            _packDownload.value = _packDownload.value.copy(phase = PackDownloadPhase.FAILED, currentModelCode = "", note = message)
            throw RemoteFailure(message)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            _packDownload.value = _packDownload.value.copy(phase = PackDownloadPhase.IDLE, currentModelCode = "", note = "Téléchargement interrompu. Les modèles déjà installés sont conservés.")
            throw cancelled
        } catch (error: Exception) {
            _packDownload.value = _packDownload.value.copy(phase = PackDownloadPhase.FAILED, currentModelCode = "", note = error.publicMessage())
            throw error
        } finally {
            packOperationMutex.unlock()
        }
    }

    suspend fun refreshInstalledPacks() {
        if (!packOperationMutex.tryLock()) throw RemoteFailure("Une opération de pack est déjà en cours. Attendez sa fin avant d’actualiser.")
        try {
            initialize()
            val actual = RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java).waitForTask()
                .mapTo(HashSet()) { it.language }
            val sources = supportedLanguages().filter { source -> modelCodes(source.code).all { it in actual } }.map { it.code }.toSet()
            preferences.edit().putStringSet("ready_languages", sources).apply()
            _downloadedLanguages.value = sources
        } finally {
            packOperationMutex.unlock()
        }
    }

    suspend fun translate(plan: TranslationPlan, source: String, progress: (Int, Int) -> Unit): TranslationResult {
        checkSource(source)
        if (!downloaded(source)) throw RemoteFailure("Packs manquants. Ouvrez Réglages → Services et clés pour les télécharger.")
        return if (source == AUTO_MIXED_LANGUAGE) translateMixed(plan, progress) else {
            val result = translateByLanguage(plan.contents, source, progress)
            val indexed = plan.segments.mapIndexedNotNull { index, segment -> result[segment.content]?.let { index to it } }.toMap()
            TranslationResult(plan.renderBySegment(indexed), indexed.size, 0)
        }
    }

    private suspend fun translateByLanguage(texts: List<String>, source: String, progress: (Int, Int) -> Unit): Map<String, String> {
        val translator = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(TranslateLanguage.FRENCH).build())
        try {
            val translated = linkedMapOf<String, String>()
            val unique = texts.distinct()
            unique.forEachIndexed { index, text ->
                coroutineContext.ensureActive()
                translated[text] = translator.translate(text).waitForTask()
                progress(index + 1, unique.size)
            }
            return translated
        } finally { translator.close() }
    }

    private suspend fun translateMixed(plan: TranslationPlan, progress: (Int, Int) -> Unit): TranslationResult {
        val detector = LanguageIdentification.getClient(LanguageIdentificationOptions.Builder().setConfidenceThreshold(.55f).build())
        try {
            val languageByText = mutableMapOf<String, String?>()
            val eligibleSegments = plan.segments.withIndex().filter { it.value.translate }
            eligibleSegments.map { it.value.content }.distinct().forEach { text ->
                coroutineContext.ensureActive()
                val possible = detector.identifyPossibleLanguages(text).waitForTask()
                val confident = possible.maxByOrNull { it.confidence }?.takeIf { it.confidence >= .55f }
                val model = confident?.languageTag?.let(TranslateLanguage::fromLanguageTag)
                languageByText[text] = model?.takeIf { it in TranslateLanguage.getAllLanguages() }
            }
            val actual = RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java).waitForTask().mapTo(HashSet()) { it.language }
            val required = languageByText.values.filterNotNull().filter { it != TranslateLanguage.FRENCH }.flatMap(::modelCodes).toSet()
            val missing = required - actual
            if (missing.isNotEmpty()) throw RemoteFailure("Packs manquants pour certaines langues. Téléchargez-les dans Réglages → Services et clés.")
            val byLanguage = eligibleSegments.mapNotNull { indexed ->
                val language = languageByText[indexed.value.content]
                if (language == null || language == TranslateLanguage.FRENCH) null else indexed.index to (language to indexed.value.content)
            }.groupBy({ it.second.first }, { it.first to it.second.second })
            val translations = mutableMapOf<Int, String>()
            byLanguage.forEach { (language, lines) ->
                val translated = translateByLanguage(lines.map { it.second }.distinct(), language) { _, _ -> }
                lines.forEach { (segmentIndex, text) -> translations[segmentIndex] = translated.getValue(text) }
            }
            val unchanged = eligibleSegments.map { it.index }.filterTo(mutableSetOf()) { index ->
                val language = languageByText[plan.segments[index].content]
                language == null || language == TranslateLanguage.FRENCH
            }
            val total = eligibleSegments.size
            progress(total, total)
            return TranslationResult(plan.renderBySegment(translations, unchanged), translations.size, unchanged.size,
                if (unchanged.isEmpty()) "Toutes les lignes ont été identifiées et traduites."
                else "${translations.size} ligne(s) traduite(s), ${unchanged.size} laissée(s) intacte(s) (français ou langue incertaine).")
        } finally { detector.close() }
    }

    suspend fun deletePacks() {
        if (!packOperationMutex.tryLock()) throw RemoteFailure("Une opération de pack est déjà en cours. Attendez sa fin avant de supprimer.")
        _packDownload.value = PackDownloadState(phase = PackDownloadPhase.DELETING, note = "Suppression des modèles…")
        try {
            initialize()
            val manager = RemoteModelManager.getInstance()
            for (model in manager.getDownloadedModels(TranslateRemoteModel::class.java).waitForTask()) {
                coroutineContext.ensureActive()
                manager.deleteDownloadedModel(model).waitForTask()
            }
            preferences.edit().remove("ready_languages").apply()
            _downloadedLanguages.value = emptySet()
            _packDownload.value = PackDownloadState(phase = PackDownloadPhase.IDLE, note = "Packs supprimés ; vos traductions sauvegardées sont conservées.")
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            _packDownload.value = PackDownloadState(phase = PackDownloadPhase.IDLE, note = "Suppression interrompue ; actualisez l’état des packs.")
            throw cancelled
        } catch (error: Exception) {
            _packDownload.value = PackDownloadState(phase = PackDownloadPhase.FAILED, note = error.publicMessage())
            throw error
        } finally {
            packOperationMutex.unlock()
        }
    }
}

private suspend fun <T> Task<T>.waitForTask(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
    addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(RemoteFailure("ML Kit : opération impossible sur cet appareil ou pack indisponible.")) }
    addOnCanceledListener { continuation.cancel() }
}
