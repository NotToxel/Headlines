package uk.headlines.app

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChapterPlanTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun sentenceBreakBeatsCloserMidSentenceCue() {
        val rows = planChapters(100000, emptyList(), listOf(
            Cue(0, "First", 60000), Cue(60000, "report.", 61000), Cue(64000, "Next report", 90000)
        )) { error("missing caption") }
        assertEquals(listOf(0L, 64000L), rows.map { it.start })
        assertEquals(listOf("First report.", "Next report"), rows.map { it.passage })
        assertTrue(rows.none { it.ai })
    }

    @Test fun untimedTextIsNeverDistributedAcrossSections() {
        val text = listOf(Cue(-1, "One report"))
        assertEquals(-1L, planChapters(100000, emptyList(), text) { it.toString() }.single().start)
        assertEquals("One report", planChapters(30000, emptyList(), text) { "" }.single().passage)
    }

    @Test fun longTextRetainedForSummarization() {
        val chapter = planChapters(40000, emptyList(), listOf(Cue(0, "word ".repeat(100)))) { "" }.single()
        assertEquals("", chapter.title)
        assertEquals(499, chapter.passage.length)
    }

    @Test fun silenceAndMinuteBoundariesAloneAreNotChapters() {
        assertTrue(planChapters(195000, listOf(61000, 119900), emptyList()) { "" }.isEmpty())
        val rows = (0..30).map { Cue(it * 6000L, "continuous speech", (it + 1) * 6000L) }
        assertEquals(1, planChapters(186000, listOf(60000, 120000), rows) { "" }.size)
    }

    @Test fun transitionsAndSentencePausesCanBeWellAwayFromMinuteBoundaries() {
        val rows = listOf(Cue(0, "First story.", 19000), Cue(19000, "Meanwhile another event.", 42500),
            Cue(42500, "Latest updates.", 57000))
        assertEquals(listOf(0L, 19000L, 42500L),
            planChapters(57000, listOf(42100), rows) { "" }.map { it.start })
    }

    @Test fun cacheRoundTripsWordTimingAndEstimates() {
        val cache = ReadingCache(folder.root, "words")
        val rows = listOf(Cue(0, "A story", 1000, listOf(Word(0, "A"), Word(480, "story"))),
            Cue(1000, "B", 1800, estimated = true))
        cache.store(rows)
        assertEquals(rows, cache.generated(1800))
    }

    @Test fun summariesRequireTwoCompleteLinesAndNoAddedFigures() {
        val source = Chapter(0, "Original", "Trains resumed after 3 days.")
        assertNull(parseSummary("Trains resume\nTrains resumed after 8 days.", source))
        assertNull(parseSummary("Trains resume\nTrains are now...", source))
        assertNull(parseSummary("Trains resume", source))
        val summary = parseSummary("Trains resume\nServices resumed after 3 days.", source)!!
        assertTrue(summary.ai)
        assertEquals(source.passage, summary.passage)
    }

    @Test fun rejectUnusableHeadlines() {
        listOf(null, "", "a\nb", "https://example.com", "a".repeat(91)).forEach { assertNull(cleanTitle(it)) }
        assertEquals("Rail services resume", cleanTitle("**Rail services resume**"))
    }

    @Test fun cacheIsScopedToEditionAndDuration() {
        val cache = ReadingCache(folder.root, "first")
        cache.store(listOf(Cue(0, "first\nline", 100), Cue(100, "next", 200)))
        assertEquals(listOf(Cue(0, "first line", 100), Cue(100, "next", 200)), cache.generated(200))
        assertTrue(cache.generated(250).isEmpty())
        assertTrue(ReadingCache(folder.root, "second").generated(200).isEmpty())
    }

    @Test fun rejectGapsAndDamagedFiles() {
        val cache = ReadingCache(folder.root, "edition")
        cache.store(listOf(Cue(0, "intro", 100), Cue(110, "end", 200)))
        assertTrue(cache.generated(200).isEmpty())
        folder.root.listFiles()!!.single().writeText("damaged")
        assertTrue(cache.generated(200).isEmpty())
    }
}
