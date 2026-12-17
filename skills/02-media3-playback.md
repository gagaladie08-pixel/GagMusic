# Skill 02 — Lecture audio avec Media3 / ExoPlayer

> **Bugs couverts :** lecteur qui ne reprend pas après un appel, musique qui continue par-dessus une autre app, service tué en arrière-plan, boutons de notification qui ne répondent pas, seek qui saute.

## Le modèle à respecter : ExoPlayer + MediaSessionService

GagMusic utilise **Media3** (`media3-exoplayer`, `media3-session`). La règle absolue :

> **Le player vit dans un `MediaSessionService`, jamais dans une Activity.**

```kotlin
// ✅ Structure correcte
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).build()
        mediaSession = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = mediaSession

    override fun onDestroy() {
        mediaSession?.run { player.release(); release(); mediaSession = null }
        super.onDestroy()
    }
}
```

## Les 6 bugs classiques et leur correctif

### Bug 1 — La musique ne s'arrête pas quand on débranche le casque

**Cause :** absence de gestion du focus audio.

```kotlin
// ✅ Correctif : demander le focus, se mettre en pause si on le perd
private val audioAttributes = AudioAttributes.Builder()
    .setUsage(C.USAGE_MEDIA)
    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
    .build()

player.setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
```

`handleAudioFocus = true` fait TOUT : pause sur appel, duck sur notification, reprise après l'appel.

### Bug 2 — La lecture continue après un appel téléphonique

Même correctif que le bug 1. **Ne jamais** gérer le focus à la main sans `handleAudioFocus`.

### Bug 3 — Le service est tué et la musique s'arrête

```xml
<!-- ✅ AndroidManifest : déclarer le service en foreground -->
<service
    android:name=".playback.PlaybackService"
    android:foregroundServiceType="mediaPlayback"
    android:exported="true">
    <intent-filter>
        <action android:name="androidx.media3.session.MediaSessionService" />
    </intent-filter>
</service>
```

```kotlin
// ✅ Et démarrer le foreground correctement
val player = ExoPlayer.Builder(this)
    .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
    .setHandleAudioBecomingNoisy(true)   // pause au débranchement
    .build()
```

### Bug 4 — `handleAudioBecomingNoisy` oublié → la musique gueule dans le métro

`setHandleAudioBecomingNoisy(true)` = pause automatique quand le casque est débranché. **Une ligne, un bug entier.**

### Bug 5 — Seek imprécis / sauts

```kotlin
// ❌ FAUX : seek pendant un buffering
player.seekTo(position)

// ✅ JUSTE : vérifier l'état
if (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING) {
    player.seekTo(position)
}
```

### Bug 6 — La notification ne se met pas à jour

```kotlin
// ✅ MediaSession propage automatiquement les métadonnées
val mediaItem = MediaItem.Builder()
    .setMediaId(track.id)
    .setUri(track.uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(track.artworkUri)   // ← sinon pas de pochette
            .build()
    )
    .build()
```

## Règles GagMusic

| # | Règle |
|---|---|
| P1 | Le player est **exclusivement** dans `PlaybackService`. Aucune Activity ne crée d'`ExoPlayer`. |
| P2 | `setAudioAttributes(..., handleAudioFocus = true)` **obligatoire**. |
| P3 | `setHandleAudioBecomingNoisy(true)` **obligatoire**. |
| P4 | `MEDIA3` : toujours `MediaItem` avec `MediaMetadata` complète (titre + artiste + pochette). |
| P5 | `player.release()` dans `onDestroy()` du service. Une fuite = ANR. |
| P6 | La position est sauvegardée **toutes les 5 s** et sur `onPause`, pas seulement à la fermeture. |
| P7 | Une erreur de lecture (`Player.Listener.onPlayerError`) ne doit **jamais** bloquer la file : passer au suivant + log. |

## Test qui prouve que c'est bon

```kotlin
@Test
fun `player pauses on audio focus loss`() {
    val player = FakeExoPlayer()
    player.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
    assertFalse(player.playWhenReady)
}

@Test
fun `player skips to next on playback error`() = runTest {
    val controller = PlaybackController(fakePlayer, fakeQueue)
    fakePlayer.simulateError(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
    assertEquals(1, fakeQueue.currentIndex)
}
```

## Checklist de ce skill

- [ ] Player uniquement dans le service
- [ ] `handleAudioFocus = true`
- [ ] `handleAudioBecomingNoisy(true)`
- [ ] `MediaSessionService` déclaré avec `foregroundServiceType="mediaPlayback"`
- [ ] `MediaMetadata` complète (pochette incluse)
- [ ] Position sauvegardée toutes les 5 s
- [ ] Erreur de lecture → passage au suivant, jamais de blocage
