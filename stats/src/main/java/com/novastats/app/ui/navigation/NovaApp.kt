package com.novastats.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.novastats.app.ui.screens.BillboardScreen
import com.novastats.app.ui.screens.HomeScreen
import com.novastats.app.ui.screens.PlaceholderScreen
import com.novastats.app.ui.screens.RecordsScreen
import com.novastats.app.ui.screens.HallOfFameScreen
import com.novastats.app.ui.screens.CertificationsScreen
import com.novastats.app.ui.screens.AwardsScreen
import com.novastats.app.ui.screens.PantheonScreen
import com.novastats.app.ui.screens.SettingsScreen
import com.novastats.app.ui.screens.StatsScreen
import com.novastats.app.ui.theme.Nova
import com.novastats.app.ui.theme.NovaColors
import com.novastats.app.ui.theme.NovaMotion
import com.novastats.app.ui.theme.NovaTabGlyph
import com.novastats.app.ui.theme.ThemeEvents
import com.novastats.app.ui.theme.ThemeFxHost
import com.novastats.app.ui.theme.ThemedTabIcon

/** Les onglets de la barre de navigation supérieure (ordre du cahier des charges). */
enum class NovaTab(
    val route: String,
    val label: String,
    val emoji: String,
    val icon: ImageVector,
    val iconGlyph: NovaTabGlyph
) {
    HOME("home", "Accueil", "🏠", Icons.Filled.Home, NovaTabGlyph.HOME),
    STATS("stats", "Stats", "📊", Icons.Filled.BarChart, NovaTabGlyph.STATS),
    BILLBOARD("billboard", "Billboard", "🏆", Icons.Filled.EmojiEvents, NovaTabGlyph.BILLBOARD),
    RECORDS("records", "Records", "🏅", Icons.Filled.MilitaryTech, NovaTabGlyph.RECORDS),
    CERTIFICATIONS("certifications", "Certifs", "💎", Icons.Filled.Diamond, NovaTabGlyph.CERTIFICATIONS),
    HALL_OF_FAME("hall_of_fame", "Hall of Fame", "🏛️", Icons.Filled.AccountBalance, NovaTabGlyph.HALL_OF_FAME),
    PANTHEON("pantheon", "Panthéon", "👑", Icons.Filled.Star, NovaTabGlyph.PANTHEON),
    AWARDS("awards", "Awards", "🏆", Icons.Filled.WorkspacePremium, NovaTabGlyph.AWARDS),
    SETTINGS("settings", "Réglages", "⚙️", Icons.Filled.Settings, NovaTabGlyph.SETTINGS);
}

/** Tous les onglets du cahier des charges — la barre, placée en haut de l'écran, défile horizontalement. */
private val topTabs = NovaTab.entries

@Composable
fun NovaApp() {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentDestination = backStack?.destination
    val theme = Nova.theme
    var observedRoute by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(currentDestination?.route) {
        val route = currentDestination?.route ?: return@LaunchedEffect
        if (observedRoute != null && observedRoute != route) ThemeEvents.tabChanged()
        observedRoute = route
    }
    // Navigation différée : 🟡 À vérifier ouvre l'Éditeur ; récompenses, Awards et charts ouvrent leur onglet.
    val pending by PendingNav.target.collectAsStateWithLifecycle()
    LaunchedEffect(pending) {
        val target = pending ?: return@LaunchedEffect
        val route = when (target.name) {
            PendingNav.TARGET_REVIEW -> NovaTab.SETTINGS.route
            PendingNav.TARGET_TAB -> NovaTab.entries.firstOrNull { it.route == target.tabRoute }?.route
            else -> null
        }
        if (route != null) navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
        if (target.name != PendingNav.TARGET_REVIEW || route == null) PendingNav.consume()
    }

    var globalSearch by remember { mutableStateOf(false) }
    if (globalSearch) GlobalSearchDialog { globalSearch = false }

    // 🔗 Recalcul des liens & versions en cours (une fois après la mise à jour, ou à la demande) → boîte bloquante
    val relink by com.novastats.app.data.repository.RelinkJob.state.collectAsStateWithLifecycle()
    relink?.let { msg ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            containerColor = theme.surface,
            title = { androidx.compose.material3.Text("🔗 Mise à jour des données", color = theme.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) },
            text = {
                androidx.compose.foundation.layout.Column {
                    androidx.compose.material3.Text("Liens artistes, versions avec invité et remix sont recalculés à partir de tes écoutes. Ça ne prend qu'une fois.", color = theme.textSecondary)
                    androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(12.dp))
                    androidx.compose.material3.LinearProgressIndicator(androidx.compose.ui.Modifier.fillMaxWidth(), color = theme.primary)
                    androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(8.dp))
                    androidx.compose.material3.Text(msg, color = theme.text, style = MaterialTheme.typography.bodySmall)
                }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            val scroll = rememberScrollState()
            val selectedIndex = topTabs.indexOfFirst { tab -> currentDestination?.hierarchy?.any { it.route == tab.route } == true }
            // Garde l'onglet actif visible dans la barre défilante
            val itemPx = with(LocalDensity.current) { 76.dp.toPx() }
            LaunchedEffect(selectedIndex) {
                if (selectedIndex >= 0) scroll.animateScrollTo(((selectedIndex - 2) * itemPx).toInt().coerceAtLeast(0))
            }
            Column(Modifier.fillMaxWidth().background(theme.surface)) {
            // Barre de marque fixe : icône du thème + NOVASTATS + date/heure + 🔍 (ne se replie jamais)
            BrandBar(onSearch = { globalSearch = true })
            Row(
                Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                topTabs.forEach { tab ->
                    val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(76.dp).clip(Nova.chipShape)
                            .background(if (selected) theme.primary.copy(alpha = 0.15f) else Color.Transparent)
                            .clickable {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                            .padding(vertical = 6.dp)
                    ) {
                        ThemedTabIcon(
                            tab.icon,
                            contentDescription = tab.label,
                            selected = selected,
                            glyph = tab.iconGlyph
                        )
                        Text(tab.label, maxLines = 1, style = MaterialTheme.typography.labelSmall, color = if (selected) theme.primary else theme.textSecondary)
                        if (selected && theme.id == "survivor") {
                            Spacer(
                                Modifier.padding(top = 2.dp).width(42.dp).height(2.dp)
                                    .clip(RoundedCornerShape(50.dp))
                                    .background(Brush.horizontalGradient(NovaColors.PrideCycle))
                            )
                        }
                    }
                }
            }
            }
        }
    ) { padding ->
      Column(Modifier.padding(padding)) {
        // Aucune détection à surveiller quand l'application hôte envoie elle-même les écoutes.
        if (!com.novastats.app.NovaHost.embedded) {
        // Bannière 🔴 permanente tant que l'accès aux notifications n'est pas accordé (détection impossible)
        val ctx = LocalContext.current
        var listenerOk by remember { mutableStateOf(com.novastats.app.service.NovaListenerService.isEnabled(ctx)) }
        androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { listenerOk = com.novastats.app.service.NovaListenerService.isEnabled(ctx); onPauseOrDispose { } }
        if (!listenerOk) Row(
            Modifier.fillMaxWidth().background(Color(0xFFE74C3C)).clickable { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("🔴 Détection inactive — NovaStats n'écoute pas. Touche pour autoriser l'accès aux notifications.", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
        }
        // 🟠 Permission OK mais service endormi (pas de battement de cœur) → relance au toucher
        val detection by com.novastats.app.service.DetectionState.state.collectAsStateWithLifecycle()
        val health by com.novastats.app.service.ServiceHealth.state.collectAsStateWithLifecycle()
        var batteryExempt by remember { mutableStateOf(com.novastats.app.service.Watchdog.isBatteryExempt(ctx)) }
        var batteryDismissed by rememberSaveable { mutableStateOf(false) }
        androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { batteryExempt = com.novastats.app.service.Watchdog.isBatteryExempt(ctx); onPauseOrDispose { } }
        if (listenerOk && (!detection.listenerConnected || health.isStale())) Row(
            Modifier.fillMaxWidth().background(Color(0xFFE67E22)).clickable { com.novastats.app.service.Watchdog.revive(ctx, "bannière Accueil") }.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "🟠 Service de détection endormi (dernier signe de vie : ${com.novastats.app.service.ServiceHealth.ago(health.lastHeartbeat)}). Touche pour le relancer.",
                color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f)
            )
        }
        // 🚨 Relances répétées sans reconnexion : le système ne rebranche plus le listener → consigne manuelle
        if (listenerOk && !detection.listenerConnected && health.restarts >= 3) Row(
            Modifier.fillMaxWidth().background(Color(0xFFC0392B)).clickable { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "🚨 Reconnexion bloquée côté système (${health.restarts} relances sans succès). Dans l'écran qui s'ouvre : désactive puis réactive l'accès de NovaStats, puis redémarre le téléphone si besoin.",
                color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f)
            )
        }
        // 🔋 Optimisation batterie active → l'OS peut geler la détection hors de l'app
        if (listenerOk && !batteryExempt && !batteryDismissed) Row(
            Modifier.fillMaxWidth().background(Color(0xFFB7950B)).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "🔋 Optimisation batterie active : Android peut couper la détection quand l'app est fermée. Touche pour l'exclure.",
                color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.weight(1f).clickable {
                    runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:${ctx.packageName}"))) }
                        .onFailure { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }
            )
            Text("  ✕", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.clickable { batteryDismissed = true })
        }
        val wl by (ctx.applicationContext as com.novastats.app.NovaStatsApp).settings.whitelist.collectAsStateWithLifecycle(initialValue = emptySet())
        if (wl.isNotEmpty()) Row(
            Modifier.fillMaxWidth().background(Color(0xFF8E44AD)).clickable {
                navController.navigate(NovaTab.SETTINGS.route) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "🔕 Whitelist active : ${wl.size} app(s) écoutée(s), toutes les autres ignorées. Touche pour gérer.",
                color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f)
            )
        }
        }
        ThemeFxHost(Modifier.weight(1f)) {
        NavHost(
            navController = navController,
            startDestination = NovaTab.HOME.route,
            modifier = Modifier.fillMaxSize(),
            enterTransition = { NovaMotion.enter(theme) },
            exitTransition = { NovaMotion.exit(theme) },
            popEnterTransition = { NovaMotion.enter(theme) },
            popExitTransition = { NovaMotion.exit(theme) }
        ) {
            composable(NovaTab.HOME.route) { HomeScreen(onOpenTab = { navController.navigate(it.route) }) }
            composable(NovaTab.STATS.route) { StatsScreen() }
            composable(NovaTab.BILLBOARD.route) { BillboardScreen() }
            composable(NovaTab.RECORDS.route) { RecordsScreen() }
            composable(NovaTab.CERTIFICATIONS.route) { CertificationsScreen() }
            composable(NovaTab.HALL_OF_FAME.route) { HallOfFameScreen() }
            composable(NovaTab.PANTHEON.route) { PantheonScreen() }
            composable(NovaTab.AWARDS.route) { AwardsScreen() }
            composable(NovaTab.SETTINGS.route) { SettingsScreen() }
        }
        }
      }
    }
}
