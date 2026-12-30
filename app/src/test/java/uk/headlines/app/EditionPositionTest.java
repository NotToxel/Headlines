package uk.headlines.app;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.assertEquals;

public class EditionPositionTest {
    private final String saved = EditionPosition.encode("1:2:3", "feed:a|b", 1200);

    @Test public void startupPreservesPossibleResumeLaterInQueue() {
        assertEquals(false, EditionPosition.canStartHead(false, true));
        assertEquals(true, EditionPosition.canStartHead(true, true));
        assertEquals(true, EditionPosition.canStartHead(false, false));
    }

    @Test public void onlyRecentlyVerifiedAudioCanAvoidNetwork() {
        assertEquals(true, EditionPosition.recentlyChecked(1000, 30999));
        assertEquals(false, EditionPosition.recentlyChecked(1000, 31000));
        assertEquals(false, EditionPosition.recentlyChecked(0, 1000));
        assertEquals(false, EditionPosition.recentlyChecked(2000, 1000));
    }

    @Test public void latestContinuesPastCompletedSourcesUnlessAnEarlierEditionIsNew() {
        var queue = List.of("one", "two", "three");
        assertEquals(1, EditionPosition.latestStart(queue, "two"::equals, "one"::equals));
        assertEquals(0, EditionPosition.latestStart(queue, "two"::equals, item -> false));
        assertEquals(0, EditionPosition.latestStart(queue, item -> false, item -> true));
    }

    @Test public void resumeHonoursTrimAndRejectsReplacementBeforeSeeking() {
        int matched = EditionPosition.restore(saved, "1:2:3", "feed:a|b", 2000);
        int replaced = EditionPosition.restore(saved, "1:2:4", "feed:a|b", 2000);
        assertEquals(1200, EditionPosition.initialSeek(matched, 500));
        assertEquals(1500, EditionPosition.initialSeek(matched, 1500));
        assertEquals(500, EditionPosition.initialSeek(replaced, 500));
        assertEquals(0, EditionPosition.initialSeek(replaced, 0));
    }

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
