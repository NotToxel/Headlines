package uk.headlines.app;

/** One briefing's media volume, in Android stream steps. */
final class VolumeRestore {
    private int original = -1;
    private int applied;

    void begin(int before, int target) {
        // Restarting a briefing while still at our preset must not lose the original level.
        if (before != applied || original < 0) original = before;
        applied = target;
        if (original == target) original = -1;
    }

    void observe(int current, boolean sameOutput) {
        if (!sameOutput || current != applied) original = -1;
    }

    int finish(int current, boolean sameOutput) {
        observe(current, sameOutput);
        int restore = original;
        original = -1;
        return restore;
    }
}
