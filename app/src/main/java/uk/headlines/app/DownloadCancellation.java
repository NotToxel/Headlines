package uk.headlines.app;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

final class DownloadCancellation {
    private final Set<HttpURLConnection> connections = new HashSet<>();
    private volatile boolean cancelled;

    boolean isCancelled() { return cancelled; }

    void check() throws IOException {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new IOException("Download interrupted");
    }

    synchronized void track(HttpURLConnection connection) throws IOException {
        check();
        connections.add(connection);
    }

    synchronized void untrack(HttpURLConnection connection) {
        connections.remove(connection);
    }

    void cancel() {
        List<HttpURLConnection> active;
        synchronized (this) {
            cancelled = true;
            active = new ArrayList<>(connections);
            connections.clear();
        }
        // Closing a response can block. Keep it off the UI thread.
        for (HttpURLConnection connection : active) CompletableFuture.runAsync(connection::disconnect);
    }
}
