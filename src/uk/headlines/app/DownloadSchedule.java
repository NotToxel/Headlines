package uk.headlines.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

public final class DownloadSchedule {
    private static final String DUE = "uk.headlines.app.DOWNLOAD_DUE";
    private static final int DOWNLOAD_JOB = 516;
    static final String LAST_RUN = "last_run";

    enum Days {
        DAILY("Every day"), WEEKDAYS("Weekdays"), WEEKENDS("Weekends");
        final String label;
        Days(String label) { this.label = label; }
        boolean includes(int day) { return this == DAILY || (this == WEEKDAYS ? day <= 5 : day > 5); }
    }

    static final class Routine {
        final int minutes;
        final Days days;
        Routine(int minutes, Days days) { this.minutes = minutes; this.days = days; }
        String key() { return minutes + "," + days.name(); }

        ZonedDateTime next(ZonedDateTime now) {
            for (int offset = 0; offset <= 7; offset++) {
                var date = now.toLocalDate().plusDays(offset);
                if (!days.includes(date.getDayOfWeek().getValue())) continue;
                var candidate = date.atTime(minutes / 60, minutes % 60).atZone(now.getZone());
                if (candidate.isAfter(now)) return candidate;
            }
            throw new IllegalStateException("No next download day");
        }
    }

    private final Context context;
    final SharedPreferences values;

    DownloadSchedule(Context context) {
        this.context = context.getApplicationContext();
        values = this.context.getSharedPreferences("download_schedule", Context.MODE_PRIVATE);
    }

    List<Routine> routines() {
        List<Routine> result = new ArrayList<>();
        for (String key : values.getStringSet("routines", Collections.emptySet())) {
            String[] parts = key.split(",", 2);
            if (parts.length != 2) continue;
            try {
                int minutes = Integer.parseInt(parts[0]);
                if (minutes >= 0 && minutes < 1440) result.add(new Routine(minutes, Days.valueOf(parts[1])));
            } catch (IllegalArgumentException ignored) { }
        }
        result.sort(Comparator.comparingInt((Routine routine) -> routine.minutes).thenComparing(routine -> routine.days));
        return result;
    }

    boolean unmetered() { return values.getBoolean("unmetered", true); }

    void setUnmetered(boolean value) {
        values.edit().putBoolean("unmetered", value).apply();
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        if (jobs.getPendingJob(DOWNLOAD_JOB) != null) {
            jobs.cancel(DOWNLOAD_JOB);
            enqueue();
        }
    }

    void save(List<Routine> routines) {
        Set<String> keys = new TreeSet<>();
        for (Routine routine : routines) keys.add(routine.key());
        values.edit().putStringSet("routines", keys).apply();
        if (routines.isEmpty()) context.getSystemService(JobScheduler.class).cancel(DOWNLOAD_JOB);
        arm();
    }

    void restoreIfNeeded() {
        if (!routines().isEmpty() && alarm(PendingIntent.FLAG_NO_CREATE) == null) arm();
    }

    private void enqueue() {
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        if (routines().isEmpty() || jobs.getPendingJob(DOWNLOAD_JOB) != null) return;
        int network = unmetered() ? JobInfo.NETWORK_TYPE_UNMETERED : JobInfo.NETWORK_TYPE_ANY;
        jobs.schedule(new JobInfo.Builder(DOWNLOAD_JOB, new ComponentName(context, DownloadJob.class))
            .setRequiredNetworkType(network).setPersisted(true).build());
    }

    private void arm() {
        var now = ZonedDateTime.now();
        long trigger = routines().stream().map(routine -> routine.next(now)).min(ZonedDateTime::compareTo)
            .map(next -> next.toInstant().toEpochMilli()).orElse(0L);
        PendingIntent alarm = alarm(trigger == 0 ? PendingIntent.FLAG_NO_CREATE : 0);
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        if (trigger != 0) manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, alarm);
        else if (alarm != null) alarm.cancel();
    }

    private PendingIntent alarm(int flags) {
        return PendingIntent.getBroadcast(context, 0, new Intent(context, Receiver.class).setAction(DUE),
            PendingIntent.FLAG_IMMUTABLE | flags);
    }

    public static final class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            DownloadSchedule schedule = new DownloadSchedule(context);
            if (DUE.equals(intent.getAction())) schedule.enqueue();
            schedule.arm();
        }
    }
}
