package com.novastats.app.ui.screens

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import com.novastats.app.NovaStatsApp
import com.novastats.app.data.db.dao.RankedAlbum
import com.novastats.app.data.db.entity.DailyStatsEntity
import com.novastats.app.data.db.entity.TrackEntity
import com.novastats.app.domain.CertLevel
import com.novastats.app.domain.Certification
import com.novastats.app.domain.CertificationRules
import com.novastats.app.domain.Dates
import com.novastats.app.domain.Period
import com.novastats.app.domain.PantheonStatus
import com.novastats.app.domain.ScrobbleRules
import com.novastats.app.ui.navigation.NovaTab
import com.novastats.app.ui.theme.Nova
import com.novastats.app.ui.theme.NovaColors
import com.novastats.app.ui.theme.NovaTheme
import coil.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 🏠 Accueil — cockpit musical : artiste de la semaine, lecture en cours, chiffres essentiels et
 * raccourcis visibles d'emblée; classements, actualités, paliers et historique restent accessibles au scroll.
 * La vue de premier contact guide séparément l'activation du service et l'import de l'historique.
 */
@Composable
fun HomeScreen(onOpenTab: (NovaTab) -> Unit) {
    val app = LocalContext.current.applicationContext as NovaStatsApp
    val db = app.database
    val theme = Nova.theme
    val today = Dates.today()
    val todayIso = today.format(Dates.ISO)

    val nowPlaying by db.nowPlayingDao().observe().collectAsStateWithLifecycle(initialValue = null)
    val thresholdSec by app.settings.thresholdSec.collectAsStateWithLifecycle(initialValue = ScrobbleRules.DEFAULT_THRESHOLD_SEC)
    val todayStats by db.dailyStatsDao().forDate(todayIso).collectAsStateWithLifecycle(initialValue = null)
    // On charge quelques positions, mais n'en montre que trois avant le raccourci vers Billboard.
    val topTrack by db.trackDao().topForPeriod(todayIso, todayIso, 5).collectAsStateWithLifecycle(initialValue = emptyList())
    val topArtist by db.artistDao().topForPeriod(todayIso, todayIso, 5).collectAsStateWithLifecycle(initialValue = emptyList())
    val topAlbum by db.albumDao().topForPeriod(todayIso, todayIso, 5).collectAsStateWithLifecycle(initialValue = emptyList())
    val certNews by db.certificationDao().latestHistory(10).collectAsStateWithLifecycle(initialValue = emptyList())
    val pantheonNews by db.pantheonDao().latestHistory(10).collectAsStateWithLifecycle(initialValue = emptyList())
    val hofNews by db.hallOfFameDao().latest(10).collectAsStateWithLifecycle(initialValue = emptyList())
    val notificationEvents by db.notificationFeedDao().recentEvents(20).collectAsStateWithLifecycle(initialValue = emptyList())
    val mostPlayedTracks by db.trackDao().mostPlayed(200).collectAsStateWithLifecycle(initialValue = emptyList())
    val mostPlayedAlbums by db.albumDao().mostPlayed(100).collectAsStateWithLifecycle(initialValue = emptyList())
    val bestDay by db.dailyStatsDao().bestDay().collectAsStateWithLifecycle(initialValue = null)
    val bestTrackDay by db.dailyPlayDao().bestTrackDay().collectAsStateWithLifecycle(initialValue = null)
    val recent by db.scrobbleDao().recent(10).collectAsStateWithLifecycle(initialValue = emptyList())
    val streak by db.dailyStreakDao().latest().collectAsStateWithLifecycle(initialValue = null)
    val totalScrobbles by db.scrobbleDao().countConfirmedFlow().collectAsStateWithLifecycle(initialValue = 0)

    var detail by remember { mutableStateOf<DetailTarget?>(null) }
    DetailPopupHost(detail) { detail = null }

    // 🎨 Fond artistique + portrait séparé : la bannière peut être recadrée, mais le visage reste cadré en rond.
    val week = remember { Dates.statsRangeFor(Period.WEEKLY) }
    val weekHero by produceState<HomeWeekHero?>(null, week.fromIso, week.toIso) {
        value = runCatching {
            val artist = db.artistDao().topForPeriod(week.fromIso, week.toIso, 1).first().firstOrNull()
            val track = db.trackDao().topForPeriod(week.fromIso, week.toIso, 1).first().firstOrNull()
            HomeWeekHero(
                artworkUrl = artist?.artist?.photoUrl ?: track?.track?.coverUrl,
                artistName = artist?.artist?.name,
                artistPhotoUrl = artist?.artist?.photoUrl
            )
        }.getOrNull()
    }
    val artUrl = weekHero?.artworkUrl
    val weekArtistName = weekHero?.artistName
    val weekArtistPhotoUrl = weekHero?.artistPhotoUrl

    // 📈 Sparkline 7 jours + insight vs hier
    val weekStats by db.dailyStatsDao().since(today.minusDays(6).format(Dates.ISO)).collectAsStateWithLifecycle(initialValue = emptyList())
    val yesterdayStats by db.dailyStatsDao().forDate(today.minusDays(1).format(Dates.ISO)).collectAsStateWithLifecycle(initialValue = null)

    if (totalScrobbles == 0 && nowPlaying?.rawTitle == null) {
        FirstContactHome(onOpenSettings = { onOpenTab(NovaTab.SETTINGS) })
        return
    }

    Box(Modifier.fillMaxSize()) {
        // Fond plein écran, très assombri pour garder la liste lisible
        RewindBackdrop(artUrl, theme, Modifier.fillMaxSize(), artAlpha = 1f, scrim = 0.70f)
        RewindParticles(theme, Modifier.fillMaxSize())
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        /* ---------- Accroche personnalisée + raccourcis ---------- */
        item {
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            val greet = when (hour) {
                in 5..11 -> "Bonjour"
                in 12..17 -> "Bon après-midi"
                in 18..22 -> "Bonsoir"
                else -> "Bonne nuit"
            }
            val dateLabel = today.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE))
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text("$greet ✨", style = MaterialTheme.typography.headlineMedium, color = theme.text, fontWeight = FontWeight.Black)
                Text(dateLabel.replaceFirstChar { it.uppercase() }, color = theme.textSecondary, style = MaterialTheme.typography.bodyMedium)
            }
            HomeSpotlightCard(artUrl, weekArtistName, weekArtistPhotoUrl, { onOpenTab(NovaTab.BILLBOARD) })
            Spacer(Modifier.height(4.dp))
            HomeQuickActions(onOpenTab)
        }

        /* Le Rewind n'est plus ici : il vit dans l'onglet Ton année (décision utilisateur). */

        /* ---------- 1. En cours de lecture ---------- */
        item {
            SectionTitle("En cours de lecture")
            if (com.novastats.app.NovaHost.embedded) HostNowPlayingCard() else NovaCard {
                val np = nowPlaying
                val track by produceState<TrackEntity?>(initialValue = null, np?.trackId) { value = np?.trackId?.let { db.nowPlayingDao().track(it) } }
                val active = np?.rawTitle != null && np.scrobbleStatus != "IDLE"
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CoverArt(track?.coverUrl, np?.rawTitle ?: "♪", size = 64)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            if (active && np != null) {
                                Text(np.rawTitle ?: "", color = theme.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(np.rawArtist ?: "", color = theme.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                np.rawAlbum?.takeIf { it.isNotBlank() }?.let { Text(it, color = theme.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                Spacer(Modifier.height(4.dp))
                                val validated = np.scrobbleStatus == "VALIDATED"
                                val statusText = when {
                                    validated -> "✅ Écoute validée"
                                    !np.isPlaying -> "⏸ En pause · ${np.progressMs / 1000}s / ${thresholdSec}s"
                                    else -> "⏳ En attente · ${np.progressMs / 1000}s / ${thresholdSec}s"
                                }
                                Text(
                                    "${sourceAppName(np.sourceApp)} · $statusText",
                                    color = if (validated) theme.accent else theme.textSecondary, style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Text("Rien en lecture", color = theme.textSecondary)
                                Text("Le service capte automatiquement ta musique", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
                            }
                        }
                        if (active) {
                            Spacer(Modifier.width(8.dp))
                            EqualizerBars(theme.accent)
                        }
                    }
                    if (active && np != null) {
                        Spacer(Modifier.height(10.dp))
                        val duration = np.durationMs
                        if (duration != null && duration > 0) {
                            LinearProgressIndicator(
                                progress = { (np.positionMs.toFloat() / duration).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = theme.primary, trackColor = theme.primary.copy(alpha = 0.15f)
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(formatClock(np.positionMs), color = theme.textSecondary, style = MaterialTheme.typography.labelSmall)
                                Text(formatClock(duration), color = theme.textSecondary, style = MaterialTheme.typography.labelSmall)
                            }
                        } else {
                            // Durée inconnue (notification sans MediaSession) : progression vers le seuil de validation
                            LinearProgressIndicator(
                                progress = { (np.progressMs.toFloat() / (thresholdSec * 1000f)).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = theme.primary, trackColor = theme.primary.copy(alpha = 0.15f)
                            )
                            Text("Durée inconnue · progression vers le seuil de validation", color = theme.textSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        /* ---------- 2. Aujourd'hui ---------- */
        item {
            SectionTitle("Aujourd'hui")
            // Bloc « verre » : le compteur du jour en très gros
            StatGlass(
                plays = todayStats?.playCount ?: 0,
                durationMs = todayStats?.totalDurationMs ?: 0L,
                extras = listOf(
                    "${todayStats?.distinctTracks ?: 0}" to "titres",
                    "${todayStats?.distinctArtists ?: 0}" to "artistes",
                    "${todayStats?.distinctAlbums ?: 0}" to "albums"
                ),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
            // 📈 L'activité de la semaine, d'un coup d'œil — et où en est aujourd'hui par rapport à hier
            val tPlays = todayStats?.playCount ?: 0
            val yPlays = yesterdayStats?.playCount ?: 0
            // La journée en cours est comparée au total d'hier; le libellé le précise pour éviter une fausse comparaison à heure égale.
            val insight = when {
                tPlays > 0 && yPlays > 0 -> "${formatCount(tPlays)} aujourd'hui · ${formatCount(yPlays)} hier sur la journée complète 🔥"
                tPlays > 0 -> "${formatCount(tPlays)} écoute${if (tPlays > 1) "s" else ""} — la journée est lancée 🔥"
                yPlays > 0 -> "rien aujourd'hui, contre ${formatCount(yPlays)} hier — à toi de jouer 🎧"
                else -> "le compteur attend ta première écoute de la journée"
            }
            Spacer(Modifier.height(8.dp))
            NovaCard {
                val currentStreak = streak?.currentStreak ?: 0
                val bestStreak = streak?.bestStreak ?: 0
                Column(Modifier.padding(16.dp)) {
                    Text("Tes 7 derniers jours", color = theme.text, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(insight, color = theme.textSecondary, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    WeekSparkline(weekStats, todayIso, theme)
                    Box(Modifier.fillMaxWidth().padding(top = 12.dp).height(1.dp).background(theme.textSecondary.copy(alpha = 0.14f)))
                    Row(
                        Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("🔥 $currentStreak jour${if (currentStreak == 1) "" else "s"}", color = theme.primary, fontWeight = FontWeight.Bold)
                            Text("Série actuelle", color = theme.textSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("🏆 $bestStreak jour${if (bestStreak == 1) "" else "s"}", color = theme.accent, fontWeight = FontWeight.Bold)
                            Text(streak?.bestStreakDate?.let { "Record · ${shortDate(it)}" } ?: "Record personnel", color = theme.textSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        /* ---------- 3. Top du moment : trois onglets côte à côte, comme dans Stats ---------- */
        item {
            SectionTitle("Top du moment")
            var topTab by remember { mutableIntStateOf(0) }
            NovaCard {
                Column {
                    TabRow(
                        selectedTabIndex = topTab,
                        containerColor = Color.Transparent,
                        contentColor = theme.primary,
                        indicator = { positions ->
                            Box(
                                Modifier.tabIndicatorOffset(positions[topTab])
                                    .padding(horizontal = 28.dp).height(3.dp)
                                    .clip(RoundedCornerShape(2.dp)).background(SolidColor(theme.primary))
                            )
                        },
                        divider = {}
                    ) {
                        listOf("Titres", "Artistes", "Albums").forEachIndexed { i, label ->
                            Tab(
                                selected = topTab == i, onClick = { topTab = i },
                                text = { Text(label, fontWeight = if (topTab == i) FontWeight.Bold else FontWeight.Normal, style = MaterialTheme.typography.titleSmall) },
                                selectedContentColor = theme.primary, unselectedContentColor = theme.textSecondary
                            )
                        }
                    }
                    Column(Modifier.padding(vertical = 6.dp)) {
                        when (topTab) {
                            0 -> if (topTrack.isEmpty()) Text("Pas encore d'écoute aujourd'hui", color = theme.textSecondary, modifier = Modifier.padding(16.dp))
                            else topTrack.take(3).forEachIndexed { i, it ->
                                RankRow(i + 1, it.track.title, it.artistName ?: "—", it.periodPlays, it.periodDurationMs, it.track.coverUrl, onClick = { detail = DetailTarget.Track(it.track.trackId) })
                            }
                            1 -> if (topArtist.isEmpty()) Text("Pas encore d'écoute aujourd'hui", color = theme.textSecondary, modifier = Modifier.padding(16.dp))
                            else topArtist.take(3).forEachIndexed { i, it ->
                                RankRow(i + 1, it.artist.name, "Artiste du jour", it.periodPlays, it.periodDurationMs, it.artist.photoUrl, circle = true, onClick = { detail = DetailTarget.Artist(it.artist.artistId) })
                            }
                            else -> if (topAlbum.isEmpty()) Text("Pas encore d'écoute aujourd'hui", color = theme.textSecondary, modifier = Modifier.padding(16.dp))
                            else topAlbum.take(3).forEachIndexed { i, it ->
                                RankRow(i + 1, it.album.title, it.artistName ?: "—", it.periodPlays, it.periodDurationMs, it.album.coverUrl, onClick = { detail = DetailTarget.Album(it.album.albumId) })
                            }
                        }
                    }
                    Text(
                        "Ouvrir Billboard →", color = theme.primary, fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth().clickable { onOpenTab(NovaTab.BILLBOARD) }.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }

        /* ---------- 4. Dernières actualités ---------- */
        item {
            SectionTitle("Dernières actualités")
            var expandedNews by remember { mutableStateOf(false) }
            val now = System.currentTimeMillis()
            val news = remember(certNews, pantheonNews, hofNews, notificationEvents) {
                buildList {
                    certNews.forEach { n ->
                        val lvl = CertLevel.entries.firstOrNull { it.dbName == n.h.level }
                        val label = lvl?.let { Certification(it, n.h.multiplier).label() } ?: n.h.level
                        val kind = if (n.h.entityType == "ALBUM") "Album" else "Titre"
                        add(NewsItem(n.h.certifiedAt, "🏅", "$kind certifié $label", n.name ?: "—", if (n.h.entityType == "ALBUM") DetailTarget.Album(n.h.entityId) else DetailTarget.Track(n.h.entityId), NovaTab.CERTIFICATIONS))
                    }
                    pantheonNews.forEach { n ->
                        val st = PantheonStatus.fromDb(n.h.status)
                        add(NewsItem(n.h.dateReached, st?.emoji ?: "🏛️", "Panthéon · ${st?.label ?: n.h.status}", n.name ?: "—", DetailTarget.Artist(n.h.artistId), NovaTab.PANTHEON))
                    }
                    hofNews.forEach { n ->
                        val target = when (n.h.entityType) { "ARTIST" -> DetailTarget.Artist(n.h.entityId); "ALBUM" -> DetailTarget.Album(n.h.entityId); else -> DetailTarget.Track(n.h.entityId) }
                        add(NewsItem(n.h.createdAt, "🏆", "Hall of Fame · ${hofEntryLabel(n.h.entryType)} (${n.h.periodType.lowercase()})", n.name ?: "—", target, NovaTab.HALL_OF_FAME))
                    }
                    notificationEvents.forEach { event ->
                        val content = event.message.substringAfter("—", event.message).replace('\n', ' ').trim()
                        val item = when (event.type) {
                            "FIRST_SCROBBLE" -> NewsItem(event.createdAt, "✨", "Première écoute", event.message.substringAfter("!").replace('\n', ' ').trim(), null, NovaTab.STATS)
                            "AWARDS_UNLOCK" -> NewsItem(event.createdAt, "🏆", "Nova Awards · palmarès débloqué", content, null, NovaTab.AWARDS)
                            "WEEKLY_CHARTS" -> NewsItem(event.createdAt, "📊", "Charts · récapitulatif hebdomadaire", content, null, NovaTab.BILLBOARD)
                            "REVIEW" -> NewsItem(event.createdAt, "🟡", "Correspondance à vérifier", event.message.substringAfter(":").replace('\n', ' ').trim(), null, NovaTab.SETTINGS, event.entityId)
                            else -> null
                        }
                        if (item != null) add(item)
                    }
                }.sortedByDescending { it.at }.take(8)
            }
            NovaCard {
                Column(Modifier.padding(vertical = 6.dp)) {
                    if (news.isEmpty()) Text("Aucune actualité pour l'instant — récompenses, charts et nouveautés apparaîtront ici.", color = theme.textSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp))
                    news.take(if (expandedNews) news.size else 4).forEach { n ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                when {
                                    n.reviewTrackId != null -> {
                                        com.novastats.app.ui.navigation.PendingNav.target.value = com.novastats.app.ui.navigation.PendingNav.Target(
                                            com.novastats.app.ui.navigation.PendingNav.TARGET_REVIEW,
                                            trackId = n.reviewTrackId
                                        )
                                        onOpenTab(NovaTab.SETTINGS)
                                    }
                                    n.target != null -> detail = n.target
                                    else -> onOpenTab(n.tab)
                                }
                            }.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(n.emoji, fontSize = 22.sp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(n.subject, color = theme.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(n.headline, color = theme.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(elapsedLabel(now - n.at), color = theme.textSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (news.size > 4) {
                        Text(
                            if (expandedNews) "Réduire les actualités" else "Voir les ${news.size - 4} autres",
                            color = theme.primary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth().clickable { expandedNews = !expandedNews }.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }

        /* ---------- 5. Prochaines certifications ---------- */
        item {
            SectionTitle("Prochaines certifications")
            val upcoming = remember(mostPlayedTracks, mostPlayedAlbums) {
                val tracks = mostPlayedTracks.map { t ->
                    val next = CertificationRules.TRACK.next(t.playCount)
                    val need = CertificationRules.TRACK.required(next)
                    val base = CertificationRules.TRACK.current(t.playCount)?.let { CertificationRules.TRACK.required(it) } ?: 0
                    Upcoming(t.title, "Titre", next, t.playCount, need, base, t.coverUrl, DetailTarget.Track(t.trackId))
                }
                val albums = mostPlayedAlbums.map { al: RankedAlbum ->
                    val next = CertificationRules.ALBUM.next(al.album.playCount)
                    val need = CertificationRules.ALBUM.required(next)
                    val base = CertificationRules.ALBUM.current(al.album.playCount)?.let { CertificationRules.ALBUM.required(it) } ?: 0
                    Upcoming(al.album.title, "Album · ${al.artistName}", next, al.album.playCount, need, base, al.album.coverUrl, DetailTarget.Album(al.album.albumId))
                }
                (tracks + albums).sortedWith(compareBy<Upcoming> { it.remaining }.thenByDescending { it.ratio }).take(5)
            }
            NovaCard {
                Column(Modifier.padding(vertical = 6.dp)) {
                    if (upcoming.isEmpty()) Text("Écoute encore un peu : le radar des certifications s'allume dès les premières écoutes.", color = theme.textSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp))
                    upcoming.take(3).forEach { u ->
                        Column(Modifier.fillMaxWidth().clickable { detail = u.target }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CoverArt(u.coverUrl, u.title, size = 40)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(u.title, color = theme.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(u.kind, color = theme.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(u.next.label(), color = NovaColors.Gold, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                                    Text("encore ${u.remaining} écoute${if (u.remaining > 1) "s" else ""}", color = theme.primary, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { u.ratio }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                color = NovaColors.Gold, trackColor = NovaColors.Gold.copy(alpha = 0.15f)
                            )
                            Text("${u.plays} / ${u.need}", color = theme.textSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Text(
                        "Voir toutes les certifications →", color = theme.primary, fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth().clickable { onOpenTab(NovaTab.CERTIFICATIONS) }.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }

        /* ---------- 6. Records personnels ---------- */
        item {
            SectionTitle("Records personnels")
            val records = buildList {
                bestDay?.let { add(RecordItem("📅", "Journée record", "${formatCount(it.playCount)} écoutes · ${formatDuration(it.totalDurationMs)}", it.date)) }
                bestTrackDay?.let { add(RecordItem("🔁", "Titre le plus joué en un jour", "${it.title} · ${it.daily.playCount} écoutes", it.daily.date)) }
            }.sortedByDescending { it.date }
            NovaCard {
                Column(Modifier.padding(vertical = 6.dp)) {
                    if (records.isEmpty()) Text("Tes records personnels apparaîtront ici.", color = theme.textSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp))
                    records.forEach { r ->
                        Row(Modifier.fillMaxWidth().clickable { onOpenTab(NovaTab.RECORDS) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(r.emoji, fontSize = 22.sp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.title, color = theme.text, fontWeight = FontWeight.SemiBold)
                                Text(r.detail, color = theme.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(shortDate(r.date), color = theme.textSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        /* ---------- Écoutes récentes : aperçu compact ---------- */
        item {
            SectionTitle("Écoutes récentes")
            if (recent.isEmpty()) {
                Text("Les écoutes confirmées apparaîtront ici.", color = theme.textSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        items(recent.take(5), key = { it.scrobble.scrobbleId }) { s ->
            val time = SimpleDateFormat("HH:mm · dd MMM", Locale.FRANCE).format(Date(s.scrobble.startedAt))
            Row(
                Modifier.fillMaxWidth().clickable { detail = DetailTarget.Track(s.scrobble.trackId) }.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverArt(s.coverUrl, s.title, size = 40)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, color = theme.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.artistName, color = theme.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(time, color = theme.textSecondary, style = MaterialTheme.typography.labelSmall)
            }
        }
        if (recent.isNotEmpty()) {
            item {
                Text(
                    "Explorer les statistiques →", color = theme.primary, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth().clickable { onOpenTab(NovaTab.STATS) }.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
    }
}

/**
 * The "artist of the week" card of this home page, usable from the host application. It follows the weekly chart live.
 * [fallbackImage] lets the host offer its own picture for that artist when Nova has no portrait.
 */
@Composable
fun ArtistOfTheWeekCard(onOpenCharts: () -> Unit, fallbackImage: (artistName: String) -> String? = { null }, height: androidx.compose.ui.unit.Dp = 178.dp) {
    val db = (LocalContext.current.applicationContext as NovaStatsApp).database
    val week = remember(Dates.today()) { Dates.statsRangeFor(Period.WEEKLY) }
    val artists by remember(week) { db.artistDao().topForPeriod(week.fromIso, week.toIso, 1) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val tracks by remember(week) { db.trackDao().topForPeriod(week.fromIso, week.toIso, 1) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val artist = artists.firstOrNull()?.artist
    val portrait = artist?.photoUrl ?: artist?.name?.let(fallbackImage)
    HomeSpotlightCard(portrait ?: tracks.firstOrNull()?.track?.coverUrl, artist?.name, portrait, onOpenCharts, height)
}

/** The picture of this week's artist, chosen exactly like [ArtistOfTheWeekCard]; null without listens. */
@Composable
fun rememberArtistOfTheWeekImage(fallbackImage: (artistName: String) -> String? = { null }): String? {
    val db = (LocalContext.current.applicationContext as? NovaStatsApp)?.database ?: return null
    val week = remember(Dates.today()) { Dates.statsRangeFor(Period.WEEKLY) }
    val artists by remember(week) { db.artistDao().topForPeriod(week.fromIso, week.toIso, 1) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val artist = artists.firstOrNull()?.artist ?: return null
    return (artist.photoUrl ?: fallbackImage(artist.name))?.takeIf { it.isNotBlank() }
}

/** "En cours de lecture" when embedded: exactly what the host's mini player shows. */
@Composable
private fun HostNowPlayingCard() {
    val theme = Nova.theme
    val np by com.novastats.app.NovaHost.nowPlaying.collectAsStateWithLifecycle()
    NovaCard {
        val current = np
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoverArt(current?.artworkUrl, current?.title ?: "♪", size = 64)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    if (current == null) {
                        Text("Rien en lecture", color = theme.textSecondary)
                        Text("Lance un titre dans GagMusic", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
                    } else {
                        Text(current.title, color = theme.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(current.artist, color = theme.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (current.album.isNotBlank()) Text(current.album, color = theme.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        Text(if (current.playing) "▶ En lecture" else "⏸ En pause", color = theme.textSecondary, style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (current?.playing == true) {
                    Spacer(Modifier.width(8.dp))
                    EqualizerBars(theme.accent)
                }
            }
            if (current != null && current.durationMs > 0) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { (current.positionMs.toFloat() / current.durationMs).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = theme.primary, trackColor = theme.primary.copy(alpha = 0.15f)
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatClock(current.positionMs), color = theme.textSecondary, style = MaterialTheme.typography.labelSmall)
                    Text(formatClock(current.durationMs), color = theme.textSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun HomeSpotlightCard(artUrl: String?, artistName: String?, artistPhotoUrl: String?, onOpenCharts: () -> Unit, height: androidx.compose.ui.unit.Dp = 178.dp) {
    val theme = Nova.theme
    val shape = Nova.cardShape
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(height)
            .clip(shape)
            .background(Brush.linearGradient(listOf(theme.surface, theme.primary.copy(alpha = 0.45f), theme.secondary.copy(alpha = 0.32f))))
    ) {
        if (!artUrl.isNullOrBlank()) {
            AsyncImage(
                model = artUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to Color.Transparent,
                        0.34f to theme.background.copy(alpha = 0.22f),
                        1f to theme.background.copy(alpha = 0.96f)
                    )
                )
            )
        )
        Box(
            Modifier.align(Alignment.TopStart).padding(14.dp).clip(RoundedCornerShape(50))
                .background(theme.surface.copy(alpha = 0.86f)).padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text("7 JOURS", color = theme.primary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
        }
        if (!artistPhotoUrl.isNullOrBlank() && artistName != null) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(12.dp).size(82.dp).clip(CircleShape)
                    .background(theme.surface).border(2.dp, theme.primary.copy(alpha = 0.9f), CircleShape)
            ) {
                AsyncImage(
                    model = artistPhotoUrl,
                    contentDescription = "Portrait de $artistName",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().padding(3.dp).clip(CircleShape)
                )
            }
        } else if (artistName != null) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(14.dp).clip(RoundedCornerShape(50))
                    .background(theme.surface.copy(alpha = 0.90f)).padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text("Photo à enrichir", color = theme.textSecondary, style = MaterialTheme.typography.labelSmall)
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(
                if (artistName != null) "ARTISTE DE LA SEMAINE" else "TA SEMAINE EN MUSIQUE",
                color = theme.primary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black, letterSpacing = 1.sp
            )
            Text(
                artistName ?: "Ton univers musical",
                color = theme.text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Row(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (artistName != null) "Au sommet de tes écoutes" else "Tes artistes et titres prennent vie ici",
                    color = theme.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Voir les charts →", color = theme.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(onClick = onOpenCharts)
                )
            }
        }
    }
}

@Composable
private fun HomeQuickActions(onOpenTab: (NovaTab) -> Unit) {
    val theme = Nova.theme
    val actions = listOf(
        "Stats" to NovaTab.STATS,
        "Certifs" to NovaTab.CERTIFICATIONS,
        "Records" to NovaTab.RECORDS
    )
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        actions.forEach { (label, tab) ->
            Row(
                Modifier.clip(RoundedCornerShape(18.dp)).background(theme.surface.copy(alpha = 0.92f))
                    .clickable { onOpenTab(tab) }.padding(horizontal = 13.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(tab.icon, contentDescription = null, tint = theme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text(label, color = theme.text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/* ---------- Modèles d'affichage ---------- */

private data class HomeWeekHero(val artworkUrl: String?, val artistName: String?, val artistPhotoUrl: String?)

private data class NewsItem(
    val at: Long,
    val emoji: String,
    val headline: String,
    val subject: String,
    val target: DetailTarget?,
    val tab: NovaTab,
    val reviewTrackId: Long? = null
)

private data class Upcoming(
    val title: String, val kind: String, val next: Certification, val plays: Int, val need: Int, val base: Int,
    val coverUrl: String?, val target: DetailTarget
) {
    val remaining: Int get() = (need - plays).coerceAtLeast(0)
    val ratio: Float get() = if (need > base) ((plays - base).toFloat() / (need - base)).coerceIn(0f, 1f) else 0f
}

private data class RecordItem(val emoji: String, val title: String, val detail: String, val date: String)

/* ---------- Helpers ---------- */

private fun formatClock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.FRANCE, "%d:%02d", s / 60, s % 60)
}

/** "il y a 3h", "il y a 2 j", "à l'instant". */
fun elapsedLabel(deltaMs: Long): String {
    val m = deltaMs / 60_000
    return when {
        m < 1 -> "à l'instant"
        m < 60 -> "il y a ${m} min"
        m < 60 * 24 -> "il y a ${m / 60}h"
        m < 60 * 24 * 30 -> "il y a ${m / (60 * 24)} j"
        else -> "il y a ${m / (60 * 24 * 30)} mois"
    }
}

private fun shortDate(iso: String): String = runCatching {
    Dates.parse(iso).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.FRANCE))
}.getOrDefault(iso)

private fun hofEntryLabel(type: String) = when (type) {
    "DIRECT_DEBUT" -> "Direct #1"
    "LONG_RUN" -> "Long run"
    "TRIPLE_DEBUT" -> "Triple début"
    "ALL_KILL" -> "All-kill"
    "LEGENDARY_RUN" -> "Run légendaire"
    else -> type
}

/**
 * 📊 Sept barres, une par jour (les journées sans écoute n'existent pas en base : on les complète à 0).
 * Un appui sur un jour affiche son nombre d'écoutes au-dessus de sa barre (aujourd'hui par défaut) ;
 * la colonne active est cerclée d'un fond léger pour montrer qu'elle est sélectionnée.
 */
@Composable
private fun WeekSparkline(stats: List<DailyStatsEntity>, todayIso: String, theme: NovaTheme) {
    val byDate = stats.associateBy { it.date }
    val dayFmt = java.time.format.DateTimeFormatter.ofPattern("EEE", Locale.FRANCE)
    val days = (0L..6L).map { off ->
        val iso = Dates.today().minusDays(6 - off).format(Dates.ISO)
        iso to (byDate[iso]?.playCount ?: 0)
    }
    val max = days.maxOf { it.second }.coerceAtLeast(1)
    var selected by remember { mutableIntStateOf(6) }  // aujourd'hui, pour que le chiffre soit là tout de suite
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        days.forEachIndexed { idx, (iso, plays) ->
            val frac = plays.toFloat() / max
            val on = idx == selected
            Column(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (on) theme.primary.copy(alpha = 0.10f) else Color.Transparent)
                    .clickable { selected = idx }
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Emplacement réservé : le compteur apparaît sans faire sauter la mise en page.
                Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.BottomCenter) {
                    if (on) Text(formatCount(plays), color = theme.text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
                Box(
                    Modifier.fillMaxWidth()
                        .height((6 + (frac * 44).toInt()).dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (iso == todayIso) theme.primary else theme.primary.copy(alpha = 0.25f + 0.45f * frac))
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    runCatching { Dates.parse(iso).format(dayFmt).take(2) }.getOrDefault(""),
                    color = if (on) theme.primary else if (iso == todayIso) theme.primary else theme.textSecondary,
                    style = MaterialTheme.typography.labelSmall, fontWeight = if (on || iso == todayIso) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
    }
}

/** 🎚️ Trois barres qui pulsent pendant la lecture — le signe visuel que l'app « entend » ta musique. */
@Composable
private fun EqualizerBars(color: Color) {
    Row(
        Modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom
    ) {
        for (i in 0 until 3) {
            val transition = rememberInfiniteTransition(label = "eq$i")
            val f by transition.animateFloat(
                initialValue = 0.25f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(420 + i * 160, easing = LinearEasing), RepeatMode.Reverse),
                label = "eqh$i"
            )
            Box(
                Modifier.width(3.dp)
                    .height((4 + f * 12).dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(color)
            )
        }
    }
}

/** Nom lisible de l'application source (package → nom). */
fun sourceAppName(pkg: String?): String = when (pkg) {
    null -> "—"
    "com.spotify.music" -> "Spotify"
    "com.google.android.apps.youtube.music" -> "YouTube Music"
    "com.google.android.youtube" -> "YouTube"
    "com.apple.android.music" -> "Apple Music"
    "deezer.android.app" -> "Deezer"
    "com.soundcloud.android" -> "SoundCloud"
    "com.amazon.mp3" -> "Amazon Music"
    "com.aspiro.tidal" -> "TIDAL"
    "com.shazam.android" -> "Shazam"
    "com.maxmpz.audioplayer" -> "Poweramp"
    else -> pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
}


/* ---------- Accueil vide — premier contact (avant la première écoute) ---------- */
@Composable
private fun FirstContactHome(onOpenSettings: () -> Unit) {
    val theme = Nova.theme
    val context = LocalContext.current
    var listenerOk by remember { mutableStateOf(com.novastats.app.service.NovaListenerService.isEnabled(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { listenerOk = com.novastats.app.service.NovaListenerService.isEnabled(context); onPauseOrDispose { } }
    val float by androidx.compose.animation.core.rememberInfiniteTransition(label = "fc").animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(2400), androidx.compose.animation.core.RepeatMode.Reverse), label = "fca")
    val beat by androidx.compose.animation.core.rememberInfiniteTransition(label = "hb").animateFloat(0.3f, 0.9f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(700), androidx.compose.animation.core.RepeatMode.Reverse), label = "hba")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        SectionTitle("🎵 En cours de lecture")
        NovaCard {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("🎧 En attente de ta première écoute…", color = theme.text, fontWeight = FontWeight.SemiBold)
                        Text("Lance ta musique et regarde la magie opérer", color = theme.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    listOf("♪", "♫", "♬").forEachIndexed { i, n -> Text(n, color = theme.primary.copy(alpha = 0.4f + 0.6f * ((float + i * 0.33f) % 1f)), fontSize = (16 + 6 * ((float + i * 0.5f) % 1f)).sp, modifier = Modifier.padding(start = 6.dp, bottom = (10 * ((float + i * 0.33f) % 1f)).dp)) }
                }
            }
        }
        SectionTitle("📊 Aujourd'hui")
        NovaCard {
            Column(Modifier.padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    listOf("🎵 0", "⏱️ 0:00", "🎤 0", "💿 0").forEach { Text(it, color = theme.textSecondary.copy(alpha = 0.6f), fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                }
                Text("Tout commence ici ✨", color = theme.textSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp).fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        SectionTitle("🎯 Première mission")
        NovaCard {
            Column(Modifier.padding(16.dp)) {
                Text("🎵 Écoute ta première chanson", color = theme.text, fontWeight = FontWeight.SemiBold)
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFE74C3C).copy(alpha = beat * 0.35f)))
                    Spacer(Modifier.width(10.dp))
                    Text("0/1", color = theme.textSecondary, fontWeight = FontWeight.Bold)
                }
                Text("Récompense : 🏆 Premier Scrobble", color = Color(0xFFFFD700), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                Text("📎 Spotify · YouTube Music · Deezer · Apple Music · ou autre 🎶", color = theme.textSecondary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
        SectionTitle("🔥 Streak")
        NovaCard {
            Column(Modifier.padding(16.dp)) {
                Text("🔥 0 jour", color = Color(0xFFE74C3C), fontWeight = FontWeight.Black, fontSize = 22.sp)
                Text("Ton premier jour commence dès ta première écoute", color = theme.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(18.dp)).background(theme.primary.copy(alpha = 0.14f))
                .clickable(onClick = onOpenSettings).padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(NovaTab.SETTINGS.icon, contentDescription = null, tint = theme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(if (listenerOk) "Ouvrir les réglages" else "Activer la détection", color = theme.primary, fontWeight = FontWeight.Bold)
                Text("Service, autorisations et import d'historique", color = theme.textSecondary, style = MaterialTheme.typography.labelSmall)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            if (listenerOk) "🟢 Service actif — En écoute" else "🔴 Détection inactive — autorise l'accès aux notifications dans ⚙️",
            color = if (listenerOk) Color(0xFF2ECC71) else Color(0xFFE74C3C), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Text("Tu as déjà un historique ? Importe ton backup JSON depuis ⚙️ → Données.", color = theme.textSecondary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
