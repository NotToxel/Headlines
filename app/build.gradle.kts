import java.nio.file.StandardCopyOption
import java.nio.file.Files
import java.net.URI
import java.util.HexFormat
import java.security.MessageDigest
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
        versionCode = 70
        versionName = "0.48.2"
        buildConfigField("String", "SOURCE_REVISION", "\"$sourceRevision\"")
    }

    signingConfigs.named("debug") {
        val explicitKey = providers.environmentVariable("HEADLINES_DEBUG_KEYSTORE").orNull
        val sharedKey = File(System.getProperty("user.home"), ".headlines/debug.keystore")
        val legacyKey = rootProject.file("build/debug.keystore")
        when {
            explicitKey != null -> {
                require(explicitKey.isNotBlank() && File(explicitKey).isAbsolute && File(explicitKey).isFile) {
                    "HEADLINES_DEBUG_KEYSTORE must point to an existing absolute debug keystore path."
                }
                storeFile = File(explicitKey)
            }
            sharedKey.isFile -> storeFile = sharedKey
            legacyKey.isFile -> storeFile = legacyKey
        }
    }

    packaging.jniLibs {
        // The Java recognizer loads JNI and ONNX Runtime directly on every supported ABI.
        excludes += setOf("**/libsherpa-onnx-c-api.so", "**/libsherpa-onnx-cxx-api.so")
        useLegacyPackaging = true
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

// GitHub release artifacts are pinned because these builds are not on Maven Central.
val speechCache = gradle.gradleUserHomeDir.resolve("headlines")
fun speechArtifact(name: String, release: String, digest: String): File {
    val target = speechCache.resolve(name)
    fun valid(file: File): Boolean {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
            }
        }
        return HexFormat.of().formatHex(hash.digest()) == digest
    }
    if (target.isFile && valid(target)) return target
    check(!gradle.startParameter.isOffline) { "Missing or invalid cached speech artifact: $name" }
    speechCache.mkdirs()
    val temp = File.createTempFile("speech", ".part", speechCache)
    try {
        val url = URI("https://github.com/k2-fsa/sherpa-onnx/releases/download/" + release).toURL()
        url.openStream().use { input -> temp.outputStream().use { input.copyTo(it) } }
        check(valid(temp)) { "Checksum mismatch: $name" }
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    } finally { temp.delete() }
    return target
}

val speechEngine = providers.provider {
    speechArtifact("sherpa-1.12.20.aar", "v1.12.20/sherpa-onnx-1.12.20.aar",
        "e3905b1258b577d8d374db798618602ceaaff5805cbf9b356ab25267cd98144d")
}
dependencies {
    implementation(files(speechEngine))
    implementation(libs.genai.prompt)
    implementation(libs.genai.speech)
    implementation(libs.activity.compose)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    testImplementation(libs.junit)
}

androidComponents.onVariants(androidComponents.selector().withBuildType("debug")) { variant ->
    variant.outputs.forEach { output ->
        output.outputFileName.set(output.versionName.map { "Headlines-$it.apk" })
    }
}
