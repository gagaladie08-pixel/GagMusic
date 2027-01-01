package com.gagmusic.app.data

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * GagMusic CatalogEnricher V4.1
 * Cascade: Deezer -> iTunes Search API -> MusicBrainz (1 req/s + single 503 retry).
 * Fixes all 6 bugs identified in review of V4:
 *  1. Removes version qualifiers (remix, live, speed up, slowed...) from STOPWORDS and requires
 *     matching version tags so "Calm Down Remix" never accepts the original "Calm Down".
 *  2. Rejects any candidate with a blank artist name (fixes Kotlin's `"" in nea == true`).
 *  3. Bounds substring matching to >= 4 chars on word boundaries ("Ni" never matches "Nicki Minaj").
 *  4. Caps matches without an expected primary artist (e.g. bare "Maman") at MEDIUM (never HIGH).
 *  5. Uses Unicode-safe normalization ([^\p{L}\p{N}\s]) so Japanese/Korean/Arabic titles work.
 *  6. Distinguishes network/HTTP failures (Status.ERROR + details) from genuine Status.NO_MATCH.
 */
object CatalogEnricherV4 {

    enum class Status { HIGH, MEDIUM, REJECT, NO_MATCH, ERROR }

    data class Candidate(
        val source: String,
        val artist: String,
        val title: String,
        val album: String,
        val durationSec: Int?,
        val coverUrl: String? = null,
        val year: String? = null,
        val isrc: String? = null,
    )

    data class MatchResult(
        val status: Status,
        val candidate: Candidate?,
        val titleSimilarity: Double,
        val reason: String,
        val errors: List<String> = emptyList(),
    )

    private const val USER_AGENT = "GagMusic/4.1 (https://github.com/gagaladie08-pixel/GagMusic)"
    private const val TIMEOUT_MS = 8_000
    private const val MB_MIN_INTERVAL_MS = 1_150L
    @Volatile private var lastMbCallMs = 0L

    private val JUNK_RE = Regex(
        """\b(karaoke|karaoké|tribute|originally\s+performed\s+by|cover\s+by|parody|ringtone|8-?bit|backing\s+track|piano\s+version)\b""",
        RegexOption.IGNORE_CASE,
    )
    /** "Radio Edit" is the ordinary single, not another version of the song. */
    private val RADIO_EDIT_RE = Regex("""\s*(?:[(\[]\s*radio\s+edit\s*[)\]]|-\s*radio\s+edit\b|\bradio\s+edit\s*$)""", RegexOption.IGNORE_CASE)

    private val VERSION_TAG_RE = Regex(
        """\b(remix|live|acoustic|slowed|reverb|speed\s*up|sped\s*up|instrumental|extended|radio\s+edit|vip)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val FEAT_TAIL_RE = Regex("""\(\s*(?:feat|ft)\.?\s+[^)]+\)""", RegexOption.IGNORE_CASE)
    private val NON_ALNUM_UNI_RE = Regex("""[^\p{L}\p{N}\s]""")
    private val SPACES_RE = Regex("""\s+""")
    private val DIACRITICS_RE = Regex("""\p{InCombiningDiacriticalMarks}+""")

    private val STOPWORDS = setOf(
        "the", "a", "an", "de", "du", "des", "la", "le", "les", "et", "and",
        "of", "in", "on", "to", "for", "feat", "ft", "featuring", "clip",
        "officiel", "officielle", "official", "video", "audio", "music", "son",
        "mp3", "m4a", "mv", "paroles", "lyrics",
    )

    private fun normalize(value: String?): String {
        if (value.isNullOrBlank()) return ""
        val nfd = Normalizer.normalize(value, Normalizer.Form.NFD)
        val noMarks = DIACRITICS_RE.replace(nfd, "").lowercase()
        return SPACES_RE.replace(NON_ALNUM_UNI_RE.replace(noMarks, " "), " ").trim()
    }

    private fun tokens(value: String): Set<String> =
        normalize(value).split(' ')
            .filter { w ->
                w.isNotEmpty() && w !in STOPWORDS && (w.length >= 2 || w.any { it.code > 0x7F })
            }
            .toSet()

    private fun extractVersionTags(value: String): Set<String> =
        VERSION_TAG_RE.findAll(value)
            .map { SPACES_RE.replace(it.value.lowercase(), "") }
            .map { if (it == "spedup") "speedup" else it }
            .toSet()

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val tmp = prev; prev = curr; curr = tmp
        }
        return prev[b.length]
    }

    private fun textSimilarity(a: String, b: String): Double {
        val na = normalize(a)
        val nb = normalize(b)
        if (na.isEmpty() || nb.isEmpty()) return 0.0
        if (na == nb) return 1.0
        val ta = tokens(a)
        val tb = tokens(b)
        val tokenScore = if (ta.isNotEmpty() && tb.isNotEmpty()) {
            val inter = ta.intersect(tb).size.toDouble()
            val overlap = inter / max(ta.size, 1)
            val jaccard = inter / ta.union(tb).size
            overlap * 0.7 + jaccard * 0.3
        } else 0.0
        val editSim = 1.0 - levenshtein(na, nb).toDouble() / max(na.length, nb.length)
        return max(editSim, tokenScore)
    }

    private fun safeWordContains(shorter: String, longer: String): Boolean {
        if (shorter.length < 4 || longer.length < shorter.length) return false
        return Regex("""(?<![\p{L}\p{N}])${Regex.escape(shorter)}(?![\p{L}\p{N}])""").containsMatchIn(longer)
    }

    fun evaluate(
        expectedTitle: String?,
        expectedArtist: String?,
        localDurationSec: Int,
        candidate: Candidate,
    ): MatchResult {
        // Guard 2: never accept a candidate with an empty/blank artist.
        if (candidate.artist.isBlank()) {
            return MatchResult(Status.REJECT, null, 0.0, "EMPTY_ARTIST")
        }

        val combined = "${candidate.artist} ${candidate.title} ${candidate.album}"
        if (JUNK_RE.searchContains(combined)) {
            return MatchResult(Status.REJECT, null, 0.0, "JUNK_KEYWORD")
        }

        val cleanExpectedTitle = RADIO_EDIT_RE.replace(expectedTitle.orEmpty(), "").trim()
        val cleanCandTitle = RADIO_EDIT_RE.replace(FEAT_TAIL_RE.replace(candidate.title, ""), "").trim()
        if (cleanExpectedTitle.isEmpty() || cleanCandTitle.isEmpty()) {
            return MatchResult(Status.REJECT, null, 0.0, "EMPTY_TITLE")
        }

        // Guard 1: enforce version-tag agreement (remix/live/slowed/speed up/instrumental...).
        val expTags = extractVersionTags(cleanExpectedTitle)
        val candTags = extractVersionTags(cleanCandTitle)
        if (expTags != candTags) {
            return MatchResult(Status.REJECT, null, 0.0, "VERSION_MISMATCH")
        }

        val titleSim = textSimilarity(cleanExpectedTitle, cleanCandTitle)
        if (titleSim < 0.70) {
            return MatchResult(Status.REJECT, null, titleSim, "LOW_TITLE_SIM")
        }

        // Guard 3: strict artist consistency with bounded word-level containment (>= 4 chars).
        val hasExpectedArtist = !expectedArtist.isNullOrBlank()
        val artistSim: Double? = if (hasExpectedArtist) {
            val nea = normalize(expectedArtist)
            val nca = normalize(candidate.artist)
            if (nea.isEmpty() || nca.isEmpty()) {
                return MatchResult(Status.REJECT, null, titleSim, "EMPTY_NORM_ARTIST")
            }
            val sim = textSimilarity(expectedArtist!!, candidate.artist)
            val safeSub = (min(nea.length, nca.length) >= 4) &&
                (safeWordContains(nea, nca) || safeWordContains(nca, nea))
            if (sim < 0.60 && !safeSub) {
                return MatchResult(Status.REJECT, null, titleSim, "ARTIST_MISMATCH")
            }
            sim
        } else null

        val candDur = candidate.durationSec
        if (candDur == null || localDurationSec <= 0) {
            return if (hasExpectedArtist && titleSim >= 0.85 && (artistSim ?: 0.0) >= 0.75) {
                MatchResult(Status.MEDIUM, candidate, titleSim, "NO_DURATION_STRONG_TEXT")
            } else {
                MatchResult(Status.REJECT, null, titleSim, "NO_DURATION_WEAK_TEXT")
            }
        }

        val signedDelta = candDur - localDurationSec
        val delta = abs(signedDelta)

        // Guard 4: bare titles with no expected artist are capped at MEDIUM (never auto-applied HIGH).
        return when {
            hasExpectedArtist && delta <= 5 && titleSim >= 0.75 ->
                MatchResult(Status.HIGH, candidate, titleSim, "EXACT_MATCH (Δ=${signedDelta}s)")
            !hasExpectedArtist && delta <= 5 && titleSim >= 0.85 ->
                MatchResult(Status.MEDIUM, candidate, titleSim, "BARE_TITLE_CONFIRM (Δ=${signedDelta}s)")
            hasExpectedArtist && delta <= 25 && titleSim >= 0.75 && (artistSim ?: 0.0) >= 0.70 ->
                MatchResult(Status.MEDIUM, candidate, titleSim, "CLIP_DIFF (Δ=${signedDelta}s)")
            hasExpectedArtist && delta <= 75 && titleSim >= 0.88 && (artistSim ?: 0.0) >= 0.85 ->
                MatchResult(Status.MEDIUM, candidate, titleSim, "LONG_CLIP_DIFF (Δ=${signedDelta}s)")
            else ->
                MatchResult(Status.REJECT, null, titleSim, "DURATION_MISMATCH (Δ=${signedDelta}s)")
        }
    }

    private fun Regex.searchContains(value: String): Boolean = this.containsMatchIn(value)

    private data class ProviderResponse(
        val candidates: List<Candidate>,
        val error: String? = null,
    )

    /** Runs Deezer -> iTunes -> MusicBrainz, distinguishing ERROR from NO_MATCH. */
    fun resolve(
        query: String,
        expectedTitle: String?,
        expectedArtist: String?,
        localDurationSec: Int,
        enableMusicBrainz: Boolean = true,
    ): MatchResult {
        val sources = buildList<Pair<String, () -> ProviderResponse>> {
            add("Deezer" to { searchDeezer(query) })
            add("iTunes" to { searchITunes(query) })
            if (enableMusicBrainz) add("MusicBrainz" to { searchMusicBrainz(query) })
        }

        val errors = mutableListOf<String>()
        var anySucceeded = false
        var best: MatchResult? = null
        var bestKey: Triple<Int, Int, Int>? = null

        for ((name, provider) in sources) {
            val resp = runCatching { provider() }.getOrElse { ex ->
                ProviderResponse(emptyList(), "$name: ${ex.javaClass.simpleName}: ${ex.message}")
            }
            if (resp.error != null) {
                errors += resp.error
                continue
            }
            anySucceeded = true
            for (cand in resp.candidates) {
                val res = evaluate(expectedTitle, expectedArtist, localDurationSec, cand)
                if (res.status == Status.REJECT) continue
                val confRank = if (res.status == Status.HIGH) 2 else 1
                val simKey = (res.titleSimilarity * 100).roundToInt()
                val durPenalty = -abs((cand.durationSec ?: 9_999) - localDurationSec)
                val key = Triple(confRank, simKey, durPenalty)
                if (bestKey == null || compareKeys(key, bestKey) > 0) {
                    best = res.copy(errors = errors.toList())
                    bestKey = key
                }
            }
            if (best?.status == Status.HIGH) return best
        }

        if (best != null) return best
        return if (!anySucceeded && errors.isNotEmpty()) {
            MatchResult(Status.ERROR, null, 0.0, "ALL_PROVIDERS_FAILED", errors)
        } else {
            MatchResult(Status.NO_MATCH, null, 0.0, "NO_VALID_CANDIDATE", errors)
        }
    }

    private fun compareKeys(a: Triple<Int, Int, Int>, b: Triple<Int, Int, Int>): Int {
        if (a.first != b.first) return a.first.compareTo(b.first)
        if (a.second != b.second) return a.second.compareTo(b.second)
        return a.third.compareTo(b.third)
    }

    private fun httpGet(urlStr: String): Pair<Int, String> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() } ?: ""
            code to body
        } finally {
            conn.disconnect()
        }
    }

    private fun encode(q: String): String = URLEncoder.encode(q, StandardCharsets.UTF_8.name())

    private fun searchDeezer(query: String): ProviderResponse {
        val (code, body) = httpGet("https://api.deezer.com/search?limit=5&q=${encode(query)}")
        if (code != 200) return ProviderResponse(emptyList(), "Deezer: HTTP $code")
        val data = JSONObject(body).optJSONArray("data") ?: return ProviderResponse(emptyList())
        val items = buildList {
            for (i in 0 until data.length()) {
                val o = data.getJSONObject(i)
                val artist = o.optJSONObject("artist")?.optString("name").orEmpty()
                val albumObj = o.optJSONObject("album")
                add(
                    Candidate(
                        source = "Deezer",
                        artist = artist,
                        title = o.optString("title"),
                        album = albumObj?.optString("title").orEmpty(),
                        durationSec = o.optInt("duration", -1).takeIf { it > 0 },
                        coverUrl = albumObj?.optString("cover_big")?.takeIf { it.isNotBlank() },
                        isrc = o.optString("isrc").takeIf { it.isNotBlank() },
                    ),
                )
            }
        }
        return ProviderResponse(items)
    }

    private fun searchITunes(query: String): ProviderResponse {
        val url = "https://itunes.apple.com/search?media=music&entity=song&limit=5&term=${encode(query)}"
        val (code, body) = httpGet(url)
        if (code != 200) return ProviderResponse(emptyList(), "iTunes: HTTP $code")
        val results = JSONObject(body).optJSONArray("results") ?: return ProviderResponse(emptyList())
        val items = buildList {
            for (i in 0 until results.length()) {
                val o = results.getJSONObject(i)
                val durMs = o.optInt("trackTimeMillis", -1)
                val art = o.optString("artworkUrl100").replace("100x100bb", "600x600bb")
                add(
                    Candidate(
                        source = "iTunes",
                        artist = o.optString("artistName"),
                        title = o.optString("trackName"),
                        album = o.optString("collectionName"),
                        durationSec = durMs.takeIf { it > 0 }?.let { (it / 1000.0).roundToInt() },
                        coverUrl = art.takeIf { it.isNotBlank() },
                        year = o.optString("releaseDate").take(4).takeIf { it.length == 4 },
                    ),
                )
            }
        }
        return ProviderResponse(items)
    }

    private fun searchMusicBrainz(query: String): ProviderResponse {
        val wait = MB_MIN_INTERVAL_MS - (System.currentTimeMillis() - lastMbCallMs)
        if (wait > 0) Thread.sleep(wait)
        val url = "https://musicbrainz.org/ws/2/recording/?limit=5&fmt=json&query=${encode(query)}"
        var (code, body) = httpGet(url)
        lastMbCallMs = System.currentTimeMillis()
        if (code == 503) {
            Thread.sleep(1_500L)
            val retry = httpGet(url)
            code = retry.first
            body = retry.second
            lastMbCallMs = System.currentTimeMillis()
        }
        if (code != 200) return ProviderResponse(emptyList(), "MusicBrainz: HTTP $code")
        val recs = JSONObject(body).optJSONArray("recordings") ?: return ProviderResponse(emptyList())
        val items = buildList {
            for (i in 0 until recs.length()) {
                val o = recs.getJSONObject(i)
                val credits = o.optJSONArray("artist-credit")
                val artist = if (credits != null && credits.length() > 0) {
                    (0 until credits.length())
                        .mapNotNull { credits.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank) }
                        .joinToString(", ")
                } else ""
                val releases = o.optJSONArray("releases")
                val album = releases?.optJSONObject(0)?.optString("title").orEmpty()
                val year = releases?.optJSONObject(0)?.optString("date")?.take(4)?.takeIf { it.length == 4 }
                val lenMs = o.optInt("length", -1)
                add(
                    Candidate(
                        source = "MusicBrainz",
                        artist = artist,
                        title = o.optString("title"),
                        album = album,
                        durationSec = lenMs.takeIf { it > 0 }?.let { (it / 1000.0).roundToInt() },
                        year = year,
                    ),
                )
            }
        }
        return ProviderResponse(items)
    }
}