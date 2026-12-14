package uk.headlines.app;

final class BriefingClock {
    static double remaining(int duration, int position, int excluded, float speed) {
        return Math.max(0L, (long) duration - position - excluded) / (double) speed;
    }
}
