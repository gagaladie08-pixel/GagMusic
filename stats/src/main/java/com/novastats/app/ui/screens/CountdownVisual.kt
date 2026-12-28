package com.novastats.app.ui.screens

import android.content.Context
import android.content.ContentUris
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.media.*
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.foundation.*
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
import com.novastats.app.domain.*
import com.novastats.app.ui.theme.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

private class Labels(val opening: String, val date: String, val last: String, val count: String, val header: String)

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
@Composable
internal fun CountdownVisualButton(items: List<ChartItem>, chart: Chart, period: Period, anchor: LocalDate, current: Boolean) {
    var open by remember { mutableStateOf(false) }
    Button({ open = true }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) { Text("▶ Voir le Top 10 animé") }
    if (open) {
        val top = items.filter { it.officialPosition in 1..10 }.sortedByDescending { it.officialPosition }
        Dialog({ open = false }, DialogProperties(usePlatformDefaultWidth = false)) {
            Countdown(top, chart, labels(chart, period, anchor, current)) { open = false }
        }
    }
}

/** Étape 0 = ouverture, 1..n = éléments, n + 1 = récapitulatif. */
@Composable
private fun Countdown(top: List<ChartItem>, chart: Chart, l: Labels, onClose: () -> Unit) {
    val context = LocalContext.current
    val theme = Nova.theme
    var step by remember { mutableIntStateOf(0) }
    var ms by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    val mixer = remember { Mixer(context) }
    val clips = remember { mutableMapOf<Long, Pair<Uri, Int>>() }
    val end = top.size + 1
    val one = step in 1..top.size && top[step - 1].officialPosition == 1
    fun go(s: Int) { ms = 0; step = s.coerceIn(0, end) }

    DisposableEffect(Unit) { onDispose { mixer.release() } }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            top.forEach { item -> findUri(context, item, chart)?.let { clips[item.entityId] = it to excerpt(context, it) } }
        }
    }
    LaunchedEffect(step, paused) {
        mixer.pause(paused)
        val duration = if (step == 0) 5000 else if (one) 15000 else 10000
        while (!paused && step < end && ms < duration) { delay(50); ms += 50 }
        if (!paused && step < end) go(step + 1)
    }
    LaunchedEffect(step) {
        val item = top.getOrNull(step - 1)
        if (item?.officialPosition == 1) {
            mixer.crossfade(null)
            snapshotFlow { ms }.first { it >= 2000 }
            mixer.crossfade(clips[item.entityId], fade = false)
        } else mixer.crossfade(item?.let { clips[it.entityId] })
    }

    Box(Modifier.fillMaxSize().background(theme.background)) {
        if (step == 0 || (one && ms in 2000..5000)) Fx(theme.signature, if (step == 0) ms / 5000f else (ms - 2000) / 3000f)
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(l.header, color = theme.text, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                TextButton(onClose) { Text("Fermer", color = theme.text) }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    step == 0 -> Box(Modifier.fillMaxSize().clickable { go(1) }, Alignment.Center) {
                        Text(if (ms < 4000) l.opening else "10", color = theme.text, textAlign = TextAlign.Center,
                            fontSize = if (ms < 4000) 36.sp else 160.sp, lineHeight = if (ms < 4000) 46.sp else 170.sp,
                            fontWeight = FontWeight.Black, modifier = Modifier.alpha((ms / 1000f).coerceAtMost(1f)))
                        if (ms in 3000..4000) Text(l.date, color = theme.accent, modifier = Modifier.align(Alignment.BottomCenter).padding(48.dp))
                    }
                    step == end -> Recap(top.asReversed(), l, { go(0) }) { share(context, top.asReversed(), l, theme.primary.toArgb(), theme.background.toArgb()) }
                    one && ms < 2000 -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Text("ET LE N°1 EST…", color = theme.primary, fontSize = 32.sp, fontWeight = FontWeight.Black)
                    }
                    else -> {
                        val item = top[step - 1]
                        val climb = top.maxOfOrNull { (it.movement as? Movement.Up)?.places ?: 0 } ?: 0
                        Card(item, l, if (one) ms - 2000 else ms, climb, if (one) 15000 - 2000 else 10000)
                    }
                }
            }
            if (step < end) Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                TextButton({ go(step - 1) }) { Text("⏮", fontSize = 24.sp) }
                TextButton({ paused = !paused }) { Text(if (paused) "▶" else "⏸", fontSize = 24.sp) }
                TextButton({ go(step + 1) }) { Text("⏭", fontSize = 24.sp) }
                TextButton({ go(end) }) { Text("Passer") }
            }
        }
    }
}

@Composable
private fun Card(item: ChartItem, l: Labels, t: Int, climb: Int, duration: Int) {
    val theme = Nova.theme
    fun a(from: Int) = ((t - from) / 500f).coerceIn(0f, 1f)
    val move = item.movement
    val badge = when {
        move == Movement.New -> "NOUVEAU"
        move == Movement.Reentry -> "RETOUR"
        move is Movement.Up && move.places == climb -> "PLUS FORTE MONTÉE ▲ $climb"
        move is Movement.Up -> "▲ ${move.places}"
        move is Movement.Down -> "▼ ${move.places}"
        else -> "="
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)
        .alpha(((duration - t) / 800f).coerceIn(0f, 1f)), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("${item.officialPosition}", color = theme.primary, fontSize = 88.sp, fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.End).scale(2f - a(0)))
        val zoom = 1f + 0.08f * ((t - 5000) / 3000f).coerceIn(0f, 1f) + if (t > 5000) 0.015f * sin(t / 80f) else 0f
        AsyncImage(item.coverUrl, item.name, Modifier.fillMaxWidth(0.7f).aspectRatio(1f).alpha(a(500)).scale(zoom)
            .clip(RoundedCornerShape(if (item.circle) 50 else 8)).background(theme.surface), contentScale = ContentScale.Crop)
        Text(item.name, color = theme.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 20.dp).alpha(a(900)))
        Text(item.secondary.orEmpty(), color = theme.textSecondary, fontSize = 18.sp, modifier = Modifier.alpha(a(900)))
        Row(Modifier.fillMaxWidth().padding(top = 20.dp)) {
            listOf(l.last to (item.previousPosition?.toString() ?: "–"), "MEILLEUR RANG" to "${item.peakPosition}",
                l.count to "${item.periodsInChart}").forEachIndexed { i, (label, value) ->
                Column(Modifier.weight(1f).alpha(a(1500 + i * 1000)), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(value, color = theme.text, fontSize = 30.sp, fontWeight = FontWeight.Black)
                    Text(label, color = theme.accent, fontSize = 11.sp)
                }
            }
        }
        Text(badge, color = theme.background, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 16.dp)
            .alpha(a(4500)).clip(RoundedCornerShape(50)).background(theme.primary).padding(16.dp, 6.dp))
    }
}

@Composable
private fun Recap(items: List<ChartItem>, l: Labels, onReplay: () -> Unit, onShare: () -> Unit) {
    val theme = Nova.theme
    val ink = if (theme.primary.luminance() > 0.4f) Color.Black else Color.White
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (shown < items.size) { delay(250); shown++ } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().background(theme.primary).padding(20.dp)) {
            Text(l.header, color = ink, fontSize = 34.sp, fontWeight = FontWeight.Black)
            Text(l.date, color = ink)
        }
        items.firstOrNull()?.takeIf { it.peakPosition == 1 }?.let {
            Text("${it.timesAtPeak} ${l.count} AU N°1", color = ink, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(12.dp).clip(RoundedCornerShape(50)).background(theme.primary).padding(16.dp, 6.dp))
        }
        Text(l.last, color = theme.accent, fontSize = 11.sp, modifier = Modifier.align(Alignment.End).padding(end = 12.dp))
        items.forEachIndexed { i, item ->
            Row(Modifier.fillMaxWidth().alpha(if (i >= items.size - shown) 1f else 0f).padding(12.dp, 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("${item.officialPosition}", color = theme.text, modifier = Modifier.width(32.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.name, color = theme.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.secondary.orEmpty(), color = theme.textSecondary, fontSize = 12.sp, maxLines = 1)
                }
                Text(lastRank(item), color = theme.accent)
            }
            HorizontalDivider(color = theme.primary.copy(alpha = 0.4f))
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.SpaceEvenly) {
            Button(onReplay) { Text("Revoir") }
            Button(onShare) { Text("Partager l’image") }
        }
    }
}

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

/** Lecteur des extraits : fondu enchaîné d’une seconde. */
private class Mixer(private val context: Context) {
    private var current: MediaPlayer? = null
    private var old: MediaPlayer? = null
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    @Suppress("DEPRECATION")
    suspend fun crossfade(clip: Pair<Uri, Int>?, fade: Boolean = true) {
        old?.release(); old = current
        current = clip?.let { (uri, start) ->
            audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            runCatching { MediaPlayer.create(context, uri)?.apply { seekTo(start); setVolume(0f, 0f); start() } }.getOrNull()
        }
        if (!fade) current?.setVolume(1f, 1f)
        for (i in 1..20) {
            if (fade) current?.setVolume(i / 20f, i / 20f)
            old?.setVolume(1f - i / 20f, 1f - i / 20f)
            delay(50)
        }
        old?.release(); old = null
    }
    fun pause(p: Boolean) { runCatching { if (p) { current?.pause(); old?.pause() } else current?.start() } }
    @Suppress("DEPRECATION")
    fun release() { current?.release(); old?.release(); current = null; old = null; audio.abandonAudioFocus(null) }
}

/** Fichier audio de l’élément (pour un artiste ou un album : un de ses titres). */
private fun findUri(context: Context, item: ChartItem, chart: Chart): Uri? = runCatching {
    val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val (where, args) = when (chart) {
        Chart.HOT_100 -> "title = ? COLLATE NOCASE AND artist LIKE ?" to
            arrayOf(item.name, "%${item.secondary.orEmpty().substringBefore(',').trim()}%")
        Chart.ARTIST_50 -> "artist LIKE ?" to arrayOf("%${item.name}%")
        Chart.ALBUMS_75 -> "album = ? COLLATE NOCASE" to arrayOf(item.name)
    }
    context.contentResolver.query(base, arrayOf("_id"), where, args, null)?.use {
        if (it.moveToFirst()) ContentUris.withAppendedId(base, it.getLong(0)) else null
    }
}.getOrNull()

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
private fun share(context: Context, items: List<ChartItem>, l: Labels, head: Int, bg: Int) {
    runCatching {
        val bitmap = Bitmap.createBitmap(1080, 1350, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun text(s: String, x: Float, y: Float, size: Float, color: Int = android.graphics.Color.WHITE) {
            paint.color = color; paint.textSize = size; paint.isFakeBoldText = true
            canvas.drawText(s, x, y, paint)
        }
        canvas.drawColor(bg)
        paint.color = head; canvas.drawRect(0f, 0f, 1080f, 300f, paint)
        val ink = if (Color(head).luminance() > 0.4f) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        text(l.header, 60f, 160f, 96f, ink); text(l.date, 60f, 240f, 40f, ink)
        items.forEachIndexed { i, item ->
            val y = 390f + i * 95f
            text("${item.officialPosition}", 50f, y, 40f)
            text(item.name.take(36), 140f, y, 36f)
            text(item.secondary.orEmpty().take(45), 140f, y + 38f, 26f)
            text(lastRank(item), 960f, y, 34f, head)
        }
        val url = MediaStore.Images.Media.insertImage(context.contentResolver, bitmap, "nova_top10_${System.currentTimeMillis()}", null)
        val send = Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, Uri.parse(url))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Partager le Top 10"))
    }.onFailure { android.widget.Toast.makeText(context, "Partage impossible", android.widget.Toast.LENGTH_SHORT).show() }
}
