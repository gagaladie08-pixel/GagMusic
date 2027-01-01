package com.gagmusic.app.data

/** Cuts a clip's artist credit into artists, written "A, B". */
object ClipCredits {
    /** Always a list. The slash comes apart from these: it belongs to names such as AC/DC. */
    private val lists = Regex("(?i)\\s*(?:,|;|•|×|\\bfeaturing\\b|\\bfeat\\b\\.?|\\bft\\b\\.?)\\s*")
    private val slash = Regex("\\s*[/／]\\s*")
    /** Also found inside band names: cut only when one side is a known artist. */
    private val joins = Regex("(?i)\\s+(?:&|\\+|x|vs\\.?|and|with)\\s+")

    /** [whole] and the arguments of [known] are normalised names. */
    fun split(credit: String, whole: Set<String>, known: (String) -> Boolean): String {
        fun cut(part: String): List<String> {
            if (ClipRules.normalize(part) in whole) return listOf(part)
            for (separator in listOf(lists, slash, joins)) {
                val pieces = part.split(separator).map(String::trim).filter(String::isNotEmpty)
                if (pieces.size < 2) continue
                if (separator === joins && pieces.none { known(ClipRules.normalize(it)) }) continue
                return pieces.flatMap(::cut)
            }
            return listOf(part)
        }
        return cut(credit.trim()).distinctBy { ClipRules.normalize(it).ifEmpty { it } }.joinToString(", ")
    }
}
