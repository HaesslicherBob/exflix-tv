import java.util.Properties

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
        applicationId = "com.haesslicherbob.exflix"
        minSdk = 23
        targetSdk = 35
        versionCode = 22
        versionName = "2.1.0"
        buildConfigField("String", "DEFAULT_SERVER", "\"http://192.168.1.110:8090\"")
    }

    // Eigener Schlüssel außerhalb des Projekts. Ohne ihn entsteht eine unsignierte Release-Datei.
    val keys = File(System.getProperty("user.home"), "exflix-signatur")
    val signing = Properties().apply { File(keys, "signatur.properties").takeIf { it.exists() }?.reader()?.use(::load) }
    if (signing.containsKey("password")) signingConfigs.create("exflix") {
        storeFile = File(keys, signing.getProperty("storeFile"))
        storePassword = signing.getProperty("password")
        keyAlias = signing.getProperty("keyAlias")
        keyPassword = signing.getProperty("password")
    }
    buildTypes {
        release { signingConfig = signingConfigs.findByName("exflix") }
        debug { applicationIdSuffix = ".debug" }
        // Testvariante neben der Hauptapp: eigene App-ID, Name "Exflix Test", zeigt auf die Testinstanz (Standardadresse; in der App unter Profil → „Server ändern“ umstellbar und gespeichert).
        // Wie "release" gebaut (nicht debuggbar, R8-optimiert; Debug-Builds sind mit Compose spürbar träge),
        // aber mit dem Debug-Schlüssel signiert, damit kein Produktivschlüssel nötig ist.
        create("probe") {
            initWith(getByName("release"))
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".test"
            resValue("string", "app_name", "Exflix Test")
            buildConfigField("String", "DEFAULT_SERVER", "\"http://192.168.1.119:8091\"")
            matchingFallbacks += "release"
        }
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
