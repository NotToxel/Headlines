package uk.headlines.app

import android.content.Context
import android.content.Intent
import android.media.MediaFormat
import android.os.Bundle
import android.os.Build
import android.speech.RecognitionPart
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.audio.AudioSource
import com.google.mlkit.genai.speechrecognition.*
import java.util.Locale
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import kotlinx.coroutines.*
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

// These are bounded decoder batches, never exposed as chapters or caption boundaries.
internal fun speechWindows(duration: Int, pauses: List<Int>): List<Int> = buildList {
    if (duration <= 0) return@buildList
    add(0)
    while (duration - last() > 30_000) {
        val start = last()
        val cut = pauses.filter { it in start + 17_000..minOf(start + 29_500, duration - 6000) }
            .minByOrNull { kotlin.math.abs(it - start - 24000) }
        add(cut ?: (start + 24000))
    }
}

/** Write one 16 kHz mono file per time range in a single decoder pass. */
private class SpeechPcm(private val files: List<File>, private val starts: List<Int>,
    private val job: Job, private val ready: (Int, Int) -> Unit) : AudioProfile.PcmMeter, Closeable {
    private var part = 0
    private var output = files.first().outputStream().buffered()
    private var next = starts.getOrNull(1)?.times(16) ?: Int.MAX_VALUE
    private val block = ByteArray(8192)
    private var used = 0

    private fun flushBlock() {
        output.write(block, 0, used)
        used = 0
    }

    override fun close() {
        try { flushBlock() } finally { output.close() }
    }

    private var rate = 0
    private var channels = 0
    private var floating = false
    private var phase = 0
    private var total = 0
    private var count = 0
    private var written = 0

    override fun configure(format: MediaFormat) {
        rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        floating = AudioProfile.floatingPcm(format)
        require(rate in 8000..192000 && channels in 1..8)
    }

    override fun add(pcm: ByteBuffer, timeUs: Long) {
        job.ensureActive()
        while (pcm.remaining() >= channels * (if (floating) 4 else 2)) {
            repeat(channels) {
                total += if (floating) (pcm.float.coerceIn(-1f, 1f) * 32767).toInt() else pcm.short.toInt()
                count++
            }
            phase += 16000
            val sample = total / count
            while (phase >= rate) {
                if (written == next) {
                    close()
                    val carry = takeCarry(files[part])
                    ready(part, starts[part + 1] - carry.size / 32)
                    part++
                    output = files[part].outputStream().buffered()
                    output.write(carry)
                    next = starts.getOrNull(part + 1)?.times(16) ?: Int.MAX_VALUE
                }
                require(++written <= 16000 * 7202)
                block[used++] = sample.toByte()
                block[used++] = (sample shr 8).toByte()
                if (used == block.size) flushBlock()
                phase -= rate
                total = 0
                count = 0
            }
        }
    }
}

private typealias Segment = Pair<String, List<Word>>

/** Probe installed models only. Galaxy AI availability does not imply access through ML Kit. */
private suspend fun installedClient(): com.google.mlkit.genai.speechrecognition.SpeechRecognizer? {
    for (mode in listOf(SpeechRecognizerOptions.Mode.MODE_ADVANCED, SpeechRecognizerOptions.Mode.MODE_BASIC)) {
        val client = try {
            SpeechRecognition.getClient(speechRecognizerOptions {
                preferredMode = mode
                locale = Locale.getDefault()
            })
        } catch (_: Exception) { continue }
        try {
            if (withTimeoutOrNull(3500) { client.checkStatus() } == FeatureStatus.AVAILABLE) return client
        } catch (cancelled: CancellationException) {
            client.close()
            throw cancelled
        } catch (_: Exception) { /* Try the next installed engine. */ }
        client.close()
    }
    return null
}

private suspend fun recognizeFile(client: com.google.mlkit.genai.speechrecognition.SpeechRecognizer,
    file: File): List<Segment> = withContext(Dispatchers.IO) {
    val segments = mutableListOf<Segment>()
    val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    AudioSource.fromPfd(descriptor, AudioSource.Mode.ONE_SHOT).use { source ->
        val request = speechRecognizerRequest {
            audioSource = source
            recognitionOptions { enableWordTiming = true }
        }
        client.startRecognition(request).collect { event ->
            when (event) {
                is SpeechRecognizerResponse.FinalTextResponse -> if (event.text.isNotBlank()) {
                    segments.add(event.text to event.wordTimings.orEmpty().map { Word(it.timestampMs, it.text) })
                }
                is SpeechRecognizerResponse.ErrorResponse -> throw event.e
                else -> Unit
            }
        }
    }
    segments
}

internal data class SpeechResult(val rows: List<Cue>, val complete: Boolean)

@RequiresApi(33)
internal suspend fun transcribe(context: Context, input: ParcelFileDescriptor, duration: Int,
    pauses: List<Int>, english: Boolean, cache: ReadingCache, rebuild: Boolean,
    progress: (Int, Int, List<Cue>, Int) -> Unit): SpeechResult = coroutineScope {
    val starts = recognitionWindows(duration, pauses, english)
    val prefix = "speech-${java.util.UUID.randomUUID()}"
    val files = starts.indices.map { File(context.cacheDir, "$prefix-$it.pcm") }
    val ready = files.map { CompletableDeferred<Int>() }
    // Recognition begins as soon as the first file closes, while the decoder writes the rest.
    // Keep at most three closed PCM files ahead of recognition on long recordings.
    val capacity = java.util.concurrent.Semaphore(2)
    val decoder = launch(Dispatchers.IO) {
        ParcelFileDescriptor.AutoCloseInputStream(input).use { audio ->
            SpeechPcm(files, starts, coroutineContext.job) { index, end ->
                ready[index].complete(end)
                while (!capacity.tryAcquire(100, TimeUnit.MILLISECONDS)) ensureActive()
            }.use { meter ->
                AudioProfile.decode(audio, 0, System.nanoTime() + TimeUnit.HOURS.toNanos(5), meter, null, null)
            }
        }
        ready.forEach { it.complete(duration) }
    }
    var client: com.google.mlkit.genai.speechrecognition.SpeechRecognizer? = null
    var android: SpeechRecognizer? = null
    var local: EnglishSpeech? = null
    val cues = mutableListOf<Cue>()
    var complete = true
    try {
        if (english) local = try {
            withContext(Dispatchers.Default) { EnglishSpeech(context) }
        } catch (error: LinkageError) {
            throw java.io.IOException("Offline speech runtime unavailable", error)
        }
        else client = installedClient()
        for ((i, file) in files.withIndex()) {
            val end = ready[i].await()
            val start = if (i == 0) 0 else ready[i - 1].await()
            if (end <= start) {
                capacity.release()
                continue
            }
            val length = end - start
            var rows = if (rebuild) emptyList() else withContext(Dispatchers.IO) { cache.completed(start, end) }
            var engine = when {
                local != null -> R.string.engine_zip
                client != null -> R.string.engine_ml
                else -> R.string.engine_android
            }
            if (rows.isEmpty() && withContext(Dispatchers.IO) { file.length() > 0 }) {
                val model = client
                for (attempt in 0..1) {
                    val segments = try {
                        when {
                            local != null -> withContext(Dispatchers.Default) { local.recognize(file) }
                            model != null && attempt == 0 -> withTimeoutOrNull(length + 10000L) {
                                recognizeFile(model, file)
                            }.orEmpty()
                            else -> {
                                engine = R.string.engine_android
                                val recognizer = android ?: SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                                    .also { android = it }
                                recognizeSection(recognizer, file, length)
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) { emptyList() }
                    rows = recognizedCues(start, end, segments)
                    if (rows.isNotEmpty() || local != null) break
                    android?.cancel()
                    android?.destroy()
                    android = null
                }
                if (rows.isNotEmpty()) withContext(Dispatchers.IO) { cache.checkpoint(start, end, rows) }
            }
            if (rows.isEmpty()) complete = false
            cues.addAll(rows)
            progress(i + 1, files.size, cues.toList(), engine)
            withContext(Dispatchers.IO) { file.delete() }
            capacity.release()
        }
        SpeechResult(cues, complete)
    } finally {
        local?.close()
        client?.close()
        android?.cancel()
        android?.destroy()
        withContext(NonCancellable + Dispatchers.IO) {
            decoder.cancelAndJoin()
            files.forEach { it.delete() }
        }
    }
}

@RequiresApi(33)
private suspend fun recognizeSection(recognizer: SpeechRecognizer, file: File, duration: Int): List<Segment> {
    val result = CompletableDeferred<List<Segment>>()
    val segments = mutableListOf<Segment>()
    recognizer.setRecognitionListener(object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onError(error: Int) { result.complete(segments.toList()) }
        override fun onSegmentResults(segmentResults: Bundle) {
            val text = segmentResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.takeIf { it.isNotBlank() } ?: return
            val words = if (Build.VERSION.SDK_INT >= 34) {
                segmentResults.getParcelableArrayList(SpeechRecognizer.RECOGNITION_PARTS, RecognitionPart::class.java)
                    .orEmpty().map { Word(it.timestampMillis, it.formattedText ?: it.rawText) }
            } else emptyList()
            segments.add(text to words)
        }
        override fun onEndOfSegmentedSession() { result.complete(segments.toList()) }
        override fun onResults(results: Bundle?) {
            if (segments.isEmpty() && results != null) onSegmentResults(results)
            result.complete(segments.toList())
        }
    })
    val descriptor = withContext(Dispatchers.IO) {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    return descriptor.use {
        val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, it)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, 16000)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, android.media.AudioFormat.ENCODING_PCM_16BIT)
            .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        if (Build.VERSION.SDK_INT >= 34) request.putExtra(RecognizerIntent.EXTRA_REQUEST_WORD_TIMING, true)
        recognizer.startListening(request)
        withTimeoutOrNull(duration.toLong() * 2 + 15000) { result.await() } ?: segments.toList()
    }
}
