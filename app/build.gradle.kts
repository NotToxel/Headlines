plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "uk.headlines.app"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "nottoxel.headlines"
        minSdk = 26
        targetSdk = 37
        versionCode = 11
        versionName = "0.10.0"
    }

    signingConfigs.named("debug") {
        val previousKey = rootProject.file("build/debug.keystore")
        if (previousKey.isFile) storeFile = previousKey
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.activity.compose)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    testImplementation(libs.junit)
}


