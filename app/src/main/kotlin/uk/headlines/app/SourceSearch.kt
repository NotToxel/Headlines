package uk.headlines.app

import java.text.Normalizer
import java.util.Locale

private val accents = Regex("\\p{M}+")
private val separators = Regex("[^\\p{L}\\p{N}]+")

internal fun searchText(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace(accents, "").lowercase(Locale.ROOT).replace(separators, " ").trim()

internal class SourceQuery(text: String) {
    val phrase = searchText(text)
    val terms = phrase.split(' ').filter(String::isNotBlank).distinct()
    val compact = phrase.replace(" ", "")
}

// Normalize once per catalogue entry. Lower scores come first, with alphabetical ties.
internal class SourceSearch(title: String, provider: String, tags: String, description: String) {
    private val name = searchText(title)
    private val publisher = searchText(provider)
    private val names = "$name $publisher"
    private val joined = listOf(name, publisher).map { it.replace(" ", "") }
    private val metadata = searchText(tags)
    private val body = searchText(description)

    // Short terms are often country codes. "US" should not match "business".
    private fun String.matchesTerm(term: String): Boolean =
        if (term.length > 2) contains(term) else startsWith(term) || contains(" $term")

    fun score(query: SourceQuery): Int? {
        if (query.phrase.isEmpty()) return 0
        if (query.phrase == name || query.compact == joined.first()) return 0
        if (query.phrase == publisher || query.compact == joined.last()) return 1
        if (name.startsWith(query.phrase) || publisher.startsWith(query.phrase)) return 2
        if (query.compact.length >= 3 && joined.any { it.startsWith(query.compact) }) return 3
        var score = 4
        for (term in query.terms) {
            score += when {
                names.matchesTerm(term) -> 0
                metadata.matchesTerm(term) -> 1
                body.matchesTerm(term) -> 3
                else -> return null
            }
        }
        return score
    }
}
