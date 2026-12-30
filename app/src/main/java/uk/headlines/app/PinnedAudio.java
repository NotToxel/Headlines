package uk.headlines.app;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Private snapshots outside the rotating download list. Call from a worker thread. */
final class PinnedAudio {
    static final long LIMIT = 256L * 1024 * 1024;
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

    record Pin(SavedDownload item, String listeningId, String title, String provider) {}

    private File index(SavedDownload item) {
        return new File(directory, file(item).getName() + ".info");
    }

    private static void writeIndex(File staging, Pin pin) throws IOException {
        try (var out = new DataOutputStream(Files.newOutputStream(staging.toPath()))) {
            out.writeInt(1);
            out.writeUTF(pin.item().id());
            out.writeLong(pin.item().bytes());
            out.writeLong(pin.item().savedAt());
            out.writeUTF(pin.listeningId());
            out.writeUTF(pin.title());
            out.writeUTF(pin.provider());
        }
    }

    private Pin readIndex(File entry) throws IOException {
        try (var in = new DataInputStream(Files.newInputStream(entry.toPath()))) {
            if (in.readInt() != 1) throw new IOException("Unknown pin format");
            String id = in.readUTF();
            if (id.isEmpty() || id.contains("/")) throw new IOException("Invalid pin source");
            var item = new SavedDownload(id, in.readLong(), in.readLong());
            if (item.bytes() <= 0 || !entry.equals(index(item))) throw new IOException("Invalid pin");
            return new Pin(item, in.readUTF(), in.readUTF(), in.readUTF());
        }
    }

    List<Pin> list() throws IOException {
        synchronized (LOCK) {
            List<Pin> pins = new ArrayList<>();
            if (!directory.exists()) return pins;
            Files.deleteIfExists(new File(directory, "pending.part").toPath());
            Files.deleteIfExists(new File(directory, "index.part").toPath());
            File[] entries = directory.listFiles((dir, name) -> name.endsWith(".info"));
            if (entries == null) throw new IOException("Cannot read pin index");
            for (File entry : entries) {
                Pin pin;
                try {
                    pin = readIndex(entry);
                } catch (IOException corrupt) {
                    // Preserve unreadable entries for explicit cleanup.
                    continue;
                }
                File audio = file(pin.item());
                if (audio.isFile() && audio.length() == pin.item().bytes()) pins.add(pin);
            }
            pins.sort(Comparator.comparingLong((Pin pin) -> pin.item().savedAt()).reversed());
            return pins;
        }
    }

    record Loose(String name, long bytes, long modified, SavedDownload original) {}

    private Loose inspect(File audio) {
        String name = audio.getName();
        if (!directory.equals(audio.getParentFile()) || !name.endsWith(".mp3")
                || !Files.isRegularFile(audio.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) return null;
        long bytes = audio.length();
        SavedDownload original = null;
        String stem = name.substring(0, name.length() - 4);
        int last = stem.lastIndexOf('.');
        int first = stem.lastIndexOf('.', last - 1);
        if (first > 0 && bytes > 0) {
            try {
                long date = Long.parseLong(stem.substring(first + 1, last));
                var item = new SavedDownload(stem.substring(0, first), bytes, date);
                if (date > 0 && file(item).equals(audio)) {
                    if (index(item).isFile()) {
                        try {
                            readIndex(index(item));
                            return null;
                        } catch (IOException damaged) {
                            // The original audio is still available for recovery.
                        }
                    }
                    original = item;
                }
            } catch (NumberFormatException ignored) {
                // Unknown names can still be exported or removed.
            }
        }
        return new Loose(name, bytes, audio.lastModified(), original);
    }

    List<Loose> looseFiles() throws IOException {
        synchronized (LOCK) {
            List<Loose> result = new ArrayList<>();
            if (!directory.exists()) return result;
            File[] files = directory.listFiles();
            if (files == null) throw new IOException("Cannot read pinned audio");
            for (File file : files) {
                Loose loose = inspect(file);
                if (loose != null) result.add(loose);
            }
            result.sort(Comparator.comparing(Loose::name));
            return result;
        }
    }

    boolean restore(Loose selected, String title, String provider) throws IOException {
        synchronized (LOCK) {
            if (selected.original() == null || !selected.equals(inspect(file(selected.original())))) return false;
            File staging = new File(directory, "index.part");
            try {
                writeIndex(staging, new Pin(selected.original(), "recovered:" + selected.name(), title, provider));
                Files.move(staging.toPath(), index(selected.original()).toPath(), StandardCopyOption.ATOMIC_MOVE);
                return true;
            } finally {
                Files.deleteIfExists(staging.toPath());
            }
        }
    }

    boolean export(Loose selected, java.io.OutputStream out) throws IOException {
        synchronized (LOCK) {
            File audio = new File(directory, selected.name());
            if (!selected.equals(inspect(audio))) return false;
            return Files.copy(audio.toPath(), out) == selected.bytes();
        }
    }

    boolean discard(Loose selected) throws IOException {
        synchronized (LOCK) {
            File audio = new File(directory, selected.name());
            return selected.equals(inspect(audio)) && Files.deleteIfExists(audio.toPath());
        }
    }

    long usage() throws IOException {
        synchronized (LOCK) {
            long used = 0;
            if (!directory.exists()) return used;
            File[] files = directory.listFiles();
            if (files == null) throw new IOException("Cannot read pinned audio");
            for (File file : files) if (file.getName().endsWith(".mp3")) used += file.length();
            return used;
        }
    }

    boolean pinIfCurrent(Pin selected, java.util.function.Supplier<Pin> readCurrent) throws IOException {
        synchronized (selected.item().id().intern()) {
            Pin current = readCurrent.get();
            return selected.equals(current) && pin(current);
        }
    }

    boolean pin(Pin pin) throws IOException {
        SavedDownload item = pin.item();
        // Share the source lock with Bulletins refresh and removal, then serialize quota checks.
        synchronized (item.id().intern()) {
            synchronized (LOCK) {
                File target = file(item);
                File source = new File(root, item.id() + ".mp3");
                if (item.bytes() <= 0 || !item.matches(source)) return false;
                if (target.exists()) return target.isFile() && target.length() == item.bytes()
                    && index(item).isFile() && readIndex(index(item)).listeningId().equals(pin.listeningId())
                    && sameAudio(source, target);
                Files.createDirectories(directory.toPath());
                File staging = new File(directory, "pending.part");
                Files.deleteIfExists(staging.toPath());
                long available = limit - usage();
                if (available < item.bytes()) return false;
                File metadata = new File(directory, "index.part");
                try {
                    writeIndex(metadata, pin);
                    Files.copy(source.toPath(), staging.toPath());
                    if (staging.length() != item.bytes()) return false;
                    // Publish audio last so an interrupted new pin stays invisible.
                    Files.move(metadata.toPath(), index(item).toPath(), StandardCopyOption.ATOMIC_MOVE);
                    Files.move(staging.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
                    return true;
                } finally {
                    Files.deleteIfExists(metadata.toPath());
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

    boolean remove(Pin pin) throws IOException {
        synchronized (LOCK) {
            File entry = index(pin.item());
            if (!entry.isFile() || !pin.equals(readIndex(entry))) return false;
            boolean removed = Files.deleteIfExists(file(pin.item()).toPath());
            Files.deleteIfExists(entry.toPath());
            return removed;
        }
    }
}
