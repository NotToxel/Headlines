package uk.headlines.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class DownloadScheduleTest {
    @Test
    public void legacyPresetsFollowTheSelectedBriefingAndDoNotNotify() {
        assertEquals(DownloadSchedule.DAILY, DownloadSchedule.Routine.legacy("360,DAILY").days());
        assertEquals(DownloadSchedule.WEEKDAYS, DownloadSchedule.Routine.legacy("360,WEEKDAYS").days());
        assertEquals(DownloadSchedule.WEEKENDS, DownloadSchedule.Routine.legacy("360,WEEKENDS").days());

        var routine = DownloadSchedule.Routine.legacy("360,WEEKDAYS");
        assertEquals("360,31", routine.id());
        assertNull(routine.sourceIds());
        assertFalse(routine.notifyWhenReady());
        assertEquals(DownloadSchedule.Network.DEFAULT, routine.network());
    }

    @Test
    public void customDaysAdvanceToTheNextSelectedDay() {
        var routine = DownloadSchedule.Routine.legacy("360,34");
        var monday = ZonedDateTime.parse("2026-12-07T12:00Z[Europe/London]");
        var tuesday = ZonedDateTime.parse("2026-12-08T06:00Z[Europe/London]");
        var saturday = ZonedDateTime.parse("2026-12-12T06:00Z[Europe/London]");

        assertEquals(tuesday, routine.next(monday));
        assertEquals(saturday, routine.next(tuesday));
    }

    @Test
    public void springClockChangeMovesTheBriefingForwardByTheGap() {
        var routine = DownloadSchedule.Routine.legacy("90,64");
        var beforeChange = ZonedDateTime.parse("2026-03-28T12:00Z[Europe/London]");
        var afterChange = ZonedDateTime.parse("2026-03-29T02:30+01:00[Europe/London]");

        assertEquals(afterChange, routine.next(beforeChange));
    }

    @Test
    public void invalidLegacySchedulesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> DownloadSchedule.Routine.legacy("360,0"));
        assertThrows(IllegalArgumentException.class, () -> DownloadSchedule.Routine.legacy("1440,DAILY"));
    }

    @Test
    public void aNamedRoutineKeepsItsOwnOrderedSourceSelection() {
        var selection = new ArrayList<>(List.of("source-b", "source-a"));
        var routine = new DownloadSchedule.Routine("morning", 360, DownloadSchedule.DAILY,
            "Morning briefing", selection, true, DownloadSchedule.Network.UNMETERED);

        selection.clear();

        assertEquals(List.of("source-b", "source-a"), routine.sourceIds());
        assertThrows(UnsupportedOperationException.class, () -> routine.sourceIds().clear());
    }

    @Test
    public void unusedDownloadsCountOncePerScheduledDayAndStopAtThePauseLimit() {
        assertEquals(1, DownloadSchedule.countMissed(0, Long.MIN_VALUE, 10));
        assertEquals(1, DownloadSchedule.countMissed(1, 10, 10));
        assertEquals(2, DownloadSchedule.countMissed(1, 10, 13));
        assertEquals(2, DownloadSchedule.countMissed(2, 13, 12));
        assertEquals(3, DownloadSchedule.countMissed(2, 13, 14));
        assertEquals(3, DownloadSchedule.countMissed(3, 14, 15));
    }
}
