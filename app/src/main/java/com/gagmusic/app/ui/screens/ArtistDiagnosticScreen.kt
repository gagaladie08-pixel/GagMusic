package com.gagmusic.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.gagmusic.app.data.*
import com.gagmusic.app.ui.components.PageTitle
import com.gagmusic.app.ui.components.SectionHeader
import com.gagmusic.app.ui.rememberKeptListState
import com.gagmusic.app.ui.theme.LocalUniverse

/** One name and what is wrong with it, as the diagnostic list shows it. */
data class DiagnosticRow(val raw: String, val cleaned: String, val defects: List<NameDefect>, val tracks: Int, val initials: String)

/**
 * Makes invisible characters visible.
 *
 * The duplicate cards could not be explained from a screenshot: both cards said "Beyoncé" and
 * only their initials ("B" and nothing) betrayed that the strings differed. Guessing a
 * character class and shipping a fix was the wrong move once already. This screen prints each
 * suspect code point as `U+XXXX`, and offers a plain-text summary to copy, so the cause can be
 * read instead of inferred.
 *
 * Nothing here touches the library: it is a reading tool, not a repair tool.
 */
fun diagnosticRows(groups: List<ArtistGroup>, knownNames: Set<String> = emptySet()): List<DiagnosticRow> =
    groups.flatMap { group ->
        // One row per raw spelling, not per card: the card is now unique and cleaned, so the
        // evidence lives in the strings the files actually contained.
        group.spellings.ifEmpty { listOf(group.name) }.distinct().mapNotNull { spelling ->
            val report = reportName(spelling, knownNames)
            if (!report.fragile) null
            else DiagnosticRow(
                raw = spelling,
                cleaned = report.cleaned,
                defects = report.defects,
                tracks = group.tracks.size,
                initials = spelling.split(' ').take(2).mapNotNull { it.firstOrNull() }.joinToString("").uppercase(),
            )
        }
    }.sortedWith(compareByDescending<DiagnosticRow> { it.tracks }.thenBy { it.cleaned.lowercase() })

/** `Beyonce<U+FEFF>` — every invisible code point spelled out where it sits in the string. */
fun revealInvisible(value: String): String = value.map { char ->
    if (char.isInvisible()) "<U+%04X>".format(char.code) else char.toString()
}.joinToString("")

/** The text the user can copy and send back: one line per suspect name. */
fun diagnosticReport(rows: List<DiagnosticRow>): String = buildString {
    appendLine("GagMusic — diagnostic des noms d'artistes")
    appendLine("${rows.size} nom(s) fragile(s) sur la bibliothèque")
    appendLine()
    rows.forEach { row ->
        appendLine("${row.initials.ifBlank { "?" }} · ${row.tracks} titre(s)")
        appendLine("  affiché  : ${row.raw}")
        appendLine("  révélé   : ${revealInvisible(row.raw)}")
        appendLine("  nettoyé  : ${row.cleaned}")
        appendLine("  défauts  : ${row.defects.joinToString(", ") { it.label }}")
        appendLine()
    }
}

@Composable
fun ArtistDiagnosticScreen(groups: List<ArtistGroup>, onBack: () -> Unit) {
    val known = remember(groups) { groups.map { it.name.artistNameKey() }.toSet() }
    val rows = remember(groups, known) { diagnosticRows(groups, known) }
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    val t = LocalUniverse.current
    LazyColumn(Modifier.fillMaxSize(), state = rememberKeptListState("artist_diagnostic"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { PageTitle("Diagnostic des artistes", "${rows.size} nom(s) à vérifier · ${groups.size} fiche(s)") { IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "Retour") } } }
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text(
                    "Liste des noms dont l'écriture peut créer une fiche en double. Les caractères invisibles " +
                        "sont affichés entre chevrons, par exemple <U+FEFF> pour un BOM.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(diagnosticReport(rows)))
                        copied = true
                    },
                    enabled = rows.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().testTag("diagnostic_copy"),
                ) { Text(if (copied) "Rapport copié" else "Copier le rapport") }
            }
        }
        if (rows.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Aucun nom fragile", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Tous les noms de la bibliothèque sont déjà propres : les fiches en double, s'il en reste, " +
                        "ne viennent pas de caractères invisibles ni d'espaces. Il faudra fusionner à la main.",
                    style = MaterialTheme.typography.bodySmall, color = t.text.copy(alpha = .75f),
                )
            }
        }
        item { SectionHeader("Noms fragiles", "du plus grand nombre de titres au plus petit") }
        items(rows, key = { it.raw }) { row -> DiagnosticCard(row) }
    }
}

@Composable
private fun DiagnosticCard(row: DiagnosticRow) {
    val t = LocalUniverse.current
    Card(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).testTag("diagnostic_row")) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(row.initials.ifBlank { "?" }, style = MaterialTheme.typography.titleMedium, color = t.accent)
                Spacer(Modifier.width(10.dp))
                Text(plural(row.tracks, "titre"), style = MaterialTheme.typography.bodySmall, color = t.text.copy(alpha = .7f))
            }
            Spacer(Modifier.height(8.dp))
            Text("Affiché", style = MaterialTheme.typography.labelSmall, color = t.text.copy(alpha = .6f))
            Text(row.raw, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            Text("Révélé", style = MaterialTheme.typography.labelSmall, color = t.text.copy(alpha = .6f))
            Text(revealInvisible(row.raw), style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
            if (row.cleaned != row.raw) {
                Spacer(Modifier.height(6.dp))
                Text("Nettoyé", style = MaterialTheme.typography.labelSmall, color = t.text.copy(alpha = .6f))
                Text(row.cleaned, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
            }
            Spacer(Modifier.height(8.dp))
            Text(row.defects.joinToString(" · ") { it.label }, style = MaterialTheme.typography.bodySmall, color = t.primary)
        }
    }
}
