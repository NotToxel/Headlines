package uk.headlines.app;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.net.Network;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class DownloadJob extends JobService {
    private record Result(DownloadSchedule.Run run, ArrayList<String> ready, int total) { }
    private record Active(JobParameters params, Future<?> task) { }

    private final ExecutorService worker = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HashMap<Integer, Active> active = new HashMap<>();

    @Override public boolean onStartJob(JobParameters params) {
        DownloadSchedule schedule = new DownloadSchedule(this);
        var runs = schedule.pending(params.getJobId());
        if (runs.isEmpty()) return false;
        Network network = Build.VERSION.SDK_INT >= 28 ? params.getNetwork() : null;
        SourceCatalog catalog = SourceCatalog.get(this);
        var sourcesByRun = runs.stream().map(run -> run.routine().sources(catalog))
            .collect(java.util.stream.Collectors.toList());
        Future<?> task = worker.submit(() -> {
            Bulletins bulletins = new Bulletins(this, network);
            var refreshed = new HashMap<String, Boolean>();
            List<Result> results = new ArrayList<>();
            for (int i = 0; i < runs.size(); i++) {
                var sources = sourcesByRun.get(i);
                var ready = new ArrayList<String>();
                for (var source : sources) {
                    if (Thread.currentThread().isInterrupted()) return;
                    if (refreshed.computeIfAbsent(source.id, id -> bulletins.refresh(source).episode != null)) {
                        ready.add(source.id);
                    }
                }
                results.add(new Result(runs.get(i), ready, sources.size()));
            }
            main.post(() -> finish(params, schedule, results));
        });
        active.put(params.getJobId(), new Active(params, task));
        return true;
    }

    private void finish(JobParameters params, DownloadSchedule schedule, List<Result> results) {
        Active running = active.get(params.getJobId());
        if (running == null || running.params() != params) return;
        active.remove(params.getJobId());
        for (Result result : results) {
            if (!schedule.complete(result.run(), params.getJobId())) continue;
            schedule.values.edit().putInt(DownloadSchedule.LAST_READY, result.ready().size())
                .putInt(DownloadSchedule.LAST_TOTAL, result.total())
                .putLong(DownloadSchedule.LAST_RUN, System.currentTimeMillis()).apply();
            var routine = result.run().routine();
            if (routine.notifyWhenReady() && !result.ready().isEmpty()) {
                BriefingNotification.show(this, routine, result.ready(), result.total());
            }
        }
        jobFinished(params, !schedule.pending(params.getJobId()).isEmpty());
    }

    @Override public boolean onStopJob(JobParameters params) {
        Active running = active.remove(params.getJobId());
        if (running != null) running.task().cancel(true);
        return !new DownloadSchedule(this).pending(params.getJobId()).isEmpty();
    }

    @Override public void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
