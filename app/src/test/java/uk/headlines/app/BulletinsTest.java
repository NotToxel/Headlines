package uk.headlines.app;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BulletinsTest {
    @Test public void acceptsAudioAndGenericBinaryResponsesForMediaValidation() {
        assertTrue(Bulletins.downloadableAudioType("audio/mpeg"));
        assertTrue(Bulletins.downloadableAudioType("Application/Octet-Stream; charset=binary"));
        assertTrue(Bulletins.downloadableAudioType("binary/octet-stream"));
        assertFalse(Bulletins.downloadableAudioType("text/html"));
        assertFalse(Bulletins.downloadableAudioType("video/mp4"));
        assertFalse(Bulletins.downloadableAudioType(null));
    }
}
