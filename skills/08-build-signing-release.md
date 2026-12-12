# Skill 08 — Build, signature et livraison

> **Bugs couverts (réellement rencontrés) :** APK impossible à installer, clé perdue, « mise à jour refusée », CI bloquée, APK qui n'est pas celui qu'on croit.

## L'histoire vraie qui justifie ce skill

Ce projet a publié un APK **signé avec une clé debug générée sur le runner GitHub Actions**. Cette clé **n'a jamais été sauvegardée**. Conséquence :

- Aucune mise à jour compatible n'est possible
- La CI **bloque** toute nouvelle compilation d'APK
- Résultat : **aucun APK 0.3.0 n'est livrable**, alors que le code est prêt

**C'est un bug de processus, pas de code.** Et c'est évitable en 3 règles.

## Les 3 règles qui empêchent ça

### Règle 1 — Une clé de signature se crée UNE fois, se sauvegarde, ne se perd jamais

```bash
# ✅ Créer la clé de release (une seule fois dans la vie du projet)
keytool -genkeypair -v \
  -keystore gagmusic-release.jks \
  -alias gagmusic \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -storetype PKCS12
```

**Puis immédiatement :**
1. Sauvegarder le `.jks` dans un **gestionnaire de mots de passe** (Bitwarden, 1Password) — **pas** dans le repo
2. Sauvegarder les **mots de passe** séparément
3. Noter l'**empreinte SHA-256** du certificat dans le repo (publique, sans risque)

```bash
# ✅ Empreinte à committer dans le repo
keytool -list -v -keystore gagmusic-release.jks -alias gagmusic | grep SHA256
```

### Règle 2 — La clé passe par les secrets CI, jamais par un fichier commité

```yaml
# ✅ .github/workflows/gagmusic-apk.yml
- name: Restaurer la clé de signature
  env:
    KEYSTORE_BASE64: ${{ secrets.GAGMUSIC_KEYSTORE_BASE64 }}
  run: |
    echo "$KEYSTORE_BASE64" | base64 -d > "$RUNNER_TEMP/gagmusic.jks"
```

```kotlin
// ✅ build.gradle.kts
signingConfigs {
    create("release") {
        val keystorePath = System.getenv("GAGMUSIC_KEYSTORE_PATH")
        if (keystorePath != null) {
            storeFile = file(keystorePath)
            storePassword = System.getenv("GAGMUSIC_STORE_PASSWORD")
            keyAlias = System.getenv("GAGMUSIC_KEY_ALIAS")
            keyPassword = System.getenv("GAGMUSIC_KEY_PASSWORD")
        }
    }
}
```

### Règle 3 — On vérifie l'APK avant de le publier

```bash
# ✅ Toujours vérifier l'empreinte avant de publier
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
sha256sum app-release.apk
```

Et **publier le SHA-256** avec l'APK — l'utilisateur peut vérifier qu'il a le bon fichier.

## Les 4 autres bugs classiques

### Bug 2 — `applicationId` changé → « app non installée »

Changer `applicationId` = **nouvelle application** pour Android. L'ancienne reste installée, les données ne migrent pas.

```kotlin
// ✅ Le changer est une décision, pas un accident
applicationId = "com.gagmusic.app"
```

### Bug 3 — `versionCode` qui ne monte pas

```kotlin
// ✅ Règle : versionCode TOUJOURS croissant, jamais réutilisé
versionCode = 7        // 7 > 6 (Novalisten), donc nouvelle version
versionName = "0.4.0"
```

### Bug 4 — Debug et release avec des réglures différents

```kotlin
// ✅ Le release active minify + shrinkResources, et on TESTE le release
release {
    isMinifyEnabled = true
    isShrinkResources = true
    proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
}
```

**Règle :** un APK release qui n'a jamais été testé n'est pas un APK release.

### Bug 5 — Le README dit une chose, l'APK en fait une autre

Les README de versions précédentes annonçaient des tailles d'APK et des SHA-256 ; certains ne correspondaient plus. **Toute publication est vérifiée automatiquement**, pas à la main.

## Règles GagMusic

| # | Règle |
|---|---|
| B1 | **Une seule** clé de signature, créée une fois, sauvegardée hors repo. |
| B2 | L'empreinte SHA-256 du certificat est **committée** dans le repo. |
| B3 | La clé passe par les **secrets CI**, jamais par un fichier. |
| B4 | `versionCode` **strictement croissant**. |
| B5 | L'APK est **vérifié** (`apksigner verify`) avant publication. |
| B6 | Le **SHA-256** de l'APK est publié avec l'APK. |
| B7 | Le build **release est testé** avant toute publication. |
| B8 | La CI **ne bloque pas** sur une clé manquante : elle compile en debug non signé et le dit. |

## Checklist de ce skill

- [ ] Clé de signature créée et sauvegardée
- [ ] Empreinte SHA-256 dans le repo
- [ ] Secrets CI configurés
- [ ] `versionCode` croissant
- [ ] `apksigner verify` dans la CI
- [ ] SHA-256 publié
- [ ] Release testé
- [ ] Aucun secret dans le repo
