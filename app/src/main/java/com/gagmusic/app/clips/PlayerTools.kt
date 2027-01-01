package com.gagmusic.app.clips

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ContentValues
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import android.util.Rational
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gagmusic.app.data.ClipStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun Tool(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(44.dp)) { Icon(icon, label, tint = tint) }
}

@Composable
internal fun MuteTool(tint: Color) =
    Tool(if (ClipSession.muted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp, if (ClipSession.muted) "Remettre le son" else "Couper le son", tint) { ClipSession.toggleMute() }

@Composable
internal fun RotationTool(locked: Boolean, tint: Color, onToggle: () -> Unit) =
    Tool(if (locked) Icons.Outlined.ScreenLockRotation else Icons.Outlined.ScreenRotation, if (locked) "Libérer la rotation" else "Bloquer la rotation", tint, onToggle)

@Composable
internal fun FillTool(tint: Color) =
    Tool(if (ClipSession.fill) Icons.Outlined.FitScreen else Icons.Outlined.AspectRatio, if (ClipSession.fill) "Image entière" else "Remplir l’écran", tint) { ClipSession.fill = !ClipSession.fill }

@Composable
internal fun SpeedTool(tint: Color, onOpen: (Boolean) -> Unit = {}) {
    var open by remember { mutableStateOf(false) }
    fun show(value: Boolean) { open = value; onOpen(value) }
    Box {
        TextButton({ show(true) }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text(if (ClipSession.speed == 1f) "Vitesse" else "${ClipSession.speed}×", color = tint) }
        DropdownMenu(open, { show(false) }) {
            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { value ->
                DropdownMenuItem({ Text("$value×") }, { ClipSession.changeSpeed(value); show(false) })
            }
        }
    }
}

/** Subtitles already inside the video. */
@Composable
internal fun CaptionsDialog(onDone: () -> Unit) {
    val tracks = ClipSession.subtitles()
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Sous-titres") },
        text = {
            if (tracks.isEmpty()) Text("Cette vidéo ne contient pas de sous-titres.")
            else Column(Modifier.verticalScroll(rememberScrollState())) {
                TextButton({ ClipSession.chooseSubtitle(null); onDone() }) { Text("Aucun") }
                tracks.forEach { track ->
                    TextButton({ ClipSession.chooseSubtitle(track); onDone() }) { Text(if (track.chosen) "✓ ${track.label}" else track.label) }
                }
            }
        },
        confirmButton = { TextButton(onDone) { Text("Fermer") } },
    )
}

/** The scissors: saves the picture on screen. Android 10 and later need no permission for this. */
@Composable
internal fun CaptureTool(tint: Color) {
    if (Build.VERSION.SDK_INT < 29) return
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    Tool(Icons.Outlined.ContentCut, "Capturer l’image", tint) {
        val id = ClipSession.current?.id ?: return@Tool
        val at = ClipSession.player?.currentPosition ?: return@Tool
        scope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { saveFrame(context, id, at) }.getOrDefault(false) }
            Toast.makeText(context, if (saved) "Image enregistrée dans Pictures/GagTube" else "Capture impossible.", Toast.LENGTH_SHORT).show()
        }
    }
}

private fun saveFrame(context: Context, id: Long, positionMs: Long): Boolean {
    if (Build.VERSION.SDK_INT < 29) return false
    val retriever = MediaMetadataRetriever()
    val frame = try {
        retriever.setDataSource(context, ClipStore.uri(id))
        retriever.getFrameAtTime(positionMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
    } finally {
        retriever.release()
    } ?: return false
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "GagTube_${System.currentTimeMillis()}.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/GagTube")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    val written = runCatching { resolver.openOutputStream(uri)?.use { frame.compress(Bitmap.CompressFormat.JPEG, 95, it) } == true }.getOrDefault(false)
    if (!written) {
        resolver.delete(uri, null, null)
        return false
    }
    resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    return true
}

/** The small window above the other applications. */
@Composable
internal fun FloatTool(tint: Color) {
    val context = LocalContext.current
    val activity = context as? Activity ?: return
    if (Build.VERSION.SDK_INT < 26 || !context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
    Tool(Icons.Outlined.PictureInPictureAlt, "Fenêtre flottante", tint) {
        ClipSession.inPictureInPicture = true
        val entered = runCatching {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity.enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(if (ClipSession.tallVideo) Rational(9, 16) else Rational(16, 9)).build())
        }.getOrDefault(false)
        if (!entered) {
            ClipSession.inPictureInPicture = false
            Toast.makeText(context, "Fenêtre flottante refusée par Android.", Toast.LENGTH_SHORT).show()
        }
    }
}
