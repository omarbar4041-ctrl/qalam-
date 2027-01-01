plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.qalam.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.qalam.app"
        minSdk = 29
        targetSdk = 35
        versionCode = 128
        versionName = "1.28"
    }
    // one permanent key, kept in a GitHub secret, so every build installs over the last one
    System.getenv("QALAM_KEYSTORE")?.let { path ->
        signingConfigs.getByName("debug") {
            storeFile = file(path)
            storePassword = "qalam-key"
            keyAlias = "qalam"
            keyPassword = "qalam-key"
        }
    }
    // released builds are optimised by Android; signed with the same key so they install over the old ones
    buildTypes { getByName("release") { signingConfig = signingConfigs.getByName("debug"); isMinifyEnabled = false } }
    lint { checkReleaseBuilds = false }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    // guesses where the pen is heading, so the line on screen keeps up with it
    implementation("androidx.input:input-motionprediction:1.0.0")
    // handwriting to typed text, on the device
    implementation("com.google.mlkit:digital-ink-recognition:18.1.0")
    // the document scanner: finds the paper, crops and cleans it, as CamScanner does
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0-beta1")
}
