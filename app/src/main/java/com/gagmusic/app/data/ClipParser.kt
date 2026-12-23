package com.gagmusic.app.data

/** What a video's file name says. [version] is shown in brackets; [review] asks the user to check. */
data class ClipInfo(val artist: String, val title: String, val version: String = "", val review: Boolean = false) {
    val shownTitle: String get() = if (version.isBlank()) title else "$title ($version)"

    /** Live, dance practice or show count with the song itself; a remix or a new arrangement is another one. */
    val statsTitle: String get() = if (ClipParser.isOtherRecording(version)) shownTitle else title
}

/** Artists by normalised name or alias. The first writing registered wins, so add the user's own first. */
class ArtistIndex {
    private val names = HashMap<String, String>()
    fun add(name: String, aliases: List<String> = emptyList()) {
        (listOf(name) + aliases).forEach { other ->
            val key = ClipRules.normalize(other)
            if (key.length >= 2) names.putIfAbsent(key, name)
        }
    }
    fun find(text: String): String? = names[ClipRules.normalize(text)]

    /** The longest known artist starting (or ending) these words. Very short names are not trusted here. */
    fun atEdge(text: String, start: Boolean): Pair<String, String>? {
        val words = text.split(' ').filter(String::isNotBlank)
        for (size in minOf(words.size - 1, 6) downTo 1) {
            val part = (if (start) words.take(size) else words.takeLast(size)).joinToString(" ")
            if (ClipRules.normalize(part).length < 3) continue
            val artist = find(part) ?: continue
            return artist to (if (start) words.drop(size) else words.dropLast(size)).joinToString(" ")
        }
        return null
    }
}

object ClipParser {
    // Explicit ranges: Hangul, kana and Chinese characters.
    private val foreign = Regex("[\\u1100-\\u11FF\\u3040-\\u30FF\\u3130-\\u318F\\u3400-\\u4DBF\\u4E00-\\u9FFF\\uAC00-\\uD7AF]+")
    private val latin = Regex("[A-Za-z\\u00C0-\\u024F]")
    private val brackets = Regex("[\\(\\[【（]([^\\(\\)\\[\\]【】（）]*)[\\)\\]】）]?")
    private val quality = Regex("(?i)\\b(2160p|1440p|1080p|720p|480p|360p|4k|uhd|hd|hq|full hd)\\b")
    private val noise = Regex("(?i)\\b(official\\s+(music\\s+|lyric\\s+)?(video|mv|m v|audio|clip)|official|clip officiel|music video|m v|mv)\\b")
    private val versionStart = Regex(
        "(?i)\\b(\\[?#?\\d{4}\\s*mama|band live|live\\s+(from|at|on|in|performance|version)\\b|live\\s*@|live$|dance practice|" +
            "dance performance|performance\\s+(video|ver)|performance$|special\\s+(clip|video)|orchestral|acoustic|" +
            "sped up|slowed|remix|music ?core|inkigayo|m ?countdown|music bank|show champion|sbs|visualizer|lyric video)",
    )
    private val other = Regex("(?i)\\b(remix|orchestral|acoustic|sped up|slowed)\\b")
    private val featuring = Regex("(?i)\\b(feat|ft)\\b\\.?\\s*")
    private val quoted = Regex("(?<!\\p{L})[\"“”‘’«»']\\s*([^\"“”«»]{2,}?)\\s*[\"“”‘’«»'](?!\\p{L})")
    private val dash = Regex("\\s+[-–—|]\\s+")

    fun isOtherRecording(version: String) = other.containsMatchIn(version)

    /** File names lose apostrophes: "Ain t", "What s My Name". */
    private fun apostrophes(text: String) = text
        .replace(Regex("(?i)\\b(ain|can|don|won|isn|didn|doesn) t\\b"), "$1’t")
        .replace(Regex("(?i)\\b(it|what|that|let|he|she|there) s\\b"), "$1’s")
        .replace(Regex("(?i)\\bI m\\b"), "I’m")

    private fun tidy(text: String) = text.replace(Regex("\\s+"), " ").trim().trim('-', '–', '—', '|', ':', '_', '.', ',', '/').trim()

    /** Keeps the Latin writing when there is one. */
    private fun latinOnly(text: String): String {
        val without = tidy(foreign.replace(text, " "))
        return if (latin.containsMatchIn(without)) without else tidy(text)
    }

    fun parse(fileName: String, index: ArtistIndex, songs: Map<String, List<Pair<String, String>>> = emptyMap()): ClipInfo {
        var text = apostrophes(fileName.substringBeforeLast('.').replace('_', ' '))
        val versions = mutableListOf<String>()
        val featured = mutableListOf<String>()

        text = brackets.replace(text) { match ->
            val inside = match.groupValues[1].trim()
            val cleaned = tidy(noise.replace(quality.replace(inside, " "), " "))
            when {
                featuring.containsMatchIn(inside) -> { featured += tidy(featuring.replace(cleaned, "")); " " }
                versionStart.containsMatchIn(inside) -> { versions += latinOnly(cleaned); " " }
                cleaned.isEmpty() || cleaned.equals("clean", ignoreCase = true) || noise.containsMatchIn(inside) -> " "
                foreign.containsMatchIn(inside) -> " "
                else -> " $inside "
            }
        }
        text = tidy(noise.replace(quality.replace(text, " "), " "))
        text = latinOnly(text)

        var artistPart = ""
        var titlePart = ""
        var sure = false
        val parts = text.split(dash).map(::tidy).filter(String::isNotEmpty)
        if (parts.size >= 2) {
            val first = parts.first()
            val rest = parts.drop(1).joinToString(" - ")
            val last = parts.last()
            when {
                knownArtists(first, index) != null -> { artistPart = first; titlePart = rest; sure = true }
                knownArtists(versionStart.find(last)?.let { tidy(last.substring(0, it.range.first)) } ?: last, index) != null -> {
                    // Written the other way round: "Title - Artist".
                    versionStart.find(last)?.let { versions += tidy(last.substring(it.range.first)) }
                    artistPart = versionStart.find(last)?.let { tidy(last.substring(0, it.range.first)) } ?: last
                    titlePart = parts.dropLast(1).joinToString(" - ")
                    sure = true
                }
                else -> { artistPart = first; titlePart = rest }
            }
        } else {
            val start = index.atEdge(text, start = true)
            val found = start ?: index.atEdge(text, start = false)
            if (found != null) { artistPart = found.first; titlePart = tidy(found.second); sure = true } else titlePart = text
        }

        featuring.find(titlePart)?.let { match ->
            featured += tidy(titlePart.substring(match.range.last + 1))
            titlePart = tidy(titlePart.substring(0, match.range.first))
        }
        val quote = quoted.find(titlePart)
        if (quote != null) {
            val after = tidy(titlePart.substring(quote.range.last + 1))
            if (after.isNotEmpty()) versions.add(0, after)
            titlePart = quote.groupValues[1]
        } else {
            versionStart.find(titlePart)?.takeIf { it.range.first > 0 }?.let { match ->
                // "Song Remix" style: keep the remixer's name with the version after a dash only.
                versions.add(0, tidy(titlePart.substring(match.range.first)))
                titlePart = titlePart.substring(0, match.range.first)
            }
        }
        titlePart = tidy(titlePart)

        val artists = (knownArtists(artistPart, index) ?: listOf(artistPart)) +
            featured.filter(String::isNotBlank).flatMap { knownArtists(it, index) ?: listOf(it) }
        var artist = artists.filter(String::isNotBlank).distinct().joinToString(", ")
        var title = titlePart
        // Same writing as the user's own music, so that both add up in Stats.
        songs[ClipRules.normalize(title)]?.firstOrNull { (songArtist, _) ->
            val wanted = ClipRules.normalize(artists.firstOrNull().orEmpty())
            wanted.isNotEmpty() && wanted in ClipRules.normalize(songArtist)
        }?.let { (songArtist, songTitle) -> artist = songArtist; title = songTitle; sure = true }

        return ClipInfo(
            artist = artist,
            title = title.ifBlank { text },
            version = versions.map(::tidy).filter(String::isNotEmpty).distinct().joinToString(", "),
            review = !sure || artist.isBlank() || title.isBlank(),
        )
    }

    /** The artists of a credit, or null when none of it is recognised. */
    private fun knownArtists(credit: String, index: ArtistIndex): List<String>? {
        if (credit.isBlank()) return null
        index.find(credit)?.let { return listOf(it) }
        val pieces = credit.split(Regex("(?i),|\\bfeat\\b\\.?|\\bft\\b\\.?|\\s+x\\s+")).map(::tidy).filter(String::isNotEmpty)
        val split = pieces.flatMap { piece ->
            if (index.find(piece) != null) return@flatMap listOf(piece)
            val both = piece.split(Regex("(?i)\\s+(and|&)\\s+")).map(::tidy).filter(String::isNotEmpty)
            if (both.size > 1 && both.any { index.find(it) != null }) both else listOf(piece)
        }
        if (split.none { index.find(it) != null }) return null
        return split.map { index.find(it) ?: it }
    }

    /** Artists read before a dash in at least two clips are trusted for the others. */
    fun repeatedArtists(fileNames: List<String>): List<String> =
        fileNames.mapNotNull { name ->
            val parts = name.substringBeforeLast('.').replace('_', ' ').split(dash)
            if (parts.size < 2) null else latinOnly(brackets.replace(parts.first(), " ")).takeIf { it.length in 2..30 }
        }.groupBy(ClipRules::normalize).values.filter { it.size >= 2 }.map { it.first() }
}
