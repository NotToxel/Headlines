package uk.headlines.app;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.function.Function;
import java.util.function.Supplier;

/** One persistent preview per source. Artwork serializes requests for the same source. */
final class ThumbnailStore {
    interface Encoder<T> {
        boolean write(T preview, OutputStream output) throws IOException;
    }

    private final File directory;

    ThumbnailStore(File directory) {
        this.directory = directory;
    }

    private File file(String id) {
        return new File(directory, "thumb_" + id + ".png");
    }

    <T> T load(String id, Function<File, T> decode, Supplier<T> create, Encoder<T> encode) {
        File target = file(id);
        if (target.isFile()) {
            T saved = decode.apply(target);
            if (saved != null) return saved;
        }
        T preview = create.get();
        if (preview != null) save(id, preview, encode);
        return preview;
    }

    <T> void save(String id, T preview, Encoder<T> encode) {
        File target = file(id);
        File temp = new File(directory, target.getName() + ".tmp");
        try {
            try (OutputStream output = Files.newOutputStream(temp.toPath())) {
                if (!encode.write(preview, output)) return;
            }
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
            // Display the in-memory preview even if storage is full.
        } finally {
            temp.delete();
        }
    }
}
