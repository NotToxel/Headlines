package uk.headlines.app

internal data class Word(val start: Long, val text: String)
internal data class Cue(val start: Long, val text: String, val end: Long = Long.MAX_VALUE,
    val words: List<Word> = emptyList(), val estimated: Boolean = false)

internal fun chapterTarget(rows: List<Cue>, position: Int, forward: Boolean): Long? {
    if (forward) return rows.firstOrNull { it.start > position }?.start
    val current = rows.indexOfLast { it.start in 0L..position.toLong() }
    if (current < 0) return null
    val start = rows[current].start
    return if (position - start < 3000 && current > 0) rows[current - 1].start else start
}

internal fun Cue.activeWord(position: Int): Int =
    if (position < start || position >= end) -1 else words.indexOfLast { it.start <= position }

private val tokens = Regex("\\S+")
private val punctuation = Regex("[.!?…。！？][”’\\\"')]*$")
internal fun sentenceEnd(text: String) = punctuation.containsMatchIn(text.trimEnd())

/** Keep recognizer timestamps only when they cover the actual displayed words in order. */
internal fun timedWords(text: String, parts: List<Word>, from: Long, until: Long): List<Word> {
    if (parts.isEmpty() || parts.first().start < from || parts.last().start >= until ||
        parts.zipWithNext().any { (a, b) -> a.start >= b.start }) return emptyList()
    val displayed = tokens.findAll(text).map { it.value }.toList()
    if (displayed.size != parts.size) return emptyList()
    fun key(s: String) = s.filter(Char::isLetterOrDigit).lowercase()
    if (parts.indices.any { key(parts[it].text) != key(displayed[it]) }) return emptyList()
    return parts.mapIndexed { i, word -> word.copy(text = displayed[i]) }
}

/** Split display lines independently of recognition windows. Never invent individual word times. */
internal fun captions(cue: Cue): List<Cue> {
    val parts = tokens.findAll(cue.text).map { it.value }.toList()
    if (parts.isEmpty()) return emptyList()
    val words = timedWords(cue.text, cue.words, cue.start, cue.end)
    val timed = cue.start >= 0 && cue.end > cue.start && cue.end != Long.MAX_VALUE
    val boundaries = mutableListOf(0)
    while (boundaries.last() < parts.size) {
        val first = boundaries.last()
        var last = first
        var chars = 0
        var natural = -1
        while (last < parts.size && last - first < 10) {
            val token = parts[last]
            if (last > first && chars + token.length > 64) break
            chars += token.length + 1
            last++
            if (last == parts.size || sentenceEnd(token)) break
            val gap = if (words.isEmpty()) 0L else words[last].start - words[last - 1].start
            if (gap >= 900) break
            if (last - first >= 4 && (token.last() in ",;:" || gap >= 500)) natural = last
        }
        // Prefer a phrase boundary to a hard wrap. Avoid leaving a one-word tail.
        if (last < parts.size && !sentenceEnd(parts[last - 1]) &&
            (words.isEmpty() || words[last].start - words[last - 1].start < 900)) {
            if (natural > first) last = natural
            else if (last - first >= 6 && parts.size - last == 1) last -= 2
        }
        boundaries.add(last)
    }
    if (boundaries.size == 2) return listOf(cue.copy(words = words))
    if (timed && cue.end - cue.start < parts.size) return listOf(cue.copy(words = words))
    fun at(i: Int) = when {
        i == 0 -> cue.start
        i == parts.size -> cue.end
        !timed -> -1L
        words.isNotEmpty() -> words[i].start
        else -> cue.start + (cue.end - cue.start) * i / parts.size
    }
    return boundaries.zipWithNext { first, last ->
        Cue(at(first), parts.subList(first, last).joinToString(" "), if (timed) at(last) else Long.MAX_VALUE,
            if (words.isEmpty()) emptyList() else words.subList(first, last), cue.estimated || timed && words.isEmpty())
    }
}

internal fun recognizedCues(start: Int, end: Int, segments: List<Pair<String, List<Word>>>): List<Cue> {
    val text = segments.joinToString(" ") { it.first.trim() }.trim()
    if (text.isBlank() || end <= start) return emptyList()
    val parts = segments.flatMap { it.second }.map { it.copy(start = start + it.start) }
    val words = timedWords(text, parts, start.toLong(), end.toLong())
    if (words.isNotEmpty()) return captions(Cue(start.toLong(), text, end.toLong(), words))
    val lengths = segments.map { tokens.findAll(it.first).count() }
    val total = lengths.sum()
    var elapsed = 0
    return segments.flatMapIndexed { index, segment ->
        val from = start + (end - start).toLong() * elapsed / total
        elapsed += lengths[index]
        val to = start + (end - start).toLong() * elapsed / total
        captions(Cue(from, segment.first.trim(), to, estimated = true))
    }
}
