plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.unknown.optimizerogg"
    compileSdk = 35
    buildFeatures {
        buildConfig = true
    }
    defaultConfig {
        applicationId = "com.unknown.optimizerogg"
        minSdk = 24
        targetSdk = 35
        versionCode = 6
        versionName = "5.1.0-test"
        buildConfigField("String", "GIT_COMMIT", "\"\${System.getenv(\"GITHUB_SHA\") ?: \"unknown\"}\"")
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.documentfile:documentfile:1.0.1")
}
