plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Only embed a validated commit ID and change marker, never branch names or paths.
val sourceRevision = if (!rootProject.file(".git").exists()) "" else try {
    val status = providers.exec {
        workingDir(rootDir)
        commandLine("git", "--no-optional-locks", "status", "--porcelain=v2", "--branch", "--untracked-files=normal")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().lines()
    val oid = status.firstOrNull { it.startsWith("# branch.oid ") }?.substringAfterLast(' ')
    val modified = status.any { it.isNotBlank() && !it.startsWith("# ") }
    if (oid != null && oid.matches(Regex("[0-9a-f]{40,64}"))) {
        oid.take(12) + if (modified) "-dirty" else ""
    } else ""
} catch (_: GradleException) {
    "" // A Git executable is optional for local builds.
}

android {
    namespace = "uk.headlines.app"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "nottoxel.headlines"
        minSdk = 26
        targetSdk = 37
        versionCode = 52
        versionName = "0.35.0"
        buildConfigField("String", "SOURCE_REVISION", "\"$sourceRevision\"")
    }

    signingConfigs.named("debug") {
        val previousKey = rootProject.file("build/debug.keystore")
        if (previousKey.isFile) storeFile = previousKey
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.genai.prompt)
    implementation(libs.genai.speech)
    implementation(libs.activity.compose)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    testImplementation(libs.junit)
}
