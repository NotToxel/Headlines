package uk.headlines.app;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BulletinsTest {
    @Test public void identifiesEditionsAcrossRedownloads() {
        assertTrue(Bulletins.listeningId("item|0", 1).equals(Bulletins.listeningId("item|0", 2)));
        assertFalse(Bulletins.listeningId("|0", 1).equals(Bulletins.listeningId("|0", 2)));
        assertFalse(Bulletins.listeningId("a|1", 1).equals(Bulletins.listeningId("b|1", 1)));
    }

    @Test public void acceptsAudioAndGenericBinaryResponsesForMediaValidation() {
        assertTrue(Bulletins.downloadableAudioType("audio/mpeg"));
        assertTrue(Bulletins.downloadableAudioType("Application/Octet-Stream; charset=binary"));
        assertTrue(Bulletins.downloadableAudioType("binary/octet-stream"));
        assertFalse(Bulletins.downloadableAudioType("text/html"));
        assertFalse(Bulletins.downloadableAudioType("video/mp4"));
        assertFalse(Bulletins.downloadableAudioType(null));
    }
}
