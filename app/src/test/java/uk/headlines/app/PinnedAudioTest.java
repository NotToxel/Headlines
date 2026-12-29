package uk.headlines.app;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import static org.junit.Assert.*;

public class PinnedAudioTest {
    private static PinnedAudio.Pin snapshot(SavedDownload item) {
        return new PinnedAudio.Pin(item, "feed:example|42", "Morning ☀", "Example");
    }

    @Test public void interruptedWriteDoesNotHideOtherPinsOrBypassQuota() throws Exception {
        File root = temp.getRoot();
        Files.write(temp.newFile("sample.mp3").toPath(), new byte[]{1});
        var pin = snapshot(SavedDownload.list(root).get(0));
        var pins = new PinnedAudio(root, 2);
        assertTrue(pins.pin(pin));
        File folder = pins.file(pin.item()).getParentFile();
        File pending = new File(folder, "pending.part");
        Files.write(pending.toPath(), new byte[]{2});
        Files.write(new File(folder, "broken.mp3.info").toPath(), new byte[]{0});
        Files.write(new File(folder, "broken.mp3").toPath(), new byte[]{3});
        assertEquals(java.util.Collections.singletonList(pin), pins.list());
        assertFalse(pending.exists());
        assertEquals(2, pins.usage());
    }

    @Test public void firstPinRechecksIdentityUnderSourceLock() throws Exception {
        Files.write(temp.newFile("source.mp3").toPath(), new byte[]{1});
        SavedDownload item = SavedDownload.list(temp.getRoot()).get(0);
        PinnedAudio pins = new PinnedAudio(temp.getRoot(), 1);
        var selected = snapshot(item);
        var replacement = new PinnedAudio.Pin(item, "feed:new|43", selected.title(), selected.provider());
        assertFalse(pins.pinIfCurrent(selected, () -> null));
        assertFalse(pins.pinIfCurrent(selected, () -> {
            assertTrue(Thread.holdsLock(item.id().intern()));
            return replacement;
        }));
        assertTrue(pins.list().isEmpty());
        assertFalse(pins.file(item).exists());
        assertTrue(pins.pinIfCurrent(replacement, () -> replacement));
        assertEquals(replacement, pins.list().get(0));
    }

    @Test public void indexSurvivesCacheDeletionAndRejectsWrongIdentity() throws Exception {
        File root = temp.getRoot();
        Files.write(temp.newFile("local.news.mp3").toPath(), new byte[]{1});
        SavedDownload item = SavedDownload.list(root).get(0);
        PinnedAudio pins = new PinnedAudio(root, 1);
        assertTrue(pins.list().isEmpty());
        assertTrue(pins.pin(snapshot(item)));
        var other = new PinnedAudio.Pin(item, "date:43", "Morning ☀", "Example");
        assertFalse(pins.pin(other));
        assertTrue(item.remove(root));
        pins = new PinnedAudio(root, 1);
        assertFalse(pins.remove(other));
        assertEquals(java.util.Collections.singletonList(snapshot(item)), pins.list());
        assertTrue(pins.remove(snapshot(item)));
        assertTrue(pins.list().isEmpty());
    }

    @Test public void missingAudioIsInvisibleAndCanBeRepinned() throws Exception {
        File root = temp.getRoot();
        Files.write(temp.newFile("source.mp3").toPath(), new byte[]{1});
        SavedDownload item = SavedDownload.list(root).get(0);
        PinnedAudio pins = new PinnedAudio(root, 1);
        assertTrue(pins.pin(snapshot(item)));
        Files.delete(pins.file(item).toPath());
        assertTrue(pins.list().isEmpty());
        assertTrue(pins.pin(snapshot(item)));
        assertEquals(snapshot(item), pins.list().get(0));
    }

    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void refreshAndCacheRemovalLeavePinIntact() throws Exception {
        File root = temp.getRoot();
        File current = temp.newFile("source.mp3");
        Files.write(current.toPath(), new byte[]{1, 2});
        SavedDownload first = SavedDownload.list(root).get(0);
        PinnedAudio pins = new PinnedAudio(root, 4);
        assertTrue(pins.pin(snapshot(first)));
        assertTrue(pins.pin(snapshot(first)));
        File next = temp.newFile("source.part");
        Files.write(next.toPath(), new byte[]{3});
        Files.move(next.toPath(), current.toPath(), StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING);
        assertFalse(pins.pin(snapshot(first)));
        assertEquals(1, SavedDownload.list(root).size());
        assertTrue(SavedDownload.list(root).get(0).remove(root));
        assertArrayEquals(new byte[]{1, 2}, Files.readAllBytes(pins.file(first).toPath()));
        assertTrue(pins.remove(snapshot(first)));
        assertFalse(pins.file(first).exists());
    }

    @Test public void matchingSizeAndTimestampDoNotProveSameAudio() throws Exception {
        File root = temp.getRoot();
        File current = temp.newFile("source.mp3");
        byte[] original = new byte[8193];
        Files.write(current.toPath(), original);
        SavedDownload first = SavedDownload.list(root).get(0);
        assertTrue(new PinnedAudio(root, original.length).pin(snapshot(first)));

        byte[] replacement = original.clone();
        replacement[8192] = 1;
        Files.write(current.toPath(), replacement);
        assertTrue(current.setLastModified(first.savedAt()));
        SavedDownload refreshed = SavedDownload.list(root).get(0);
        assertEquals(first, refreshed);
        PinnedAudio pins = new PinnedAudio(root, original.length);
        assertFalse(pins.pin(snapshot(refreshed)));
        assertArrayEquals(original, Files.readAllBytes(pins.file(first).toPath()));
        assertArrayEquals(replacement, Files.readAllBytes(current.toPath()));
    }

    @Test public void limitSurvivesRestartAndRemovalFreesSpace() throws Exception {
        File root = temp.getRoot();
        Files.write(temp.newFile("one.mp3").toPath(), new byte[]{1});
        Files.write(temp.newFile("two.mp3").toPath(), new byte[]{2});
        var rows = SavedDownload.list(root);
        assertTrue(new PinnedAudio(root, 1).pin(snapshot(rows.get(0))));
        PinnedAudio pins = new PinnedAudio(root, 1);
        assertFalse(pins.pin(snapshot(rows.get(1))));
        assertFalse(pins.file(rows.get(1)).exists());
        assertTrue(pins.remove(snapshot(rows.get(0))));
        assertTrue(pins.pin(snapshot(rows.get(1))));
    }
}
