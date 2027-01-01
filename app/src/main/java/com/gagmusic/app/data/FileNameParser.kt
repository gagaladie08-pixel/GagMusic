package com.gagmusic.app.data

import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * GagMusic FileNameParser V1.2
 * Fixes all issues raised in review of V1.1:
 *  - No blind split on glued hyphens ("Ko-C", "Anne-Marie", "x-men", "AUD-2026...-WA..." stay intact).
 *  - When artist is already known (artist != UNKNOWN), title is never truncated at an internal hyphen.
 *  - Integrated voice-note / WhatsApp filtering (isVoiceNote / withoutVoiceNotes) + guard in apply().
 *  - Protected band names (e.g. "Earth, Wind & Fire") are never split into separate artists.
 *  - Restored "one's" (and similar possessives) in apostrophe regex while keeping "Black M" intact.
 *  - Retains all V1.1 wins: double extensions, Official MV/Live Clip/parole, non-Latin cleanup,
 *    spaced " x "/" × "/" & " collaboration splitting, "@" handle aliases, reversed gospel swap,
 *    isUnsearchableId(), and primaryArtistSegment() (ft/feat guard).
 */
object FileNameParser {
    private const val UNKNOWN = "Artiste inconnu"
    private const val MARK = "\u0001" // "___" in downloaded names
    private const val COPY = ".vm.au"

    private val i = RegexOption.IGNORE_CASE
    private val version = Regex(
        """\b(live|remix|acoustic|acoustique|version|edit|mix|instrumental|sped|slowed|reverb|remaster(ed)?|karaoke|cover)\b""",
        i,
    )
    private val versionGroup = Regex("""[(\[][^()\[\]]*[)\]]""")
    private val liveClip = Regex("""\blive\s+clip\b""", i)
    /** "(0)(2)": numbers added by the phone each time the same file is saved again. */
    private val copyNumbers = Regex("""(?:\s*\(\d{1,2}\))+\s*$""")
    /** "(Audio)", "(Audio / HD)", also once downloaded as "__Audio___HD_". */
    private val audioTag = Regex("""(?:__|\s*[(\[])\s*(?:official[ _])?audio(?:[ _/|]+h[dq])?\s*(?:[)\]]|_*$)""", i)
    /** "Jisoo__X_ZAYN": what follows is another artist, not the title. */
    private val joined = Regex("""^[x×&]\s""", i)
    /** "Dadju - Www.Prozik.net", "mp3evo.com": the download site, not a singer. */
    private val site = Regex("""(?:\s*-\s*)?\b(?:www\b.*|\S+\.(?:com|net|org|info)\b.*)$""", i)
    /** "GazoVEVO", "Himra officiel", "Kalash Criminel - Topic": the name of a channel. */
    private val channel = Regex("""(?:\s*-\s*topic|\s*(?:officiel(?:le)?|official)?vevo|\s+(?:officiel(?:le)?|official))\s*$""", i)
    private val colorCoded = Regex("""\bcolou?r\s+coded\b""", i)
    private val lyricsTail = Regex("""\b(lyrics|colou?r\s+coded)\b.*?(?=\s-\s|$)""", i)
    /** Titles that many artists share: never read as a reversed artist name. */
    private val commonTitles = setOf("intro", "outro", "interlude", "maman", "love", "amour", "freestyle", "remix", "mama", "papa")
    private val trailingPromo = Regex(
        """\s*[-|–]\s*official\s+((music|lyrics?)\s+)?(video|audio|mv|visuali[sz]er)\s*$""",
        i,
    )
    private val bitrate = Regex("""\(\s*((m4a|mp3)\s*)?\d{2,3}\s*k(bps)?\s*\)""", i)
    private val resolution = Regex("""\(\s*\d{3,4}p\s*\)([ _]+20\d{6}[ _]\d{6})?""", i)
    private val promoGroup = Regex(
        """[(\[][^()\[\]]*\b(official|clip\s*officiel|officiel(?:le)?|clip|lyrics?|paroles?|visuali[sz]er|music video|son officiel|audio officiel|mv|live clip)\b[^()\[\]]*[)\]]""",
        i,
    )
    private val promo = Regex(
        """\bofficial\s+((music|lyrics?)\s+)?(video|audio|song|mv|visuali[sz]er)\b|\b(music|lyrics?)\s+video\b|\b(clip|son|audio)\s*(officiel(?:le)?|vid[ée]o)\b|\bvisuali[sz]er(?=[\s.]*$)""",
        i,
    )
    private val doubleExt = Regex("""(?:\.(?:m4a|mp3|mp4|aac|opus|wav|flac|ogg|vm|au))+$""", i)
    private val leadingTrackNumber = Regex("""^\s*\d{1,2}\s*[.)_-]\s+""")
    private val dashChars = Regex("""[\u2010-\u2015\u2212]""")
    // Safe separator only: requires whitespace on at least one side (never splits "Ko-C", "Anne-Marie", "x-men").
    private val artistTitleSep = Regex("""\s+-\s+|\s+-(?=\S{2,})|(?<=\S{2})-\s+""")
    // English contractions & common possessives ("This One's For You"), without breaking "Black M" or "Je m'appelle".
    private val apostrophe = Regex(
        """\b(it|that|what|who|there|here|let|she|he|one|someone|everyone|anyone|noone|everybody|somebody|don|can|won|isn|aren|wasn|weren|didn|doesn|haven|hasn|hadn|wouldn|couldn|shouldn|i|you|we|they|akon) (s|re|ve|ll|m|t)\b""",
        i,
    )
    // Spaced collaboration separators: " x ", " × ", " & " (keeps "Lil Nas X" intact).
    private val guestsStrict = Regex("""\s*(?:,|$MARK|\b(?:ft|feat|featuring)\b\.?)\s*|\s+[x×&]\s+""", i)
    private val percentEncoded = Regex("""%[0-9A-Fa-f]{2}""")
    private val wrapperQuotes = Regex("""^['"«»]+|['"«»]+$""")
    private val copyPrefix = Regex("""^(?:Dup\(\d+\)|Copie de\s+)""", i)
    private val trailingCopyTag = Regex("""(?:-mc(?:\s*\(\d+\))?|-1|\(\d+\))\s*$""", i)
    private val featSplit = Regex("""\b(?:ft|feat|featuring)\.?\b""", i)
    private val pureId = Regex("""^(?:\d+|[a-f0-9]{16,})$""", i)
    private val nonLatinAfterLatin = Regex("""(?<=[A-Za-z0-9])\s+[\u3040-\u30FF\u4E00-\u9FFF\uAC00-\uD7AF]+(?:\s+[\u3040-\u30FF\u4E00-\u9FFF\uAC00-\uD7AF]+)*""")
    private val artistRolePrefix = Regex(
        """^\s*(?:chantre|pasteur|proph[èe]te|évang[ée]liste|ap[ôo]tre|fr[èe]re|s[œo]e?ur|abb[ée]|bishop|apostle|dj|dr\.?)\b""",
        i,
    )

    // Voice notes only: "AUD-...-WA..." files are often real songs received on WhatsApp.
    private val voiceName = Regex("""PTT-\d{8}-WA\d+(-\d+)?\.opus""", i)
    private val voiceFolder = Regex("""/WhatsApp( Business)? Voice Notes/""", i)
    private val whatsappFileName = Regex("""^(AUD|PTT)-\d{8}-WA\d+""", i)

    // Known YouTube handle aliases (lowercase key without "@") -> canonical artist display name.
    private val handleAliases = mapOf(
        "larvfleuze" to "La Rvfleuze",
        "gazo" to "Gazo",
        "ayanakamura" to "Aya Nakamura",
    )

    // Band names containing "," or "&" that must stay as a single artist.
    private val protectedGroups = listOf(
        "Earth, Wind & Fire",
        "Crosby, Stills & Nash",
        "Simon & Garfunkel",
        "Hall & Oates",
        "Brooks & Dunn",
        "Kool & The Gang",
        "Mumford & Sons",
        "Macklemore & Ryan Lewis",
    )

    /** True for WhatsApp voice notes (PTT-...opus or the "WhatsApp Voice Notes" folder). */
    fun isVoiceNote(fileName: String, path: String = ""): Boolean =
        voiceName.matches(fileName) || voiceFolder.containsMatchIn(path)

    fun withoutVoiceNotes(tracks: List<Track>): List<Track> = tracks.filterNot { isVoiceNote(it.fileName) }

    /**
     * Last resort for unknown artists: the title starts with an artist the library already knows.
     * The longest known name wins. Safe to run more than once.
     */
    fun withKnownArtists(tracks: List<Track>): List<Track> {
        val known = HashMap<String, String>()
        tracks.filter { it.artist != UNKNOWN }.forEach { track ->
            (track.credits.map { it.name } + track.artist).forEach { name ->
                if (name.length >= 3) known.putIfAbsent(name.artistNameKey(), name)
            }
        }
        return tracks.map { track ->
            if (track.artist != UNKNOWN) return@map track
            val title = track.title
            val end = (title.length - 1 downTo 3).firstOrNull {
                !title[it].isLetterOrDigit() && title.substring(0, it).trim().artistNameKey() in known
            } ?: return@map track
            val rest = title.substring(end).trim(' ', '-', '–', '—', '•', '|', '_', ':', '.', ',')
            if (rest.none { it.isLetterOrDigit() }) return@map track
            val artist = known.getValue(title.substring(0, end).trim().artistNameKey())
            track.copy(title = rest, artist = artist, credits = track.credits.ifEmpty { listOf(ArtistCredit(artist, "")) })
        }
    }

    /** True when the cleaned text is purely numeric (e.g. "19666", "1718920238697") or a hex hash. */
    fun isUnsearchableId(value: String): Boolean {
        val compact = value.replace(Regex("""\s+"""), "")
        return compact.isEmpty() || pureId.matches(compact)
    }

    /** Returns only the substring BEFORE ft/feat/featuring so guests never hijack primary artist lookup. */
    fun primaryArtistSegment(value: String): String {
        val m = featSplit.find(value)
        return if (m != null) value.substring(0, m.range.first).trim(' ', '-', '(') else value
    }

    /** Strips leading "@" and resolves known YouTube handle aliases. */
    fun normalizeArtistName(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("@")) return trimmed
        val bare = trimmed.removePrefix("@").trim()
        return handleAliases[bare.lowercase()] ?: bare
    }

    /**
     * "Needed Me - Rihanna": the same right-hand side on three or more files, each with a different
     * left-hand side seen at most twice, is the artist. Only file names written with " - " qualify.
     * Safe to run more than once.
     */
    fun withReversedFixed(tracks: List<Track>, catalog: Map<String, String> = emptyMap()): List<Track> {
        val split = tracks.filter { it.artist != UNKNOWN && " - " in it.fileName.replace('_', ' ') }
        val uses = tracks.groupingBy { it.artist.substringBefore(", ").artistNameKey() }.eachCount()
        val swapped = split.groupBy { copyNumbers.replace(it.title, "").artistNameKey() }
            .filter { (key, same) ->
                key !in commonTitles && same.size >= 3 &&
                    same.map { it.artist.artistNameKey() }.distinct().size == same.size &&
                    same.all { (uses[it.artist.substringBefore(", ").artistNameKey()] ?: 0) <= 2 }
            }
            .values.flatten().mapTo(HashSet()) { it.id }
        // Fewer than three files: the bundled artist list decides, only when it knows the right-hand
        // side and not the left-hand one, and the library shows the same right-hand side twice.
        split.groupBy { copyNumbers.replace(it.title, "").artistNameKey() }
            .filter { (key, same) ->
                key !in commonTitles && key in catalog && same.size >= 2 && same.all {
                    val left = it.artist.substringBefore(", ").artistNameKey()
                    left !in catalog && (uses[left] ?: 0) <= 1
                }
            }
            .values.flatten().forEach { swapped += it.id }
        return tracks.map { track ->
            if (track.id !in swapped) return@map track
            val artist = copyNumbers.replace(track.title, "")
            // "Work feat. Drake - Rihanna" was read as the artists "Work" and "Drake".
            val left = track.artist.split(", ")
            val names = listOf(artist) + left.drop(1)
            track.copy(title = left.first(), artist = names.joinToString(", "), credits = names.map { ArtistCredit(it, "") })
        }
    }

    /**
     * Unknown artists whose file name separates a listed artist from the rest ("ROSÉ__On_The_Ground"):
     * the bundled list is only trusted where the downloader left such a break.
     */
    fun withCatalogArtists(tracks: List<Track>, catalog: Map<String, String>): List<Track> = tracks.map { track ->
        if (track.artist != UNKNOWN || "__" !in track.fileName) return@map track
        val head = track.fileName.substringBefore("__").replace('_', ' ').trim()
        val artist = catalog[head.artistNameKey()] ?: return@map track
        val title = track.title
        // A nickname is not enough, and "Song__feat._X" starts with the song, not the artist.
        if (!artist.equals(head, ignoreCase = true) || !title.startsWith(head, ignoreCase = true)) return@map track
        val rest = title.substring(head.length).trim(' ', '-', '|', ':')
        if (rest.none { it.isLetterOrDigit() } || featSplit.find(rest)?.range?.first == 0 || joined.containsMatchIn(rest)) return@map track
        track.copy(title = rest, artist = artist, credits = track.credits.ifEmpty { listOf(ArtistCredit(artist, "")) })
    }

    /** "The Fame - Just Dance" on three or more titles of one artist: the shared head is an album. */
    fun withoutAlbumPrefix(tracks: List<Track>): List<Track> {
        val albums = tracks.filter { it.artist != UNKNOWN && " - " in it.title }
            .groupBy { it.artist.artistNameKey() to it.title.substringBefore(" - ").artistNameKey() }
            .values.filter { it.size >= 3 }.flatten().mapTo(HashSet()) { it.id }
        return tracks.map { track ->
            val rest = track.title.substringAfter(" - ").trim()
            if (track.id !in albums || rest.none { it.isLetter() } || version.matches(rest)) track
            else track.copy(title = rest)
        }
    }

    /** "Lady Gaga" and "Lady GaGa" become one spelling: the listed one, else the most frequent. */
    fun withOneSpelling(tracks: List<Track>, catalog: Map<String, String> = emptyMap()): List<Track> {
        // Listed spelling first; then mixed case over "GAZO" or "gazo"; then the most frequent.
        val best = tracks.flatMap { it.artist.split(", ") }.groupBy { it.artistNameKey() }
            .mapValues { (key, seen) ->
                catalog[key]?.takeIf { listed -> seen.any { it.equals(listed, ignoreCase = true) } }
                    ?: seen.groupingBy { it }.eachCount().entries.maxWith(
                        compareBy<Map.Entry<String, Int>> { capitals(it.key) }.thenBy { it.value },
                    ).key
            }
        fun spelled(name: String) = best[name.artistNameKey()] ?: name
        return tracks.map { track ->
            if (track.artist == UNKNOWN) return@map track
            val artist = track.artist.split(", ").joinToString(", ", transform = ::spelled)
            if (artist == track.artist) track
            else track.copy(artist = artist, credits = track.credits.map { ArtistCredit(spelled(it.name), it.mbid) })
        }
    }

    private fun capitals(name: String): Int {
        val words = name.split(' ').filter { word -> word.firstOrNull()?.isLetter() == true }
        val mixed = name.any { it.isLowerCase() } && name.any { it.isUpperCase() }
        val accents = name.count { it.code > 127 && it.isLetter() }
        return (if (mixed) 100 else 0) + words.count { it.first().isUpperCase() } + accents
    }

    /** artists.tsv: name, TAB, other names separated by "|". */
    fun catalog(lines: Sequence<String>): Map<String, String> {
        val names = HashMap<String, String>()
        lines.forEach { line ->
            val name = line.substringBefore('\t')
            (listOf(name) + line.substringAfter('\t', "").split('|')).filter { it.length >= 3 }
                .forEach { names.putIfAbsent(it.artistNameKey(), name) }
        }
        return names
    }

    /**
     * Artist tags that name a website or a channel. Also drops the artist repeated at the start of the
     * title ("Gazo - O.G" by Gazo). Safe to run more than once.
     */
    fun withoutChannelTags(tracks: List<Track>, catalog: Map<String, String> = emptyMap()): List<Track> {
        val compact = catalog.entries.associate { it.key.replace(" ", "") to it.value }
        return tracks.map { track ->
            if (track.artist == UNKNOWN) return@map track
            var artist = channel.replace(site.replace(track.artist, ""), "").trim()
            var title = track.title
            if (artist != track.artist) {
                if (artist.equals("Various Artists", true)) artist = ""
                artist = compact[artist.artistNameKey().replace(" ", "")]
                    ?: artist.replace(Regex("""(?<=\p{Ll})(?=\p{Lu}\p{Ll})"""), " ")
            }
            if (artist.isEmpty()) {
                val parts = title.split(" - ", limit = 2)
                artist = if (parts.size == 2) parts[0].trim() else UNKNOWN
                if (parts.size == 2) title = parts[1].trim()
            }
            val head = title.substringBefore(" - ", "")
            // The channel was the uploader's, not the singer's: the title names a listed artist.
            val named = catalog[head.artistNameKey()]
            if (artist != track.artist && named != null && artist.artistNameKey() !in catalog) artist = named
            if (head.isNotEmpty() && head.artistNameKey().replace(" ", "") == artist.artistNameKey().replace(" ", "")) {
                title = title.substringAfter(" - ").trim().ifEmpty { title }
            }
            if (artist == track.artist && title == track.title) return@map track
            val credits = if (artist == track.artist) track.credits
            else if (artist == UNKNOWN) emptyList() else listOf(ArtistCredit(artist, ""))
            track.copy(title = title, artist = artist, credits = credits)
        }
    }

    /** Library-wide pass, after apply(): what one file name cannot tell on its own. */
    fun organize(tracks: List<Track>, catalog: Map<String, String> = emptyMap()): List<Track> {
        val known = withKnownArtists(withReversedFixed(withoutChannelTags(tracks, catalog), catalog))
        return withOneSpelling(withoutAlbumPrefix(withCatalogArtists(known, catalog)), catalog)
    }

    /** Drops ".vm.au" copies without a duration or sitting next to their original file. */
    fun withoutCopies(tracks: List<Track>): List<Track> {
        val names = tracks.mapTo(HashSet()) { it.fileName }
        return tracks.filterNot {
            it.fileName.endsWith(COPY, true) && (it.pending || it.fileName.dropLast(COPY.length) in names)
        }
    }

    /** Hides duplicate songs (same title+artist, durations within 2 s), keeping the largest file. */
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

    private fun withoutPromoGroups(value: String) =
        value.replace(promoGroup) { if (version.containsMatchIn(it.value)) it.value else " " }

    private fun decodePercent(value: String): String {
        if (!percentEncoded.containsMatchIn(value)) return value
        return runCatching {
            URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrDefault(value)
    }

    private fun normalizeRaw(raw: String): String {
        var name = decodePercent(raw).trim()
        name = wrapperQuotes.replace(name, "")
        name = copyPrefix.replace(name, "")
        name = copyNumbers.replace(doubleExt.replace(name, ""), "")
        name = audioTag.replace(name, " ")
        name = name.replace("___", " $MARK ").replace('_', ' ')
        name = dashChars.replace(name, "-")
        name = trailingCopyTag.replace(name, "")
        name = doubleExt.replace(name, "")
        name = bitrate.replace(name, " ")
        name = resolution.replace(name, " ")
        name = withoutPromoGroups(name)
        // A bracket that names a version is kept word for word: the promo cleanup must not empty it.
        val kept = ArrayList<String>()
        name = versionGroup.replace(name) { m ->
            if (!version.containsMatchIn(m.value)) return@replace m.value
            kept += m.value
            "\u0002${kept.size - 1}\u0002"
        }
        name = liveClip.replace(name, "Live")
        name = promo.replace(name, " ")
        name = trailingPromo.replace(name, "")
        name = nonLatinAfterLatin.replace(name, "")
        kept.forEachIndexed { n, group -> name = name.replace("\u0002$n\u0002", group) }
        // Lyric videos: everything from "Lyrics" or "Color Coded" on describes the video.
        if (colorCoded.containsMatchIn(name)) name = lyricsTail.replace(name, "").ifBlank { name }
        name = name.trim().trimEnd(' ', '-', '\u0001')
        if ('_' in raw) {
            name = apostrophe.replace(name) { m -> "${m.groupValues[1]}'${m.groupValues[2]}" }
        }
        return name
    }

    private fun splitArtistsSafely(rawLeft: String): List<String> {
        var working = rawLeft
        val restored = LinkedHashMap<String, String>()
        protectedGroups.forEachIndexed { idx, group ->
            val rx = Regex(Regex.escape(group), i)
            if (rx.containsMatchIn(working)) {
                val token = "__GRP_${idx}__"
                restored[token] = group
                working = rx.replace(working, token)
            }
        }
        return working.split(guestsStrict)
            .map { part ->
                var clean = part.replace(MARK, " ").replace(Regex("""\s+"""), " ").trim(' ', '-')
                restored.forEach { (token, orig) -> clean = clean.replace(token, orig) }
                normalizeArtistName(clean)
            }
            .filter { it.isNotEmpty() }
    }

    private fun cleanTag(track: Track): Track {
        val stripped = withoutPromoGroups(
            resolution.replace(bitrate.replace(track.title, " "), " "),
        ).let { trailingPromo.replace(it, "") }
        val title = stripped.replace(Regex("""\s+"""), " ").trim()
        return if (title.isEmpty() || title == track.title) track else track.copy(title = title)
    }

    fun apply(track: Track): Track {
        // Never parse WhatsApp voice notes ("AUD-2026...-WA...") as an artist named "AUD".
        if (whatsappFileName.containsMatchIn(track.fileName)) return track

        val stem = track.fileName.substringBeforeLast('.')
        val isFromFileName = track.title == stem
        if (!isFromFileName && track.artist != UNKNOWN) return cleanTag(track)

        val source = if (track.title.isNotBlank()) track.title else stem
        val name = normalizeRaw(source)

        fun tidy(value: String) =
            value.replace(MARK, " ").replace(Regex("""\s+"""), " ").trim(' ', '-')

        // When artist is already known, keep the full cleaned title without splitting internal hyphens (e.g. "x-men").
        if (track.artist != UNKNOWN) {
            val whole = tidy(doubleExt.replace(name, "")).ifBlank { return track }
            return if (!isFromFileName) cleanTag(track) else track.copy(title = whole)
        }

        // Winx downloads are never named "Artist - Title".
        if (name.contains("winx", ignoreCase = true)) {
            val whole = tidy(name)
            return track.copy(
                title = whole,
                artist = "Winx Club",
                credits = track.credits.ifEmpty { listOf(ArtistCredit("Winx Club", "")) },
            )
        }

        // Split on explicit " - " first, then safe whitespace-bounded dash, then MARK ("___") if no dash.
        val explicitParts = name.split(" - ", limit = 2)
        val parts = when {
            explicitParts.size == 2 -> explicitParts
            artistTitleSep.containsMatchIn(name) -> name.split(artistTitleSep, limit = 2)
            MARK in name -> name.split(MARK, limit = 2)
            else -> listOf(name)
        }

        if (parts.size < 2) {
            val title = tidy(doubleExt.replace(parts[0], "")).ifBlank { return track }
            return track.copy(title = title)
        }

        var leftRaw = leadingTrackNumber.replace(parts[0], "").trim()
        var rightRaw = doubleExt.replace(parts[1], "").trim()

        // Swap reversed "Title - Artist" when the right side carries an explicit artist role prefix.
        if (artistRolePrefix.containsMatchIn(tidy(rightRaw)) && !artistRolePrefix.containsMatchIn(tidy(leftRaw))) {
            val tmp = leftRaw; leftRaw = rightRaw; rightRaw = tmp
        }

        val title = tidy(rightRaw).ifBlank { return track }
        val artists = splitArtistsSafely(leftRaw)
        if (artists.isEmpty()) return track.copy(title = title)

        return track.copy(
            title = title,
            artist = artists.joinToString(", "),
            credits = track.credits.ifEmpty { artists.map { ArtistCredit(it, "") } },
        )
    }
}