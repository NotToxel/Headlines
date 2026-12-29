package uk.headlines.app

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineReadingTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun joinsWordPiecesAndPreservesStartTimes() {
        val words = englishWords(arrayOf(" R", "AI", "L", "▁S", "ERVICE", " RETURNS"),
            floatArrayOf(0f, .1f, .2f, .4f, .6f, 1.6f))
        assertEquals(listOf(Word(0, "Rail"), Word(400, "service."), Word(1600, "Returns")), words)
        assertTrue(englishWords(arrayOf("A"), floatArrayOf()).isEmpty())
    }

    @Test fun normalizesAcronymsWithoutCapitalizingPronouns() {
        val words = englishWords(arrayOf(" THE", " B", "BC", " TOLD", " US", " I", "'M", " HERE"),
            floatArrayOf(0f, .2f, .3f, .4f, .6f, .8f, .9f, 1f))
        assertEquals("The BBC told us I'm here", words.joinToString(" ") { it.text })
    }

    @Test fun followsPlaybackAheadOnlyWhilePlaying() {
        assertEquals(1220, followTime(1000, 5000, true, 1f))
        assertEquals(1440, followTime(1000, 5000, true, 2f))
        assertEquals(1000, followTime(1000, 5000, false, 2f))
        assertEquals(4999, followTime(4900, 5000, true, 1f))
    }

    @Test fun missingBatchDoesNotInvalidateCompletedWork() {
        val cache = ReadingCache(folder.root, "edition", true)
        val rows = listOf(Cue(24000, "Second passage", 48000))
        cache.checkpoint(24000, 48000, rows)
        assertEquals(rows, ReadingCache(folder.root, "edition", true).completed(24000, 48000))
        assertTrue(cache.completed(0, 24000).isEmpty())
        assertTrue(cache.generated(48000).isEmpty())
        assertTrue(ReadingCache(folder.root, "edition").completed(24000, 48000).isEmpty())
        assertTrue(ReadingCache(folder.root, "other", true).completed(24000, 48000).isEmpty())
    }

    @Test fun highlightsOriginalSentencesWithoutNano() {
        val chapter = Chapter(0, "Local transport", "Welcome back. Rail services resumed after flooding. Rail services are running.")
        val result = chapter.extractive()
        assertTrue(result.summary.contains("Rail services"))
        assertTrue(chapter.passage.contains(result.summary))
        assertFalse(result.ai)
        val words = (1..100).joinToString(" ") { "word$it" }
        assertEquals(24, chapter.copy(passage = words).extractive().summary.split(" ").size)
    }

    @Test fun longEditionHasBoundedBatchesThroughLastSample() {
        val windows = speechWindows(7200000, listOf(1799000, 3600000)) + 7200000
        assertTrue(windows.zipWithNext().all { (a,b) -> b - a in 6000..30000 })
        assertEquals(7200000, windows.zipWithNext().sumOf { (a,b) -> b - a })
    }
}
