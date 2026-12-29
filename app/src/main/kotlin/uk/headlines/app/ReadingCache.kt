package uk.headlines.app

import java.io.File
import java.util.UUID

/** Call from an IO dispatcher. Ignore truncated or stale generated transcripts. */
internal class ReadingCache(private val dir: File, private val edition: String, english: Boolean = false) {
    private fun id(key: String) = UUID.nameUUIDFromBytes(key.toByteArray())
    private val previous = File(dir, "timed-v1-${id(edition)}")

    private val local = File(dir, (if (english) "english-v2-" else "timed-v2-") + "${id(edition)}")

    fun publisher(url: String, chapters: Boolean): List<Cue> {
        if (url.isBlank()) return emptyList()
        val file = File(dir, "reading-" + id("$edition|$url"))
        return try {
            val body = if (file.isFile) file.readText() else PublisherText.fetch(url)
            val cues = if (chapters) PublisherText.chapters(body) else PublisherText.transcript(body)
            if (cues.isNotEmpty() && !file.isFile) write(file, body)
            cues
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun generated(duration: Int): List<Cue> = read(local, 0, duration)

    // Successful ranges are reusable if a later batch fails or the job is cancelled.
    private fun part(start: Int, end: Int) = File(dir, local.name + "-$start-$end")
    fun completed(start: Int, end: Int) = read(part(start, end), start, end)
    fun checkpoint(start: Int, end: Int, rows: List<Cue>) = store(rows, part(start, end))

    private fun read(local: File, from: Int, duration: Int): List<Cue> = runCatching {
        val rows = local.readLines().map { line ->
            val (start, end, timing, text) = line.split('\t', limit = 4)
            val words = if (timing == "-" || timing == "~") emptyList() else {
                val times = timing.split(',')
                val tokens = text.split(' ')
                require(times.size == tokens.size)
                tokens.mapIndexed { i, token -> Word(times[i].toLong(), token) }.also {
                    require(timedWords(text, it, start.toLong(), end.toLong()) == it)
                }
            }
            Cue(start.toLong(), text, end.toLong(), words, timing == "~")
        }
        require(rows.first().start == from.toLong() && rows.last().end == duration.toLong())
        require(rows.all { it.start < it.end && it.text.isNotBlank() })
        require(rows.zipWithNext().all { (left, right) -> left.end == right.start })
        rows
    }.getOrDefault(emptyList())

    fun legacy(duration: Int): List<Cue> = runCatching {
        if (previous.isFile) {
            val rows = previous.readLines().map { line ->
                val (start, end, text) = line.split('\t', limit = 3)
                Cue(start.toLong(), text, end.toLong(), estimated = true)
            }
            require(rows.first().start == 0L && rows.last().end == duration.toLong() &&
                rows.all { it.start < it.end } && rows.zipWithNext().all { (a,b) -> a.end == b.start })
            return@runCatching rows.flatMap(::captions)
        }
        File(dir, "transcript-${id(edition)}").readLines().filter { it.isNotBlank() }.map { Cue(-1, it) }
    }.getOrDefault(emptyList())

    fun store(rows: List<Cue>, target: File = local) {
        if (rows.isNotEmpty()) write(target, rows.joinToString("\n") {
            val timing = when {
                it.words.isNotEmpty() -> it.words.joinToString(",") { word -> word.start.toString() }
                it.estimated -> "~"
                else -> "-"
            }
            "${it.start}\t${it.end}\t$timing\t" + it.text.replace(Regex("\\s+"), " ").trim()
        })
    }

    private fun write(target: File, body: String) {
        runCatching {
            val pending = File.createTempFile("reading-", ".part", dir)
            try {
                pending.writeText(body)
                pending.renameTo(target)
            } finally {
                pending.delete()
            }
        }
    }
}
