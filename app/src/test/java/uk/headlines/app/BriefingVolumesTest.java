package uk.headlines.app;

import org.junit.Test;

import static org.junit.Assert.*;

public class BriefingVolumesTest {
    private final BriefingVolumes volumes = new BriefingVolumes();
    private final MediaOutput speaker = new MediaOutput(MediaOutput.Kind.SPEAKER, "Phone", 1);
    private final MediaOutput headset = new MediaOutput(MediaOutput.Kind.BLUETOOTH, "Headset", 2);
    private final MediaOutput car = new MediaOutput(MediaOutput.Kind.BLUETOOTH, "Stereo", 3);

    @Test public void switchesOnActualOutputChangeEvenWithoutRestoration() {
        assertTrue(volumes.needsPreset(speaker, true, true));
        volumes.applied(speaker, 3, 10, false);
        assertTrue(volumes.needsPreset(headset, false, true));
        volumes.applied(headset, 8, 5, false);
        assertFalse(volumes.needsPreset(headset, false, true));
        assertTrue(volumes.needsPreset(car, false, true));
        volumes.applied(car, 2, 12, false);
        assertTrue(volumes.needsPreset(speaker, false, true));
        assertEquals(-1, volumes.finish(car, 12));
    }

    @Test public void singleVolumeModeOnlyAppliesToNewBriefings() {
        volumes.applied(speaker, 3, 10, true);
        assertFalse(volumes.needsPreset(headset, false, false));
        assertTrue(volumes.needsPreset(headset, true, false));
        assertEquals(-1, volumes.finish(headset, 10));
    }

    @Test public void restoresOriginalSpeakerLevelAfterHeadphonesDisconnect() {
        volumes.applied(speaker, 3, 10, true);
        volumes.observe(headset, 4);
        volumes.applied(headset, 4, 5, true);
        volumes.observe(headset, 6);
        volumes.applied(speaker, 10, 10, true);
        assertEquals(3, volumes.finish(speaker, 10));
    }

    @Test public void neverRestoresThePreviousOutputsLevelOnTheCar() {
        volumes.applied(speaker, 3, 10, true);
        volumes.applied(car, 6, 10, true);
        assertEquals(6, volumes.finish(car, 10));
        assertEquals(-1, volumes.finish(speaker, 10));
    }

    @Test public void duplicateCallbacksAndResumeRespectManualChanges() {
        volumes.applied(headset, 2, 5, true);
        volumes.observe(headset, 7);
        assertFalse(volumes.needsPreset(headset, false, true));
        volumes.observe(headset, 5);
        assertEquals(-1, volumes.finish(headset, 5));
    }
}
