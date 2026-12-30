package uk.headlines.app;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Runs on the playback service thread. A replacement cancels the previous alarm. */
final class SleepTimer implements Runnable {
    private final BiConsumer<Runnable, Long> schedule;
    private final Consumer<Runnable> cancel;
    private final Runnable expire;
    static final int END_OF_BULLETIN = -1;

    boolean stopAtBoundary() { return minutes == END_OF_BULLETIN; }

    private int minutes;

    SleepTimer(BiConsumer<Runnable, Long> schedule, Consumer<Runnable> cancel, Runnable expire) {
        this.schedule = schedule;
        this.cancel = cancel;
        this.expire = expire;
    }

    int minutes() { return minutes; }

    void set(int value) {
        cancel.accept(this);
        minutes = value;
        if (minutes > 0) schedule.accept(this, minutes * 60_000L);
    }

    @Override public void run() {
        if (minutes == 0) return;
        minutes = 0;
        expire.run();
    }
}
