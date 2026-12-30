package uk.headlines.app

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Signed PCM16 mono at 16 kHz. Measure 100 ms of sound every 10 ms.
private const val BYTES_PER_MS = 32
private const val LOOK_BACK_MS = 1400

/** Return the suffix to carry into the next batch. Ignore shallow dips in steady sound. */
internal fun carryMillis(tail: ByteArray): Int {
    val frame = BYTES_PER_MS * 10
    if (tail.size < 12 * frame || tail.size % frame != 0) return 0
    val samples = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    val energy = LongArray(tail.size / frame) {
        var sum = 0L
        repeat(frame / 2) {
            val value = samples.get().toLong()
            sum += value * value
        }
        sum
    }
    var total = energy.take(10).sum()
    var best = total
    var center = 5
    for (i in 10 until energy.size) {
        total += energy[i] - energy[i - 10]
        if (total <= best) {
            center = i - 4
            best = total
        }
    }
    // Prefer the planned boundary if it is already quiet.
    if (total <= best * 2 || best * 4 > energy.sum() * 10 / energy.size) return 0
    return (energy.size - center) * 10
}

internal fun takeCarry(file: File): ByteArray = RandomAccessFile(file, "rw").use { audio ->
    val size = LOOK_BACK_MS * BYTES_PER_MS
    if (audio.length() < size) return@use byteArrayOf()
    val tail = ByteArray(size)
    audio.seek(audio.length() - size)
    audio.readFully(tail)
    val count = carryMillis(tail) * BYTES_PER_MS
    if (count > 0) audio.setLength(audio.length() - count)
    tail.copyOfRange(tail.size - count, tail.size)
}

internal fun recognitionWindows(duration: Int, pauses: List<Int>, english: Boolean = true): List<Int> {
    if (duration < 16000) return speechWindows(duration, pauses)
    val first = pauses.filter { it in 7000..9500 }.minByOrNull { kotlin.math.abs(it - 8000) } ?: 8000
    if (!english) return listOf(0) + speechWindows(duration - first, pauses.map { it - first }).map { it + first }
    // Longer Zipformer inputs can lose the opening words, especially across speaker changes.
    return buildList {
        add(0)
        add(first)
        while (duration - last() > 16000) {
            val start = last()
            val desired = start + 12000
            val latest = minOf(start + 14000, duration - 6000)
            val pause = pauses.asSequence().filter { it in start + 9500..latest }
                .minByOrNull { kotlin.math.abs(it - desired) }
            add(pause ?: minOf(desired, latest))
        }
    }
}
