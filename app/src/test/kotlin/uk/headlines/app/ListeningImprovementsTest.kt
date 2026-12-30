package uk.headlines.app

import org.junit.Assert.*
import org.junit.Test

class ListeningImprovementsTest {
    @Test fun lateDownloadsRespectWindowAndDelay() {
        val start = 12345678L
        val minute = 60000L
        assertEquals(0L, DownloadSchedule.nextCheck(start, start, 0))
        assertEquals(start + 15 * minute, DownloadSchedule.nextCheck(start, start, 30))
        assertEquals(start + 30 * minute, DownloadSchedule.nextCheck(start, start + 15 * minute, 30))
        assertEquals(0L, DownloadSchedule.nextCheck(start, start + 16 * minute, 30))
        assertEquals(0L, DownloadSchedule.nextCheck(start, start + 46 * minute, 45))
    }

    @Test fun retryOnlySparseLongWindows() {
        assertTrue(retrySpeech(12000, listOf(Word(200, "Short"))))
        assertFalse(retrySpeech(12000, listOf(Word(10000, "End"))))
        assertFalse(retrySpeech(3000, emptyList()))
        assertFalse(retrySpeech(12000, List(8) { Word(it * 300L, "word") }))
    }

    @Test fun stationValidation() {
        assertTrue(validStation("https://example.org:8040/feed.aac?lang=en"))
        assertFalse(validStation("file:///sdcard/report"))
        assertFalse(validStation("http://example.org/audio"))
        assertFalse(validStation("https://name:pass@example.org/"))
        assertFalse(validStation("https://"))
    }

    @Test fun estimatedTimeExcludesWarmupAndCompletion() {
        assertNull(remainingSpeechSeconds(5000, 1, 10))
        assertEquals(20L, remainingSpeechSeconds(5000, 2, 10))
        assertNull(remainingSpeechSeconds(30000, 10, 10))
    }

    @Test fun cueSearchPreservesOverlapsAndGaps() {
        val rows = listOf(Cue(-1, "untimed"), Cue(0,"first",800), Cue(100,"overlap",300), Cue(900,"last",1200))
        for (list in listOf(rows, rows.reversed(), emptyList())) {
            val index = CueIndex(list)
            for (time in 0..1300 step 5) assertEquals(activeCue(list, time), index.at(time))
        }
    }

    @Test fun timedWordsCanRevealPausesEvenWhenCuesTouch() {
        val cues = listOf(Cue(0,"A report",16000, listOf(Word(0,"A"), Word(13000,"report"))),
            Cue(16000,"Next item",32000,listOf(Word(16000,"Next"),Word(16700,"item"))))
        assertEquals(2, planChapters(32000, emptyList(), cues) { "section" }.size)
    }

    @Test fun repeatedCoverageNeedsSharedPhrases() {
        val text = "Engineers inspected the crossing after storms damaged several roads along the eastern shoreline during the night."
        val first = phrases(text)
        assertTrue(similarReport(first, phrases(text.uppercase())))
        assertFalse(similarReport(first, phrases("Engineers inspected several roads after storms in the west.")))
        assertFalse(similarReport(phrases("This is the news today"), first))
    }

    @Test fun stopAfterBulletinCancelsTimedAlarm() {
        var scheduled = false
        val timer = SleepTimer({ _, _ -> scheduled = true }, { scheduled = false }, { fail() })
        timer.set(10)
        assertTrue(scheduled)
        timer.set(SleepTimer.END_OF_BULLETIN)
        assertFalse(scheduled)
        assertTrue(timer.stopAtBoundary())
        timer.set(0)
        assertFalse(timer.stopAtBoundary())
    }
}
