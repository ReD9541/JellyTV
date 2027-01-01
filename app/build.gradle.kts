import java.io.StringReader
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// What makes a build yours: see branding/branding.properties. Another folder can be used with -Pbranding=/path/to/folder
val brandDir = file(providers.gradleProperty("branding").orNull ?: "$rootDir/branding")
val brand = Properties().apply {
    val f = File(brandDir, "branding.properties")
    if (f.exists()) providers.fileContents(layout.projectDirectory.file(f.path)).asText.get().let { load(StringReader(it)) }
}
fun brand(key: String, default: String = "") = brand.getProperty(key)?.trim()?.ifEmpty { null } ?: default

android {
    namespace = "app.jellytv"
    compileSdk = 35

    defaultConfig {
        applicationId = brand("applicationId", "app.jellytv")
        minSdk = 26          // Chromecast with Google TV runs Android 10+ (API 29+)
        targetSdk = 35
        versionCode = 13
        versionName = "1.6.1"
        manifestPlaceholders["appName"] = brand("appName", "JellyTV")
        fun text(name: String, value: String) = buildConfigField("String", name, "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
        text("APP_NAME", brand("appName", "JellyTV"))
        text("SERVER_NAME", brand("serverName"))
        text("TAGLINE", brand("tagline"))
        text("JELLYFIN", brand("jellyfin"))
        text("JELLYSEERR", brand("jellyseerr"))
        text("UPDATES", brand("updates", "https://api.github.com/repos/ReD9541/JellyTV/releases/latest"))
        text("DELETE_ONLY_FOR", brand("deleteOnlyFor"))
        text("STORE", brand("store", "jellytv"))
        buildConfigField("boolean", "TINT_ICON", brand("tintIcon", "false"))
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Debug-signed so the APK installs straight onto the Chromecast via adb / Downloader.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    // Pictures in branding/res replace the ones in the project.
    sourceSets.getByName("release").res.srcDir(File(brandDir, "res"))
    sourceSets.getByName("debug").res.srcDir(File(brandDir, "res"))
    // Files in branding/assets come along too, such as explicit.txt: ids of explicit songs, one per line, for the Explicit songs setting.
    sourceSets.getByName("main").assets.srcDir(File(brandDir, "assets"))
}

dependencies {
    implementation("com.personal.kiku:tv") // The music section; see settings.gradle.kts.

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")

    val media3 = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-session:$media3")
    // Decodes DTS, TrueHD and Dolby sound on the TV itself, so the server doesn't have to convert it. GPL-3.0.
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.5.0+1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.6.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.0")

    testImplementation("junit:junit:4.13.2")
}
