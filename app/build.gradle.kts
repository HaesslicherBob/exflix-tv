plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.haesslicherbob.exflix"
    compileSdk = 35

    defaultConfig {
        // Kennung der bisherigen App (0.1.x): Exflix installiert sich als Update darüber.
        applicationId = "com.haesslicherbob.jellyfinnetflixtv"
        minSdk = 23
        targetSdk = 35
        versionCode = 10
        versionName = "1.0.0"
        buildConfigField("String", "DEFAULT_SERVER", "\"http://192.168.1.110:8090\"")
    }

    // Schlüssel der bisherigen App, liegt nicht im Git. Ohne ihn baut Gradle mit dem eigenen Debug-Schlüssel.
    val stable = rootProject.file("keystore.jks")
    if (stable.exists()) signingConfigs.create("stable") {
        storeFile = stable
        storePassword = "android"
        keyAlias = "androiddebugkey"
        keyPassword = "android"
    }
    buildTypes {
        release { signingConfig = signingConfigs.findByName("stable") ?: signingConfigs.getByName("debug") }
        debug { signingConfig = signingConfigs.findByName("stable") ?: signingConfigs.getByName("debug") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.tv:tv-material:1.0.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("io.coil-kt.coil3:coil-compose:3.1.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.1.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
