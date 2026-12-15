package uk.headlines.app;

import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Private snapshots outside the rotating download list. Call from a worker thread. */
final class PinnedAudio {
    private static final Object LOCK = new Object();
    private final File root;
    private final File directory;
    private final long limit;

    PinnedAudio(File root, long limit) {
        this.root = root;
        this.directory = new File(root, "pinned");
        this.limit = limit;
    }

    File file(SavedDownload item) {
        String name = item.id() + "." + item.savedAt() + "." + item.bytes() + ".mp3";
        File target = new File(directory, name);
        if (!directory.equals(target.getParentFile())) throw new IllegalArgumentException("Invalid source");
        return target;
    }

    boolean pin(SavedDownload item) throws IOException {
        // Share the source lock with Bulletins refresh and removal, then serialize quota checks.
        synchronized (item.id().intern()) {
            synchronized (LOCK) {
                File target = file(item);
                File source = new File(root, item.id() + ".mp3");
                if (item.bytes() <= 0 || !item.matches(source)) return false;
                if (target.exists()) return target.isFile() && target.length() == item.bytes()
                    && sameAudio(source, target);
                Files.createDirectories(directory.toPath());
                File staging = new File(directory, "pending.part");
                Files.deleteIfExists(staging.toPath());
                File[] files = directory.listFiles();
                if (files == null) throw new IOException("Cannot read pinned audio");
                long available = limit;
                for (File saved : files) available -= saved.length();
                if (available < item.bytes()) return false;
                try {
                    Files.copy(source.toPath(), staging.toPath());
                    if (staging.length() != item.bytes()) return false;
                    Files.move(staging.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
                    return true;
                } finally {
                    Files.deleteIfExists(staging.toPath());
                }
            }
        }
    }

    // A refreshed edition can reuse both the timestamp and the byte count.
    private static boolean sameAudio(File source, File target) throws IOException {
        try (var current = Files.newInputStream(source.toPath());
             var pinned = new DataInputStream(Files.newInputStream(target.toPath()))) {
            byte[] left = new byte[8192];
            byte[] right = new byte[left.length];
            int count;
            while ((count = current.read(left)) != -1) {
                pinned.readFully(right, 0, count);
                for (int i = 0; i < count; i++) {
                    if (left[i] != right[i]) return false;
                }
            }
            return pinned.read() == -1;
        }
    }

    boolean remove(SavedDownload item) throws IOException {
        synchronized (LOCK) {
            return Files.deleteIfExists(file(item).toPath());
        }
    }
}
