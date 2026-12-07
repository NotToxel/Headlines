package uk.headlines.app;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.net.Network;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class DownloadJob extends JobService {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private JobParameters active;
    private Future<?> task;

    @Override public boolean onStartJob(JobParameters params) {
        DownloadSchedule schedule = new DownloadSchedule(this);
        var sources = SourceCatalog.get(this).selected();
        if (schedule.routines().isEmpty() || sources.isEmpty()) return false;
        active = params;
        Network network = Build.VERSION.SDK_INT >= 28 ? params.getNetwork() : null;
        task = worker.submit(() -> {
            Bulletins bulletins = new Bulletins(this, network);
            int ready = 0;
            for (var source : sources) {
                if (Thread.currentThread().isInterrupted()) return;
                if (bulletins.refresh(source).episode != null) ready++;
            }
            int saved = ready;
            main.post(() -> {
                if (active != params) return;
                active = null;
                schedule.values.edit().putLong(DownloadSchedule.LAST_RUN, System.currentTimeMillis())
                    .putInt("last_ready", saved).putInt("last_total", sources.size()).apply();
                jobFinished(params, false);
            });
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        active = null;
        if (task != null) task.cancel(true);
        return !new DownloadSchedule(this).routines().isEmpty();
    }

    @Override public void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
