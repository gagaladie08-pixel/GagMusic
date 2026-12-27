package com.novastats.app.domain

/** Une ligne du classement, indépendante de la base de données. */
data class CountdownEntry(
    val position: Int,
    val title: String,
    val artist: String,
    val movement: Int? = null,   // > 0 : en hausse
    val isNew: Boolean = false,
    val isReentry: Boolean = false,
    val weeksInChart: Int = 1,
    val isNewPeak: Boolean = false,
)

/** Un morceau de script. position = null pour l'intro. */
data class VoiceLine(val position: Int?, val text: String)

object VoiceOverScript {
    private const val INTRO = "Hello ! C’est l’heure du Nova Hot 100. Voici les dix titres de la semaine."

    fun build(entries: List<CountdownEntry>): List<VoiceLine> {
        val top = entries.filter { it.position in 1..10 }.sortedByDescending { it.position }
        if (top.isEmpty()) return emptyList()
        val intro = if (top.size == 10) INTRO else "Hello ! C’est l’heure du Nova Hot 100."
        return listOf(VoiceLine(null, intro)) + top.map { VoiceLine(it.position, line(it)) }
    }

    private fun line(e: CountdownEntry): String {
        val t = clean(e.title)
        val a = clean(e.artist)
        val m = e.movement ?: 0
        return when {
            e.position == 1 -> "Et cette semaine, le numéro 1, c’est… $t, ${de(a)} !"
            e.position == 2 -> "Juste derrière la première place : $a, avec $t."
            e.position == 3 -> "On arrive au podium, avec $t, ${de(a)}."
            e.isNew && e.position == 10 -> "On commence avec une nouveauté : $t, ${de(a)}."
            e.isNew -> "Une nouveauté : $t, ${de(a)}."
            e.isReentry -> "Et le revoilà ! $t, ${de(a)}."
            e.isNewPeak -> "Meilleure place à ce jour pour $a, avec $t."
            m > 0 -> "$a monte ${places(m)} avec $t."
            m < 0 -> "Petite baisse pour $t, ${de(a)}."
            e.weeksInChart >= 5 -> "${e.weeksInChart} semaines déjà pour $t, ${de(a)}."
            e.movement == 0 -> "$t ne bouge pas, $a reste ${rank(e.position)}."
            else -> "Numéro ${e.position} : $t, ${de(a)}."
        }
    }

    private fun de(name: String) =
        if (name.firstOrNull()?.lowercaseChar()?.let { it in "aàâeéèêiîoôuù" } == true) "d’$name" else "de $name"

    private fun places(n: Int) = if (n == 1) "d’une place" else "de $n places"

    private fun rank(p: Int) = listOf("quatrième", "cinquième", "sixième", "septième",
        "huitième", "neuvième", "dixième")[p - 4]

    private val noise = Regex("""\s*[(\[][^)\]]*(official|officiel|video|vidéo|audio|lyrics|clip)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val feat = Regex("""\b(feat\.?|ft\.)(?=\s)""", RegexOption.IGNORE_CASE)

    private fun clean(s: String) = s.replace(noise, "").replace(feat, "avec").trim()
}
