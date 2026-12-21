import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    // the same writing model and file format as the Android app: a notebook is the same folder on both
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
}
compose.desktop {
    application {
        mainClass = "com.qalam.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Qalam"
            packageVersion = "1.0.0"
            windows { menuGroup = "Qalam"; shortcut = true; upgradeUuid = "6f1c2a52-7d44-4f0e-9a52-3a1d6c0b77e1" }
        }
    }
}
