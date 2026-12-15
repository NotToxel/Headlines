package uk.headlines.app;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import static org.junit.Assert.*;

public class PinnedAudioTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void refreshAndCacheRemovalLeavePinIntact() throws Exception {
        File root = temp.getRoot();
        File current = temp.newFile("source.mp3");
        Files.write(current.toPath(), new byte[]{1, 2});
        SavedDownload first = SavedDownload.list(root).get(0);
        PinnedAudio pins = new PinnedAudio(root, 4);
        assertTrue(pins.pin(first));
        assertTrue(pins.pin(first));
        File next = temp.newFile("source.part");
        Files.write(next.toPath(), new byte[]{3});
        Files.move(next.toPath(), current.toPath(), StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING);
        assertFalse(pins.pin(first));
        assertEquals(1, SavedDownload.list(root).size());
        assertTrue(SavedDownload.list(root).get(0).remove(root));
        assertArrayEquals(new byte[]{1, 2}, Files.readAllBytes(pins.file(first).toPath()));
        assertTrue(pins.remove(first));
        assertFalse(pins.file(first).exists());
    }

    @Test public void matchingSizeAndTimestampDoNotProveSameAudio() throws Exception {
        File root = temp.getRoot();
        File current = temp.newFile("source.mp3");
        byte[] original = new byte[8193];
        Files.write(current.toPath(), original);
        SavedDownload first = SavedDownload.list(root).get(0);
        assertTrue(new PinnedAudio(root, original.length).pin(first));

        byte[] replacement = original.clone();
        replacement[8192] = 1;
        Files.write(current.toPath(), replacement);
        assertTrue(current.setLastModified(first.savedAt()));
        SavedDownload refreshed = SavedDownload.list(root).get(0);
        assertEquals(first, refreshed);
        PinnedAudio pins = new PinnedAudio(root, original.length);
        assertFalse(pins.pin(refreshed));
        assertArrayEquals(original, Files.readAllBytes(pins.file(first).toPath()));
        assertArrayEquals(replacement, Files.readAllBytes(current.toPath()));
    }

    @Test public void limitSurvivesRestartAndRemovalFreesSpace() throws Exception {
        File root = temp.getRoot();
        Files.write(temp.newFile("one.mp3").toPath(), new byte[]{1});
        Files.write(temp.newFile("two.mp3").toPath(), new byte[]{2});
        var rows = SavedDownload.list(root);
        assertTrue(new PinnedAudio(root, 1).pin(rows.get(0)));
        PinnedAudio pins = new PinnedAudio(root, 1);
        assertFalse(pins.pin(rows.get(1)));
        assertFalse(pins.file(rows.get(1)).exists());
        assertTrue(pins.remove(rows.get(0)));
        assertTrue(pins.pin(rows.get(1)));
    }
}
