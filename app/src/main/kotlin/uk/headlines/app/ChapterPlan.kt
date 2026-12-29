package uk.headlines.app

import kotlin.math.abs

internal data class Chapter(val start: Long, val title: String, val passage: String, val ai: Boolean = false)

/** Select a nearby caption boundary, preferring pauses and sentence breaks over a rigid timer. */
internal fun planChapters(duration: Int, pauses: List<Int>, transcript: List<Cue>,
    fallback: (Int) -> String): List<Chapter> {
    val timed = transcript.filter { it.start >= 0 && it.start < duration }.sortedBy { it.start }
    val starts = chapterStarts(duration, pauses).map { target ->
        if (target == 0) return@map 0L
        val boundary = timed.indices.filter { i ->
            i > 0 && abs(timed[i].start - target) <= 12_000 && timed[i].start <= duration - 15_000
        }.maxByOrNull { i ->
            val previous = timed[i - 1]
            val gap = (timed[i].start - previous.end).coerceIn(0, 2500)
            val sentence = if (previous.text.trimEnd().lastOrNull() in listOf('.', '?', '!')) 5000 else 0
            gap * 4 + sentence - abs(timed[i].start - target)
        }
        if (boundary == null) target.toLong() else timed[boundary].start
    }
    return starts.mapIndexed { i, start ->
        val end = starts.getOrNull(i + 1) ?: duration.toLong()
        val lines = if (starts.size == 1 && timed.isEmpty()) transcript else timed.filter { it.start in start until end }
        val text = lines.joinToString(" ") { it.text }.replace(Regex("\\s+"), " ").trim()
        val excerpt = if (text.length <= 72) text else text.take(72).substringBeforeLast(' ').trimEnd() + "…"
        Chapter(start, excerpt.ifBlank { fallback(i + 1) }, text)
    }
}

internal fun cleanTitle(raw: String?): String? {
    val line = raw?.trim()?.trim('"', '*')?.trim() ?: return null
    return line.takeIf { it.length in 3..90 && it.none(Char::isISOControl) && "://" !in it }
}
