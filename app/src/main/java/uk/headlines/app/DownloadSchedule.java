package uk.headlines.app;

import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class DownloadSchedule {
    private static final String DUE = "uk.headlines.app.DOWNLOAD_DUE";
    private static final String ALARM_TIME = "alarm_time";
    private static final String PENDING = "pending.";
    static final String WAITING = "waiting.";
    private static final String RECHECK = "recheck.";
    private static final String PAUSED = "paused.";
    private static final String MISSED = "missed.";
    private static final String EDITIONS = "editions.";
    private static final String RUN_DAY = "run_day.";
    static final int UNUSED_LIMIT = 3;
    static final int UNMETERED_JOB = 516;
    static final int CONNECTED_JOB = 517;
    static final String LAST_RUN = "last_run";
    static final String LAST_READY = "last_ready";
    static final String LAST_TOTAL = "last_total";

    static final int DAILY = 0b1111111;
    static final int WEEKDAYS = 0b0011111;
    static final int WEEKENDS = 0b1100000;

    enum Network {
        DEFAULT("Use download setting"), UNMETERED("Unmetered only"), CONNECTED("Any network");

        final String label;
        Network(String label) { this.label = label; }
    }

    record Routine(String id, int minutes, int days, String name, List<String> sourceIds,
                   boolean notifyWhenReady, Network network, boolean pauseWhenUnused, int window) {
        Routine(String id, int minutes, int days, String name, List<String> sourceIds,
                boolean notifyWhenReady, Network network, boolean pauseWhenUnused) {
            this(id, minutes, days, name, sourceIds, notifyWhenReady, network, pauseWhenUnused, 0);
        }

        Routine(String id, int minutes, int days, String name, List<String> sourceIds,
                boolean notifyWhenReady, Network network) {
            this(id, minutes, days, name, sourceIds, notifyWhenReady, network, true);
        }

        Routine {
            if ((window != 0 && window != 30 && window != 45) || minutes < 0 || minutes >= 1440 || days < 1 || days > DAILY) {
                throw new IllegalArgumentException("Invalid download routine");
            }
            if (id == null) id = UUID.randomUUID().toString();
            if (sourceIds != null) sourceIds = Collections.unmodifiableList(new ArrayList<>(sourceIds));
        }

        static Routine legacy(String key) {
            String[] parts = key.split(",", 2);
            if (parts.length != 2) throw new IllegalArgumentException("Invalid download routine");
            int days = switch (parts[1]) {
                case "DAILY" -> DAILY;
                case "WEEKDAYS" -> WEEKDAYS;
                case "WEEKENDS" -> WEEKENDS;
                default -> Integer.parseInt(parts[1]);
            };
            int minutes = Integer.parseInt(parts[0]);
            return new Routine(minutes + "," + days, minutes, days, "", null, false, Network.DEFAULT);
        }

        static Routine read(JSONObject json) throws JSONException {
            JSONArray ids = json.optJSONArray("sources");
            List<String> sources = null;
            if (ids != null) {
                sources = new ArrayList<>();
                for (int i = 0; i < ids.length(); i++) sources.add(ids.getString(i));
            }
            return new Routine(json.getString("id"), json.getInt("minutes"), json.getInt("days"),
                json.getString("name"), sources, json.getBoolean("notify"), Network.valueOf(json.getString("network")),
                json.optBoolean("pauseWhenUnused", true), json.optInt("window", 0));
        }

        JSONObject write() throws JSONException {
            JSONObject json = new JSONObject().put("id", id).put("minutes", minutes).put("days", days)
                .put("name", name).put("notify", notifyWhenReady).put("network", network.name())
                .put("pauseWhenUnused", pauseWhenUnused).put("window", window);
            if (sourceIds != null) json.put("sources", new JSONArray(sourceIds));
            return json;
        }

        String title() { return name.isEmpty() ? "News briefing" : name; }

        List<SourceCatalog.Source> sources(SourceCatalog catalog) {
            if (sourceIds == null) return catalog.selected();
            List<SourceCatalog.Source> sources = new ArrayList<>();
            for (String id : sourceIds) {
                SourceCatalog.Source source = catalog.find(id);
                if (source != null) sources.add(source);
            }
            return sources;
        }

        ZonedDateTime next(ZonedDateTime now) {
            for (int offset = 0; offset <= 7; offset++) {
                var date = now.toLocalDate().plusDays(offset);
                if ((days & (1 << (date.getDayOfWeek().getValue() - 1))) == 0) continue;
                var candidate = date.atTime(minutes / 60, minutes % 60).atZone(now.getZone());
                if (candidate.isAfter(now)) return candidate;
            }
            throw new IllegalStateException("No next download day");
        }
    }

    record Run(Routine routine, long due) { }

    private final Context context;
    final SharedPreferences values;

    DownloadSchedule(Context context) {
        this.context = context.getApplicationContext();
        values = this.context.getSharedPreferences("download_schedule", Context.MODE_PRIVATE);
    }

    List<Routine> routines() {
        List<Routine> result = new ArrayList<>();
        String saved = values.getString("briefings", null);
        if (saved == null) {
            Set<String> ids = new HashSet<>();
            for (String key : values.getStringSet("routines", Collections.emptySet())) {
                try {
                    Routine routine = Routine.legacy(key);
                    if (ids.add(routine.id())) result.add(routine);
                } catch (IllegalArgumentException ignored) { }
            }
        } else {
            try {
                JSONArray items = new JSONArray(saved);
                for (int i = 0; i < items.length(); i++) {
                    try { result.add(Routine.read(items.getJSONObject(i))); }
                    catch (JSONException | IllegalArgumentException ignored) { }
                }
            } catch (JSONException ignored) { }
        }
        result.sort(Comparator.comparingInt(Routine::minutes).thenComparing(Routine::days).thenComparing(Routine::id));
        return result;
    }

    boolean unmetered() { return values.getBoolean("unmetered", true); }

    boolean paused(String id) { return values.getBoolean(PAUSED + id, false); }

    void resume(String id) {
        resetActivity(values.edit().remove(PAUSED + id), id).apply();
        arm();
        enqueue();
    }

    private static SharedPreferences.Editor resetActivity(SharedPreferences.Editor edit, String id) {
        return edit.remove(MISSED + id).remove(EDITIONS + id).remove(RUN_DAY + id);
    }

    void played(Bulletins.Episode episode) {
        String key = edition(episode);
        var edit = values.edit().putString("played." + episode.source.id, key);
        for (Routine routine : routines()) {
            if (values.getStringSet(EDITIONS + routine.id(), Collections.emptySet()).contains(key)) {
                resetActivity(edit, routine.id());
            }
        }
        edit.apply();
    }

    private static String edition(Bulletins.Episode episode) {
        return episode.source.id + ":" + episode.editionKey;
    }

    boolean backgroundRestricted() {
        return android.os.Build.VERSION.SDK_INT >= 28
            && context.getSystemService(ActivityManager.class).isBackgroundRestricted();
    }

    void setUnmetered(boolean value) {
        values.edit().putBoolean("unmetered", value).apply();
        enqueue();
    }

    void save(List<Routine> routines) {
        JSONArray items = new JSONArray();
        try {
            for (Routine routine : routines) items.put(routine.write());
        } catch (JSONException failure) {
            throw new IllegalStateException("Could not save briefing routines", failure);
        }
        queueDue();
        var edit = values.edit().putString("briefings", items.toString()).remove("routines");
        for (Routine previous : routines()) {
            if (!routines.contains(previous)) {
                edit.remove(PENDING + previous.id()).remove(RECHECK + previous.id()).remove(WAITING + previous.id());
                BriefingNotification.cancel(context, previous.id());
            }
            Routine replacement = routines.stream().filter(routine -> routine.id().equals(previous.id()))
                .findFirst().orElse(null);
            if (replacement == null || !replacement.pauseWhenUnused()) {
                resetActivity(edit.remove(PAUSED + previous.id()), previous.id());
            }
        }
        edit.apply();
        arm();
        enqueue();
    }

    private int jobId(Routine routine) {
        boolean wifiOnly = switch (routine.network()) {
            case DEFAULT -> unmetered();
            case UNMETERED -> true;
            case CONNECTED -> false;
        };
        return wifiOnly ? UNMETERED_JOB : CONNECTED_JOB;
    }

    List<Run> pending(int jobId) {
        List<Run> runs = new ArrayList<>();
        for (Routine routine : routines()) {
            long due = values.getLong(PENDING + routine.id(), 0);
            if (due > 0 && values.getLong(RECHECK + routine.id(), 0) <= System.currentTimeMillis()
                    && !paused(routine.id()) && jobId(routine) == jobId) runs.add(new Run(routine, due));
        }
        return runs;
    }

    static long nextCheck(long due, long now, int minutes) {
        if (minutes == 0 || now < due) return 0;
        long next = now + 15 * 60_000L;
        return next <= due + minutes * 60_000L ? next : 0;
    }

    Set<String> waiting(String id) {
        return values.getStringSet(WAITING + id, Collections.emptySet());
    }

    boolean defer(Run run, int jobId, Set<String> missing) {
        String id = run.routine().id();
        long next = nextCheck(run.due(), System.currentTimeMillis(), run.routine().window());
        if (missing.isEmpty() || next == 0 || values.getLong(PENDING + id, 0) != run.due()
                || jobId(run.routine()) != jobId) return false;
        values.edit().putLong(RECHECK + id, next).putStringSet(WAITING + id, missing).apply();
        arm();
        return true;
    }

    boolean complete(Run run, int jobId, List<Bulletins.Episode> fresh) {
        String key = PENDING + run.routine().id();
        if (values.getLong(key, 0) != run.due() || jobId(run.routine()) != jobId) return false;
        var edit = values.edit().remove(key).remove(RECHECK + run.routine().id()).remove(WAITING + run.routine().id());
        if (run.routine().pauseWhenUnused() && !fresh.isEmpty()) {
            String id = run.routine().id();
            boolean played = fresh.stream().anyMatch(episode ->
                edition(episode).equals(values.getString("played." + episode.source.id, "")));
            if (played) {
                resetActivity(edit, id);
            } else {
                long day = Instant.ofEpochMilli(run.due()).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay();
                long lastDay = values.getLong(RUN_DAY + id, Long.MIN_VALUE);
                var editions = new HashSet<>(values.getStringSet(EDITIONS + id, Collections.emptySet()));
                int previous = editions.size();
                fresh.forEach(episode -> editions.add(edition(episode)));
                if (editions.size() > previous) {
                    edit.putStringSet(EDITIONS + id, editions).putLong(RUN_DAY + id, Math.max(lastDay, day))
                        .putInt(MISSED + id, countMissed(values.getInt(MISSED + id, 0), lastDay, day));
                }
            }
        }
        edit.apply();
        return true;
    }

    static int countMissed(int count, long lastDay, long day) {
        return day > lastDay ? Math.min(UNUSED_LIMIT, count + 1) : count;
    }

    void restoreIfNeeded() {
        if (alarm(PendingIntent.FLAG_NO_CREATE) == null || values.getLong(ALARM_TIME, 0) == 0) restore();
        else enqueue();
    }

    private void enqueue() {
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        for (int id : new int[] {UNMETERED_JOB, CONNECTED_JOB}) {
            JobInfo existing = jobs.getPendingJob(id);
            boolean hasPending = !pending(id).isEmpty();
            int network = id == UNMETERED_JOB ? JobInfo.NETWORK_TYPE_UNMETERED : JobInfo.NETWORK_TYPE_ANY;
            // Older builds reused job 516 for either network setting.
            if (existing != null && (existing.getExtras().getInt("network") != network || !hasPending)) {
                jobs.cancel(id);
                existing = null;
            }
            if (existing == null && hasPending) {
                var extras = new android.os.PersistableBundle();
                extras.putInt("network", network);
                jobs.schedule(new JobInfo.Builder(id, new ComponentName(context, DownloadJob.class))
                    .setRequiredNetworkType(network).setPersisted(true).setExtras(extras).build());
            }
        }
    }

    private void restore() {
        queueDue();
        arm();
        enqueue();
    }

    private void queueDue() {
        long trigger = values.getLong(ALARM_TIME, 0);
        var now = ZonedDateTime.now();
        if (trigger == 0 || trigger > now.toInstant().toEpochMilli()) return;
        var beforeTrigger = Instant.ofEpochMilli(trigger - 1).atZone(now.getZone());
        var edit = values.edit();
        for (Routine routine : routines()) {
            String id = routine.id();
            if (paused(id)) continue;
            var due = routine.next(beforeTrigger);
            if (due.isAfter(now)) continue;
            if (routine.pauseWhenUnused() && values.getInt(MISSED + id, 0) >= UNUSED_LIMIT) {
                edit.putBoolean(PAUSED + id, true).remove(PENDING + id);
            } else if (values.getLong(PENDING + id, 0) == 0) {
                edit.putLong(PENDING + id, due.toInstant().toEpochMilli());
            }
        }
        edit.apply();
    }

    private void arm() {
        var now = ZonedDateTime.now();
        long trigger = routines().stream().filter(routine -> !paused(routine.id()))
            .map(routine -> routine.next(now)).min(ZonedDateTime::compareTo)
            .map(next -> next.toInstant().toEpochMilli()).orElse(0L);
        for (Routine routine : routines()) {
            long retry = values.getLong(RECHECK + routine.id(), 0);
            if (retry > now.toInstant().toEpochMilli() && (trigger == 0 || retry < trigger)) trigger = retry;
        }
        values.edit().putLong(ALARM_TIME, trigger).apply();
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
            if (Intent.ACTION_TIME_CHANGED.equals(intent.getAction()) || Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction())) {
                schedule.arm();
                schedule.enqueue();
            } else {
                schedule.restore();
            }
        }
    }
}
