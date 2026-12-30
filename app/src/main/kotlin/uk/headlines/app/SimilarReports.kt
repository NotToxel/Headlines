package uk.headlines.app

import android.content.Context
import java.io.File
import java.util.UUID

// Require substantial shared wording. Topic keywords alone are too ambiguous.
private val reportWords = Regex("[\\p{L}\\p{N}]+")
internal fun phrases(text: String): Set<Int> = reportWords.findAll(text.lowercase())
    .map { it.value }.take(600).windowed(5) { it.hashCode() }.toSet()

internal fun similarReport(current: Set<Int>, earlier: Set<Int>): Boolean =
    current.size >= 12 && current.count { it in earlier } * 4 >= current.size * 3

/** One bounded, disposable index per source. Never use similarity to remove audio or cues. */
internal fun compareReports(context: Context, key: String, rows: List<Chapter>): List<Chapter> {
    if (rows.none { it.passage.isNotBlank() }) return rows
    val id = key.removePrefix("edition:").substringBefore(':')
    val catalog = SourceCatalog.get(context)
    if (catalog.find(id) == null) return rows
    val directory = File(context.cacheDir, "report-index")
    fun file(source: String) = File(directory, UUID.nameUUIDFromBytes(source.toByteArray()).toString())
    val signatures = rows.map { phrases(it.passage) }
    val now = System.currentTimeMillis()
    val other = catalog.all().asSequence().filter { it.id != id }.mapNotNull { source ->
        val saved = file(source.id)
        if (!saved.isFile || now - saved.lastModified() !in 0..86_400_000L || saved.length() > 64000) null
        else runCatching { source.title to saved.readLines().map { it.toInt() }.toSet() }.getOrNull()
    }.toList()
    runCatching {
        directory.mkdirs()
        val temp = File.createTempFile("report", ".tmp", directory)
        try {
            temp.writeText(signatures.asSequence().flatten().distinct().take(5000).joinToString("\n"))
            temp.renameTo(file(id))
        } finally { temp.delete() }
    }
    return rows.mapIndexed { i, chapter ->
        chapter.copy(similar = other.firstOrNull { similarReport(signatures[i], it.second) }?.first)
    }
}
