package uk.headlines.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class ScanHistoryTest {
    @Test public void ignoresSkippedAdChecksAndReplacesRescans() {
        String history = ScanHistory.record("", "one", false, false, false, true, false);
        assertEquals(0, ScanHistory.summary(history).checked());
        history = ScanHistory.record(history, "one", true, true, true, false, true);
        history = ScanHistory.record(history, "two", true, false, true, true, true);
        var summary = ScanHistory.summary(history);
        assertEquals(new ScanHistory.Summary(2, 2, 1, 1, 1, 2), summary);
        assertFalse(summary.consistent(summary.outros()));
    }

    @Test public void boundedHistoryRequiresRecurringEdges() {
        String history = "";
        for (int i = 0; i < 12; i++) {
            history = ScanHistory.record(history, "item" + i, i < 2, false, false, i >= 4, i >= 5);
        }
        var summary = ScanHistory.summary(history);
        assertEquals(new ScanHistory.Summary(10, 0, 0, 0, 8, 7), summary);
        assertTrue(summary.consistent(summary.intros()));
        assertFalse(summary.consistent(summary.outros()));
    }
}
