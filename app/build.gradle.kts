plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.rustbrowser"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.example.rustbrowser"
        minSdk = 26
        targetSdk = 35
        val build = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionCode = build
        versionName = "0.$build"
    }
    buildTypes {
        release {
            // The app is one Rust library plus the Kotlin glue that wry
            // generates. Shrinking it could remove classes that the glue
            // finds by name, so it stays off.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    // wry's generated Logger.kt reads BuildConfig.DEBUG.
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

// Needed by the Kotlin files that wry generates.
dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
}
