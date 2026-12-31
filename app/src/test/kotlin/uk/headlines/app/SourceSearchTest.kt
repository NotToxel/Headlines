package uk.headlines.app

import org.junit.Assert.*
import org.junit.Test

class SourceSearchTest {
    private val index = SourceSearch("Café Morning", "A.B.C.", "Québec Daily Business", "Energy and markets")

    private val first = SortKey("Alpha", 0, 200, 120, "Briefing", "East", Frequency.HOURLY)
    private val last = SortKey("Zed", 4, 100, 300, "Roundup", "West", Frequency.WEEKLY)

    @Test fun everySortCanBeReversedIncludingRelevance() {
        for (kind in SourceSort.entries) {
            val forward = listOf(last, first).sortedWith(kind.order(false))
            assertEquals(kind.name, listOf(first, last), forward)
            assertEquals(kind.name, forward.reversed(), forward.sortedWith(kind.order(true)))
            val tied = first.copy(name = "Beta")
            assertTrue(kind.order(false).compare(first, tied) < 0)
            assertTrue(kind.order(true).compare(first, tied) > 0)
        }
    }

    @Test fun frequencyRanksDailyAndWeekdaySchedulesSeparately() {
        val rows = listOf("weekly", " Weekdays ", "Hourly", "DAILY", "", "variable")
        val classified = rows.map(Frequency::from)
        assertEquals(2, classified.count { it == Frequency.UNKNOWN })
        assertEquals(listOf(Frequency.HOURLY, Frequency.DAILY, Frequency.WEEKDAYS, Frequency.WEEKLY),
            classified.filterNot { it == Frequency.UNKNOWN }.sorted())
    }

    @Test fun missingInformationStaysLastInBothDirections() {
        val missing = first.copy(seconds = 0, updated = 0, type = "", region = "", frequency = Frequency.UNKNOWN)
        for (kind in SourceSort.entries - setOf(SourceSort.NAME, SourceSort.BEST)) {
            for (reverse in listOf(true, false)) {
                assertEquals(missing, listOf(first, missing, last).sortedWith(kind.order(reverse)).last())
            }
        }
    }

    @Test fun normalizesAccentsCaseAndPunctuation() {
        assertEquals(0, index.score(SourceQuery(" CAFÉ—morning! ")))
        assertEquals(0, index.score(SourceQuery("cafe morning")))
        assertEquals(1, index.score(SourceQuery("abc")))
        assertEquals(1, SourceSearch("Today", "ABC", "", "").score(SourceQuery("A.B.C.")))
    }

    @Test fun requiresAllTermsAcrossFieldsInAnyOrder() {
        val query = SourceQuery("markets   quebec cafe")
        assertNotNull(index.score(query))
        assertEquals(index.score(query), index.score(SourceQuery("cafe markets quebec cafe")))
        assertNull(index.score(SourceQuery("markets climate")))
    }

    @Test fun ranksTitleAndPublisherAboveTopicAndSummary() {
        val query = SourceQuery("daily")
        val results = listOf(
            SourceSearch("Daily", "Radio", "", ""),
            SourceSearch("Morning", "Daily", "", ""),
            SourceSearch("Daily Journal", "Radio", "", ""),
            index,
            SourceSearch("The Update", "Radio", "", "A daily wrap"),
        ).map { it.score(query)!! }
        assertTrue(results.zipWithNext().all { (a, b) -> a < b })
    }

    @Test fun shortTermsMatchWordStartsInsteadOfUnrelatedSubstrings() {
        val query = SourceQuery("us")
        assertNull(index.score(query))
        assertNotNull(SourceSearch("Morning", "Radio", "US news", "").score(query))
    }

    @Test fun punctuationOnlyDoesNotNarrowResults() {
        assertEquals(0, index.score(SourceQuery("  -- . ")))
    }
}
