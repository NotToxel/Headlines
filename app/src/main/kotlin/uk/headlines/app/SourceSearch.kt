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

internal enum class Frequency(val label: Int, val cadence: String) {
    HOURLY(R.string.section_hourly, "Hourly"),
    DAILY(R.string.section_daily, "Daily"),
    WEEKDAYS(R.string.frequency_weekdays, "Weekdays"),
    WEEKLY(R.string.section_weekly, "Weekly"),
    UNKNOWN(R.string.frequency_unknown, "");

    companion object {
        fun from(value: String) = entries.firstOrNull { it.cadence.equals(value.trim(), true) } ?: UNKNOWN
    }
}

internal data class SortKey(val name: String, val score: Int, val updated: Long, val seconds: Int,
    val type: String, val region: String, val frequency: Frequency)

internal enum class SourceSort(val label: Int, val reverseLabel: Int) {
    BEST(R.string.sort_best, R.string.sort_least),
    NAME(R.string.sort_name, R.string.sort_name_reverse),
    FREQUENCY(R.string.sort_frequent, R.string.sort_infrequent),
    NEWEST(R.string.sort_newest, R.string.sort_oldest),
    SHORTEST(R.string.sort_shortest, R.string.sort_longest),
    NEWS_TYPE(R.string.sort_type, R.string.sort_type_reverse),
    REGION(R.string.sort_region, R.string.sort_region_reverse);

    fun order(reversed: Boolean): Comparator<SortKey> {
        val name = compareBy<SortKey, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
        val primary: Comparator<SortKey> = when (this) {
            BEST -> compareBy<SortKey> { it.score }
            NAME -> name
            FREQUENCY -> compareBy<SortKey> { it.frequency }
            NEWEST -> compareByDescending<SortKey> { it.updated }
            SHORTEST -> compareBy<SortKey> { it.seconds }
            NEWS_TYPE -> compareBy<SortKey, String>(String.CASE_INSENSITIVE_ORDER) { it.type }
            REGION -> compareBy<SortKey, String>(String.CASE_INSENSITIVE_ORDER) { it.region }
        }.then(name)
        // Missing metadata never outranks a known value, including when reversing.
        return compareBy<SortKey> {
            when (this) {
                NEWEST -> it.updated <= 0
                SHORTEST -> it.seconds <= 0
                FREQUENCY -> it.frequency == Frequency.UNKNOWN
                REGION -> it.region.isBlank()
                NEWS_TYPE -> it.type.isBlank()
                else -> false
            }
        }.then(if (reversed) primary.reversed() else primary)
    }
}
