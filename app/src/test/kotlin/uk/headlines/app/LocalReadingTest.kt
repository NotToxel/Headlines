package uk.headlines.app

import org.junit.Assert.*
import org.junit.Test

class LocalReadingTest {
    @Test fun decoderWindowsPreferPausesAndStayBounded() {
        assertEquals(emptyList<Int>(), speechWindows(0, emptyList()))
        assertEquals(listOf(0), speechWindows(12000, listOf(8000)))
        assertEquals(listOf(0, 21500, 47000), speechWindows(72000, listOf(21500, 47000)))
        for (duration in 31000..1800000 step 11753) {
            val windows = speechWindows(duration, emptyList()) + duration
            assertTrue(windows.zipWithNext().all { (a, b) -> b - a in 6000..30000 })
        }
    }

    @Test fun preservesAndroidWordTimingAcrossWindowsAndPunctuation() {
        val rows = recognizedCues(24000, 30000, listOf(
            "First report." to listOf(Word(200, "first"), Word(700, "report")),
            "News continues" to listOf(Word(2800, "News"), Word(3200, "continues"))))
        assertEquals(2, rows.size)
        assertEquals(26800, rows[1].start)
        assertEquals("report.", rows[0].words[1].text)
        assertEquals(-1, rows[0].activeWord(24100))
        assertEquals(1, rows[0].activeWord(24700))
        assertEquals(-1, rows[0].activeWord(26800))
    }

    @Test fun invalidWordTimestampsUseApproximateLinesWithoutPretendWordSync() {
        for (start in listOf(-1L, 0L, 31000L)) {
            val rows = recognizedCues(0, 24000, listOf("Two words" to listOf(Word(0, "Two"), Word(start, "words"))))
            assertTrue(rows.single().estimated)
            assertTrue(rows.single().words.isEmpty())
        }
        assertTrue(timedWords("Other text", listOf(Word(50,"Other"), Word(300,"words")), 0, 900).isEmpty())
    }

    @Test fun longSegmentsRetainEveryWordAndNeverBecomeOneMinuteCards() {
        val text = (1..155).joinToString(" ") { "word$it" }
        val rows = captions(Cue(0, text, 60000))
        assertEquals(text, rows.joinToString(" ") { it.text })
        assertTrue(rows.all { it.text.split(' ').size <= 11 && it.estimated && it.words.isEmpty() })
        assertTrue(rows.zipWithNext().all { (a,b) -> a.end == b.start })
        assertEquals(60000, rows.last().end)
        assertTrue(captions(Cue(-1, text)).all { it.start == -1L && it.words.isEmpty() })
    }

    @Test fun supportsInlinePublisherWordTimes() {
        val row = PublisherText.transcript("WEBVTT\n\n00:02.000 --> 00:04.300\n<c>One</c> <00:03.100>two").single()
        assertEquals("One two", row.text)
        assertEquals(listOf(2000L, 3100L), row.words.map { it.start })
    }
}
