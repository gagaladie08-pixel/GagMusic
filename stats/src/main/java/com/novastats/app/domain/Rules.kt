package com.novastats.app.domain

/*
 * Règles métier de NovaStats — Kotlin pur, sans dépendance Android, testable en JVM.
 * Source : cahier des charges (DEBUT) — Certifications, Panthéon, Détection.
 */

/* =========================== CERTIFICATIONS =========================== */

enum class CertLevel(val emoji: String, val label: String, val dbName: String) {
    SILVER("🥉", "Argent", "SILVER"),
    GOLD("🥈", "Or", "GOLD"),
    PLATINUM("🥇", "Platine", "PLATINUM"),
    DIAMOND("💎", "Diamant", "DIAMOND")
}

/** Une certification = niveau + multiplicateur (Platine jusqu'à 3x, puis Diamant à l'infini). */
data class Certification(val level: CertLevel, val multiplier: Int = 1) : Comparable<Certification> {
    val rank: Int get() = level.ordinal * 1000 + multiplier
    override fun compareTo(other: Certification) = rank.compareTo(other.rank)
    fun label(): String = if (multiplier > 1) "${multiplier}x ${level.emoji} ${level.label}" else "${level.emoji} ${level.label}"
}

object CertificationRules {
    /** Seuils Chansons : Argent 25 / Or 50 / Platine 100 (2x à 200, 3x à 300) / Diamant 350 (+350 par multiplicateur) */
    val TRACK = Thresholds(silver = 25, gold = 50, platinum = 100, diamond = 350)

    /** Seuils Albums : Argent 50 / Or 100 / Platine 200 (2x à 400, 3x à 600) / Diamant 700 (+700 par multiplicateur) */
    val ALBUM = Thresholds(silver = 50, gold = 100, platinum = 200, diamond = 700)

    data class Thresholds(val silver: Int, val gold: Int, val platinum: Int, val diamond: Int) {

        /** Écoutes nécessaires pour une certification donnée. */
        fun required(cert: Certification): Int = when (cert.level) {
            CertLevel.SILVER -> silver
            CertLevel.GOLD -> gold
            CertLevel.PLATINUM -> platinum * cert.multiplier
            CertLevel.DIAMOND -> diamond * cert.multiplier
        }

        /** Certification actuelle pour un nombre d'écoutes, ou null si en dessous d'Argent. */
        fun current(playCount: Int): Certification? = when {
            playCount >= diamond -> Certification(CertLevel.DIAMOND, playCount / diamond)
            playCount >= platinum -> Certification(CertLevel.PLATINUM, minOf(playCount / platinum, 3))
            playCount >= gold -> Certification(CertLevel.GOLD)
            playCount >= silver -> Certification(CertLevel.SILVER)
            else -> null
        }

        /** Prochain palier à atteindre (Radar) — le Diamant continue à l'infini. */
        fun next(playCount: Int): Certification = when (val c = current(playCount)) {
            null -> Certification(CertLevel.SILVER)
            else -> when (c.level) {
                CertLevel.SILVER -> Certification(CertLevel.GOLD)
                CertLevel.GOLD -> Certification(CertLevel.PLATINUM)
                CertLevel.PLATINUM -> if (c.multiplier < 3) Certification(CertLevel.PLATINUM, c.multiplier + 1) else Certification(CertLevel.DIAMOND)
                CertLevel.DIAMOND -> Certification(CertLevel.DIAMOND, c.multiplier + 1)
            }
        }

        fun remainingToNext(playCount: Int): Int = required(next(playCount)) - playCount

        /** Tous les paliers atteints, dans l'ordre (sert aux dates rétroactives). */
        fun allReached(playCount: Int): List<Certification> {
            val out = mutableListOf<Certification>()
            if (playCount >= silver) out += Certification(CertLevel.SILVER)
            if (playCount >= gold) out += Certification(CertLevel.GOLD)
            var mp = 1
            while (mp <= 3 && playCount >= platinum * mp) { out += Certification(CertLevel.PLATINUM, mp); mp++ }
            var m = 1
            while (playCount >= diamond * m) { out += Certification(CertLevel.DIAMOND, m); m++ }
            return out
        }
    }
}

/* =========================== PANTHÉON =========================== */

enum class PantheonStatus(val emoji: String, val label: String, val dbName: String, val playsThreshold: Int, val colorHex: String) {
    STAR("⭐", "Star", "STAR", 425, "#4A90E2"),
    SUPERSTAR("🌟", "Superstar", "SUPERSTAR", 650, "#9B59B6"),
    MEGASTAR("👑", "Megastar", "MEGASTAR", 1250, "#FFD700"),
    LEGENDE("🏛️", "Légende", "LEGENDE", 3650, "#C0392B"),
    MYTHIQUE("✨", "Mythique", "MYTHIQUE", 7000, "#HOLOGRAPHIC");

    companion object {
        fun fromDb(name: String?): PantheonStatus? = entries.firstOrNull { it.dbName == name }
    }
}

/** Résumé des certifications d'un artiste, nécessaire à l'Option A. */
data class ArtistCertSummary(
    val trackCerts: List<Certification>,
    val albumCerts: List<Certification>
) {
    fun tracksAtLeast(level: CertLevel) = trackCerts.count { it.level >= level }
    fun albumsAtLeast(level: CertLevel) = albumCerts.count { it.level >= level }
    fun tracksExactly(level: CertLevel) = trackCerts.count { it.level == level }
    fun albumsExactly(level: CertLevel) = albumCerts.count { it.level == level }
}

data class PantheonEvaluation(val status: PantheonStatus?, val viaPlays: Boolean)

object PantheonRules {

    /**
     * Statut le plus élevé atteint.
     * Option A : certifications (5 chansons ≥ niveau + 2 albums ≥ niveau) — OU — Option B : écoutes totales.
     * Mythique : Légende + 2 titres ET 2 albums à CHAQUE niveau — OU — 7000 écoutes.
     */
    fun evaluate(totalPlays: Int, certs: ArtistCertSummary): PantheonEvaluation {
        val optionA = highestViaCertifications(certs)
        val optionB = highestViaPlays(totalPlays)
        return when {
            optionA == null && optionB == null -> PantheonEvaluation(null, false)
            optionA == null -> PantheonEvaluation(optionB, true)
            optionB == null -> PantheonEvaluation(optionA, false)
            optionB.ordinal > optionA.ordinal -> PantheonEvaluation(optionB, true)
            else -> PantheonEvaluation(optionA, false)
        }
    }

    fun highestViaPlays(totalPlays: Int): PantheonStatus? =
        PantheonStatus.entries.lastOrNull { totalPlays >= it.playsThreshold }

    fun highestViaCertifications(c: ArtistCertSummary): PantheonStatus? {
        fun meets(level: CertLevel) = c.tracksAtLeast(level) >= 5 && c.albumsAtLeast(level) >= 2
        val legende = meets(CertLevel.DIAMOND)
        val mythique = legende && CertLevel.entries.all { c.tracksExactly(it) >= 2 && c.albumsExactly(it) >= 2 }
        return when {
            mythique -> PantheonStatus.MYTHIQUE
            legende -> PantheonStatus.LEGENDE
            meets(CertLevel.PLATINUM) -> PantheonStatus.MEGASTAR
            meets(CertLevel.GOLD) -> PantheonStatus.SUPERSTAR
            meets(CertLevel.SILVER) -> PantheonStatus.STAR
            else -> null
        }
    }

    /** Statut suivant (pour la barre de progression), null si Mythique. */
    fun next(current: PantheonStatus?): PantheonStatus? = when (current) {
        null -> PantheonStatus.STAR
        PantheonStatus.MYTHIQUE -> null
        else -> PantheonStatus.entries[current.ordinal + 1]
    }
}

/** Voie réellement la plus rapide pour chaque étape du Panthéon — utilisée exclusivement par Fastest Panthéon. */
enum class PantheonRoute(val dbName: String, val label: String) {
    PLAYS("PLAYS", "Écoutes"),
    CERTIFICATIONS("CERTIFICATIONS", "Certifications"),
    BOTH("BOTH", "Écoutes + certifications"),
    LEGACY_ESTIMATE("LEGACY_ESTIMATE", "Estimation historique");

    companion object {
        fun fromDb(value: String?): PantheonRoute = entries.firstOrNull { it.dbName == value } ?: LEGACY_ESTIMATE
    }
}

/** Une certification historique attribuée à un artiste (titres crédités ou albums propriétaires). */
data class PantheonCertificationEvent(
    val entityType: String,
    val entityId: Long,
    val certification: Certification,
    val reachedAt: Long
)

data class PantheonPathDate(val dateReached: Long, val route: PantheonRoute)

/**
 * Reconstitue la première date où le portefeuille de certifications a réellement débloqué chaque statut.
 * Les événements au même instant sont appliqués ensemble : un lot importé ne crée pas de faux ordre interne.
 */
object PantheonProgression {
    fun certificationDates(events: Iterable<PantheonCertificationEvent>): Map<PantheonStatus, Long> {
        val ordered = events.asSequence()
            .filter { it.entityType == "TRACK" || it.entityType == "ALBUM" }
            .filter { it.reachedAt > 0L }
            .sortedWith(compareBy<PantheonCertificationEvent> { it.reachedAt }
                .thenBy { it.entityType }
                .thenBy { it.entityId }
                .thenBy { it.certification.rank })
            .toList()
        if (ordered.isEmpty()) return emptyMap()

        val current = HashMap<Pair<String, Long>, Certification>()
        val trackCounts = IntArray(CertLevel.entries.size)
        val albumCounts = IntArray(CertLevel.entries.size)
        val reached = LinkedHashMap<PantheonStatus, Long>()
        var i = 0
        while (i < ordered.size) {
            val instant = ordered[i].reachedAt
            while (i < ordered.size && ordered[i].reachedAt == instant) {
                val event = ordered[i++]
                val key = event.entityType to event.entityId
                val previous = current[key]
                if (previous == null || event.certification > previous) {
                    val counts = if (event.entityType == "TRACK") trackCounts else albumCounts
                    previous?.let { counts[it.level.ordinal]-- }
                    current[key] = event.certification
                    counts[event.certification.level.ordinal]++
                }
            }
            val status = highestCertificationStatus(trackCounts, albumCounts) ?: continue
            PantheonStatus.entries.take(status.ordinal + 1).forEach { reached.putIfAbsent(it, instant) }
        }
        return reached
    }

    /** Compare les dates d'obtention des deux voies; en cas d'égalité, les deux ont débloqué le statut ensemble. */
    fun earliest(playsAt: Long?, certificationsAt: Long?): PantheonPathDate? = when {
        playsAt == null && certificationsAt == null -> null
        playsAt != null && certificationsAt != null && playsAt == certificationsAt -> PantheonPathDate(playsAt, PantheonRoute.BOTH)
        certificationsAt == null || (playsAt != null && playsAt < certificationsAt) -> PantheonPathDate(playsAt!!, PantheonRoute.PLAYS)
        else -> PantheonPathDate(certificationsAt!!, PantheonRoute.CERTIFICATIONS)
    }

    private fun highestCertificationStatus(tracks: IntArray, albums: IntArray): PantheonStatus? {
        fun atLeast(counts: IntArray, level: CertLevel): Int =
            (level.ordinal until counts.size).sumOf { counts[it] }
        val legend = atLeast(tracks, CertLevel.DIAMOND) >= 5 && atLeast(albums, CertLevel.DIAMOND) >= 2
        val mythique = legend && CertLevel.entries.all { tracks[it.ordinal] >= 2 && albums[it.ordinal] >= 2 }
        return when {
            mythique -> PantheonStatus.MYTHIQUE
            legend -> PantheonStatus.LEGENDE
            atLeast(tracks, CertLevel.PLATINUM) >= 5 && atLeast(albums, CertLevel.PLATINUM) >= 2 -> PantheonStatus.MEGASTAR
            atLeast(tracks, CertLevel.GOLD) >= 5 && atLeast(albums, CertLevel.GOLD) >= 2 -> PantheonStatus.SUPERSTAR
            atLeast(tracks, CertLevel.SILVER) >= 5 && atLeast(albums, CertLevel.SILVER) >= 2 -> PantheonStatus.STAR
            else -> null
        }
    }
}

/* =========================== DÉTECTION — Normalisation =========================== */

object TitleNormalizer {

    /** Mots-clés de versions fusionnées automatiquement et invisiblement avec le titre original. */
    val VERSION_KEYWORDS = listOf(
        "remix", "solo version", "member version", "membre version", "acoustic", "live", "instrumental", "extended", "extended mix", "edit", "radio edit",
        "remaster", "remastered", "dj mix", "dj remix", "club mix", "club edit", "edm remix", "deluxe",
        "bonus track", "slowed", "sped up", "reverb", "slowed + reverb", "slowed & reverb", "bass boosted", "lofi", "lo-fi",
        "official video", "official audio", "official music video", "lyrics", "lyric video", "visualizer",
        "audio", "video", "mv", "m/v", "hd", "4k"
    )

    /**
     * 🧹 Suffixes d'interface des lecteurs collés au nom d'artiste (« Burna Boy • Recommandé Pour Vous »).
     * Liste blanche : on ne coupe qu'après un « • » suivi d'un motif connu — jamais un vrai nom.
     */
    val UI_ARTIST_SUFFIXES = listOf(
        "recommandé pour vous", "recommandes pour vous", "suggestions", "à suivre", "a suivre",
        "vos titres les plus écoutés", "vos titres les plus ecoutes", "en vogue", "tendances",
        "recommended for you", "mixed for you", "your top songs", "related artists"
    )

    /** Retire un suffixe d'interface du nom d'artiste (« Burna Boy • Recommandé Pour Vous » → « Burna Boy »). */
    fun cleanArtistName(raw: String): String {
        val name = raw.trim()
        val idx = name.lastIndexOf('•')
        if (idx <= 0) return name
        val suffix = name.substring(idx + 1).trim().lowercase()
        return if (UI_ARTIST_SUFFIXES.any { suffix == it || suffix.startsWith(it) }) name.substring(0, idx).trim().ifBlank { name } else name
    }

    private val episodeRegex = Regex("\\bs\\d{1,2}\\s?e\\d{1,2}\\b")
    private val fileExtRegex = Regex("\\.(mp3|m4a|flac|ogg|webm|mkv)\\b")

    /**
     * 🗂️ Empreinte d'un nom de fichier/émission brut (vidéo Mnet, épisode S01 E01, .mp3…) — pas un vrai titre.
     * Score conservateur : il faut au moins deux indices (ou un indice fort) pour envoyer en quarantaine.
     */
    fun isFileDump(title: String): Boolean {
        val t = title.lowercase()
        var score = 0
        if ("♬" in title || "mnet" in t || episodeRegex.containsMatchIn(t)) score += 2
        if (t.count { it == '_' } >= 2) score++
        if ("@" in t) score++
        if (fileExtRegex.containsMatchIn(t)) score += 2
        if ("http" in t || "www." in t) score += 2
        if ("회_" in title || "방송" in title) score++
        return score >= 2
    }

    /** Éditions d'album fusionnées avec l'album principal (Deluxe, Expanded, Japan/UK Edition, Platinum, International…). */
    val ALBUM_EDITION_KEYWORDS = listOf(
        "deluxe", "expanded", "edition", "édition", "version", "remaster", "remastered", "anniversary", "bonus",
        "international", "japan", "japanese", "korean", "uk", "us", "eu", "platinum", "special", "complete", "explicit",
        "clean", "standard", "tour", "repackage", "reissue", "extended", "super deluxe", "digital", "limited", "collector"
    )

    /**
     * Détection d'un marqueur d'édition **par mot entier**.
     *
     * L'ancien `keyword.contains(it)` déclenchait des faux positifs sur les mots-clés courts :
     * « Immortal (Music from the Cirque du Soleil Show) » était raccourci à cause du « us » de « music »,
     * « (Beautiful Tour Version) » à cause de « tour ». Ici « us », « eu », « uk », « tour » ne valent
     * que s'ils forment un mot à part entière.
     */
    private val editionMarkerRegex: Regex by lazy {
        val alternatives = ALBUM_EDITION_KEYWORDS.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        Regex("""(?<![\p{L}\p{N}])($alternatives)(?![\p{L}\p{N}])""")
    }

    fun hasEditionMarker(text: String): Boolean = editionMarkerRegex.containsMatchIn(text.lowercase())

    /**
     * Normalise un titre d'album : "Born Pink (Japan Edition)" / "Born Pink - Deluxe" → "Born Pink".
     * Les suffixes qui NE sont PAS des marqueurs d'édition ("Vol. 2", "Part 1") sont conservés.
     */
    fun normalizeAlbumTitle(raw: String): String {
        var title = raw.trim()
        title = bracketRegex.replace(title) { m ->
            if (hasEditionMarker(m.groupValues[1])) "" else m.value
        }
        dashSuffixRegex.find(title)?.let { m ->
            if (hasEditionMarker(m.groupValues[1])) title = title.removeSuffix(m.value)
        }
        // Suffixe sans séparateur : "Born Pink Deluxe Edition", "Thriller 25th Anniversary"
        val words = title.split(' ').toMutableList()
        while (words.size > 1) {
            val last = words.last().lowercase().trim(',', '.')
            if (last in ALBUM_EDITION_KEYWORDS || Regex("""\d+(th|st|nd|rd)""").matches(last)) words.removeAt(words.lastIndex) else break
        }
        title = spaceRegex.replace(words.joinToString(" "), " ").trim()
        return title.ifBlank { raw.trim() }
    }

    /* ---------- Noms d'album factices envoyés par certains lecteurs ---------- */

    /**
     * Valeurs d'album qui ne désignent **aucun** album réel : lecteurs sans métadonnées (YouTube, navigateurs,
     * webradios) qui envoient « Unknown », « Unknown Album », « Cover »… Ces valeurs ne doivent jamais créer
     * d'album en base (sinon un faux album apparaît dans les charts et le vrai n'est jamais cherché).
     * Liste brute en minuscules, telle qu'elle peut être stockée en base (utilisée aussi par les requêtes SQL).
     */
    val PLACEHOLDER_ALBUM_TITLES: List<String> = listOf(
        "unknown", "unknown album", "album unknown", "unknown album name",
        "inconnu", "album inconnu", "inconnue",
        "<unknown>", "n/a", "na", "none", "null", "-", "—", "?",
        "cover", "covers", "cover songs", "no album", "sans album", "aucun album",
        "unknown genre"
    )

    // `by lazy` obligatoire : normalizeKey() utilise spaceRegex, déclaré plus bas dans l'objet.
    // Une initialisation immédiate lèverait une NullPointerException dans l'initialiseur de TitleNormalizer
    // (et ferait échouer toutes les classes de tests avec ExceptionInInitializerError).
    private val placeholderAlbumKeys: Set<String> by lazy {
        PLACEHOLDER_ALBUM_TITLES.map { normalizeKey(it) }.toSet()
    }

    /** `true` si le nom d'album est vide ou factice (« Unknown », « Cover », « null »…). */
    fun isPlaceholderAlbum(album: String?): Boolean {
        if (album.isNullOrBlank()) return true
        val key = normalizeKey(album)
        return key.isBlank() || key in placeholderAlbumKeys
    }

    /** Nom d'album utilisable, ou `null` si vide / factice. */
    fun realAlbumOrNull(album: String?): String? =
        album?.trim()?.takeIf { it.isNotEmpty() && !isPlaceholderAlbum(it) }

    // Les mots de version officiels sont déjà retirés par les suffixes (« Official Video/Audio »).
    // Ne jamais supprimer « official » en plein milieu d'un vrai titre (ex. « Officially Missing You »).
    private val junkWords = listOf("™", "®")

    private val bracketRegex = Regex("""\s*[\(\[\{]([^\)\]\}]*)[\)\]\}]""")
    private val dashSuffixRegex = Regex("""\s+[-–—]\s+(.+)$""")
    /**
     * Featuring : "(feat. X)", "[ft. X]", "(with X)" entre parenthèses/crochets, ou "feat./ft./featuring X" nu
     * jusqu'à la fin du titre / prochaine parenthèse. "with" nu n'est pas traité ("Stay With Me" reste un titre).
     */
    private val featRegex = Regex("""(?i)(?:\s*[\(\[]\s*(?:feat\.?|ft\.?|featuring|with)\s+([^\)\]]+)[\)\]]|\s+(?:feat\.?|ft\.?|featuring)\s+(.+?)(?=\s*[\(\[]|\s+[-–—]\s|$))""")
    private val spaceRegex = Regex("""\s+""")
    /** Suffixes de version nus (« Titre remix », « Titre solo version »), sans retirer les mots au milieu du titre. */
    private val versionSuffixRegex = Regex(
        """\s+(?:${VERSION_KEYWORDS.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }})$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Nettoie un titre brut : retire les suffixes de version connus, les "feat.", les mots indésirables.
     * Conserve les emojis. Ne touche pas au sens si rien n'est reconnu.
     * Retourne le titre nettoyé + la liste des artistes "featured" extraits.
     */
    fun normalizeTitle(raw: String): NormalizedTitle {
        var title = raw.trim()
        val featured = mutableListOf<String>()
        var isVersion = false

        // Toutes les occurrences : "(feat. A) [ft. B]", "with C"…
        featRegex.findAll(title).toList().forEach { m ->
            featured += splitArtists(m.groupValues[1].ifEmpty { m.groupValues[2] })
        }
        title = featRegex.replace(title, "")

        // Parenthèses / crochets contenant un mot-clé de version → supprimés
        title = bracketRegex.replace(title) { m ->
            val inner = m.groupValues[1].lowercase()
            if (VERSION_KEYWORDS.any { inner.contains(it) }) { isVersion = true; "" } else m.value
        }
        // Suffixe " - Remastered 2011", " - Live" …
        dashSuffixRegex.find(title)?.let { m ->
            val suffix = m.groupValues[1].lowercase()
            if (VERSION_KEYWORDS.any { suffix.contains(it) }) { isVersion = true; title = title.removeSuffix(m.value) }
        }
        versionSuffixRegex.find(title)?.let { m ->
            val shortened = title.removeRange(m.range).trimEnd()
            if (shortened.isNotBlank()) { isVersion = true; title = shortened }
        }
        junkWords.forEach { title = title.replace(it, "") }
        title = spaceRegex.replace(title, " ").trim()
        return NormalizedTitle(title = title.ifBlank { raw.trim() }, featuredArtists = featured.distinctBy { normalizeKey(it) }, isVersion = isVersion)
    }

    /**
     * 🧬 Titre nu d'une variante « méta » : « Song (From F1 The Movie) » / « Song (Taylor's Version) » /
     * « Song (Album Version) » / « Song (Kiss Me) » → « Song ». Les parenthèses contenant « cover » ne sont
     * jamais retirées (une cover est une œuvre à part). Les tags tronqués (parenthèse ouverte non fermée,
     * « Song (Extended ») sont traités pareil si le début du groupe porte un mot de version ou feat/with.
     * Retourne null si rien à retirer.
     */
    fun metaBareTitle(title: String): String? {
        var stripped = false
        val closed = bracketRegex.replace(title) { m ->
            if (m.groupValues[1].lowercase().contains("cover")) m.value else { stripped = true; "" }
        }
        // 🩹 Tag tronqué : parenthèse ouverte jamais fermée (« Video Phone (Extended ») → traitée comme un
        // groupe de version si elle commence par un mot de version (« extended », « remix »…) ou feat/with.
        val open = closed.lastIndexOf('(')
        val out = if (open >= 0 && ')' !in closed.substring(open)) {
            val inner = closed.substring(open + 1).lowercase().trim()
            val isFeat = inner.startsWith("feat") || inner.startsWith("ft ") || inner.startsWith("with ")
            if (!inner.contains("cover") && (isFeat || VERSION_KEYWORDS.any { inner.contains(it) })) {
                stripped = true
                closed.substring(0, open)
            } else closed
        } else closed
        val clean = spaceRegex.replace(out, " ").trim()
        return if (stripped && clean.isNotBlank() && clean != title) clean else null
    }

    /** Sépare "A, B & C feat. D" en liste d'artistes. */
    /** Compilations ("Various Artists", "NOW That's What I Call Music"…) : jamais de crédit album. */
    private val compilationRegex = Regex("""(?i)(now that'?s what i call|nrj music awards|nrj hits|hits? 20\d\d|top hits|compilation|\bvol(ume)?\.? \d+\b.*(hits|party|dance))""")

    /** Vraies compilations (jamais de crédit album). « Various Artists » seul ne suffit plus : c'est un album partagé. */
    fun isCompilation(albumTitle: String?, albumArtist: String?): Boolean {
        if (albumArtist != null && compilationRegex.containsMatchIn(albumArtist)) return true
        return albumTitle != null && compilationRegex.containsMatchIn(albumTitle)
    }

    /** Étiquette d'affichage d'un album partagé — PAS un artiste. */
    const val SHARED_ALBUM_LABEL = "Artistes variés"
    private val sharedAlbumRegex = Regex("""(soundtrack|motion picture|music from|the album|world cup|bande originale)""")
    private val variousArtistsRegex = Regex("""(?i)^(various artists|artistes divers|multi-interpr[eè]tes?|va)$""")

    /**
     * Album multi-artistes (BO, album d'événement) : un seul album partagé, sans artiste propriétaire, auquel tous les
     * titres se rattachent quel que soit leur artiste principal. Déclencheurs : mots-clés du titre (insensible à la casse
     * et aux accents) ou artiste d'album « Various Artists ». Le choix manuel de l'éditeur (correction ALBUM_SHARED) prime.
     */
    fun isSharedAlbum(albumTitle: String?, albumArtist: String? = null): Boolean {
        if (albumArtist != null && variousArtistsRegex.containsMatchIn(albumArtist.trim())) return true
        if (albumTitle == null) return false
        val key = normalizeKey(albumTitle)
        // « THE ALBUM » tout court (BLACKPINK) est un album normal : le mot-clé ne vaut qu'accolé à un nom (« F1 The Album »)
        if (key == "the album") return false
        return sharedAlbumRegex.containsMatchIn(key)
    }

    /** Décision finale : correction manuelle (« 1 » / « 0 ») sinon détection automatique. */
    fun sharedAlbumDecision(override: String?, albumTitle: String?, albumArtist: String?): Boolean = when (override) {
        "1" -> true
        "0" -> false
        else -> isSharedAlbum(albumTitle, albumArtist)
    }

    /**
     * 🔒 Noms d'artistes à ne jamais découper (« HUNTR/X », « AC/DC », « Tyler, The Creator »…), par clé normalisée.
     * Alimenté depuis la table `artist_exceptions` au démarrage et après chaque édition ([setNeverSplit]).
     */
    @Volatile private var neverSplit: Map<String, String> = DEFAULT_NEVER_SPLIT.associateBy { normalizeKey(it) }
    val DEFAULT_NEVER_SPLIT: List<String> get() = listOf("HUNTR/X", "AC/DC", "Tyler, The Creator", "Simon & Garfunkel", "Earth, Wind & Fire", "Florence + the Machine", "Of Monsters and Men")
    fun setNeverSplit(names: Collection<String>) { neverSplit = names.filter { it.isNotBlank() }.associateBy { normalizeKey(it) } }
    fun neverSplitNames(): Collection<String> = neverSplit.values
    fun isNeverSplit(name: String): Boolean = normalizeKey(name) in neverSplit

    private val splitRegex = Regex("""(?i)\s*(,|&|;|/|\+| x | feat\.? | ft\.? | featuring | with | and )\s*""")

    fun splitArtists(raw: String): List<String> {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return emptyList()
        // 1) Le champ entier est un nom protégé → un seul artiste, conservé tel quel
        neverSplit[normalizeKey(trimmed)]?.let { return listOf(trimmed) }
        // 2) Un nom protégé apparaît dans une liste (« HUNTR/X feat. Future ») → remplacé par un jeton avant le découpage
        var work = trimmed
        val tokens = ArrayList<String>()
        for (name in neverSplit.values) {
            val rx = Regex("(?i)(?<![\\p{L}\\p{N}])" + Regex.escape(name) + "(?![\\p{L}\\p{N}])")
            if (rx.containsMatchIn(work)) {
                work = rx.replace(work) { m -> tokens.add(m.value); "\u0001${tokens.size - 1}\u0001" }
            }
        }
        return work.split(splitRegex)
            .map { it.trim().trim('(', ')', '[', ']') }
            .filter { it.isNotBlank() }
            .map { part -> Regex("\u0001(\\d+)\u0001").replace(part) { m -> tokens[m.groupValues[1].toInt()] }.trim() }
            .filter { it.isNotBlank() }
            .map { cleanArtistName(it) }
            .filter { it.isNotBlank() }
            .distinctBy { normalizeKey(it) }
    }

    /** Clé de comparaison : minuscules, sans accents, sans ponctuation, espaces réduits. */
    fun normalizeKey(s: String): String {
        val noAccents = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "")
        return noAccents.lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(spaceRegex, " ")
            .trim()
    }

    /** Distance de Levenshtein (stratégie #4 — tolérance aux fautes). */
    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            cur.copyInto(prev)
        }
        return prev[b.length]
    }
}

/**
 * @property title           titre nettoyé (versions fusionnées, feat. extraits)
 * @property featuredArtists artistes extraits du titre ("feat.", "ft.", "with"…)
 * @property isVersion       le titre brut portait un marqueur de version (remix, edit, live…)
 */
data class NormalizedTitle(val title: String, val featuredArtists: List<String>, val isVersion: Boolean = false)

/* =========================== DÉTECTION — Validation d'écoute =========================== */

object ScrobbleRules {
    val ALLOWED_THRESHOLDS_SEC = listOf(15, 30, 60, 90)
    const val DEFAULT_THRESHOLD_SEC = 30

    /** Pause courte (< 10 min) : même écoute, timer cumulé. Pause longue (≥ 10 min) : nouvelle écoute. */
    const val LONG_PAUSE_MS = 10 * 60 * 1000L

    /** Crossfade : titre A clôturé si titre B détecté en < 10 s. */
    const val CROSSFADE_MS = 10_000L

    /** Session : gap de 15 min → nouvelle session (Nova Award "Session la plus longue"). */
    const val SESSION_GAP_MS = 15 * 60 * 1000L

    /** Titres > 10 min → notification de confirmation à la première détection (filtre podcast). */
    const val LONG_TRACK_MS = 10 * 60 * 1000L

    /** Anti-gel : si le service n'a reçu aucun tick / événement pendant plus de ce délai, le temps intermédiaire n'est PAS compté. */
    const val FREEZE_GAP_MS = 8_000L

    /**
     * ♻️ Récupération après gel : au-delà de ce trou, on ne tente plus de reconstituer le temps perdu
     * (lecteur probablement arrêté, ou téléphone éteint : la position ne serait plus fiable).
     */
    const val RECOVER_MAX_GAP_MS = 15 * 60 * 1000L

    /**
     * Part minimale de la position réelle qui doit avoir avancé pendant le trou pour croire à une lecture continue.
     * En dessous, le lecteur a très probablement sauté des titres qu'on n'a pas vus : on ne récupère rien.
     */
    const val RECOVER_MIN_RATIO = 0.7

    /** Marge au-dessus de la durée du morceau (crossfade, latence) pour le plafond du temps écouté. */
    const val DURATION_MARGIN_MS = 5_000L
    /** Marge au-dessus de l'avancée réelle de position (lecteur) pour le plafond du temps écouté. */
    const val POSITION_MARGIN_MS = 15_000L

    /**
     * 🔇 Au-delà de ce délai sans **mise à jour de position** publiée par le lecteur, sa position n'est plus une
     * source de vérité : beaucoup de lecteurs cessent de rafraîchir leur `PlaybackState` quand l'écran s'éteint.
     * Dans ce cas le plafond par position et la pause implicite sont **désactivés** (sinon le temps écouté se fige
     * et plus rien n'est enregistré en arrière-plan).
     */
    const val PLAYER_STALE_MS = 20_000L
    /** Plafond absolu d'une écoute quand le lecteur ne donne pas la durée. */
    const val MAX_LISTEN_UNKNOWN_DURATION_MS = 20 * 60 * 1000L

    /** Plafond du temps écouté : durée du morceau (+ marge) ou plafond absolu si inconnue. */
    fun capListened(listenedMs: Long, durationMs: Long?): Long =
        listenedMs.coerceAtMost(if (durationMs != null && durationMs > 0) durationMs + DURATION_MARGIN_MS else MAX_LISTEN_UNKNOWN_DURATION_MS)

    fun isValidated(listenedMs: Long, thresholdSec: Int = DEFAULT_THRESHOLD_SEC) = listenedMs >= thresholdSec * 1000L
}

/* =========================== SCORE DE CONFIANCE =========================== */

object ConfidenceScore {
    const val ACCEPT = 90      // ≥ 90 : accepté + cache 6 mois
    const val FLAG = 70        // 70-89 : accepté + flag + notif
    // < 70 : rejeté → API suivante

    data class Criteria(
        val exactTitle: Boolean = false,        // +30
        val exactArtist: Boolean = false,       // +30
        val twoApisAgree: Boolean = false,      // +20
        val durationMatches: Boolean = false,   // +10 (±5 s)
        val albumRecognized: Boolean = false,   // +10
        val titleInAlbum: Boolean = false,      // +10
        val artistOfAlbum: Boolean = false,     // +10
        val releaseDateCoherent: Boolean = false, // +5
        val genreCoherent: Boolean = false      // +5
    )

    fun compute(c: Criteria): Int = (
        (if (c.exactTitle) 30 else 0) + (if (c.exactArtist) 30 else 0) + (if (c.twoApisAgree) 20 else 0) +
            (if (c.durationMatches) 10 else 0) + (if (c.albumRecognized) 10 else 0) + (if (c.titleInAlbum) 10 else 0) +
            (if (c.artistOfAlbum) 10 else 0) + (if (c.releaseDateCoherent) 5 else 0) + (if (c.genreCoherent) 5 else 0)
        ).coerceAtMost(100)

    /** Durée de cache selon le score (stratégie #6). null = pas de cache. */
    fun cacheDurationMs(score: Int): Long? = when {
        score >= ACCEPT -> 182L * 24 * 3600 * 1000  // 6 mois
        score >= FLAG -> 30L * 24 * 3600 * 1000     // 1 mois
        else -> null
    }
}
