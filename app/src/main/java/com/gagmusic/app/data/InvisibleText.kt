package com.gagmusic.app.data

/**
 * Characters that occupy no visible space but do occupy a position in the string.
 *
 * They arrive from real tags: a BOM prepended by a Windows editor, a zero-width space pasted
 * with a name from a website, a non-breaking space in a title copied from a store page.
 * `String.trim()` only removes code points up to U+0020, so none of them is removed there,
 * and they are why two cards can show the same name while being two different strings.
 */
private val INVISIBLE = setOf(
    '\u0000',          // NUL, often used as a tag field separator
    '\u00A0',          // NO-BREAK SPACE
    '\u1680',          // OGHAM SPACE MARK
    '\u180E',          // MONGOLIAN VOWEL SEPARATOR
    '\u2000', '\u2001', '\u2002', '\u2003', '\u2004', '\u2005', '\u2006', '\u2007',
    '\u2008', '\u2009', '\u200A',   // en/em/thin/hair spaces
    '\u200B', '\u200C', '\u200D',   // zero-width space / non-joiner / joiner
    '\u202F',          // NARROW NO-BREAK SPACE
    '\u205F',          // MEDIUM MATHEMATICAL SPACE
    '\u2060',          // WORD JOINER
    '\uFEFF',          // ZERO WIDTH NO-BREAK SPACE (BOM)
)

/** True for a character a reader cannot see, including `File.separator`-like oddities. */
fun Char.isInvisible(): Boolean = this in INVISIBLE || Character.getType(this) == Character.FORMAT.toInt()

/**
 * The same name, with no invisible characters and no doubled spaces.
 *
 * Two jobs, both read-only: it makes the *displayed* name honest, and it makes the grouping
 * key stable. `"Beyonce\u0301\u00A0"` and `"Beyonce\u0301"` are the same artist and must be one
 * card; before this, they were two, with the same visible name and two different initials.
 *
 * NFD marks are deliberately kept: stripping accents here would merge `Beyoncé` and `Beyonce`,
 * which the search already handles without changing what the card says. Accent folding stays
 * in [normalized], where it belongs to matching and not to identity.
 */
fun String.withoutInvisible(): String {
    val builder = StringBuilder(length)
    // A run of spaces and invisible characters collapses to ONE space, and never to none:
    // "Aya\u200B Nakamura" (a zero-width space followed by a real one) used to become
    // "Aya  Nakamura" because each run appended its own separator. That single extra space was
    // enough to keep two cards apart, which is precisely the duplication being fixed.
    var pendingSpace = false
    for (char in this) {
        if (char.isInvisible() || char == ' ' || char == '\t' || char == '\n' || char == '\r') {
            pendingSpace = builder.isNotEmpty()
            continue
        }
        if (pendingSpace) { builder.append(' '); pendingSpace = false }
        builder.append(char)
    }
    return builder.toString()
}

/** Why a name is fragile, in the order a reader would notice it. */
enum class NameDefect(val label: String) {
    INVISIBLE("caractère invisible"),
    OUTER_SPACE("espace en trop aux extrémités"),
    DOUBLE_SPACE("espaces doublés"),
    REVERSED("format « Nom, Prénom »"),
}

data class NameReport(val raw: String, val cleaned: String, val defects: List<NameDefect>) {
    val fragile: Boolean get() = (defects - NameDefect.REVERSED).isNotEmpty()
}

/**
 * What is wrong with one stored name, so the diagnostic screen can show it instead of
 * guessing. `REVERSED` is a hint, never an automatic rewrite: "Tyler, The Creator" and
 * "Earth, Wind & Fire" are real band names, so the app proposes and the user decides.
 */
fun reportName(raw: String, knownNames: Set<String> = emptySet()): NameReport {
    val defects = mutableListOf<NameDefect>()
    if (raw.any { it.isInvisible() }) defects += NameDefect.INVISIBLE
    if (raw != raw.trim()) defects += NameDefect.OUTER_SPACE
    if (Regex("\\s{2,}").containsMatchIn(raw)) defects += NameDefect.DOUBLE_SPACE
    if (raw.count { it == ',' } == 1) {
        val (last, first) = raw.split(',').map { it.trim() }
        val swapped = "$first $last"
        // Only when the swap is not already an indexed name and the raw order is not protected:
        // otherwise "Tyler, The Creator" would be proposed as "The Creator Tyler".
        if (last.isNotBlank() && first.isNotBlank() && swapped.artistNameKey() !in knownNames &&
            raw.artistNameKey() !in ArtistCredits.protectedNames()) defects += NameDefect.REVERSED
    }
    return NameReport(raw, raw.withoutInvisible(), defects)
}
