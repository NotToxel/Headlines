package uk.headlines.app;

import java.util.List;

final class QueueEdit {
    private QueueEdit() {}

    /** Null destination removes an item. Invalid indices must never fall back to removal. */
    static <T> boolean apply(List<T> queue, int current, int from, Integer to) {
        if (current < -1 || from <= current || from >= queue.size()) return false;
        if (to != null && (to <= current || to >= queue.size() || from == to)) return false;
        T moved = queue.remove(from);
        if (to != null) queue.add(to, moved);
        return true;
    }
}
