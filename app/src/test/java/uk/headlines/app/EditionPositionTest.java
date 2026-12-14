package uk.headlines.app;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class EditionPositionTest {
    private final String saved = EditionPosition.encode("1:2:3", "feed:a|b", 1200);

    @Test public void requiresBothRecordingAndFeedIdentity() {
        assertEquals(1200, EditionPosition.restore(saved, "1:2:3", "feed:a|b", 2000));
        assertEquals(0, EditionPosition.restore(saved, "1:2:4", "feed:a|b", 2000));
        assertEquals(0, EditionPosition.restore(saved, "1:2:3", "feed:c", 2000));
    }

    @Test public void resumeRequiresKnownDurationBeyondCheckpoint() {
        for (int duration : new int[]{-1, 0, 1199, 1200}) {
            assertEquals("duration " + duration, 0,
                EditionPosition.restore(saved, "1:2:3", "feed:a|b", duration));
        }
        assertEquals(1200, EditionPosition.restore(saved, "1:2:3", "feed:a|b", 1201));
    }

    @Test public void ignoresMissingInvalidAndFinishedPositions() {
        for (String value : new String[]{null, "", "bad|1:2:3|feed:a|b", "-1|1:2:3|feed:a|b", saved}) {
            assertEquals(0, EditionPosition.restore(value, "1:2:3", "feed:a|b", 1200));
        }
    }
}
