package uk.headlines.app;

import java.util.List;

final class QueueEdit {
    private QueueEdit() {}

    record Removed<T>(int index, T item) {
        boolean restore(List<T> queue, int current) {
            if (current < 0 || index <= current || index > queue.size() || queue.contains(item)) return false;
            queue.add(index, item);
            return true;
        }
    }

    /** Null destination removes an item. Invalid indices must never fall back to removal. */
    static <T> boolean apply(List<T> queue, int current, int from, Integer to) {
        if (current < -1 || from <= current || from >= queue.size()) return false;
        if (to != null && (to <= current || to >= queue.size() || from == to)) return false;
        T moved = queue.remove(from);
        if (to != null) queue.add(to, moved);
        return true;
    }
}
