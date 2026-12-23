package uk.headlines.app;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class ArtworkRequest<T> {
    enum Size {
        THUMBNAIL, FULL;

        int sampleSize(int longest) {
            // Keep at least 192 pixels for thumbnails before the final filtered resize.
            int sample = 1;
            while (longest / sample >= (this == THUMBNAIL ? 384 : 513)) sample *= 2;
            return sample;
        }
    }

    private final List<Consumer<T>> listeners = new ArrayList<>();
    private Size size = Size.THUMBNAIL;
    private boolean started;

    synchronized boolean add(Consumer<T> listener, boolean thumbnail) {
        if (!thumbnail) size = Size.FULL;
        listeners.add(listener);
        return !started && listeners.size() == 1;
    }

    synchronized Size start() {
        if (listeners.isEmpty()) return null;
        started = true;
        return size;
    }

    synchronized boolean remove(Consumer<T> listener) {
        listeners.remove(listener);
        // Keep running jobs available to rows that come back into view.
        return !started && listeners.isEmpty();
    }

    void finish(T result) {
        for (Consumer<T> listener : listeners) listener.accept(result);
        listeners.clear();
    }
}
