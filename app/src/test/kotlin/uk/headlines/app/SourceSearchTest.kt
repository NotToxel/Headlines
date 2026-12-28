package uk.headlines.app

import org.junit.Assert.*
import org.junit.Test

class SourceSearchTest {
    private val index = SourceSearch("Café Morning", "A.B.C.", "Québec Daily Business", "Energy and markets")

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
