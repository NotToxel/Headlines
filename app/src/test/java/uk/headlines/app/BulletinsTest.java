package uk.headlines.app;

import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import java.nio.file.Files;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BulletinsTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();

    @Test public void datedItemsCanArriveOutOfOrder() {
        var first = new Bulletins.FeedAudio("audio", 100, "a");
        var next = new Bulletins.FeedAudio("audio", 200, "b");
        var undated = new Bulletins.FeedAudio("audio", 0, "c");
        assertTrue(first.supersedes(null));
        assertTrue(next.supersedes(first));
        assertFalse(first.supersedes(next));
        assertFalse(first.supersedes(first));
        assertFalse(undated.supersedes(first));
        assertFalse(first.supersedes(undated));
    }

    @Test public void onlyIdenticalAudioRetainsTheSavedFileAndCheckpoint() throws Exception {
        var saved = files.newFile();
        var incoming = files.newFile();
        var token = new DownloadCancellation();
        byte[] bytes = new byte[32769];
        Files.write(saved.toPath(), bytes);
        Files.write(incoming.toPath(), bytes);
        assertTrue(Bulletins.sameAudio(saved, incoming, token));
        bytes[32768] = 1;
        Files.write(incoming.toPath(), bytes);
        assertFalse(Bulletins.sameAudio(saved, incoming, token));
    }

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
