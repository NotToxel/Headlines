package uk.headlines.app;

final class BriefingClock {
    /** Keep whole editions in priority order, allowing a later shorter item to fit. */
    static final class Budget {
        private long remainingMs;

        Budget(int minutes) {
            remainingMs = minutes * 60_000L;
        }

        boolean include(int seconds, float speed) {
            if (seconds <= 0 || !(speed > 0) || !Float.isFinite(speed)) return false;
            long cost = (long) Math.ceil(seconds * 1000.0 / speed);
            if (cost > remainingMs) return false;
            remainingMs -= cost;
            return true;
        }
    }

    static double remaining(int duration, int position, int excluded, float speed) {
        return Math.max(0L, (long) duration - position - excluded) / (double) speed;
    }
}
