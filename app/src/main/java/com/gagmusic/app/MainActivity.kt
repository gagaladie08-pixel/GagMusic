package com.gagmusic.app

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.util.Rational
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalConfiguration
import com.gagmusic.app.ui.screens.FloatingPlayer
import com.gagmusic.app.ui.playerVisible
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import android.app.RecoverableSecurityException
import com.gagmusic.app.clips.ClipSession
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.luminance
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagmusic.app.data.ArtistNote
import com.gagmusic.app.data.Track
import com.gagmusic.app.playback.PlayerPrefs
import com.gagmusic.app.ui.GagApp
import com.novastats.app.ui.navigation.PendingNav
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

private const val PIP_CONTROL = "com.gagmusic.app.PIP_CONTROL"

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private var imageKind: String? = null
    private var imageId: String? = null
    private var deleting = arrayListOf<String>()
    private var legacyDeleted = 0
    private val inPip = mutableStateOf(false)
    private val inSmallScreen = mutableStateOf(false)
    private val pipControls = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra("control", -1)) { 0 -> vm.previous(); 1 -> vm.toggle(); 2 -> vm.forward() }
        }
    }
    private val audioPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.repository.refresh()
        if (!granted) vm.message("Accès refusé. Vos fichiers restent privés ; vous pouvez autoriser la musique depuis les réglages Android.")
    }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.message(if (granted) "Notifications de lecture autorisées" else "Notifications refusées · la lecture locale reste accessible")
    }
    private val legacyWrite = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) deleteLegacy() else { deleting.clear(); vm.message("Autorisation d’écriture refusée. Aucun fichier supprimé.") }
    }
    private val systemDelete = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            if (Build.VERSION.SDK_INT >= 30) {
                val ids = deleting.toList(); deleting.clear()
                lifecycleScope.launch {
                    val removed = withContext(Dispatchers.IO) { ids.count { id -> runCatching { contentResolver.query(Uri.parse(id), arrayOf("_id"), null, null, null)?.use { !it.moveToFirst() } ?: true }.getOrDefault(false) } }
                    finishDeletion(removed, ids.size - removed)
                }
            } else deleteLegacy()
        } else { deleting.clear(); vm.repository.refresh(); vm.message("Demande de suppression annulée. Aucune réussite globale annoncée.") }
    }
    private val imagePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val kind = imageKind; val id = imageId
        imageKind = null; imageId = null
        if (uri != null && kind != null && id != null) lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { copyImage(uri, "$kind:$id") } }
            result.onSuccess { localUri ->
                if (kind == "artist") vm.saveArtistPortrait(id, localUri, "Image importée volontairement depuis le téléphone ; droits à conserver par l’utilisateur.")
                else vm.repository.data.value.playlists.find { it.id == id }?.let { vm.savePlaylist(it.copy(cover = localUri)) }
                vm.message("Image copiée dans GagMusic pour rester disponible hors ligne")
            }.onFailure { vm.message("Image impossible à importer. Choisissez une image locale lisible.") }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        imageKind = savedInstanceState?.getString("image_kind")
        imageId = savedInstanceState?.getString("image_id")
        deleting = savedInstanceState?.getStringArrayList("deleting") ?: arrayListOf()
        legacyDeleted = savedInstanceState?.getInt("legacy_deleted") ?: 0
        enableEdgeToEdge()
        PendingNav.handle(intent)
        inSmallScreen.value = isInMultiWindowMode
        handleInvite(intent)
        setContent {
            val theme by vm.themes.state.collectAsStateWithLifecycle()
            // Read during composition, not only inside SideEffect, so a theme
            // change also updates system bar contrast without recreating the activity.
            val lightBars = theme.universe.background.luminance() > .5f
            SideEffect { applySystemBars(lightBars) }
            // Kept aside while the window is tiny, so the screens come back as they were.
            val screens = rememberSaveableStateHolder()
            val size = LocalConfiguration.current
            // The phone's reduced window (about 60 % of the screen) or split screen. Without a
            // track there is nothing to follow, so the app stays usable to pick one.
            val hasTrack by remember { vm.playback.map { it.currentId != null }.distinctUntilChanged() }
                .collectAsStateWithLifecycle(initialValue = false)
            // A clip has its own floating window, drawn by GagApp: the lyrics one stays out of its way.
            val small = !ClipSession.inPictureInPicture &&
                (inPip.value || (inSmallScreen.value && ClipSession.current == null && hasTrack && PlayerPrefs(this).floatingLyrics))
            if (small) FloatingPlayer(vm, showControls = !inPip.value)
            else com.gagmusic.app.ui.onboarding.OnboardingGate(vm, { audioPermission.launch(vm.repository.audioPermission()) }) { screens.SaveableStateProvider("app") { GagApp(vm, { audioPermission.launch(vm.repository.audioPermission()) }, ::requestNotifications,
                { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }, ::requestDeletion,
                { kind, id -> imageKind = kind; imageId = id; imagePicker.launch(arrayOf("image/*")) }) } }
        }
        ContextCompat.registerReceiver(this, pipControls, IntentFilter(PIP_CONTROL), ContextCompat.RECEIVER_NOT_EXPORTED)
        // Keeps the pause/play icon and the auto-enter rule in step with the player.
        lifecycleScope.launch { vm.playback.map { it.playing }.distinctUntilChanged().collect { updatePip() } }
        lifecycleScope.launch { androidx.compose.runtime.snapshotFlow { playerVisible.value }.collect { updatePip() } }
    }
    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        inSmallScreen.value = isInMultiWindowMode
    }
    override fun onStop() {
        // A clip is for watching: it stops once nothing shows it.
        if (!isChangingConfigurations) ClipSession.pause()
        super.onStop()
    }
    override fun onDestroy() {
        if (isFinishing) ClipSession.close()
        unregisterReceiver(pipControls)
        super.onDestroy()
    }
    private fun pipWanted() = PlayerPrefs(this).floatingLyrics && playerVisible.value && vm.playback.value.playing &&
        packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    private fun pipParams(): PictureInPictureParams {
        fun action(code: Int, icon: Int, label: String) = RemoteAction(Icon.createWithResource(this, icon), label, label,
            PendingIntent.getBroadcast(this, code, Intent(PIP_CONTROL).setPackage(packageName).putExtra("control", code),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        val playing = vm.playback.value.playing
        val builder = PictureInPictureParams.Builder().setAspectRatio(Rational(1, 1)).setActions(listOf(
            action(0, android.R.drawable.ic_media_previous, "Précédent"),
            action(1, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, if (playing) "Pause" else "Lecture"),
            action(2, android.R.drawable.ic_media_next, "Suivant"),
        ))
        if (Build.VERSION.SDK_INT >= 31) builder.setAutoEnterEnabled(pipWanted())
        return builder.build()
    }
    private fun updatePip() { runCatching { setPictureInPictureParams(pipParams()) } }
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Leaving the app while a clip plays keeps it in a small floating window.
        if (Build.VERSION.SDK_INT >= 26 && ClipSession.playing) {
            ClipSession.inPictureInPicture = true
            val entered = runCatching {
                enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
            }.getOrDefault(false)
            if (!entered) ClipSession.inPictureInPicture = false
        } else if (Build.VERSION.SDK_INT < 31 && pipWanted()) runCatching { enterPictureInPictureMode(pipParams()) }
    }
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        val clip = ClipSession.inPictureInPicture
        ClipSession.inPictureInPicture = clip && isInPictureInPictureMode
        inPip.value = !clip && isInPictureInPictureMode
    }
    private fun handleInvite(intent: Intent?) {
        val code = com.gagmusic.app.data.PartyInvite.codeIn(intent?.dataString ?: return) ?: return
        com.gagmusic.app.data.PartyInvite.code.value = code
        intent.data = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // A Stats notification (new certification, weekly charts…) opens the Stats tab on the right page.
        PendingNav.handle(intent)
        handleInvite(intent)
    }
    override fun onResume() {
        super.onResume()
        // The Stats tab checks its own background work each time the app comes back.
        // Coming back from another app must not re-scan the whole library: the index
        // persisted on the previous run is already on screen, and real file changes still
        // arrive through the ContentObserver. Only a scan older than a minute is worth it.
        vm.repository.refreshIfStale()
        applySystemBars(vm.themes.state.value.universe.background.luminance() > .5f)
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applySystemBars(vm.themes.state.value.universe.background.luminance() > .5f)
    }
    private fun applySystemBars(light: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("image_kind", imageKind); outState.putString("image_id", imageId); outState.putStringArrayList("deleting", deleting); outState.putInt("legacy_deleted", legacyDeleted)
        super.onSaveInstanceState(outState)
    }
    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        else vm.message("Les notifications de lecture sont gérées dans les paramètres Android de GagMusic.")
    }
    private fun requestDeletion(tracks: List<Track>) {
        if (deleting.isNotEmpty()) return vm.message("Une demande de suppression est déjà en cours.")
        deleting = ArrayList(tracks.map { it.id }); legacyDeleted = 0
        if (deleting.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching { val request = MediaStore.createDeleteRequest(contentResolver, deleting.map(Uri::parse)); systemDelete.launch(IntentSenderRequest.Builder(request.intentSender).build()) }
                .onFailure { deleting.clear(); vm.message("Android ne permet pas cette suppression. Essayez une sélection plus petite ou utilisez votre gestionnaire de fichiers.") }
        } else if (Build.VERSION.SDK_INT <= 28 && ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) legacyWrite.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        else deleteLegacy()
    }
    private fun deleteLegacy() {
        lifecycleScope.launch {
            var failed = 0
            while (deleting.isNotEmpty()) {
                val id = deleting.first()
                val result = withContext(Dispatchers.IO) { runCatching { contentResolver.delete(Uri.parse(id), null, null) } }
                val error = result.exceptionOrNull()
                if (Build.VERSION.SDK_INT == 29 && error is RecoverableSecurityException) {
                    runCatching { systemDelete.launch(IntentSenderRequest.Builder(error.userAction.actionIntent.intentSender).build()) }.onFailure { deleting.clear(); vm.message("Autorisation de suppression indisponible.") }
                    return@launch
                }
                if ((result.getOrNull() ?: 0) > 0) legacyDeleted++ else failed++
                deleting.removeAt(0)
            }
            finishDeletion(legacyDeleted, failed)
        }
    }
    private fun finishDeletion(removed: Int, failed: Int) {
        vm.repository.refresh()
        vm.message("$removed fichier(s) supprimé(s)${if (failed > 0) " · $failed non supprimé(s) ou non vérifiable(s)" else ""}. Les références de playlists et événements historiques sont conservés.")
    }
    private fun copyImage(uri: Uri, key: String): String {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
        require(options.outWidth > 0 && options.outHeight > 0)
        var sample = 1
        while (options.outWidth / sample > 1600 || options.outHeight / sample > 1600) sample *= 2
        val bitmap = contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: error("Image illisible")
        val folder = File(filesDir, "images").apply { mkdirs() }
        val name = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        val destination = File(folder, "$name-${System.currentTimeMillis()}.jpg")
        try { destination.outputStream().use { require(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) } } finally { bitmap.recycle() }
        return Uri.fromFile(destination).toString()
    }
}
