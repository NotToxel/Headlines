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
    @Test public void repeatedOpeningWithoutLeadingSilenceCanEndAtEof() {
        var scan = new AdPatterns.Scanner(java.util.Collections.emptyList(), found -> {});
        var random = new java.util.Random(17);
        double[] block = random.doubles(200, 0.01, 0.5).toArray();
        for (double rms : block) scan.add(rms);
        for (int i = 0; i < 5; i++) scan.add(0);
        for (double rms : block) scan.add(rms);
        var guesses = scan.unseenRepeats(java.util.List.of(new AudioProfile.Range(20000, 20500)));
        assertEquals(2, guesses.size());
        assertEquals(0, guesses.get(0).from);
        assertEquals(20000, guesses.get(0).to);
        assertEquals(20500, guesses.get(1).from);
        assertEquals(40500, guesses.get(1).to);
        assertTrue(guesses.get(0).repeatedAudio);
        assertFalse(guesses.get(0).autoSkip(true, false, false));
    }

    @Test public void repeatedOpeningRequiresMoreThanASharedFiveSecondSting() {
        var scan = new AdPatterns.Scanner(java.util.Collections.emptyList(), found -> {});
        var random = new java.util.Random(71);
        double[] sting = random.doubles(50, 0.01, 0.5).toArray();
        for (int i = 0; i < 2; i++) {
            for (double rms : sting) scan.add(rms);
            for (int n = 0; n < 150; n++) scan.add(random.nextDouble());
            for (int n = 0; n < 5; n++) scan.add(0);
        }
        assertTrue(scan.unseenRepeats(java.util.List.of(new AudioProfile.Range(20000, 20500))).isEmpty());
    }

    @Test public void scanIndicatorStaysActiveBetweenMeasuredPhases() {
        for (var stage : AudioProfile.Stage.values()) {
            boolean running = stage != AudioProfile.Stage.COMPLETE && stage != AudioProfile.Stage.FAILED;
            assertEquals(running, new AudioProfile.Progress(stage).active());
            assertFalse(new AudioProfile.Progress(stage).measured());
            assertFalse(new AudioProfile.Progress(stage, 0).measured());
            assertEquals(running, new AudioProfile.Progress(stage, 50).measured());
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
