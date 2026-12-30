package uk.headlines.app;

import java.util.List;
import java.util.function.Predicate;

final class EditionPosition {
    private EditionPosition() {}

    // A later checkpoint can only win if every earlier edition is unchanged.
    static boolean canStartHead(boolean checkpoint, boolean unchangedBeforeStop) {
        return checkpoint || !unchangedBeforeStop;
    }

    static boolean recentlyChecked(long checked, long now) {
        return checked > 0 && checked <= now && now - checked < 30_000;
    }

    static <T> int latestStart(List<T> queue, Predicate<T> stoppedHere, Predicate<T> unchangedBeforeStop) {
        for (int i = 0; i < queue.size(); i++) {
            T edition = queue.get(i);
            if (stoppedHere.test(edition)) return i;
            if (!unchangedBeforeStop.test(edition)) break;
        }
        return 0;
    }

    static int initialSeek(int checkpoint, int trim) {
        return Math.max(checkpoint, trim);
    }

    static String encode(String editionKey, String listeningId, int millis) {
        return millis + "|" + editionKey + "|" + listeningId;
    }

    static int restore(String saved, String editionKey, String listeningId, int duration) {
        if (saved == null) return 0;
        int separator = saved.indexOf('|');
        if (separator <= 0) return 0;
        try {
            int millis = Integer.parseInt(saved.substring(0, separator));
            return millis > 0 && millis < duration && saved.equals(encode(editionKey, listeningId, millis))
                ? millis : 0;
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
