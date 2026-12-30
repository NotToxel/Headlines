package uk.headlines.app

import androidx.core.content.edit
import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipInputStream

private const val PACK = "english-20230626"
private val entries = mapOf(
    "tokens.txt" to (5048 to "49e3c2646595fd907228b3c6787069658f67b17377c60aeb8619c4551b2316fb"),
    "encoder-epoch-99-avg-1.int8.onnx" to (68778564 to "52a48f46c17b19a36fe3927c4d59479bb16eeb2493313ed82c4bf775c2cb8bc8"),
    "decoder-epoch-99-avg-1.int8.onnx" to (1307236 to "783cd6b23b8db8e14a43804ecf972ae96e71499cce799e334ab95c961800d797"),
    "joiner-epoch-99-avg-1.int8.onnx" to (259335 to "48de5d6467a2ab1e72cb5c4d828330be06524d877bc458118b6a4198ca031357")
)

internal fun speechFolder(context: Context) = File(context.noBackupFilesDir, PACK)

// Only publish complete, verified data. Never extract an arbitrary archive path or executable.
internal fun unpackSpeech(input: InputStream, target: File, progress: (Int) -> Unit) {
    val pending = File(target.parentFile, "$PACK.part")
    pending.deleteRecursively()
    check(pending.mkdir())
    try {
        var total = 0
        val expected = entries.values.sumOf { it.first }
        val remaining = entries.toMutableMap()
        val buffer = ByteArray(65536)
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val name = zip.nextEntry?.name ?: break
                val (size, hash) = requireNotNull(remaining.remove(name))
                val digest = MessageDigest.getInstance("SHA-256")
                var count = 0
                File(pending, name).outputStream().buffered().use { out ->
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        count += n
                        require(count <= size)
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                        total += n
                        progress((total * 99L / expected).toInt())
                    }
                }
                require(count == size && digest.digest().joinToString("") { "%02x".format(it) } == hash)
            }
        }
        require(remaining.isEmpty())
        Files.move(pending.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
    } finally {
        pending.deleteRecursively()
    }
}

internal enum class PackStatus { Checking, Missing, Installing, Installed, Failed, Removing }
internal data class PackState(val status: PackStatus = PackStatus.Checking, val progress: Int = 0)

internal object SpeechPack {
    val state = MutableStateFlow(PackState())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    fun check(context: Context) {
        if (state.value.status != PackStatus.Checking || job?.isActive == true) return
        val app = context.applicationContext
        job = scope.launch {
            val folder = speechFolder(app)
            val valid = entries.all { (name, spec) -> File(folder, name).length() == spec.first.toLong() }
            state.value = PackState(if (valid) PackStatus.Installed else PackStatus.Missing)
        }
    }

    fun change(context: Context, remove: Boolean, file: android.net.Uri? = null) {
        if (job?.isActive == true || ReadingService.state.value.running) return
        if (remove != (state.value.status == PackStatus.Installed)) return
        val app = context.applicationContext
        state.value = PackState(if (remove) PackStatus.Removing else PackStatus.Installing)
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val folder = speechFolder(app)
                check(folder.deleteRecursively())
                fun install(input: InputStream) {
                    input.use { stream ->
                        unpackSpeech(stream, folder) {
                            ensureActive()
                            state.value = PackState(PackStatus.Installing, it)
                        }
                    }
                }
                if (file != null) {
                    install(requireNotNull(app.contentResolver.openInputStream(file)))
                } else if (!remove) {
                    val url = URL("https://github.com/NotToxel/Headlines/releases/download/main-apk/$PACK.zip")
                    val connection = url.openConnection() as HttpURLConnection
                    try {
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        require(connection.responseCode == 200 && connection.url.protocol == "https")
                        install(connection.inputStream)
                    } finally { connection.disconnect() }
                }
                app.getSharedPreferences("reading_preferences", Context.MODE_PRIVATE).edit {
                    putBoolean("english_speech", !remove)
                }
                state.value = PackState(if (remove) PackStatus.Missing else PackStatus.Installed)
            } catch (cancelled: CancellationException) {
                state.value = PackState(PackStatus.Missing)
                throw cancelled
            } catch (_: Exception) {
                state.value = PackState(PackStatus.Failed)
            }
        }
        job?.invokeOnCompletion { error ->
            if (error is CancellationException) state.value = PackState(PackStatus.Missing)
        }
        job?.start()
    }

    fun cancel() { job?.cancel() }
}
