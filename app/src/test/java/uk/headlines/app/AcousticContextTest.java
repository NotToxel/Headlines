package uk.headlines.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class AcousticContextTest {
    private List<AudioProfile.Range> scan(int before, int after) {
        var quiet = new AudioProfile.Window(0, 0);
        var speech = new AudioProfile.Window(0.03, 0.1);
        var loud = new AudioProfile.Window(0.12, 0.5);
        var windows = new ArrayList<>(Collections.nCopies(1300, speech));
        Collections.fill(windows.subList(300 - before, 300), quiet);
        Collections.fill(windows.subList(300, 500), loud);
        Collections.fill(windows.subList(500, 500 + after), quiet);
        return AudioProfile.detectAds(windows);
    }

    @Test public void silenceIsNotEvidenceOfAnAd() {
        assertTrue(scan(120, 120).isEmpty());
        assertTrue(scan(120, 5).isEmpty());
        assertTrue(scan(5, 120).isEmpty());
    }

    @Test public void preservesCandidateWithEnoughSurroundingAudio() {
        var results = scan(5, 5);
        assertEquals(1, results.size());
        assertEquals(30000, results.get(0).from);
        assertFalse(results.get(0).matchedPattern);
        assertFalse(results.get(0).autoSkip(false, false, false));
    }
}
