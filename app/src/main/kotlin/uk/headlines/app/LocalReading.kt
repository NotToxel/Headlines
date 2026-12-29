package uk.headlines.app

import android.content.Context
import android.content.Intent
import android.media.MediaFormat
import android.os.Bundle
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

// Prefer an existing pause near each minute. Never claim a story boundary.
internal fun chapterStarts(duration: Int, pauses: List<Int>): List<Int> = buildList {
    if (duration <= 0) return@buildList
    add(0)
    for (target in 60_000 until (duration - 15_000) step 60_000) {
        val pause = pauses.filter { it in target - 12_000..target + 12_000 && it <= duration - 15_000 }
            .minByOrNull { kotlin.math.abs(it - target) }
        add(pause ?: target)
    }
}

/** Write one 16 kHz mono file per time range in a single decoder pass. */
private class SpeechPcm(private val files: List<File>, private val starts: List<Int>,
    private val job: Job) : AudioProfile.PcmMeter, Closeable {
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
                    part++
                    output = files[part].outputStream().buffered()
                    next = starts.getOrNull(part + 1)?.times(16) ?: Int.MAX_VALUE
                }
                require(++written <= 16000 * 1800)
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

@RequiresApi(33)
internal suspend fun transcribe(context: Context, input: ParcelFileDescriptor, duration: Int,
    starts: List<Int>, progress: (Int, Int) -> Unit): List<Cue> {
    val prefix = "speech-${java.util.UUID.randomUUID()}"
    val files = starts.indices.map { File(context.cacheDir, "$prefix-$it.pcm") }
    try {
        ParcelFileDescriptor.AutoCloseInputStream(input).use { audio ->
            withContext(Dispatchers.IO) {
                SpeechPcm(files, starts, coroutineContext.job).use { meter ->
                    AudioProfile.decode(audio, 0, System.nanoTime() + TimeUnit.MINUTES.toNanos(5), meter, null, null)
                }
            }
        }
        val cues = mutableListOf<Cue>()
        for ((i, file) in files.withIndex()) {
            progress(i + 1, files.size)
            val end = starts.getOrNull(i + 1) ?: duration
            val text = recognizeSection(context, file, end - starts[i])
            // A partial recognition must not become the cached transcript for an edition.
            if (text.isBlank()) return emptyList()
            cues.add(Cue(starts[i].toLong(), text, end.toLong()))
            withContext(Dispatchers.IO) { file.delete() }
        }
        return cues
    } finally {
        withContext(NonCancellable + Dispatchers.IO) { files.forEach { it.delete() } }
    }
}

@RequiresApi(33)
private suspend fun recognizeSection(context: Context, file: File, duration: Int): String {
    val result = CompletableDeferred<String>()
    val segments = mutableListOf<String>()
    val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
    try {
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onError(error: Int) { result.complete("") }
            override fun onSegmentResults(segmentResults: Bundle) {
                segmentResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.let { segments.add(it) }
            }
            override fun onEndOfSegmentedSession() { result.complete(segments.joinToString("\n")) }
            // A single microphone-style result cannot establish coverage of a whole recording.
            override fun onResults(results: Bundle?) { result.complete("") }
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
            recognizer.startListening(request)
            withTimeoutOrNull(duration.toLong() * 2 + 30000) { result.await() }.orEmpty()
        }
    } finally {
        recognizer.cancel()
        recognizer.destroy()
    }
}
