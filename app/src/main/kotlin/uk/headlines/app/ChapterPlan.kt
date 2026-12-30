package uk.headlines.app

import kotlin.math.abs

internal data class Chapter(val start: Long, val title: String, val passage: String, val ai: Boolean = false,
    val summary: String = "", val similar: String? = null)

private val transition = Regex("^(meanwhile|in other news|turning to|elsewhere|finally|in sport|next up|and now|on to)\\b",
    RegexOption.IGNORE_CASE)
private val sentence = Regex("(?<=[.!?。！？])\\s+")
private val space = Regex("\\s+")
private val boilerplate = Regex("^(welcome (back|to)|good (morning|afternoon|evening)|thanks for (listening|joining)|you.re listening|subscribe to|here are (the|your) headlines)\\b", RegexOption.IGNORE_CASE)
// Never discard a whole unpunctuated story just because it begins with a greeting.
private fun introduction(line: String) = line.length <= 100 && boilerplate.containsMatchIn(line)
private val common = setOf("that", "this", "there", "their", "have", "from", "with", "were", "will",
    "they", "been", "what", "when", "which", "would", "more", "than", "about", "says", "said",
    "after", "before", "also", "some", "into", "your", "meanwhile", "other", "news", "report")
private val terms = Regex("[\\p{L}\\p{N}]{4,}")
private fun keywords(text: String) = terms.findAll(text.lowercase()).map { it.value }.filterNot { it in common }.toSet()

// Use verbatim terms as a compact topic label if there is no short sentence to quote.
private fun topic(passage: String): String? {
    val termsByName = terms.findAll(passage).map { it.value }
        .filter { it.length <= 20 && it.lowercase() !in common }.groupBy { it.lowercase() }
    val labels = termsByName.values.sortedByDescending { it.size }.take(3).map { it.first() }
    return labels.takeIf { it.size >= 2 }?.joinToString(" · ")
}

/** Use actual caption boundaries. A processing window or a minute on the clock is not a story. */
internal fun planChapters(duration: Int, pauses: List<Int>, transcript: List<Cue>,
    fallback: (Int) -> String): List<Chapter> {
    val timed = transcript.filter { it.start in 0L until duration.toLong() }.sortedBy { it.start }
    val rows = timed.ifEmpty { transcript }
    if (rows.isEmpty()) return emptyList()
    val breaks = mutableListOf(0)
    val sortedPauses = pauses.sorted()
    for (i in 1 until timed.size) {
        val next = timed[i]
        val prev = timed[i - 1]
        if (next.start - timed[breaks.last()].start < 12_000 || duration - next.start < 8_000) continue
        val at = next.words.firstOrNull()?.start ?: next.start
        val index = sortedPauses.binarySearch(at.toInt()).let { if (it < 0) -it - 1 else it }
        val pause = listOfNotNull(sortedPauses.getOrNull(index), sortedPauses.getOrNull(index - 1))
            .any { abs(it - at) <= 650 }
        val gap = at - prev.end
        // Generated cues touch by construction. The last spoken word still exposes a real pause.
        val wordGap = prev.words.lastOrNull()?.let { at - it.start } ?: 0
        val sentenceBreak = sentenceEnd(prev.text)
        val topicChange = if (sentenceBreak) {
            val before = keywords(timed.subList(maxOf(breaks.last(), i - 3), i).joinToString(" ") { it.text })
            val after = keywords(timed.subList(i, minOf(i + 3, timed.size)).joinToString(" ") { it.text })
            before.size >= 4 && after.size >= 4 && before.intersect(after).isEmpty()
        } else false
        if (gap >= 1400 || wordGap >= 1650 || (wordGap >= 950 && pause && sentenceBreak) || transition.containsMatchIn(next.text) ||
            (sentenceBreak && (pause || gap >= 450 || topicChange)) || (pause && gap >= 650)) breaks.add(i)
    }
    return breaks.mapIndexed { i, first ->
        val passage = rows.subList(first, breaks.getOrNull(i + 1) ?: rows.size)
            .joinToString(" ") { it.text }.replace(space, " ").trim()
        val lines = passage.split(sentence).filterNot(::introduction)
        val title = passage.takeIf { it.length in 4..58 && !introduction(it) }
            ?: lines.firstOrNull { it.length in 8..58 && sentenceEnd(it) }
            ?: topic(lines.joinToString(" ")) ?: fallback(i + 1)
        val summary = lines.firstOrNull { it != title && it.length in 12..180 && sentenceEnd(it) }.orEmpty()
        Chapter(rows[first].start, title, passage, summary = summary)
    }
}

internal fun cleanTitle(raw: String?): String? {
    val line = raw?.trim()?.trim('"', '*')?.trim() ?: return null
    return line.takeIf { it.length in 3..64 && it.split(space).size <= 10 &&
        it.none(Char::isISOControl) && "://" !in it && !it.endsWith("…") && !it.endsWith("...") }
}

/** Score original sentences by coverage of the section's recurring terms.
 * Unpunctuated audio gets a short verbatim excerpt, never invented facts. */
internal fun Chapter.extractive(): Chapter {
    if (passage.isBlank() || ai) return this
    val lines = passage.split(sentence).map { it.trim() }.filter { it.isNotEmpty() }
    val frequency = terms.findAll(passage.lowercase()).map { it.value }
        .filterNot { it in common }.groupingBy { it }.eachCount()
    fun score(line: String): Double {
        val keys = keywords(line)
        val weight = keys.sumOf { minOf(5, frequency[it] ?: 0) }
        return weight / kotlin.math.sqrt(keys.size.coerceAtLeast(1).toDouble())
    }
    val candidates = lines.filter { it.length in 12..190 && sentenceEnd(it) && !it.equals(title, true) && !introduction(it) }
    val best = candidates.maxByOrNull { line ->
        val repeated = keywords(line).intersect(keywords(title)).size
        val newTerms = keywords(line).size - repeated
        score(line) * (if (newTerms < 2) 0.55 else 1.0) *
            (if (line.split(space).size > 26) 0.8 else 1.0)
    } ?: run {
        // Look beyond greetings in unpunctuated transcripts. Quote a contiguous span.
        val body = lines.filterNot { introduction(it) || it.equals(title, true) }
            .maxByOrNull(::score) ?: return copy(summary = "")
        val words = body.split(space)
        if (words.size <= 24) body else {
            val starts = (0..words.size - 24 step 6).toList() + (words.size - 24)
            fun excerpt(first: Int) = words.subList(first, first + 24).joinToString(" ")
            val first = starts.maxByOrNull { score(excerpt(it)) } ?: 0
            (if (first > 0) "…" else "") + excerpt(first) + if (first + 24 < words.size) "…" else ""
        }
    }
    return copy(summary = best.takeUnless { it == title }.orEmpty())
}
