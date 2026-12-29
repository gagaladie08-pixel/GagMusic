package com.novastats.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.blur
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.DialogWindowProvider
import android.view.WindowManager
import android.content.ContextWrapper
import android.app.Activity
import android.content.Context
import android.content.ContentUris
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.media.*
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.foundation.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.novastats.app.data.db.NovaDatabase
import com.novastats.app.domain.*
import com.novastats.app.ui.theme.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

/** Fond animé fourni par l’application (celui de l’onglet Artiste). */
val LocalCountdownBackdrop = staticCompositionLocalOf<@Composable (String) -> Unit> { {} }

internal class Labels(val opening: String, val date: String, val last: String, val count: String, val header: String)

private fun labels(chart: Chart, period: Period, anchor: LocalDate, current: Boolean): Labels {
    val name = when (chart) { Chart.HOT_100 -> "HOT 100"; Chart.ARTIST_50 -> "ARTIST 50"; Chart.ALBUMS_75 -> "ALBUM 75" }
    val fr = Locale.FRENCH
    fun f(p: String) = anchor.format(DateTimeFormatter.ofPattern(p, fr))
    val (now, past, date) = when (period) {
        Period.MONTHLY -> Triple("CE MOIS-CI", f("MMMM yyyy"), f("MMMM yyyy"))
        Period.YEARLY -> Triple("CETTE ANNÉE", "L’ANNÉE ${anchor.year}", "${anchor.year}")
        else -> Triple("CETTE SEMAINE", "LA SEMAINE DU ${f("d MMMM")}", f("d MMMM yyyy"))
    }
    val (last, count) = when (period) {
        Period.MONTHLY -> "MOIS DERNIER" to "MOIS"
        Period.YEARLY -> "AN DERNIER" to "ANNÉES"
        else -> "SEM. DERNIÈRE" to "SEMAINES"
    }
    val article = if (chart == Chart.HOT_100) "LE " else "L’"
    return Labels("${(if (current) now else past).uppercase(fr)}\nDANS $article$name", date, last, count, "NOVA $name")
}

/** Bouton qui ouvre le Top 10 animé. */
/** Lance le Top 10 à la première visite d'un nouveau classement (une seule fois). */
@Composable
internal fun CountdownAutoLaunch(items: List<ChartItem>, chart: Chart, period: Period, anchor: LocalDate) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf<Pair<List<ChartItem>, LocalDate>?>(null) }
    LaunchedEffect(chart, period, anchor, items) {
        delay(600) // laisse la liste correspondre à la sélection
        val prefs = context.getSharedPreferences("countdown_seen", Context.MODE_PRIVATE)
        val key = "${chart.name}_${period.name}"
        if (shown == null && items.any { it.officialPosition == 1 } && prefs.getString(key, null) != anchor.toString()) {
            prefs.edit().putString(key, anchor.toString()).apply()
            shown = items to anchor
        }
    }
    shown?.let { (list, date) -> CountdownDialog(list, chart, period, date, true) { shown = null } }
}

/** Section des paramètres : revoir le dernier Top 10 de chaque classement. */
@Composable
internal fun CountdownReplaySection(vm: BillboardViewModel = androidx.lifecycle.viewmodel.compose.viewModel(key = "countdown_replay")) {
    val context = LocalContext.current
    val theme = Nova.theme
    val state by vm.state.collectAsState()
    var chart by remember { mutableStateOf(Chart.HOT_100) }
    var period by remember { mutableStateOf(Period.WEEKLY) }
    var asked by remember { mutableStateOf(false) }
    var short by remember { mutableStateOf(shortMode(context)) }
    var shown by remember { mutableStateOf<BillboardUiState?>(null) }
    LaunchedEffect(asked, state.chart, state.period, state.items) {
        if (!asked) return@LaunchedEffect
        delay(600)
        if (state.chart == chart && state.period == period && state.items.isNotEmpty()) {
            shown = state; asked = false
        } else {
            delay(3000)
            asked = false
            android.widget.Toast.makeText(context, "Aucun classement disponible", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    @Composable
    fun choice(label: String, selected: Boolean, pick: () -> Unit) = Text(label,
        color = if (!selected) theme.text else if (theme.primary.luminance() > 0.4f) Color.Black else Color.White,
        fontSize = 13.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (selected) theme.primary else theme.surface)
            .clickable(onClick = pick).padding(14.dp, 8.dp))
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Chart.HOT_100 to "Titres", Chart.ARTIST_50 to "Artistes", Chart.ALBUMS_75 to "Albums")
                .forEach { (c, label) -> choice(label, c == chart) { chart = c } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Period.WEEKLY to "Semaine", Period.MONTHLY to "Mois", Period.YEARLY to "Année")
                .forEach { (p, label) -> choice(label, p == period) { period = p } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(true to "Court (6 s)", false to "Complet (10 s)").forEach { (v, label) ->
                choice(label, v == short) { short = v; setShortMode(context, v) }
            }
        }
        Button({ vm.selectPeriod(period); vm.selectChart(chart); asked = true }, Modifier.fillMaxWidth()) { Text("▶ Revoir") }
    }
    shown?.let { CountdownDialog(it.items, it.chart, it.period, it.anchor, it.isCurrent) { shown = null } }
}

@Composable
private fun CountdownDialog(items: List<ChartItem>, chart: Chart, period: Period, anchor: LocalDate, current: Boolean, onClose: () -> Unit) {
        val top = items.filter { it.officialPosition in 1..10 }.sortedByDescending { it.officialPosition }
        val exits = items.filter { it.officialPosition > 10 && (it.previousPosition ?: 99) <= 10 }.sortedBy { it.previousPosition }
        // Hauteur réellement visible : écran moins barre d'état et barre de navigation.
        val host = LocalView.current
        val visible = with(LocalDensity.current) {
            @Suppress("DEPRECATION")
            val bars = host.rootWindowInsets?.let { it.systemWindowInsetTop + it.systemWindowInsetBottom } ?: 0
            (host.rootView.height - bars).toDp()
        }
        DisposableEffect(Unit) {
            val window = generateSequence(host.context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()?.window
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
        Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
            Countdown(top, exits, chart, labels(chart, period, anchor, current), Math.floorMod((anchor.toEpochDay() + 3) / 7, 6L).toInt(), visible, onClose)
        }
}

/** Étape 0 = ouverture, 1..n = éléments, n + 1 = récapitulatif. */
@Composable
private fun Countdown(source: List<ChartItem>, exits: List<ChartItem>, chart: Chart, l: Labels, style: Int, visible: Dp, onClose: () -> Unit) {
    val context = LocalContext.current
    val art = remember { mutableStateMapOf<Long, String>() }
    val top = source.map { item -> art[item.entityId]?.let { item.copy(coverUrl = it) } ?: item }
    val theme = Nova.theme
    val scope = rememberCoroutineScope()
    val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect { dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    var step by remember { mutableIntStateOf(0) }
    var ms by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    val mixer = remember { Mixer(context) }
    val clips = remember { mutableStateMapOf<Long, Pair<Uri, Int>>() }
    var ready by remember { mutableStateOf(false) }
    val end = top.size + 1 + if (exits.isEmpty()) 0 else 1
    val playing = step in 1..top.size
    val current = if (playing) top[step - 1] else null
    val one = current?.officialPosition == 1
    val cardMs = remember { if (shortMode(context)) 6000 else 10000 }
    // Écrans joués avant la fiche : duel (n°2), teasing (n°1), course des positions.
    val duel = current?.officialPosition == 2 && top.any { it.officialPosition == 1 }
    val duelMs = if (duel) 3000 else 0
    val teaseMs = if (one) 3000 else 0
    val raceMs = if (current != null && current.previousPosition != null &&
        current.movement != Movement.New && current.movement != Movement.Reentry) 2500 else 0
    val intro = duelMs + teaseMs + raceMs
    val t = ms - intro
    fun go(s: Int) { ms = 0; step = s.coerceIn(0, end) }

    DisposableEffect(Unit) { onDispose { mixer.release() } }
    val missing = remember { mutableStateMapOf<Long, Boolean>() }
    LaunchedEffect(Unit) {
        mixer.focus()
        withContext(Dispatchers.IO) {
            top.forEach { item ->
                val found = findUri(context, item, chart, targetTrack(context, item, chart))
                if (found == null) missing[item.entityId] = true
                found?.let {
                    val broken = item.coverUrl.isNullOrBlank() ||
                        context.imageLoader.execute(ImageRequest.Builder(context).data(item.coverUrl).build()) is coil.request.ErrorResult
                    if (broken) embeddedCover(context, it)?.let { path -> art[item.entityId] = path }
                    // Lecture possible tout de suite (40 % du titre), affinée après analyse.
                    clips[item.entityId] = it to -1
                    if (!ready) { clips[item.entityId] = it to excerpt(context, it); ready = true }
                    else clips[item.entityId] = it to excerpt(context, it)
                }
                ready = true
            }
            ready = true
        }
    }
    val duration = if (step == 0 || (!playing && step < end)) 5000 else intro + cardMs
    LaunchedEffect(paused) { mixer.pause(paused) }
    LaunchedEffect(step, paused, ready) {
        while (ready && !paused && step < end && ms < duration) { delay(50); ms += 50 }
        if (ready && !paused && step < end && ms >= duration) go(step + 1)
    }
    // L'extrait démarre avec la fiche : le rang et les infos sont calés dessus.
    val item = when {
        step == 0 -> top.firstOrNull()
        !playing -> top.lastOrNull()
        t < 0 && step > 1 -> top[step - 2]
        else -> current
    }
    val silent = one && t < 0
    LaunchedEffect(item?.entityId, silent, step == 0, step == end, ready, clips[item?.entityId]?.first) {
        if (ready) mixer.crossfade(
            if (silent) null else item?.let { clips[it.entityId] },
            millis = if (one && !silent) 100 else 800,
            level = if (!playing) 0.4f else 1f,
        )
    }

    Box(Modifier.fillMaxSize().background(theme.background)) {
        val cover = (top.getOrNull(step - 1) ?: top.lastOrNull())?.coverUrl
        if (step == end && cover != null) AsyncImage(cover, null, Modifier.fillMaxSize().blur(30.dp), contentScale = ContentScale.Crop)
        else if (cover != null) LocalCountdownBackdrop.current(cover)
        Box(Modifier.fillMaxSize().background(theme.background.copy(alpha = 0.68f)))
        // Tous les effets sont dessinés ici, derrière les pochettes et les textes.
        if (step == 0) Fx(theme.signature, ms / 5000f)
        else if (playing && one && t < 3000) Fx(theme.signature, if (t < 0) ms / 3000f else t / 3000f)
        else if (playing && t in 0..700) Fx(theme.signature, t / 700f)
        Column(Modifier.fillMaxWidth().height(visible)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (step == end) "" else l.header, color = theme.text, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                TextButton(onClose) { Text("Fermer", color = theme.text) }
            }
            if (ready && step < end && item != null && (missing[item.entityId] == true || mixer.failed))
                Text((if (mixer.failed) "Lecture impossible : " else "Fichier introuvable : ") + item.name,
                    color = theme.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    step == 0 -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                        if (!ready) Text("Préparation…", color = theme.text) else
                        Text(if (ms < 4000) l.opening else "10", color = theme.text, textAlign = TextAlign.Center,
                            fontSize = if (ms < 4000) 36.sp else 160.sp, lineHeight = if (ms < 4000) 46.sp else 170.sp,
                            fontWeight = FontWeight.Black, modifier = Modifier.alpha((ms / 1000f).coerceAtMost(1f)))
                        if (ms in 3000..4000) Text(l.date, color = theme.accent, modifier = Modifier.align(Alignment.BottomCenter).padding(48.dp))
                    }
                    step == end -> Recap(top.asReversed(), l, { go(0) }) { scope.launch { share(context, top.asReversed(), l, theme.primary.toArgb(), theme.background.toArgb()) } }
                    !playing -> Exits(exits, ms)
                    current == null -> Unit
                    ms < duelMs -> Duel(current, top.first { it.officialPosition == 1 }, ms)
                    ms < duelMs + teaseMs -> Teasing(current, ms - duelMs)
                    t < 0 -> Race(current, ms - duelMs - teaseMs)
                    else -> {
                        val climb = top.maxOfOrNull { (it.movement as? Movement.Up)?.places ?: 0 } ?: 0
                        Box(Modifier.enter(theme.signature, (t / 500f).coerceIn(0f, 1f))) { Card(current, l, t, climb, cardMs, style) }
                        eventOf(current, top, l)?.let { (title, detail) -> EventBanner(title, detail, t, cardMs) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Card(item: ChartItem, l: Labels, t: Int, climb: Int, duration: Int, style: Int) {
    val theme = Nova.theme
    fun a(from: Int) = ((t - from) / 500f).coerceIn(0f, 1f)
    val move = item.movement
    val badge = when {
        move == Movement.New -> "NEW"
        move == Movement.Reentry -> "RETOUR"
        move is Movement.Up && move.places == climb -> "PLUS FORTE MONTÉE ▲ $climb"
        move is Movement.Up -> "▲ ${move.places}"
        move is Movement.Down -> "▼ ${move.places}"
        else -> "="
    }
    if (style != 0) {
        Styled(style, item, l, t, badge, Modifier.alpha(((duration - t) / 300f).coerceIn(0f, 1f)))
        return
    }
    // Style « affiche ».
    Column(Modifier.fillMaxSize().alpha(((duration - t) / 300f).coerceIn(0f, 1f))) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            AsyncImage(item.coverUrl, item.name, Modifier.align(Alignment.TopCenter).fillMaxWidth().aspectRatio(1f, matchHeightConstraintsFirst = false)
                .clip(GenericShape { z, _ -> lineTo(z.width, 0f); lineTo(z.width, z.height * 0.82f); lineTo(0f, z.height); close() })
                .background(theme.surface), contentScale = ContentScale.Crop)
            Text(badge, color = theme.background, fontWeight = FontWeight.Black, modifier = Modifier.align(Alignment.TopEnd)
                .padding(12.dp).alpha(a(1800)).clip(RoundedCornerShape(8)).background(theme.primary).padding(10.dp, 14.dp))
            Text("${item.officialPosition}", color = theme.text, fontSize = 150.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp).scale(2f - a(0)).alpha(a(0)))
        }
        Column(Modifier.padding(horizontal = 20.dp).alpha(a(1000))) {
            Text(item.name, color = theme.text, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(item.secondary.orEmpty(), color = theme.textSecondary, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Stats(item, l, theme.text, Modifier.padding(14.dp).alpha(a(2600)).clip(RoundedCornerShape(14.dp))
            .background(theme.background.copy(alpha = 0.75f)).padding(vertical = 10.dp))
    }
}

/** Les trois chiffres clés, en grand. */
@Composable
internal fun Stats(item: ChartItem, l: Labels, ink: Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) {
        listOfNotNull(item.previousPosition?.let { l.last to "$it" }, "PEAK" to "${item.peakPosition}",
            l.count to "${item.periodsInChart}").forEach { (label, value) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, color = ink, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Black)
                Text(label, color = ink.copy(alpha = 0.7f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Entrée de fiche propre à chaque thème, p de 0 à 1. */
private fun Modifier.enter(s: Signature, p: Float) = graphicsLayer {
    val q = 1f - p
    val w = size.width
    val h = size.height
    fun zoom(v: Float) { scaleX = v; scaleY = v }
    when (s) {
        Signature.SCANLINES_GLITCH -> { translationX = sin(p * 40) * q * 90; alpha = p }
        Signature.CHROME_SWEEP -> translationX = q * w
        Signature.JUMP_CUT -> zoom(if (p < 0.5f) 1.35f else 1f)
        Signature.GOLD_SHIMMER -> { rotationY = q * 90; cameraDistance = 16 * density }
        Signature.RISING_BUBBLES -> zoom(p + sin(p * PI.toFloat()) * 0.25f)
        Signature.CURTAIN -> scaleX = p
        Signature.BW_FLASH -> { translationX = sin(p * 60) * q * 40; zoom(1f + q * 0.3f) }
        Signature.CLOUD_FADE -> { alpha = p; zoom(1f + q * 0.15f) }
        Signature.WARM_PULSE -> { translationY = q * h * 0.5f; alpha = p }
        Signature.RANDOM_GLITCH -> { translationX = sin(p * 23) * q * w / 3; translationY = sin(p * 31) * q * h / 6 }
        Signature.CONFETTI -> translationY = -q * q * h
        Signature.SPARKLES -> { zoom(p); rotationZ = q * 25 }
        Signature.BLUE_FLASH -> translationX = -q * w
        Signature.PATTERN_REVEAL -> { zoom(0.4f + 0.6f * p); alpha = p }
        Signature.DUAL_CONTRAST -> scaleY = p
    }
}

@Composable
private fun Recap(items: List<ChartItem>, l: Labels, onReplay: () -> Unit, onShare: () -> Unit) {
    val theme = Nova.theme
    val ink = if (theme.primary.luminance() > 0.4f) Color.Black else Color.White
    var ms by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (ms < 4500) { delay(50); ms += 50 } }
    fun p(from: Int) = ((ms - from) / 450f).coerceIn(0f, 1f)
    androidx.compose.material3.ProvideTextStyle(androidx.compose.material3.LocalTextStyle.current.copy(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.Bold)) {
    Box(Modifier.fillMaxSize()) {
    if (ms in 2600..3600) Fx(theme.signature, (ms - 2600) / 1000f)
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().graphicsLayer { translationY = (p(0) - 1f) * size.height }.background(theme.primary).padding(16.dp, 8.dp)) {
            Text(l.header, color = ink, fontSize = 24.sp, fontWeight = FontWeight.Black)
            Text(l.date, color = ink, fontSize = 12.sp)
        }
        items.firstOrNull { it.officialPosition == 1 && it.peakPosition == 1 }?.let {
            Text("${it.timesAtPeak} ${l.count} AU N°1", color = theme.background, fontWeight = FontWeight.Black, fontSize = 13.sp,
                modifier = Modifier.padding(start = 8.dp, top = 6.dp).clip(RoundedCornerShape(50)).background(theme.primary).padding(14.dp, 4.dp))
        }
        items.forEachIndexed { i, item ->
            val first = item.officialPosition == 1
            Row(Modifier.weight(if (first) 2.2f else 1f).fillMaxWidth().alpha(p(if (first) 2600 else 300 + (items.size - 1 - i) * 200))
                .enter(theme.signature, p(if (first) 2600 else 300 + (items.size - 1 - i) * 200))
                .padding(8.dp, 2.dp).clip(RoundedCornerShape(10.dp))
                .border(if (item.officialPosition in 2..3) 1.5.dp else 0.dp, if (item.officialPosition in 2..3) theme.primary else Color.Transparent, RoundedCornerShape(10.dp))
                .background((if (first) theme.primary else theme.surface).copy(alpha = if (first) 0.35f else 0.7f)).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("${item.officialPosition}", color = theme.text, fontWeight = FontWeight.Black, modifier = Modifier.width(28.dp))
                Box(Modifier.fillMaxHeight(0.9f).aspectRatio(1f).clip(RoundedCornerShape(6.dp)).background(theme.surface), Alignment.Center) {
                    Text("♪", color = theme.primary, fontSize = 20.sp)
                    AsyncImage(item.coverUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(item.name, color = theme.text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val names = item.secondary.orEmpty().split(", ")
                    Text(if (names.size > 2) names.take(2).joinToString(", ") + " +${names.size - 2}" else names.joinToString(", "), color = theme.text.copy(alpha = 0.85f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val move = item.movement
                Text(when (move) {
                    Movement.New -> "NEW"
                    Movement.Reentry -> "RETOUR"
                    is Movement.Up -> "▲ ${move.places}"
                    is Movement.Down -> "▼ ${move.places}"
                    else -> "="
                }, color = if (theme.accent.luminance() > 0.18f) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.alpha(p(3200)).clip(RoundedCornerShape(50)).background(theme.accent.copy(alpha = 1f)).padding(8.dp, 2.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp).alpha(p(3700)), Arrangement.SpaceEvenly) {
            Button(onReplay) { Text("Revoir") }
            Button(onShare) { Text("Partager l’image") }
        }
    }
    }
    }
}

/** Pochette intégrée au fichier audio, copiée en cache ; null s'il n'y en a pas. */
private fun embeddedCover(context: Context, uri: Uri): String? = runCatching {
    val reader = android.media.MediaMetadataRetriever()
    try {
        reader.setDataSource(context, uri)
        reader.embeddedPicture?.let { bytes ->
            java.io.File(context.cacheDir, "countdown_${uri.lastPathSegment}.img").apply { writeBytes(bytes) }.absolutePath
        }
    } finally { reader.release() }
}.getOrNull()

private fun lastRank(i: ChartItem) = when (i.movement) {
    Movement.New -> "NEW"
    Movement.Reentry -> "RE"
    else -> i.previousPosition?.toString() ?: "–"
}

/** Effet signature du thème, p allant de 0 à 1. */
@Composable
private fun Fx(signature: Signature, p: Float) {
    val c = Nova.theme.primary
    val c2 = Nova.theme.secondary
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val fade = (1f - p).coerceIn(0f, 1f)
        fun rnd(i: Int, m: Int) = ((i * m + 37) % 101) / 101f
        fun dots(n: Int, rise: Boolean, r: Float) = repeat(n) { i ->
            val y = if (rise) ((rnd(i, 53) - p + 1f) % 1f) * h else rnd(i, 53) * h
            drawCircle(if (i % 2 == 0) c else c2, r * (0.3f + abs(sin(p * 20 + i))), Offset(rnd(i, 29) * w, y), 0.6f)
        }
        fun bar(x: Float, y: Float, bw: Float, bh: Float, col: Color) = drawRect(col, Offset(x, y), Size(bw, bh))
        when (signature) {
            Signature.SCANLINES_GLITCH, Signature.RANDOM_GLITCH -> {
                var y = (p * 200) % 24f
                while (y < h) { bar(0f, y, w, 2f, c.copy(alpha = 0.25f)); y += 24f }
                repeat(8) { i -> bar(rnd(i + (p * 30).toInt(), 71) * w, rnd(i, 43) * h, w / 3, 12f, c2.copy(alpha = 0.5f * fade)) }
            }
            Signature.CHROME_SWEEP, Signature.GOLD_SHIMMER -> repeat(3) { i ->
                val x = (p * 2 - i * 0.25f) * w
                drawLine(c.copy(alpha = 0.35f), Offset(x, 0f), Offset(x - w / 2, h), 60f)
            }
            Signature.JUMP_CUT -> if ((p * 14).toInt() % 3 == 0) bar(0f, rnd((p * 14).toInt(), 61) * h, w, h / 5, c.copy(alpha = 0.6f))
            Signature.CURTAIN -> {
                val half = w / 2 * (1f - (p * 1.5f).coerceAtMost(1f))
                bar(0f, 0f, half, h, c2); bar(w - half, 0f, half, h, c2)
            }
            Signature.BW_FLASH, Signature.BLUE_FLASH -> if (p < 0.6f && (p * 16).toInt() % 2 == 0) bar(0f, 0f, w, h, c.copy(alpha = 0.45f))
            Signature.CLOUD_FADE -> repeat(12) { i ->
                drawCircle(Color.White.copy(alpha = 0.3f * fade), w / 4, Offset(rnd(i, 29) * w + (i % 2 * 2 - 1) * p * w / 2, rnd(i, 53) * h))
            }
            Signature.WARM_PULSE -> drawCircle(c.copy(alpha = 0.35f), w * (0.45f + 0.08f * sin(p * 14)), Offset(w / 2, h * (1.1f - 0.6f * p.coerceAtMost(1f))))
            Signature.RISING_BUBBLES, Signature.CONFETTI -> dots(50, true, 18f)
            Signature.SPARKLES -> dots(80, false, 7f)
            Signature.PATTERN_REVEAL -> repeat((p * 10).toInt().coerceIn(0, 8)) { i -> ring(c, 60f + i * w / 10) }
            Signature.DUAL_CONTRAST -> {
                bar(0f, 0f, w / 2, h, (if ((p * 6).toInt() % 2 == 0) c else c2).copy(alpha = 0.3f * fade))
                ring(c, w * 0.4f)
            }
        }
    }
}

private fun DrawScope.ring(c: Color, r: Float) = drawCircle(c.copy(alpha = 0.6f), r, style = Stroke(3f))

/** Lecteur des extraits : fondu à puissance égale. */
private class Mixer(private val context: Context) {
    private var current: MediaPlayer? = null
    private var old: MediaPlayer? = null
    private var uri: Uri? = null
    private var volume = 0f
    private var paused = false
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    @Suppress("DEPRECATION")
    suspend fun focus() {
        audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        delay(300) // laisse le lecteur principal se mettre en pause
    }
    var failed by mutableStateOf(false)
    @Suppress("DEPRECATION")
    suspend fun crossfade(clip: Pair<Uri, Int>?, millis: Int, level: Float) {
        if (clip?.first != uri || current == null) {
            val next = clip?.let { (u, start) ->
                withContext(Dispatchers.IO) { runCatching { MediaPlayer.create(context, u) }.getOrNull() }?.also {
                    it.setVolume(0f, 0f)
                    it.seekTo(if (start >= 0) start else (it.duration * 0.4f).toInt())
                }
            }
            failed = clip != null && next == null
            old?.release(); old = current; current = next; uri = if (next == null) null else clip?.first
            volume = 0f
            if (!paused) current?.start()
        }
        val from = volume
        val steps = (millis / 50).coerceAtLeast(1)
        var i = 0
        while (i < steps) {
            delay(50)
            if (paused) continue
            val x = ++i / steps.toFloat() * (PI.toFloat() / 2)
            volume = from + (level - from) * sin(x)
            current?.setVolume(volume, volume)
            old?.setVolume(cos(x), cos(x))
        }
        old?.release(); old = null
    }
    fun pause(p: Boolean) { paused = p; runCatching { if (p) { current?.pause(); old?.pause() } else { current?.start(); old?.start() } } }
    @Suppress("DEPRECATION")
    fun release() { current?.release(); old?.release(); current = null; old = null; audio.abandonAudioFocus(null) }
}

/** Titre visé : lui-même (Hot 100) ou le plus écouté de l'artiste / l'album, avec son album. */
private suspend fun targetTrack(context: Context, item: ChartItem, chart: Chart): Pair<String, String?>? = runCatching {
    val dao = NovaDatabase.get(context).trackDao()
    when (chart) {
        Chart.HOT_100 -> dao.search(item.name, 50).firstOrNull { it.track.trackId == item.entityId }
        Chart.ARTIST_50 -> dao.topOfArtist(item.entityId, 1).firstOrNull()
        Chart.ALBUMS_75 -> dao.ofAlbum(item.entityId).firstOrNull()
    }?.let { it.track.title to it.albumTitle }
}.getOrNull()

private fun findUri(context: Context, item: ChartItem, chart: Chart, target: Pair<String, String?>?): Uri? = runCatching {
    val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    fun first(w: String, vararg a: String) = context.contentResolver.query(base, arrayOf("_id"), w, arrayOf(*a), null)?.use {
        if (it.moveToFirst()) ContentUris.withAppendedId(base, it.getLong(0)) else null
    }
    val title = target?.first ?: item.name
    val artist = if (chart == Chart.ARTIST_50) item.name else item.secondary.orEmpty().substringBefore(',').trim()
    target?.second?.let { first("title = ? COLLATE NOCASE AND album = ? COLLATE NOCASE", title, it) }
        ?: first("title = ? COLLATE NOCASE AND artist LIKE ?", title, "%$artist%")
        ?: when (chart) {
            Chart.HOT_100 -> first("title = ? COLLATE NOCASE", title)
            Chart.ARTIST_50 -> first("artist LIKE ?", "%$artist%")
            Chart.ALBUMS_75 -> first("album = ? COLLATE NOCASE", item.name)
        }
        ?: looseUri(context, title, if (chart == Chart.ARTIST_50) listOf(item.name) else item.secondary.orEmpty().split(','))
}.getOrNull()

private fun plain(text: String) = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "").lowercase()
    .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

/** Ignore accents, ponctuation, « feat. » et parenthèses ; regarde aussi le nom du fichier. */
private fun looseUri(context: Context, title: String, artists: List<String>): Uri? {
    fun core(t: String) = plain(t.replace(Regex("[(\\[].*?[)\\]]|(?i)\\b(feat|ft)\\b.*"), " "))
    val wanted = core(title).ifEmpty { plain(title) }
    if (wanted.isEmpty()) return null
    val names = artists.map(::plain).filter { it.isNotEmpty() }
    val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    var best: Long? = null
    var score = 0
    context.contentResolver.query(base, arrayOf("_id", "title", "artist", "_display_name"), null, null, null)?.use { c ->
        while (c.moveToNext()) {
            val tag = c.getString(1).orEmpty()
            val file = c.getString(3).orEmpty().substringBeforeLast('.')
            val who = " ${plain(c.getString(2).orEmpty() + " " + file + " " + tag)} "
            val byArtist = names.any { " $it " in who }
            val s = when {
                core(tag) == wanted -> if (byArtist) 3 else 2
                byArtist && (" $wanted " in " ${plain(tag)} " || " $wanted " in " ${plain(file)} ") -> 1
                else -> 0
            }
            if (s > score) { score = s; best = c.getLong(0) }
        }
    }
    return best?.let { ContentUris.withAppendedId(base, it) }
}

/** Début (ms) du passage le plus fort, mesuré entre 15 % et 80 % du titre ; 40 % en cas d’échec. */
private fun excerpt(context: Context, uri: Uri): Int {
    val cache = context.getSharedPreferences("countdown_clips", Context.MODE_PRIVATE)
    cache.getInt(uri.toString(), -1).let { if (it >= 0) return it }
    var fallback = 0
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    return try {
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio") }
        val format = extractor.getTrackFormat(track)
        extractor.selectTrack(track)
        val total = format.getLong(MediaFormat.KEY_DURATION)
        fallback = (total * 0.4 / 1000).toInt()
        val dec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
        dec.configure(format, null, null, 0); dec.start()
        val info = MediaCodec.BufferInfo()
        val levels = (0 until 14).map { w ->
            val at = (total * (0.15 + w * 0.05)).toLong()
            extractor.seekTo(at, MediaExtractor.SEEK_TO_CLOSEST_SYNC); dec.flush()
            var sum = 0.0; var n = 0; var tries = 0
            while (n < 44100 && tries++ < 300) {
                val input = dec.dequeueInputBuffer(5000)
                if (input >= 0) {
                    val size = extractor.readSampleData(dec.getInputBuffer(input)!!, 0)
                    if (size < 0) break
                    dec.queueInputBuffer(input, 0, size, extractor.sampleTime, 0); extractor.advance()
                }
                val out = dec.dequeueOutputBuffer(info, 5000)
                if (out >= 0) {
                    val pcm = dec.getOutputBuffer(out)!!.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                    while (pcm.hasRemaining()) { val s = pcm.get().toDouble(); sum += s * s; n++ }
                    dec.releaseOutputBuffer(out, false)
                }
            }
            at to if (n > 0) sum / n else 0.0
        }
        // Fenêtre de 10 s = deux mesures voisines.
        val best = levels.zipWithNext().maxBy { it.first.second + it.second.second }.first.first
        (best / 1000).toInt().also { cache.edit().putInt(uri.toString(), it).apply() }
    } catch (e: Exception) {
        fallback
    } finally {
        codec?.release(); extractor.release()
    }
}

/** Dessine le tableau en image et ouvre le partage. */
@Suppress("DEPRECATION")
private suspend fun share(context: Context, items: List<ChartItem>, l: Labels, head: Int, bg: Int) {
    runCatching {
        val covers = items.map { item ->
            (context.imageLoader.execute(ImageRequest.Builder(context).data(item.coverUrl).allowHardware(false).build())
                .drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
        }
        val bitmap = Bitmap.createBitmap(1080, 1350, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun text(s: String, x: Float, y: Float, size: Float, color: Int = android.graphics.Color.WHITE) {
            paint.color = color; paint.textSize = size; paint.isFakeBoldText = true
            canvas.drawText(s, x, y, paint)
        }
        canvas.drawColor(bg)
        covers.firstOrNull()?.let {
            paint.alpha = 50
            canvas.drawBitmap(it, null, android.graphics.Rect(-135, 0, 1215, 1350), paint)
        }
        paint.color = head; canvas.drawRect(0f, 0f, 1080f, 300f, paint)
        val ink = if (Color(head).luminance() > 0.4f) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        text(l.header, 60f, 160f, 96f, ink); text(l.date, 60f, 240f, 40f, ink)
        items.forEachIndexed { i, item ->
            val y = 390f + i * 95f
            text("${item.officialPosition}", 50f, y, 40f)
            covers[i]?.let { paint.alpha = 255; canvas.drawBitmap(it, null, android.graphics.Rect(120, y.toInt() - 40, 200, y.toInt() + 40), paint) }
            text(item.name.take(30), 220f, y, 36f)
            text(item.secondary.orEmpty().take(40), 220f, y + 38f, 26f)
            paint.color = head; canvas.drawRoundRect(930f, y - 38f, 1050f, y + 14f, 26f, 26f, paint)
            paint.textAlign = Paint.Align.CENTER; text(lastRank(item), 990f, y, 32f, ink); paint.textAlign = Paint.Align.LEFT
        }
        val url = MediaStore.Images.Media.insertImage(context.contentResolver, bitmap, "nova_top10_${System.currentTimeMillis()}", null)
        val send = Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, Uri.parse(url))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Partager le Top 10"))
    }.onFailure { android.widget.Toast.makeText(context, "Partage impossible", android.widget.Toast.LENGTH_SHORT).show() }
}
