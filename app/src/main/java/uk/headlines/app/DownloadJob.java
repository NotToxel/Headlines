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
    private record Result(DownloadSchedule.Run run, ArrayList<String> ready, int total,
                          List<Bulletins.Episode> fresh, java.util.Set<String> missing) { }
    private record Active(JobParameters params, Future<?> task, DownloadCancellation cancellation) { }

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
        var cancellation = new DownloadCancellation();
        Future<?> task = worker.submit(() -> {
            Bulletins bulletins = new Bulletins(this, network);
            var refreshed = new HashMap<String, Bulletins.Result>();
            List<Result> results = new ArrayList<>();
            for (int i = 0; i < runs.size(); i++) {
                var run = runs.get(i);
                var sources = sourcesByRun.get(i);
                var ready = new ArrayList<String>();
                var fresh = new ArrayList<Bulletins.Episode>();
                var waiting = schedule.waiting(run.routine().id());
                var missing = new java.util.HashSet<String>();
                long deadline = run.due() + run.routine().window() * 60_000L;
                for (var source : sources) {
                    if (Thread.currentThread().isInterrupted()) return;
                    boolean retry = !waiting.isEmpty();
                    boolean check = !retry || (waiting.contains(source.id) && System.currentTimeMillis() <= deadline);
                    var result = check ? refreshed.computeIfAbsent(source.id, id -> bulletins.refresh(source, false, cancellation))
                        : new Bulletins.Result(bulletins.saved(source), true);
                    if (result.episode == null || (!result.downloaded && result.episode.savedAt < run.due())) {
                        missing.add(source.id);
                    }
                    if (result.episode == null) continue;
                    ready.add(source.id);
                    // An overlapping job might already have saved the fresh edition for this run.
                    if (result.downloaded || result.episode.savedAt >= run.due()) fresh.add(result.episode);
                }
                results.add(new Result(run, ready, sources.size(), fresh, missing));
            }
            main.post(() -> finish(params, schedule, results));
        });
        active.put(params.getJobId(), new Active(params, task, cancellation));
        return true;
    }

    private void finish(JobParameters params, DownloadSchedule schedule, List<Result> results) {
        Active running = active.get(params.getJobId());
        if (running == null || running.params() != params) return;
        active.remove(params.getJobId());
        for (Result result : results) {
            if (schedule.defer(result.run(), params.getJobId(), result.missing())) continue;
            if (!schedule.complete(result.run(), params.getJobId(), result.fresh())) continue;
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
        if (running != null) {
            running.cancellation().cancel();
            running.task().cancel(true);
        }
        return !new DownloadSchedule(this).pending(params.getJobId()).isEmpty();
    }

    @Override public void onDestroy() {
        active.values().forEach(job -> job.cancellation().cancel());
        active.clear();
        worker.shutdownNow();
        super.onDestroy();
    }
}
