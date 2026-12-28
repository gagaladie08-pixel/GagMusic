package com.novastats.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.novastats.app.domain.Movement
import kotlinx.coroutines.delay

private val Accent = Color(0xFFFFC857)
private val Night = Color(0xFF0C0A14)

/** Bouton qui ouvre le compte à rebours animé du Top 10. */
@Composable
internal fun CountdownVisualButton(items: List<ChartItem>) {
    var open by remember { androidx.compose.runtime.mutableStateOf(false) }
    Button(
        onClick = { open = true },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
    ) { Text("▶ Voir le Top 10 animé") }
    if (open) {
        // Du 10 au 1, selon le rang officiel.
        val top = items.filter { it.officialPosition in 1..10 }.sortedByDescending { it.officialPosition }
        Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Countdown(top) { open = false }
        }
    }
}

/** Étape 0 = titre, 1..n = les chansons, n + 1 = récapitulatif. */
@Composable
private fun Countdown(top: List<ChartItem>, onClose: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    val last = top.size + 1
    LaunchedEffect(step) {
        if (step < last) {
            delay(if (step == 0) 2000L else if (top[step - 1].officialPosition == 1) 6000L else 3500L)
            step++
        }
    }
    Column(Modifier.fillMaxSize().background(Night).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (i in 1..top.size) {
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp))
                    .background(if (i <= step) Accent else Color.White.copy(alpha = 0.2f)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("NOVA HOT 100", color = Color.White, fontWeight = FontWeight.Black, modifier = Modifier.padding(start = 8.dp).weight(1f))
            TextButton(onClick = onClose) { Text("Fermer", color = Color.White) }
        }
        AnimatedContent(
            targetState = step,
            modifier = Modifier.weight(1f).fillMaxWidth().clickable { if (step < last) step++ },
            transitionSpec = {
                (slideInVertically(tween(450)) { it / 3 } + fadeIn(tween(450)) + scaleIn(tween(450), 0.9f))
                    .togetherWith(slideOutVertically(tween(300)) { -it / 4 } + fadeOut(tween(300)))
            },
            label = "countdown"
        ) { s ->
            when {
                s == 0 -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("LE TOP 10\nDE LA SEMAINE", color = Accent, fontSize = 36.sp, lineHeight = 44.sp,
                        fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                }
                s > top.size -> Recap(top.asReversed()) { step = 0 }
                else -> Card(top[s - 1])
            }
        }
    }
}

@Composable
private fun Card(item: ChartItem) {
    Box(Modifier.fillMaxSize()) {
        AsyncImage(item.coverUrl, null, Modifier.fillMaxSize().alpha(0.18f), contentScale = ContentScale.Crop)
        // Défilement de secours pour les petits écrans et le mode paysage.
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${item.officialPosition}", color = Accent, fontSize = if (item.officialPosition == 1) 112.sp else 88.sp,
                fontWeight = FontWeight.Black)
            Box(Modifier.fillMaxWidth(0.72f).aspectRatio(1f).clip(RoundedCornerShape(20.dp))
                .background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                Text("♪", color = Color.White, fontSize = 56.sp)
                AsyncImage(item.coverUrl, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Text(item.name, color = Color.White, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 20.dp))
            Text(item.secondary.orEmpty(), color = Color.White.copy(alpha = 0.7f), fontSize = 18.sp,
                textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(badge(item.movement), color = Night, fontWeight = FontWeight.Black,
                modifier = Modifier.padding(top = 16.dp).clip(RoundedCornerShape(50)).background(Accent)
                    .padding(horizontal = 16.dp, vertical = 6.dp))
            Row(Modifier.fillMaxWidth().padding(top = 20.dp)) {
                Stat("SEM. DERNIÈRE", item.previousPosition?.toString() ?: "–", Modifier.weight(1f))
                Stat("MEILLEUR RANG", "${item.peakPosition}", Modifier.weight(1f))
                Stat("SEMAINES", "${item.periodsInChart}", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
        Text(label, color = Accent, fontSize = 11.sp)
    }
}

@Composable
private fun Recap(items: List<ChartItem>, onReplay: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach {
            Text("${it.officialPosition}.  ${it.name} · ${it.secondary.orEmpty()}", color = Color.White,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(onClick = onReplay, modifier = Modifier.fillMaxWidth()) { Text("Revoir") }
    }
}

private fun badge(movement: Movement) = when (movement) {
    is Movement.Up -> "▲ ${movement.places}"
    is Movement.Down -> "▼ ${movement.places}"
    Movement.Same -> "="
    Movement.New -> "NOUVEAU"
    Movement.Reentry -> "RETOUR"
    else -> "TOP 10"
}
