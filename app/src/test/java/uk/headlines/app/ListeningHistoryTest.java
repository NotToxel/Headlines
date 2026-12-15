package uk.headlines.app;

import org.junit.Test;
import java.util.Set;
import static org.junit.Assert.*;

public class ListeningHistoryTest {
    @Test public void upgradePreservesCompletionAcrossRefreshAndReplay() {
        Set<String> original = ListeningHistory.read(null, "feed:a|1");
        assertTrue(original.contains("feed:a|1"));
        Set<String> saved = ListeningHistory.complete(original, "feed:b|2");
        assertFalse(original.contains("feed:b|2"));
        Set<String> restored = ListeningHistory.read(saved, null);
        assertTrue(restored.contains("feed:a|1"));
        assertTrue(restored.contains("feed:b|2"));
        assertFalse(restored.contains("feed:c|3"));
        assertEquals(restored, ListeningHistory.complete(restored, "feed:a|1"));
    }

    @Test public void firstCompletionLeavesOtherEditionsUnheard() {
        Set<String> empty = ListeningHistory.read(null, null);
        assertTrue(empty.isEmpty());
        Set<String> saved = ListeningHistory.complete(empty, "date:100");
        assertTrue(saved.contains("date:100"));
        assertFalse(saved.contains("date:101"));
    }
}
