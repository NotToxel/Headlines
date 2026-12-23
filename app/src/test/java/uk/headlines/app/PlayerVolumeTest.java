package uk.headlines.app;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class PlayerVolumeTest {
    @Test public void choosesVolumeByActiveOutputAndExplicitCarAssignment() {
        MediaOutput speaker = new MediaOutput(MediaOutput.Kind.SPEAKER, "Phone", 1);
        MediaOutput headphones = new MediaOutput(MediaOutput.Kind.BLUETOOTH, "Headphones", 2);
        MediaOutput stereo = new MediaOutput(MediaOutput.Kind.BLUETOOTH, "Stereo", 3);
        String car = stereo.carKey();
        assertEquals(PlayerSettings.SPEAKER_VOLUME, speaker.volumeKey(true, car));
        assertEquals(PlayerSettings.BLUETOOTH_VOLUME, headphones.volumeKey(true, car));
        assertEquals(PlayerSettings.BLUETOOTH_VOLUME, stereo.volumeKey(true, ""));
        assertEquals(PlayerSettings.CAR_VOLUME, new MediaOutput(stereo.kind(), "Stereo", 7).volumeKey(true, car));
        assertEquals(PlayerSettings.MEDIA_VOLUME, stereo.volumeKey(false, car));
        MediaOutput usb = new MediaOutput(MediaOutput.Kind.USB, "Stereo", 4);
        assertEquals(PlayerSettings.MEDIA_VOLUME, usb.volumeKey(true, car));
        assertEquals(PlayerSettings.CAR_VOLUME, usb.volumeKey(true, usb.carKey()));
        assertEquals("", speaker.carKey());
    }

    @Test public void distinguishesSpeakerBluetoothAndWiredAudio() {
        assertEquals(MediaOutput.Kind.SPEAKER, MediaOutput.classify(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER));
        assertEquals(MediaOutput.Kind.BLUETOOTH, MediaOutput.classify(android.media.AudioDeviceInfo.TYPE_BLE_HEADSET));
        assertEquals(MediaOutput.Kind.BLUETOOTH, MediaOutput.classify(android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP));
        assertEquals(MediaOutput.Kind.OTHER, MediaOutput.classify(android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET));
    }

    @Test public void restoresOnceIncludingMutedStartsAndRepeatedLaunches() {
        VolumeRestore volume = new VolumeRestore();
        volume.begin(0, 8);
        volume.observe(8, true);
        volume.begin(8, 11);
        assertEquals(0, volume.finish(11, true));
        assertEquals(-1, volume.finish(11, true));
    }

    @Test public void manualChangeCancelsEvenIfListenerReturnsToPreset() {
        VolumeRestore volume = new VolumeRestore();
        volume.begin(2, 8);
        volume.observe(7, true);
        volume.observe(8, true);
        assertEquals(-1, volume.finish(8, true));
    }

    @Test public void finalCheckProtectsChangesAndOtherOutputs() {
        VolumeRestore volume = new VolumeRestore();
        volume.begin(2, 8);
        assertEquals(-1, volume.finish(6, true));
        volume.begin(2, 8);
        assertEquals(-1, volume.finish(8, false));
        volume.begin(8, 8);
        assertEquals(-1, volume.finish(8, true));
    }

    @Test public void roundsToAvailableMediaStepsWithoutMuting() {
        assertEquals(8, PlayerSettings.mediaStep(50, 15));
        assertEquals(1, PlayerSettings.mediaStep(5, 7));
        assertEquals(25, PlayerSettings.mediaStep(100, 25));
        assertEquals(0, PlayerSettings.mediaStep(50, 0));
    }
}
