package uk.headlines.app;

import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import java.nio.file.Files;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BulletinsTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();

    @Test public void feedRevalidationNeedsAValidatorAndRespectsNoStore() {
        assertTrue(Bulletins.cacheableFeed("W/abc", 0, "no-cache"));
        assertTrue(Bulletins.cacheableFeed(null, 42, null));
        assertFalse(Bulletins.cacheableFeed("", 0, null));
        assertFalse(Bulletins.cacheableFeed("abc", 42, "private, No-Store"));
    }

    @Test public void onlyStrongMatchingValidatorsAndSizesAvoidTheBody() {
        String tag = "\"a\"";
        assertTrue(Bulletins.sameStrongAudio(tag, tag, 12, 12));
        assertFalse(Bulletins.sameStrongAudio(tag, tag, 12, -1));
        assertFalse(Bulletins.sameStrongAudio(tag, tag, 12, 13));
        assertFalse(Bulletins.sameStrongAudio(tag, null, 12, 12));
        assertFalse(Bulletins.sameStrongAudio("W/" + tag, "W/" + tag, 12, 12));
        assertFalse(Bulletins.sameStrongAudio("", "", 12, 12));
    }

    @Test public void publicationComesOnlyFromTheFinalFeedTimestamp() {
        org.junit.Assert.assertEquals(123L, Bulletins.EditionTimes.publication("news|a|123"));
        for (String identity : new String[]{null, "", "123", "news|", "news|unknown", "news|-1", "|0"}) {
            org.junit.Assert.assertEquals(0L, Bulletins.EditionTimes.publication(identity));
        }
    }

    @Test public void olderAndFutureDatesUseLocalCalendarTime() {
        long now = 1700000000000L;
        assertTrue(Bulletins.EditionTimes.relative(now, now));
        assertTrue(Bulletins.EditionTimes.relative(now - 86_399_999, now));
        assertFalse(Bulletins.EditionTimes.relative(now - 86_400_000, now));
        assertFalse(Bulletins.EditionTimes.relative(now + 1, now));
        assertFalse(Bulletins.EditionTimes.relative(0, now));
    }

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
