package com.gagmusic.app.filrouge

const val THREAD_LIFETIME_MS = 30L * 24 * 60 * 60 * 1000
const val MAX_RESULTS = 30

data class Theme(val label: String, val description: String)

/** Themes proposed from a song. A written theme is free and does not need to be in this list. */
val THEMES = listOf(
    Theme("Amour naissant", "tomber amoureux, les premiers sentiments, la rencontre"),
    Theme("Rupture", "une séparation, la fin d'un amour, se quitter"),
    Theme("Manque", "l'absence de quelqu'un qui manque, la nostalgie d'une personne"),
    Theme("Amour impossible", "aimer sans être aimé en retour, un amour interdit"),
    Theme("Trahison", "le mensonge, l'infidélité, être trahi"),
    Theme("Confiance en soi", "s'affirmer, être fier de soi, sa propre valeur"),
    Theme("Réussite", "l'ambition, gagner, partir de rien et réussir, l'argent"),
    Theme("Persévérance", "se relever, ne jamais abandonner, continuer malgré les épreuves"),
    Theme("Solitude", "être seul, se sentir isolé et incompris"),
    Theme("Tristesse", "la peine, les larmes, le désespoir"),
    Theme("Deuil", "la mort d'un proche, la perte, se souvenir d'un disparu"),
    Theme("Famille", "les parents, la mère, le père, les enfants, le foyer"),
    Theme("Amitié", "les amis, la loyauté, être là l'un pour l'autre"),
    Theme("Fête", "danser, s'amuser toute la nuit, la soirée"),
    Theme("Désir", "l'attirance physique, la séduction"),
    Theme("Liberté", "s'échapper, partir, vivre sans contraintes"),
    Theme("Révolte", "la colère, l'injustice, la critique de la société"),
    Theme("Foi", "Dieu, la prière, la spiritualité, la gratitude"),
    Theme("Espoir", "des jours meilleurs, rêver, croire en l'avenir"),
    Theme("Passé", "les souvenirs d'enfance, le temps qui passe"),
    Theme("Racines", "le pays natal, ses origines, son quartier"),
    Theme("Angoisse", "la peur, l'anxiété, le doute, les démons intérieurs"),
    Theme("Vengeance", "prendre sa revanche, faire payer ceux qui ont fait du mal"),
    Theme("Bonheur", "la joie, la paix, profiter de la vie"),
)

/** Cuts lyrics into verses: blank lines when there are any, otherwise groups of four lines. */
fun passagesOf(lyrics: String): List<String> {
    val text = lyrics.replace("\r", "")
        .replace(Regex("\\[[^\\]\\n]*]"), "")
        .replace(Regex("<\\d+:\\d+(\\.\\d+)?>"), "")
    return text.split(Regex("\\n[ \\t]*\\n"))
        .flatMap { block -> block.lines().map { it.trim() }.filter { it.isNotEmpty() }.chunked(if (block.lines().size > 8) 4 else 8) }
        .map { it.joinToString("\n") }
        .filter { it.length >= 12 }
        .distinct()
        .take(20)
}

/** At most two lines of the matching verse, shown as the explanation. */
fun excerptOf(passage: String): String = passage.lines().take(2).joinToString(" / ").let { if (it.length > 140) it.take(139) + "…" else it }

data class ThreadTrack(val trackId: String, val excerpt: String, val score: Float)

data class FilThread(
    val id: String,
    val name: String,
    val theme: String,
    val model: EmbedModel,
    val tracks: List<ThreadTrack>,
    val createdAt: Long,
    val listenedAt: Long,
    val kept: Boolean,
) {
    fun expired(now: Long): Boolean = !kept && now - listenedAt > THREAD_LIFETIME_MS
}

fun dot(a: FloatArray, b: FloatArray): Float {
    var sum = 0f
    for (i in 0 until minOf(a.size, b.size)) sum += a[i] * b[i]
    return sum
}

/** Keeps the songs close to the best one. [seed], the song the thread starts from, always comes first. */
fun selectResults(scored: List<ThreadTrack>, margin: Float, seed: String? = null): List<ThreadTrack> {
    val sorted = scored.sortedByDescending { it.score }
    val floor = (sorted.firstOrNull()?.score ?: return emptyList()) - margin
    val near = sorted.filter { it.score >= floor }.take(MAX_RESULTS)
    val start = sorted.firstOrNull { it.trackId == seed } ?: return near
    return listOf(start) + near.filter { it.trackId != seed }.take(MAX_RESULTS - 1)
}

/** One theme when it clearly dominates, otherwise the three best. */
fun chooseThemes(scores: List<Pair<Theme, Float>>, clearLead: Float): List<Theme> {
    val sorted = scores.sortedByDescending { it.second }
    if (sorted.size > 1 && sorted[0].second - sorted[1].second >= clearLead) return listOf(sorted[0].first)
    return sorted.take(3).map { it.first }
}
