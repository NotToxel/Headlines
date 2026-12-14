package uk.headlines.app;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class BriefingClockTest {
    @Test public void subtractsOnlyUpcomingEditsBeforeApplyingSpeed() {
        assertEquals(4000, BriefingClock.remaining(10000, 2000, 2000, 1.5f), 0);
        assertEquals(0, BriefingClock.remaining(10000, 9900, 200, 1f), 0);
    }
}
