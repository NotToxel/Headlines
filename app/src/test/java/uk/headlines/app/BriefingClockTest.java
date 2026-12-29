package uk.headlines.app;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class BriefingClockTest {
    @Test public void wholeEditionsFitInPriorityOrderAtTheirOwnSpeeds() {
        var budget = new BriefingClock.Budget(5);
        assertEquals(false, budget.include(0, 1));
        assertEquals(false, budget.include(301, 1));
        assertEquals(true, budget.include(360, 1.5f));
        assertEquals(false, budget.include(61, 1));
        assertEquals(true, budget.include(45, 0.75f));
        assertEquals(false, budget.include(1, 2));
    }

    @Test public void subtractsOnlyUpcomingEditsBeforeApplyingSpeed() {
        assertEquals(4000, BriefingClock.remaining(10000, 2000, 2000, 1.5f), 0);
        assertEquals(0, BriefingClock.remaining(10000, 9900, 200, 1f), 0);
    }
}
