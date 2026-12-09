package uk.headlines.app;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class AudioProfileTest {
    @Test public void adSkippingHasIndependentOptInsAndHonoursUndo() {
        AudioProfile.Range guess = new AudioProfile.Range(1000, 2000, false, true);
        AudioProfile.Range matched = new AudioProfile.Range(3000, 4000, true);
        AudioProfile.Range likely = new AudioProfile.Range(5000, 6000);
        assertFalse(guess.autoSkip(false, false, false));
        assertFalse(guess.autoSkip(true, false, false));
        assertTrue(guess.autoSkip(false, true, false));
        assertFalse(guess.autoSkip(true, true, true));
        for (AudioProfile.Range range : new AudioProfile.Range[] {matched, likely}) {
            assertFalse(range.autoSkip(false, true, false));
            assertTrue(range.autoSkip(true, false, false));
            assertFalse(range.autoSkip(true, true, true));
        }
    }
    @Test public void scanProgressUsesDecodedAudioAndReservesCompletion() {
        AudioProfile.Stage stage = AudioProfile.Stage.ADS;
        assertEquals(0, AudioProfile.Progress.scanning(stage, 0, 60_000).percent());
        assertEquals(50, AudioProfile.Progress.scanning(stage, 300, 60_000).percent());
        assertEquals(99, AudioProfile.Progress.scanning(stage, 605, 60_000).percent());
        assertEquals(-1, AudioProfile.Progress.scanning(stage, 300, 0).percent());
    }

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
