package uk.headlines.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PublisherTextTest {
    @Test fun readsTimedCuesWithBothDecimalSeparators() {
        val body = "WEBVTT\n\n00:02.000 --> 00:04.300 align:start\nOne\nline\n\n2\n00:00:07,001 --> 00:00:08,400\nNext"
        assertEquals(listOf(Cue(2000, "One line", 4300), Cue(7001, "Next", 8400)),
            PublisherText.transcript(body))
    }

    @Test fun neverInventsTimesForPlainText() {
        assertEquals(listOf(Cue(-1, "Paragraph")), PublisherText.transcript("Paragraph"))
    }

    @Test fun ignoresReversedTimings() {
        val cues = PublisherText.transcript("00:04.000 --> 00:03.000\nFirst\n\n00:06.000 --> 00:09.000\nSecond")
        assertEquals(listOf(Cue(6000, "Second", 9000)), cues)
    }
}
