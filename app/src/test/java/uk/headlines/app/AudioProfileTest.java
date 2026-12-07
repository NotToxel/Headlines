package uk.headlines.app;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

public class AudioProfileTest {
    @Test public void closingMatchUsesEpisodeTime() {
        assertEquals(298_000, AudioProfile.closingBoundary(300_000, 260_000, 39_980, 34_000, () -> 38_000));
        assertEquals(0, AudioProfile.closingBoundary(300_000, 260_000, 39_980, 34_000, () -> 0));
    }

    @Test public void inaccurateSeeksFallBackToSequentialAnalysis() {
        assertEquals(0, AudioProfile.closingBoundary(300_000, 0, 40_000, 34_000, this::unexpectedMatch));
        assertEquals(0, AudioProfile.closingBoundary(300_000, 270_000, 30_000, 34_000, this::unexpectedMatch));
        assertEquals(0, AudioProfile.closingBoundary(300_000, 260_000, 35_000, 34_000, this::unexpectedMatch));
    }

    private int unexpectedMatch() {
        fail("An unreliable seek must be rejected before matching");
        return 0;
    }
}
