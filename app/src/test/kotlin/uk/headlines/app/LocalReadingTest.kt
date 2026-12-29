package uk.headlines.app

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalReadingTest {
    @Test fun prefersClosestPauseAndFallsBackToMinute() {
        assertEquals(listOf(0, 62000, 120000), chapterStarts(155000, listOf(54000, 62000, 100000)))
    }

    @Test fun avoidsTinyFinalSections() {
        assertEquals(listOf(0), chapterStarts(74000, listOf(60000)))
        assertEquals(listOf(0, 60000), chapterStarts(80000, listOf(70000)))
    }

    @Test fun neverSeeksBeyondShortEdition() {
        assertEquals(emptyList<Int>(), chapterStarts(0, emptyList()))
        assertEquals(listOf(0), chapterStarts(12000, listOf(8000)))
    }
}
