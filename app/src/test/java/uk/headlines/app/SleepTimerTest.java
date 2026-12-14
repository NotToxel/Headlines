package uk.headlines.app;

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class SleepTimerTest {
    private final Map<Runnable, Long> pending = new HashMap<>();
    private int notifications;
    private final SleepTimer timer = new SleepTimer(pending::put, pending::remove, this::onExpiry);

    private void onExpiry() {
        assertEquals(0, timer.minutes());
        notifications++;
    }

    @Test public void replacementExpiresOnceAndClearsBeforeNotifying() {
        timer.set(10);
        assertEquals(Long.valueOf(600000), pending.get(timer));
        timer.set(15);
        assertEquals(1, pending.size());
        assertEquals(Long.valueOf(900000), pending.get(timer));
        pending.keySet().iterator().next().run();
        timer.run();
        assertEquals(1, notifications);
    }

    @Test public void disabledTimerCannotPausePlayback() {
        timer.set(60);
        timer.set(0);
        assertTrue(pending.isEmpty());
        timer.run();
        assertEquals(0, notifications);
    }
}
