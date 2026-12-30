package uk.headlines.app

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToLong

// Avoid ambiguous words like US, IT and WHO. This is display casing only.
private val initials = setOf("bbc", "cnn", "abc", "nbc", "cbs", "npr", "usa", "uk", "eu", "un",
    "nato", "nhs", "fbi", "cia", "imf", "gdp", "ai", "ceo", "cfo", "dna", "gps", "tv", "nasa")

// Only retry clearly sparse output. Silence or a short sound should not produce speculative text.
internal fun retrySpeech(durationMs: Int, words: List<Word>) =
    durationMs >= 7000 && (words.isEmpty() || words.size <= 3 && words.last().start < durationMs / 2)

/** The recognizer emits sentence pieces, not words. Retain the first piece's timestamp. */
internal fun englishWords(tokens: Array<String>, times: FloatArray): List<Word> {
    if (tokens.size != times.size) return emptyList()
    val words = mutableListOf<Word>()
    var boundary = true
    for ((i, token) in tokens.withIndex()) {
        val part = token.replace('▁', ' ').lowercase()
        if (part.startsWith(' ')) boundary = true
        if (part.isBlank()) continue
        if (boundary) words.add(Word((times[i] * 1000).roundToLong(), part.trim()))
        else words[words.lastIndex] = words.last().copy(text = words.last().text + part.trim())
        boundary = part.endsWith(' ')
    }
    return words.mapIndexed { i, word ->
        val previous = words.getOrNull(i - 1)
        val next = words.getOrNull(i + 1)
        val initial = previous == null || word.start - previous.start >= 900 ||
            word.text == "i" || word.text.startsWith("i'")
        val stop = next != null && next.start - word.start >= 900
        val display = when {
            word.text in initials -> word.text.uppercase()
            initial -> word.text.replaceFirstChar { it.uppercase() }
            else -> word.text
        }
        word.copy(text = if (stop) "$display." else display)
    }
}

/** One native session per job. Only call from a worker dispatcher. */
internal class EnglishSpeech(context: Context) : Closeable {
    private val folder = speechFolder(context)
    private val recognizer = OfflineRecognizer(null, OfflineRecognizerConfig(
        modelConfig = OfflineModelConfig(
            transducer = OfflineTransducerModelConfig(
                encoder = "$folder/encoder-epoch-99-avg-1.int8.onnx",
                decoder = "$folder/decoder-epoch-99-avg-1.int8.onnx",
                joiner = "$folder/joiner-epoch-99-avg-1.int8.onnx"),
            tokens = "$folder/tokens.txt", numThreads = 3
        )
    ))

    fun recognize(file: File): List<Pair<String, List<Word>>> {
        val pcm = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        if (pcm.remaining() < 1600) return emptyList()
        val samples = FloatArray(pcm.remaining()) { pcm.get() / 32768f }
        val first = decode(samples)
        val original = first.firstOrNull()?.second.orEmpty()
        if (!retrySpeech(samples.size / 16, original) || (original.isEmpty() && first.isNotEmpty())) return first
        // A second pass with shorter inputs can recover a lost speaker change.
        val cut = samples.size / 32
        val head = decode(samples.copyOfRange(0, cut * 16))
        val tail = decode(samples.copyOfRange(cut * 16, samples.size)).map { (text, words) ->
            text to words.map { it.copy(start = it.start + cut) }
        }
        val retry = head + tail
        return if (retry.sumOf { it.second.size } >= original.size + 2) retry else first
    }

    private fun decode(samples: FloatArray): List<Pair<String, List<Word>>> {
        val stream = recognizer.createStream()
        try {
            stream.acceptWaveform(samples, 16000)
            recognizer.decode(stream)
            val result = recognizer.getResult(stream)
            val words = englishWords(result.tokens, result.timestamps)
            val text = words.joinToString(" ") { it.text }.ifBlank { result.text.trim().lowercase() }
            return if (text.isBlank()) emptyList() else listOf(text to words)
        } finally { stream.release() }
    }

    override fun close() = recognizer.release()
}
