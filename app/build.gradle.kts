plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// GagMusic: signing guard rails removed (they protected the old delivery identity,
// whose debug key was lost). A new package has a new signing identity.
val verifySourcesOnly = System.getenv("GAGMUSIC_VERIFY_SOURCES") == "true"

android {
    namespace = "com.gagmusic.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.gagmusic.app"
        minSdk = 26
        targetSdk = 35
        // 0.5.0 — the five 2026 steps (encoding, repeat cycle, immersive lyrics, queue,
        // persistent index). versionCode must move at least once, otherwise Android
        // refuses to install the new build over the previous one with the same code.
        // 0.6.0 — reorder by drag, search and duplicates in the queue, the rebuilt artist
        // page. Again a new code so it installs over 0.5.5 without uninstalling.
        // 0.7.0 — one scroll position per screen, sorting by plays, the alphabet rail,
        // the selection bar and the compact library header.
        // 0.8.0 — the artists index as rows, a view switch, sorting by plays, and the artist
        // banner that opens on the artwork and folds into one bar under the finger.
        // 0.8.1 — the dense grid at four columns: a fixed badge that answers the active sort,
        // a name that borrows the gutter, and initials where a portrait is missing.
        // 0.8.2 — one view switch that loops rows, 2, 3, 4 columns, then rows, in both indexes.
        // 0.8.3 — the banner keeps its picture and pins once folded; releases sharing a name
        // lead with the year and the title count; the private note block is gone.
        // 0.8.4 — the banner no longer opens on a downward gesture; a release can be renamed
        // and grouped from the fiche; and the library run covers every artist, largest first.
        // 0.8.6 — the mini player takes its colour from the cover, can be scrubbed and put
        // away, and hands the queue back to a headset.
        // 0.8.15 — JSON import/export of listening history and the integrated Listening Party:
        // create/join a session, relay chat and AAC audio, with corrected ADTS decoder setup.
        // 0.8.16 — bound unconfirmed ML Kit model downloads and surface a recoverable timeout.
        // 0.8.17 — only start catalog-wide backfills on request; keep pack downloads alive across screens.
        // 0.8.18 — Nova becomes the Stats tab (GagMusic feeds it every listen), plus a sound report in
        // the Listening Party and an encoder that tries lower bitrates when a phone refuses 256 kbit/s.
        // 0.8.19 — one theme for the whole app: the Stats tab follows the GagMusic choice and back.
        // 0.8.20 — GagMusic describes its theme to every screen the way Nova does (effects, motion, charts).
        // 0.8.21 — Nova's signature effects (glitch, curtain, flash...) play across GagMusic's tabs.
        // 0.8.22 — Nova's tab icons and shapes on the bottom bar, signature effects on the full player.
        // 0.8.23 — Nova's animated ambience on every screen and its artist of the week on the home page.
        // 0.8.24 — Stats without detection, one GagStats header, and Nova's look on the whole app.
        // 0.8.25 — artist photos, artist listen figures and smart playlists read from the Stats tab.
        // 0.8.5 — the fiche is a row of releases and the artist's whole library below it; the
        // participation rule asks who is the main artist; same title and same main artist now
        // merge; and a mis-decoded title can be corrected in bulk.
        // 0.8.26 — home page: resume card, compact library line, configurable sections, room for DJ mixes.
        // 0.8.27 — GagTube: the Vidéo tab, and the videos permission asked from the app.
        // 0.8.28 — GagTube: views of clips only, tab icons, artist separators, a fuller player.
        versionCode = 44
        versionName = "0.8.28"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
    }
    // Public, stable, *test-only* signing key committed on purpose in `signing/`.
    //
    // Until now AGP generated a brand-new debug key on every CI runner, so two builds of
    // the same package had different signatures and Android rejected the update with
    // INSTALL_FAILED_UPDATE_INCOMPATIBLE. A test key is not a secret: its only job is to
    // keep the signature identical between builds. The production key (which does need to
    // stay private) is a separate concern and is not in this repository.
    val testKeystore = rootProject.file("signing/gagmusic-test.p12")
    signingConfigs {
        if (testKeystore.exists()) {
            create("test") {
                storeFile = testKeystore
                storeType = "PKCS12"
                storePassword = "gagmusic-test"
                keyAlias = "gagmusic-test"
                keyPassword = "gagmusic-test"
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }
    buildTypes {
        debug {
            if (testKeystore.exists()) signingConfig = signingConfigs.getByName("test")
        }
        release {
            if (testKeystore.exists()) signingConfig = signingConfigs.getByName("test")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    testOptions { animationsDisabled = true }
    lint { abortOnError = true; checkReleaseBuilds = false }
}

// Canonical Maven Central endpoint; repo1 intermittently returns HTTP 429
// for Robolectric's Android framework checksum downloads on fresh runners.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.03.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-session:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
    // Nova : les statistiques, intégrées comme onglet de GagMusic.
    implementation(project(":stats"))
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.mlkit:translate:17.0.3")
    // Fil Rouge: the two lyric models run on the phone.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("com.google.mlkit:language-id:17.0.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Canonical Maven Central endpoint; repo1 intermittently returns HTTP 429
// for Robolectric's Android framework checksum downloads on fresh runners.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.03.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-session:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.google.mlkit:language-id:17.0.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Source-only mode (CI) never produces a binary. This is a deliberate guard, not a
// leftover of the old signing policy: a source check must not be able to ship an APK.
gradle.taskGraph.whenReady {
    if (!verifySourcesOnly) return@whenReady
    val packaging = Regex("^(assemble.*|install.*|package(Debug|Release)(AndroidTest)?|bundle(Debug|Release)|validateSigning.*)$")
    val found = allTasks.map { it.name }.filter { packaging.matches(it) }
    check(found.isEmpty()) {
        "Mode vérification des sources : génération d'APK/AAB et signature interdites (tâches : ${found.joinToString()})."
    }
}
