package uk.headlines.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ListeningMetricsTest {
    private val zone = ZoneId.of("Europe/London")
    private val today = LocalDate.of(2026, 3, 30)
    private val day = today.toEpochDay()
    private val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()

    @Test fun splitMidnightAndAccumulate() {
        val encoded = addListeningTime("$day=100", 3000, midnight + 1000, zone)
        assertEquals(mapOf(day - 1 to 2000L, day to 1100L), dailyTotals(encoded, day))
        assertEquals(encoded, addListeningTime(encoded, -1, midnight, zone))
    }

    @Test fun springClockChange() {
        val hour = 3600000L
        assertEquals(mapOf(day - 1 to 23 * hour, day - 2 to hour),
            dailyTotals(addListeningTime("", 24 * hour, midnight, zone), day))
    }

    @Test fun autumnClockChange() {
        val date = LocalDate.of(2026, 10, 26)
        val end = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val fullDay = 25 * 3600000L
        assertEquals(mapOf(date.toEpochDay() - 1 to fullDay),
            dailyTotals(addListeningTime("", fullDay, end, zone), date.toEpochDay()))
    }

    @Test fun keepOnlyValidRecentDays() {
        assertEquals(mapOf(1L to 22L, 30L to 3L), dailyTotals("0=1,1=22,30=3,bad,20=-1,31=1", 30))
    }

    @Test fun lifetimeIsIndependentOfRecentRanking() {
        val sources = listOf(SourceTime("a", 9000, 2, mapOf(day - 7 to 500L, day to 100L)),
            SourceTime("b", 3000, 1, mapOf(day - 6 to 300L, day to 200L)))
        val all = listeningSummary(sources, today, 0)
        assertEquals(12000L, all.total)
        assertEquals(3, all.finished)
        assertEquals("a", all.ranked.first().first)
        assertEquals(1100L, listeningSummary(sources, today, 30).total)
        val week = listeningSummary(sources, today, 7)
        assertEquals("b", week.ranked.first().first)
        assertEquals(600L, week.total)
        assertEquals(2, week.activeDays)
        assertEquals(300L, week.average)
        assertEquals(0L, listeningSummary(emptyList(), today, 7).average)
    }

    @Test fun estimatedDurationCannotClaimCompletion() {
        assertNull(savedProgress(3000, 0))
        assertEquals(.5f, savedProgress(3000, 6))
        assertEquals(.99f, savedProgress(6500, 6))
    }
}
