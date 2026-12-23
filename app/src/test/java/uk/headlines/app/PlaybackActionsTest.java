package uk.headlines.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlaybackActionsTest {
    @Test public void rowTapResumesOnlyWhenThereIsAMatchingCheckpoint() {
        assertEquals(PlaybackActions.RESUME, PlaybackActions.queueAction(true));
        assertEquals(PlaybackActions.SOURCE, PlaybackActions.queueAction(false));
    }

    @Test public void replayOpensSavedAudioWithoutRestoringProgress() {
        assertTrue(PlaybackActions.startsPlayback(PlaybackActions.REPLAY));
        assertTrue(PlaybackActions.opensSavedSource(PlaybackActions.REPLAY));
        assertFalse(PlaybackActions.restoresPosition(PlaybackActions.REPLAY));
    }

    @Test public void resumeStillRestoresAndLatestStillRefreshes() {
        assertTrue(PlaybackActions.opensSavedSource(PlaybackActions.RESUME));
        assertTrue(PlaybackActions.restoresPosition(PlaybackActions.RESUME));
        assertFalse(PlaybackActions.opensSavedSource(PlaybackActions.LATEST));
        assertTrue(PlaybackActions.restoresPosition(PlaybackActions.LATEST));
        assertFalse(PlaybackActions.restoresPosition(PlaybackActions.NEW));
        assertFalse(PlaybackActions.restoresPosition(PlaybackActions.FIRST));
    }
}
