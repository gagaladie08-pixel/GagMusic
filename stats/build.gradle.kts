import java.util.Properties

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

val novaProperties = Properties().apply {
    val source = listOf(rootProject.file("local.properties"), rootProject.file("../NovaStats/local.properties"))
        .firstOrNull { it.isFile }
    if (source != null) source.inputStream().use { load(it) }
}
fun novaApiKey(name: String): String = "\"" + (System.getenv(name) ?: novaProperties.getProperty(name, ""))
    .trim().replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\""

android {
    namespace = "com.novastats.app"
    compileSdk = 35
    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "VERSION_NAME", "\"0.22.83-gagmusic\"")
        buildConfigField("int", "VERSION_CODE", "144")
        buildConfigField("String", "LASTFM_API_KEY", novaApiKey("LASTFM_API_KEY"))
        buildConfigField("String", "SPOTIFY_CLIENT_ID", novaApiKey("SPOTIFY_CLIENT_ID"))
        buildConfigField("String", "SPOTIFY_CLIENT_SECRET", novaApiKey("SPOTIFY_CLIENT_SECRET"))
        buildConfigField("String", "FANART_API_KEY", novaApiKey("FANART_API_KEY"))
        buildConfigField("String", "GOOGLE_API_KEY", novaApiKey("GOOGLE_API_KEY"))
        buildConfigField("String", "GOOGLE_ENGINE_ID", novaApiKey("GOOGLE_ENGINE_ID"))
        buildConfigField("String", "DISCOGS_TOKEN", novaApiKey("DISCOGS_TOKEN"))
        buildConfigField("String", "THEAUDIODB_API_KEY", novaApiKey("THEAUDIODB_API_KEY"))
        buildConfigField("String", "GENIUS_ACCESS_TOKEN", novaApiKey("GENIUS_ACCESS_TOKEN"))
        buildConfigField("String", "YOUTUBE_API_KEY", novaApiKey("YOUTUBE_API_KEY"))
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // Code repris tel quel de NovaStats : ses avertissements lint anciens ne doivent pas bloquer GagMusic.
    // Le module de l'application (app) garde, lui, un lint strict.
    lint { abortOnError = false; checkReleaseBuilds = false }
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
}

ksp { arg("room.schemaLocation", "$projectDir/schemas"); arg("room.incremental", "true") }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.03.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-text-google-fonts")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    api("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.media3:media3-session:1.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.03.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
