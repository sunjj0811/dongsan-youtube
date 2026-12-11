plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "kr.co.youtubelite"
    compileSdk = 35
    defaultConfig {
        applicationId = "kr.co.youtubelite"
        minSdk = 23
        targetSdk = 28
        versionCode = 26
        versionName = "1.15.0"
        val youtubeApiKey = System.getenv("YOUTUBE_API_KEY") ?: "PUT_YOUTUBE_DATA_API_KEY_HERE"
        buildConfigField("String", "YOUTUBE_API_KEY", "\"$youtubeApiKey\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions { jvmTarget = "11" }
}
dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
}
