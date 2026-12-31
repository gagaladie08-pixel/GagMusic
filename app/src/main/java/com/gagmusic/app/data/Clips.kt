package com.gagmusic.app.data

import java.text.Normalizer

/** A video of the phone, as Android describes it. */
data class Video(val id: Long, val name: String, val folder: String, val durationMs: Long)

/** The videos of one folder, in the order given. */
data class VideoFolder(val path: String, val name: String, val videos: List<Video>)

/** Folders in the order of their first video: with a newest-first list, the latest used comes first. */
fun videoFolders(videos: List<Video>): List<VideoFolder> = videos.groupBy { it.folder }.map { (path, list) ->
    val last = path.trimEnd('/').substringAfterLast('/')
    val name = when {
        last.isEmpty() -> "Stockage interne"
        last.equals("camera", ignoreCase = true) -> "Caméra"
        else -> last
    }
    VideoFolder(path, name, list)
}

enum class ClipKind { CLIP, TO_CHECK, IGNORED }

/** Decides, from its folder, length and name, whether a video looks like a music video. */
object ClipRules {
    private const val MIN_MS = 90_000L
    private const val MAX_MS = 10 * 60_000L
    private val excludedFolders = listOf("dcim", "camera", "whatsapp", "tiktok", "screenrecord", "screen record", "screenshot", "captures")
    private val explicit = listOf("official video", "official music video", "official mv", "clip officiel", "music video", "video officielle", "mv")
    private val weak = listOf("official", "officiel", "clip")

    private val marks = Regex("\\p{Mn}+")
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(marks, "").lowercase()
        .replace(separators, " ").trim()

    /** Music names worth searching for: very short ones would match almost anything. */
    fun knownNames(artists: Collection<String>, titles: Collection<String>): Set<String> =
        artists.map(::normalize).filter { it.length >= 3 && it != "unknown" && it != "artiste inconnu" }.toSet() +
            titles.map(::normalize).filter { it.length >= 5 }

    fun classify(video: Video, known: Set<String>, choice: Boolean? = null): ClipKind {
        if (choice != null) return if (choice) ClipKind.CLIP else ClipKind.IGNORED
        val folder = video.folder.lowercase()
        if (excludedFolders.any { it in folder }) return ClipKind.IGNORED
        if (video.durationMs !in MIN_MS..MAX_MS) return ClipKind.IGNORED
        val stem = video.name.substringBeforeLast('.')
        val words = " ${normalize(stem)} "
        fun has(phrase: String) = " $phrase " in words
        if (known.any(::has) || explicit.any(::has)) return ClipKind.CLIP
        return if (" - " in stem && weak.any(::has)) ClipKind.CLIP else ClipKind.TO_CHECK
    }

    /** The file name without its extension and the usual "(Official Video)" decorations. */
    fun displayName(name: String): String {
        val stem = name.substringBeforeLast('.').replace('_', ' ')
        val cleaned = stem.replace(Regex("[\\(\\[][^\\)\\]]*(official|officiel|video|vidéo|clip|mv|hd|4k)[^\\)\\]]*[\\)\\]]", RegexOption.IGNORE_CASE), "").trim()
        return cleaned.ifBlank { stem }
    }
}

enum class ClipType(val label: String) { MV("MV"), LIVE("Live"), DANCE("Dance") }

/** Read from the version ("Band LIVE", "Dance Practice", a music show); anything else is a music video. */
fun clipType(version: String): ClipType {
    val words = " ${ClipRules.normalize(version)} "
    return when {
        " dance " in words -> ClipType.DANCE
        listOf(" live ", " mama ", " show ", " musiccore ", " music core ", " inkigayo ", " music bank ", " countdown ").any { it in words } -> ClipType.LIVE
        else -> ClipType.MV
    }
}
