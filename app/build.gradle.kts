plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.unknown.optimizerogg"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.unknown.optimizerogg"
        minSdk = 24
        targetSdk = 35
        versionCode = 4
        versionName = "4.0.0"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("dev.ffmpegkit-maintained:ffmpeg-kit-audio:8.1.7")
    implementation("androidx.documentfile:documentfile:1.0.1")
}
