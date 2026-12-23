package uk.headlines.app;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.junit.Assert.*;

public class ThumbnailStoreTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private static final ThumbnailStore.Encoder<byte[]> WRITE = (bytes, output) -> {
        output.write(bytes);
        return true;
    };

    private static byte[] read(File file) {
        try {
            byte[] data = Files.readAllBytes(file.toPath());
            return data.length == 0 ? null : data;
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
    }

    @Test public void reopeningUsesOnlyTheRequestedPreview() {
        var first = new ThumbnailStore(folder.getRoot());
        first.save("one", new byte[]{1}, WRITE);
        first.save("two", new byte[]{2}, WRITE);
        var reopened = new ThumbnailStore(folder.getRoot());
        assertArrayEquals(new byte[]{1}, reopened.load("one", ThumbnailStoreTest::read,
            () -> { throw new AssertionError("Unexpected fetch"); }, WRITE));
    }

    @Test public void invalidPreviewIsRebuiltOnce() {
        var store = new ThumbnailStore(folder.getRoot());
        store.save("one", new byte[0], WRITE);
        assertArrayEquals(new byte[]{3}, store.load("one", ThumbnailStoreTest::read, () -> new byte[]{3}, WRITE));
        assertArrayEquals(new byte[]{3}, store.load("one", ThumbnailStoreTest::read, () -> null, WRITE));
    }

    @Test public void failedWritePreservesPreviousPreview() {
        var store = new ThumbnailStore(folder.getRoot());
        store.save("one", new byte[]{1}, WRITE);
        store.save("one", new byte[]{2}, (bytes, output) -> {
            output.write(bytes);
            throw new IOException("Storage full");
        });
        assertArrayEquals(new byte[]{1}, store.load("one", ThumbnailStoreTest::read, () -> null, WRITE));
        assertEquals(1, folder.getRoot().list().length);
    }
}
