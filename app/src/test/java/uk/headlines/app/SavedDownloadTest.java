package uk.headlines.app;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class SavedDownloadTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void onlyConfirmedEditionsAreRemoved() throws Exception {
        File original = temp.newFile("source.mp3");
        File partial = temp.newFile("other.part");
        File unrelated = temp.newFile("settings");
        var rows = SavedDownload.list(temp.getRoot());
        assertEquals(1, rows.size());
        File later = temp.newFile("later.mp3");
        assertTrue(rows.get(0).remove(temp.getRoot()));
        assertFalse(original.exists());
        assertTrue(partial.exists() && unrelated.exists() && later.exists());
    }

    @Test public void replacementDuringConfirmationIsPreserved() throws Exception {
        File original = temp.newFile("source.mp3");
        var row = SavedDownload.list(temp.getRoot()).get(0);
        Files.write(original.toPath(), new byte[]{1, 2});
        assertFalse(row.remove(temp.getRoot()));
        assertEquals(2, original.length());
    }
}
