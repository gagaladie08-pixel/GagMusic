# Skill 06 — Permissions et stockage

> **Bugs couverts :** bibliothèque vide sans explication, permission refusée = crash, fichiers invisibles sur Android 13+, accès refusé après mise à jour, scan qui ne trouve rien.

## Le vrai problème : 4 régimes de permission selon la version

| Version Android | Permission à demander | Ce qui marche |
|---|---|---|
| ≤ 12 (API ≤ 32) | `READ_EXTERNAL_STORAGE` | Accès à tous les fichiers audio |
| 13 (API 33) | `READ_MEDIA_AUDIO` | Accès granulaire à l'audio |
| 14 (API 34) | `READ_MEDIA_AUDIO` | Idem + `READ_MEDIA_VISUAL_USER_SELECTED` pour les photos |
| 15 (API 35) | `READ_MEDIA_AUDIO` | Idem |

Le manifest de GagMusic déclare déjà les trois. **Le bug n'est pas là — il est dans la gestion du refus.**

## Les 5 bugs classiques

### Bug 1 — Bibliothèque vide sans explication

```
Utilisateur ouvre l'app → écran vide → « Aucune musique trouvée » → il croit qu'il n'a pas de musique
```

**Cause :** la permission a été refusée (ou jamais demandée) et l'écran vide ne distingue pas « pas de permission » de « pas de fichier ».

```kotlin
// ✅ Trois états distincts, jamais confondus
sealed interface LibraryState {
    object PermissionMissing : LibraryState     // → bouton « Autoriser ma musique »
    object Scanning : LibraryState              // → barre de progression
    data class Empty(val reason: String) : LibraryState   // → « Aucun fichier audio trouvé »
    data class Ready(val tracks: List<Track>) : LibraryState
}
```

### Bug 2 — Demander la permission au mauvais moment

```kotlin
// ❌ FAUX : demande au démarrage, avant que l'utilisateur comprenne
override fun onCreate() { requestPermission() }
```

```kotlin
// ✅ JUSTE : demande quand l'utilisateur veut de la musique
Button("Autoriser ma musique") {
    launcher.launch(Manifest.permission.READ_MEDIA_AUDIO)
}
```

### Bug 3 — Refus définitif (ne plus jamais redemander)

```kotlin
// ✅ Après un refus, rediriger vers les réglages
if (!shouldShowRequestPermissionRationale(permission)) {
    // refus définitif
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", packageName, null)).also { startActivity(it) }
}
```

### Bug 4 — Scanner toute la carte SD au lieu de MediaStore

```kotlin
// ✅ MediaStore : rapide, déjà indexé par Android, respecte les permissions
val projection = arrayOf(
    MediaStore.Audio.Media._ID,
    MediaStore.Audio.Media.TITLE,
    MediaStore.Audio.Media.ARTIST,
    MediaStore.Audio.Media.ALBUM,
    MediaStore.Audio.Media.DURATION,
    MediaStore.Audio.Media.DATA,
)
val cursor = contentResolver.query(
    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
    projection, null, null,
    "${MediaStore.Audio.Media.TITLE} ASC"
)
```

### Bug 5 — Fichier devenu inaccessible sans prévenir

```kotlin
// ✅ Une référence peut devenir morte : le dire, ne pas planter
if (!File(track.path).exists()) {
    return TrackAvailability.Missing   // ligne grisée + signalement
}
```

## Règles GagMusic

| # | Règle |
|---|---|
| R1 | **3 états distincts** : permission manquante / scan en cours / aucun fichier. Jamais de confusion. |
| R2 | La permission se demande **sur action utilisateur**, pas au démarrage. |
| R3 | Un **refus définitif** propose un bouton vers les réglages Android. |
| R4 | Le scan passe par **MediaStore**, jamais par un parcours manuel de la carte SD. |
| R5 | Un fichier disparu est **signalé**, pas supprimé silencieusement de la base. |
| R6 | Le **re-scan** est idempotent (`REPLACE` en base, pas de doublons). |
| R7 | Aucune permission inutile dans le manifest (pas de micro, pas de localisation — déjà vrai). |

## Checklist de ce skill

- [ ] Les 3 états de la bibliothèque sont distincts et testés
- [ ] Permission demandée sur action
- [ ] Refus définitif → réglages
- [ ] MediaStore utilisé
- [ ] Fichiers disparus signalés
- [ ] Re-scan sans doublons
- [ ] Aucune permission superflue
