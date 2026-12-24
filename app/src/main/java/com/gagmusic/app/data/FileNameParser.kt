package com.gagmusic.app.data

/**
 * Display names for downloads: "Artist_-_Title__Official_Audio_(256k)".
 * Files are never renamed. A tagged title (not the file name) only loses its promo mentions.
 * [apply] is safe to run more than once.
 */
object FileNameParser {
    private const val UNKNOWN = "Artiste inconnu"
    private const val MARK = "\u0001" // "___" in a downloaded name, usually an "&" between artists
    private const val COPY = ".vm.au"
    private val version = Regex("""\b(live|remix|acoustic|version|edit|mix)\b""", RegexOption.IGNORE_CASE)
    private val trailingPromo = Regex(
        """\s*[-|–]\s*official\s+((music|lyrics?)\s+)?(video|audio|visuali[sz]er)\s*$""", RegexOption.IGNORE_CASE)
    private val i = RegexOption.IGNORE_CASE
    private val bitrate = Regex("""\(\s*\d{2,3}\s*k(bps)?\s*\)""", i)
    private val promoGroup = Regex("""[(\[][^()\[\]]*\b(official|lyrics?|visuali[sz]er|music video)\b[^()\[\]]*[)\]]""", i)
    private val promo = Regex("""\bofficial\s+((music|lyrics?)\s+)?(video|audio|song|visuali[sz]er)\b|\b(music|lyrics?)\s+video\b""", i)
    private val apostrophe = Regex("""(\p{L}) (s|re|ve|ll|m)\b|(n) (t)\b""", i)
    private val guests = Regex("""\s*(,|$MARK|\b(ft|feat)\b\.?)\s*""", i)

    /** Drops the ".vm.au" copies: those without a duration, or next to their original file. */
    fun withoutCopies(tracks: List<Track>): List<Track> {
        val names = tracks.mapTo(HashSet()) { it.fileName }
        return tracks.filterNot { it.fileName.endsWith(COPY, true) && (it.pending || it.fileName.dropLast(COPY.length) in names) }
    }

    /**
     * Hides a second file of the same song: same title and artist, durations within 2 s.
     * The biggest file stays. A file in [keep] (favourite, playlist, queue) is never hidden.
     */
    fun withoutDoubles(tracks: List<Track>, keep: Set<String>): List<Track> {
        val dropped = HashSet<String>()
        tracks.filter { it.durationMs > 0 }
            .groupBy { it.title.trim().lowercase() to it.artist.trim().lowercase() }
            .values.filter { it.size > 1 }
            .forEach { same ->
                val kept = same.filter { it.id in keep }.toMutableList()
                same.filter { it.id !in keep }.sortedByDescending { it.size }.forEach { track ->
                    if (kept.any { kotlin.math.abs(it.durationMs - track.durationMs) <= 2_000 }) dropped += track.id
                    else kept += track
                }
            }
        return tracks.filterNot { it.id in dropped }
    }

    /** Removes "(Official Video)" and the like, but keeps "(Official Remix)" or "(Live ...)". */
    private fun withoutPromoGroups(value: String) =
        value.replace(promoGroup) { if (version.containsMatchIn(it.value)) it.value else " " }

    private fun cleanTag(track: Track): Track {
        val stripped = withoutPromoGroups(track.title.replace(bitrate, " ")).replace(trailingPromo, "")
        if (stripped == track.title) return track
        val title = stripped.replace(Regex("""\s+"""), " ").trim()
        return if (title.isEmpty()) track else track.copy(title = title)
    }

    fun apply(track: Track): Track {
        if (track.title != track.fileName.substringBeforeLast('.')) return cleanTag(track)
        var name = track.title.replace("___", " $MARK ").replace('_', ' ')
        name = withoutPromoGroups(name.replace(bitrate, " ")).replace(promo, " ")
        if ('_' in track.title) name = name.replace(apostrophe) { m ->
            val g = m.groupValues
            if (g[1].isNotEmpty()) "${g[1]}'${g[2]}" else "${g[3]}'${g[4]}"
        }
        // Winx downloads are never named "Artist - Title".
        if (track.artist == UNKNOWN && name.contains("winx", ignoreCase = true)) {
            val whole = name.replace(MARK, " ").replace(Regex("""\s+"""), " ").trim(' ', '-')
            return track.copy(title = whole, artist = "Winx Club",
                credits = track.credits.ifEmpty { listOf(ArtistCredit("Winx Club", "")) })
        }
        val parts = name.split(" - ", limit = 2)
        fun tidy(value: String) = value.replace(MARK, " ").replace(Regex("""\s+"""), " ").trim(' ', '-')
        val title = tidy(parts.last()).ifBlank { return track }
        if (track.artist != UNKNOWN || parts.size < 2) return track.copy(title = title)
        val artists = parts[0].split(guests).map(::tidy).filter { it.isNotEmpty() }
        if (artists.isEmpty()) return track.copy(title = title)
        return track.copy(title = title, artist = artists.joinToString(", "),
            credits = track.credits.ifEmpty { artists.map { ArtistCredit(it, "") } })
    }
}
