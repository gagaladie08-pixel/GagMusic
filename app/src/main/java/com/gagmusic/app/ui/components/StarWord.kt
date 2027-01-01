package com.gagmusic.app.ui.components

private val fillers = setOf("the", "this", "that", "and", "but", "you", "your", "are", "with", "for", "what", "how",
    "whoa", "yeah", "les", "des", "une", "est", "que", "qui", "pas", "sur", "dans", "pour", "avec", "mais", "moi", "toi")

private fun bare(word: String) = word.lowercase().filter { it.isLetterOrDigit() }

/** The word to celebrate: one from the title, else one repeated in the line, else the longest meaningful one. */
internal fun star(words: List<MatchResult>, title: String): MatchResult {
    val named = Regex("\\S+").findAll(title).map { bare(it.value) }.filter { it.length >= 3 && it !in fillers }.toSet()
    val counts = words.groupingBy { bare(it.value) }.eachCount()
    val useful = words.filter { bare(it.value).length >= 3 && bare(it.value) !in fillers }
    return useful.firstOrNull { bare(it.value) in named }
        ?: useful.filter { counts.getValue(bare(it.value)) > 1 }.maxByOrNull { it.value.length }
        ?: useful.maxByOrNull { it.value.length }
        ?: words.maxBy { it.value.length }
}

