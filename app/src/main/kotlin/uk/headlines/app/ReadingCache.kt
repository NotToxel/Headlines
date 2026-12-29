package uk.headlines.app

import java.io.File
import java.util.UUID

/** Call from an IO dispatcher. Ignore truncated or stale generated transcripts. */
internal class ReadingCache(private val dir: File, private val edition: String) {
    private fun id(key: String) = UUID.nameUUIDFromBytes(key.toByteArray())
    private val local = File(dir, "timed-v1-${id(edition)}")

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

    fun generated(duration: Int): List<Cue> = runCatching {
        val rows = local.readLines().map { line ->
            val (start, end, text) = line.split('\t', limit = 3)
            Cue(start.toLong(), text, end.toLong())
        }
        require(rows.first().start == 0L && rows.last().end == duration.toLong())
        require(rows.all { it.start < it.end && it.text.isNotBlank() })
        require(rows.zipWithNext().all { (left, right) -> left.end == right.start })
        rows
    }.getOrDefault(emptyList())

    fun legacy(): List<Cue> = runCatching {
        File(dir, "transcript-${id(edition)}").readLines().filter { it.isNotBlank() }.map { Cue(-1, it) }
    }.getOrDefault(emptyList())

    fun store(rows: List<Cue>) {
        if (rows.isNotEmpty()) write(local, rows.joinToString("\n") {
            "${it.start}\t${it.end}\t" + it.text.replace(Regex("\\s+"), " ").trim()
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
