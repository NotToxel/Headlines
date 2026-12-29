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
        assertEquals(listOf("1", "2"), planChapters(100000, emptyList(), text) { it.toString() }.map { it.title })
        assertEquals("One report", planChapters(30000, emptyList(), text) { "" }.single().passage)
    }

    @Test fun longTextRetainedForSummarization() {
        val chapter = planChapters(40000, emptyList(), listOf(Cue(0, "word ".repeat(100)))) { "" }.single()
        assertTrue(chapter.title.endsWith("…"))
        assertEquals(499, chapter.passage.length)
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
