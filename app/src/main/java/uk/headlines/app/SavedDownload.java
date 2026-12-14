package uk.headlines.app;

import java.io.File;
import java.util.List;
import java.util.ArrayList;
import java.util.Comparator;

/** Snapshot of the files shown in the confirmation dialog, including unselected feeds. */
record SavedDownload(String id, long bytes, long savedAt) {
    static List<SavedDownload> list(File directory) {
        List<SavedDownload> rows = new ArrayList<>();
        File[] files = directory.listFiles((dir, name) -> name.endsWith(".mp3"));
        if (files == null) throw new IllegalStateException("Cannot list saved downloads");
        for (File file : files) {
            if (!file.isFile()) continue;
            String name = file.getName();
            rows.add(new SavedDownload(name.substring(0, name.length() - 4), file.length(), file.lastModified()));
        }
        rows.sort(Comparator.comparingLong(SavedDownload::savedAt).reversed());
        return rows;
    }

    boolean matches(File file) {
        return file.isFile() && file.length() == bytes && file.lastModified() == savedAt;
    }

    boolean remove(File directory) {
        File file = new File(directory, id + ".mp3");
        return file.getParentFile().equals(directory) && matches(file) && file.delete();
    }
}
