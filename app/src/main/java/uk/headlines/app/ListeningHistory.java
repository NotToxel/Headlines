package uk.headlines.app;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

final class ListeningHistory {
    private ListeningHistory() {}

    static Set<String> read(Set<String> saved, String legacy) {
        if (saved != null) return saved;
        return legacy == null ? Collections.emptySet() : Collections.singleton(legacy);
    }

    static Set<String> complete(Set<String> saved, String listeningId) {
        // SharedPreferences owns the original set.
        Set<String> updated = new HashSet<>(saved);
        updated.add(listeningId);
        return updated;
    }
}
