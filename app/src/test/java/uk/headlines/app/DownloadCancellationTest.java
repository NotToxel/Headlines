package uk.headlines.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

public final class DownloadCancellationTest {
    @Test public void cancellationDisconnectsActiveResponsesAndRejectsNewWork() throws Exception {
        var cancellation = new DownloadCancellation();
        var response = new Connection();
        var completed = new Connection();
        cancellation.track(response);
        cancellation.track(completed);
        cancellation.untrack(completed);

        cancellation.cancel();

        assertTrue(response.disconnected.await(2, TimeUnit.SECONDS));
        assertTrue(cancellation.isCancelled());
        assertEquals(1, completed.disconnected.getCount());
        assertThrows(IOException.class, () -> cancellation.track(new Connection()));
        assertThrows(IOException.class, cancellation::check);
    }

    @Test public void anInterruptedWorkerStopsWithoutCancellingOtherWorkers() throws Exception {
        var cancellation = new DownloadCancellation();
        Thread.currentThread().interrupt();
        try {
            assertThrows(IOException.class, cancellation::check);
        } finally {
            Thread.interrupted();
        }
        cancellation.check();
    }

    private static final class Connection extends HttpURLConnection {
        final CountDownLatch disconnected = new CountDownLatch(1);

        Connection() { super(null); }

        @Override public void connect() { }
        @Override public void disconnect() { disconnected.countDown(); }
        @Override public boolean usingProxy() { return false; }
    }
}
