plugins {
    id("com.android.application") version "9.5.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.10"
}

android {
    namespace = "uk.headlines.app"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "uk.nottoxel.headlines"
        minSdk = 26
        targetSdk = 37
        versionCode = 10
        versionName = "0.10"
    }

    signingConfigs.named("debug") {
        val previousKey = file("build/debug.keystore")
        if (previousKey.isFile) storeFile = previousKey
    }

    sourceSets.named("main") {
        manifest.srcFile("AndroidManifest.xml")
        java.directories.add("src")
        kotlin.directories.add("ui")
        res.directories.add("res")
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.ui:ui:1.12.0")
}


