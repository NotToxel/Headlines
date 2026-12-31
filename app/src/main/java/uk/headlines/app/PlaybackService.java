package uk.headlines.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.MediaRouter;
import android.media.audiofx.LoudnessEnhancer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;

import uk.headlines.app.Bulletins.Episode;
import uk.headlines.app.Bulletins.Result;
import uk.headlines.app.SourceCatalog.Source;

public final class PlaybackService extends Service {
    private static final String CHANNEL = "headlines_playback";
    private static final int NOTIFICATION = 1;
    static final String TOGGLE = "uk.headlines.app.TOGGLE";
    static final String NEXT = "uk.headlines.app.NEXT";
    private static final String BACK = "uk.headlines.app.BACK";
    private static final String FORWARD = "uk.headlines.app.FORWARD";
    static final String STOP = "uk.headlines.app.STOP";

    final class LocalBinder extends Binder {
        PlaybackService service() { return PlaybackService.this; }
    }

    private final LocalBinder binder = new LocalBinder();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable stopAfterPause = () -> stopPlayback("Playback stopped");
    private final ExecutorService network = Executors.newFixedThreadPool(4);
    private final ExecutorService analysis = Executors.newSingleThreadExecutor();
    private final Map<Source, Result> editions = new HashMap<>();
    private final List<Episode> queue = new ArrayList<>();
    private Bulletins bulletins;
    private SourceCatalog catalog;
    private NotificationManager notifications;
    private MediaSession session;
    private AudioManager audioManager;
    private AudioAttributes attributes;
    private AudioFocusRequest focus;
    private PlayerSettings settings;
    private DownloadSchedule schedule;
    static final String PIN = "uk.headlines.app.PIN";
    private Episode pinned;
    private Episode activeEdition;
    private boolean recordedListening;
    private SharedPreferences adCorrections;
    private String correctionKey;
    private Artwork artwork;
    private AudioProfile profile;
    private List<AdPatterns.Template> adTemplates;
    private List<BriefingEdges.Template> edgeTemplates;
    private int matchedIntro;
    private int matchedOutro;
    private record SectionPreview(AudioProfile.Range range, int returnPosition, boolean resumeAfter) { }
    private SectionPreview preview;
    private List<AudioProfile.Range> matchedAds = Collections.emptyList();
    private Future<?> analyzing;
    private AudioProfile.Progress sectionProgress;
    private LoudnessEnhancer enhancer;
    private Bitmap cover;
    private int lastJump;
    private final Set<Integer> skippedAds = new HashSet<>();
    private final Set<Integer> restoredAds = new HashSet<>();
    private boolean playAfterAnalysis;
    private boolean playAfterInitialSeek;
    private boolean startedTrack;
    private boolean pendingMediaVolume;
    private final BriefingVolumes volumes = new BriefingVolumes();
    private MediaRouter volumeRouter;
    private final MediaRouter.SimpleCallback volumeChanges = new MediaRouter.SimpleCallback() {
        @Override public void onRouteVolumeChanged(MediaRouter router, MediaRouter.RouteInfo route) {
            if (volumeRouter != null) {
                volumes.observe(MediaOutput.current(PlaybackService.this),
                    audioManager.getStreamVolume(AudioManager.STREAM_MUSIC));
            }
        }

        @Override public void onRouteSelected(MediaRouter router, int type, MediaRouter.RouteInfo route) {
            checkPlayingOutput();
        }

        @Override public void onRouteChanged(MediaRouter router, MediaRouter.RouteInfo route) {
            checkPlayingOutput();
        }
    };
    private boolean resumeOnFocusGain;
    private Float trackSpeedOverride;
    private final android.util.LruCache<String, AudioProfile> profiles = new android.util.LruCache<>(12);
    private final SharedPreferences.OnSharedPreferenceChangeListener soundChanged = (prefs, key) -> {
        if (key != null && (key.startsWith("listened_ms.") || key.startsWith("position."))) return;
        if (hasTrack()) {
            applySound();
            if (settings.key(PlayerSettings.SPEED).equals(key) || PlayerSettings.SPEED.equals(key)) {
                trackSpeedOverride = settings.sourceSpeed(currentSource().id);
                if (isPlaying()) applySpeed();
            }
            if (activeEdition != pinned && profile == null && analyzing == null) analyze(queue.get(this.current));
            publish();
        }
    };
    private final Runnable widgetTick = () -> TransportKt.tickWidget(this);

    void removeWidgetTick() { handler.removeCallbacks(widgetTick); }

    void scheduleWidgetTick() {
        removeWidgetTick();
        handler.postDelayed(widgetTick, 1000);
    }

    private final Runnable editPlayback = new Runnable() {
        @Override public void run() {
            if (!isPlaying()) return;
            if (android.os.SystemClock.elapsedRealtime() >= nextCheckpoint) {
                checkpointListening(true);
                savePosition();
            }
            int playing = playbackId;
            applyEdits(position());
            if (playing == playbackId && isPlaying()) handler.postDelayed(this, 75);
        }
    };
    private MediaPlayer player;
    private FileInputStream trackAudio;
    private int seekTarget = -1;
    private int seekingTo = -1;
    private final Set<Runnable> observers = new HashSet<>();
    private int current = -1;
    private DownloadWork refreshWork;
    private DownloadWork recoveryWork;
    private int playbackId;
    private boolean foreground;
    private boolean loadingTrack;
    private boolean startingPlayback;
    private boolean savedBriefing;
    private boolean resumeLatest;
    private boolean destroyed;
    private String status = "";
    String title = "Ready to listen";

    @Override public void onCreate() {
        super.onCreate();
        // A launcher can retain the previous process’s RemoteViews after a kill.
        TransportKt.refreshWidgets(this);
        schedule = new DownloadSchedule(this);
        bulletins = new Bulletins(this);
        catalog = SourceCatalog.get(this);
        OfflineJob.observe(this, this::offlineChanged);
        artwork = Artwork.get(this);
        settings = new PlayerSettings(this);
        adCorrections = getSharedPreferences("ad_corrections", MODE_PRIVATE);
        settings.values.registerOnSharedPreferenceChangeListener(soundChanged);
        notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL,
            "Headlines playback", NotificationManager.IMPORTANCE_LOW));
        audioManager = getSystemService(AudioManager.class);
        attributes = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes).setWillPauseWhenDucked(true).setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener(this::audioFocusChanged, handler).build();
        session = new MediaSession(this, "Headlines");
        session.setSessionActivity(openPlayer());
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID | PlaybackState.ACTION_PLAY_FROM_SEARCH)
            .setState(PlaybackState.STATE_STOPPED, 0, 0).build());
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() {
                if (hasTrack()) resume();
                else if (!startingPlayback) PlaybackActions.start(PlaybackService.this, PlaybackActions.LATEST);
            }
            @Override public void onPlayFromSearch(String query, android.os.Bundle extras) {
                PlaybackActions.search(PlaybackService.this, query);
            }
            @Override public void onPlayFromMediaId(String id, android.os.Bundle extras) {
                if (PlaybackActions.LATEST.equals(id) || PlaybackActions.NEW.equals(id)
                        || PlaybackActions.OFFLINE.equals(id)) {
                    PlaybackActions.start(PlaybackService.this, id);
                } else if (id != null && id.startsWith("briefing:")) {
                    String name = id.substring("briefing:".length());
                    if (new Briefings(PlaybackService.this).names().contains(name)) {
                        PlaybackActions.playNamed(PlaybackService.this, name);
                    }
                } else if (id != null && id.startsWith("source:")) {
                    Source source = catalog.find(id.substring(7));
                    if (source != null && catalog.selected().contains(source)) {
                        PlaybackActions.startSource(PlaybackService.this, source.id, PlaybackActions.SOURCE);
                    }
                }
            }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToPrevious() { previous(); }
            @Override public void onSkipToNext() { next(); }
            @Override public void onFastForward() { skipForward(); }
            @Override public void onRewind() { skipBack(); }
            @Override public void onSeekTo(long position) { seek(position); }
            @Override public void onStop() { stopPlayback("Playback stopped"); }
            @Override public void onCustomAction(String action, android.os.Bundle extras) {
                if (FORWARD.equals(action)) skipForward();
                else if (BACK.equals(action)) skipBack();
                else if (STOP.equals(action)) stopPlayback("Playback stopped");
            }
        }, handler);
    }

    MediaSession.Token token() { return session.getSessionToken(); }

    @Override public IBinder onBind(Intent intent) { return binder; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        boolean briefing = BriefingNotification.PLAY.equals(action);
        if (PIN.equals(action) || briefing || PlaybackActions.startsPlayback(action)) {
            LiveRadioKt.stopRadio(this);
            if (!foreground) {
                foreground = true;
                session.setActive(true);
                startForeground(NOTIFICATION, notification(briefing || PlaybackActions.opensSavedSource(action) ? "Opening saved briefing…" : "Checking for the latest news…"));
            }
            String named = intent.getStringExtra(PlaybackActions.NAMED);
            if (named != null) {
                List<Source> selection = new Briefings(this).load(named, catalog);
                Source first = catalog.find(intent.getStringExtra(PlaybackActions.SOURCE_ID));
                if (PlaybackActions.FIRST.equals(action)) selection = selection.subList(0, Math.min(1, selection.size()));
                if (PlaybackActions.SOURCE.equals(action) && !selection.contains(first)) selection = Collections.emptyList();
                refresh(selection, first, action);
            } else if (PIN.equals(action)) {
                playPin(intent);
            } else if (briefing) {
                BriefingNotification.cancel(this, intent.getStringExtra(BriefingNotification.ROUTINE));
                playBriefing(intent.getStringArrayListExtra(BriefingNotification.SOURCES));
            } else if (PlaybackActions.opensSavedSource(action)) {
                List<String> ids = new ArrayList<>();
                for (Source source : queueSources()) ids.add(source.id);
                String requested = intent.getStringExtra(PlaybackActions.SOURCE_ID);
                // History can contain a saved edition outside the current briefing.
                if (requested != null && !ids.contains(requested)) ids = Collections.singletonList(requested);
                playBriefing(ids, requested, PlaybackActions.restoresPosition(action));
            } else if (PlaybackActions.OFFLINE.equals(action)) {
                List<String> ids = new ArrayList<>();
                for (Source source : catalog.selected()) ids.add(source.id);
                playBriefing(ids);
            } else if (PlaybackActions.BUDGET.equals(action)) {
                refresh(catalog.selected(), null, action, intent.getIntExtra("minutes", 0));
            } else if (PlaybackActions.FIRST.equals(action)) {
                List<Source> selected = catalog.selected();
                refresh(selected.subList(0, Math.min(1, selected.size())), null, action);
            } else if (PlaybackActions.SOURCE.equals(action)) {
                playSource(catalog.find(intent.getStringExtra(PlaybackActions.SOURCE_ID)));
            } else refresh(catalog.selected(), null, action);
        } else if (TOGGLE.equals(action) && foreground) toggle();
        else if (NEXT.equals(action) && foreground) next();
        else if (FORWARD.equals(action) && foreground) skipForward();
        else if (BACK.equals(action) && foreground) skipBack();
        else if (STOP.equals(action)) stopPlayback("Playback stopped");
        else if (!foreground) stopSelf(startId);
        return START_NOT_STICKY;
    }

    void observe(Runnable listener) {
        observers.add(listener);
        listener.run();
    }

    void stopObserving(Runnable listener) {
        observers.remove(listener);
    }

    Result edition(Source source) {
        Result result = editions.get(source);
        if (queue.isEmpty() || result == null) {
            Episode saved = bulletins.saved(source);
            if (result == null || (saved != null && (result.episode == null || !result.episode.editionKey.equals(saved.editionKey)))) {
                return new Result(saved, false);
            }
        }
        return result;
    }
    List<Source> queueSources() {
        if (queue.isEmpty()) return catalog.selected();
        List<Source> sources = new ArrayList<>();
        for (Episode episode : queue) sources.add(episode.source);
        return sources;
    }
    private QueueEdit.Removed<Episode> removed;

    String removedTitle() { return removed == null ? null : removed.item().source.title; }

    void undoRemoval(int request) {
        if (!hasTrack() || request != playbackId || startingPlayback || removed == null) return;
        if (removed.restore(queue, current)) {
            removed = null;
            queueChanged();
        }
    }

    // Only the unplayed suffix is editable. Keep the active decoder and its index intact.
    boolean editUpcoming(int request, String sourceId, String targetId) {
        if (!hasTrack() || playbackId != request || startingPlayback) return false;
        List<String> ids = new ArrayList<>();
        for (Episode item : queue) ids.add(item.source.id);
        int from = ids.indexOf(sourceId);
        if (from <= current) return false;
        Episode item = queue.get(from);
        if (!QueueEdit.apply(queue, current, from, targetId == null ? null : ids.indexOf(targetId))) return false;
        removed = targetId == null ? new QueueEdit.Removed<>(from, item) : null;
        queueChanged();
        return true;
    }

    private void queueChanged() {
        updateMetadata();
        publish();
        TransportKt.refreshWidgets(this, null);
    }

    Bulletins.EditionTimes editionTimes() {
        if (activeEdition == null) return null;
        // Pins retain the original download time and the pinned file's own creation time.
        if (activeEdition == pinned) return new Bulletins.EditionTimes(0, 0, pinned.updated, 0, pinned.savedAt);
        return activeEdition.times;
    }

    Episode pinnableEdition() { return activeEdition == pinned ? null : activeEdition; }

    boolean canStartOnOpen() { return !LiveRadioKt.radioActive() && !hasTrack() && !loadingTrack && !canCancelDownload(); }
    boolean hasTrack() { return player != null; }
    boolean canSkip() { return hasTrack() && current + 1 < queue.size(); }
    boolean canGoBack() { return hasTrack() && (current > 0 || position() > 3000); }
    boolean isPlaying() { return hasTrack() && player.isPlaying(); }
    boolean preparingPlayback() { return playAfterAnalysis || playAfterInitialSeek; }
    boolean waitingForAudioFocus() { return resumeOnFocusGain; }
    String displayStatus() {
        if (OfflineJob.downloading()) return getString(R.string.download_background);
        return resumeOnFocusGain && !canCancelDownload() ? getString(R.string.audio_focus_waiting) : status;
    }
    int position() { return !hasTrack() ? 0 : seekTarget >= 0 ? seekTarget : player.getCurrentPosition(); }
    int duration() { return hasTrack() ? player.getDuration() : 0; }
    Bulletins.Links reading() {
        if (activeEdition == null) return null;
        var links = activeEdition == pinned ? null : bulletins.links(activeEdition);
        if (links != null) return links;
        String key = (activeEdition == pinned ? "pin:" : "edition:") + activeEdition.source.id
            + ":" + activeEdition.editionKey;
        return new Bulletins.Links(key, "", "");
    }

    android.os.ParcelFileDescriptor speechInput(int request) throws IOException {
        if (request != playbackId || trackAudio == null) throw new IOException("Playback changed");
        return android.os.ParcelFileDescriptor.dup(trackAudio.getFD());
    }

    List<Integer> chapterPauses() {
        List<Integer> pauses = new ArrayList<>();
        if (profile != null) for (AudioProfile.Range range : profile.silence) pauses.add(range.to);
        return pauses;
    }

    Source currentSource() { return hasTrack() ? queue.get(current).source : null; }
    int playbackId() { return playbackId; }
    Float trackSpeedOverride() { return trackSpeedOverride; }
    private float playbackSpeed() { return trackSpeedOverride == null ? settings.speed() : trackSpeedOverride; }

    void setTrackSpeed(int request, Float speed) {
        if (request != playbackId || !hasTrack()) return;
        trackSpeedOverride = speed;
        String key = settings.key(PlayerSettings.SPEED);
        if (speed == null) settings.values.edit().remove(key).apply();
        else settings.values.edit().putFloat(key, speed).apply();
        // Setting playback parameters on a paused MediaPlayer would resume it.
        if (isPlaying()) applySpeed();
        publish();
    }

    Bulletins.Storage downloadStorage(List<Source> selected) { return bulletins.storage(selected); }

    void prepareRemoval(Set<String> ids) {
        if (removed != null && ids.contains(removed.item().source.id)) {
            removed = null;
            publish();
        }
        if (queue.stream().anyMatch(item -> item != pinned && ids.contains(item.source.id))) {
            status = "";
            stopPlayback(getString(R.string.downloads_stopped));
        }
    }

    void removingPin(SavedDownload item) {
        if (activeEdition != null && activeEdition == pinned
                && pinned.audio.equals(new PinnedAudio(getFilesDir(), PinnedAudio.LIMIT).file(item))) {
            stopPlayback(getString(R.string.downloads_stopped));
        }
    }

    void downloadsChanged() {
        profiles.evictAll();
        editions.clear();
        if (!hasTrack() && !canCancelDownload()) status = "";
        publish();
    }

    private void offlineChanged() {
        if (!OfflineJob.downloading() && !OfflineJob.scanning()) {
            profiles.evictAll();
            editions.clear();
        }
        int message = OfflineJob.message();
        if (message != 0 && refreshWork == null) status = getString(message);
        publish();
    }

    void downloadAll() {
        if (canCancelDownload()) return;
        String[] ids = catalog.selected().stream().map(source -> source.id).toArray(String[]::new);
        if (ids.length == 0 || !OfflineJob.download(this, ids)) {
            status = getString(R.string.downloads_changed);
            publish();
        }
    }

    boolean canCancelDownload() { return refreshWork != null || recoveryWork != null || OfflineJob.downloading(); }

    void cancelDownload() {
        if (!canCancelDownload()) return;
        OfflineJob.cancelDownload(this);
        cancelRefresh();
        cancelRecovery();
        status = getString(R.string.download_cancelled);
        if (!hasTrack() && foreground) finishPlayback("Ready to listen");
        else publish();
    }

    private void cancelRefresh() {
        if (refreshWork != null) refreshWork.cancel();
        refreshWork = null;
        startingPlayback = false;
    }

    private void cancelRecovery() {
        if (recoveryWork == null) return;
        recoveryWork.cancel();
        recoveryWork = null;
        loadingTrack = false;
    }

    private final class DownloadWork {
        boolean startedHead;
        private final DownloadCancellation cancellation = new DownloadCancellation();
        private final List<Future<?>> tasks = new ArrayList<>();

        CompletableFuture<Result> submit(Source source, boolean repair) {
            CompletableFuture<Result> result = new CompletableFuture<>();
            FutureTask<Result> task = new FutureTask<>(() -> bulletins.refreshForPlayback(source, repair, cancellation)) {
                @Override protected void done() {
                    if (isCancelled()) result.cancel(false);
                    else {
                        try {
                            result.complete(get());
                        } catch (InterruptedException failure) {
                            Thread.currentThread().interrupt();
                            result.completeExceptionally(failure);
                        } catch (java.util.concurrent.ExecutionException failure) {
                            result.completeExceptionally(failure.getCause());
                        }
                    }
                }
            };
            tasks.add(task);
            network.execute(task);
            return result;
        }

        void cancel() {
            cancellation.cancel();
            for (Future<?> task : tasks) task.cancel(true);
        }
    }

    private void playPin(Intent intent) {
        Source source = catalog.find(intent.getStringExtra(PlaybackActions.SOURCE_ID));
        if (source == null) {
            if (!hasTrack()) stopPlayback(getString(R.string.pin_error));
            return;
        }
        var item = new SavedDownload(source.id, intent.getLongExtra("bytes", 0), intent.getLongExtra("saved", 0));
        cancelRefresh();
        savedBriefing = true;
        resumeLatest = false;
        handler.removeCallbacks(stopAfterPause);
        pinned = new Episode(source, new PinnedAudio(getFilesDir(), PinnedAudio.LIMIT).file(item), item.savedAt(), 0);
        queue.clear();
        queue.add(pinned);
        status = getString(R.string.pinned);
        playTrack(0, false);
    }

    private void playBriefing(List<String> ids) {
        playBriefing(ids, null, false);
    }

    private String checkpoint(Episode episode) {
        return settings.values.getString("position." + episode.source.id, null);
    }

    boolean canResume(Episode episode) {
        return episode.source != currentSource() && hasCheckpoint(episode);
    }

    private boolean hasCheckpoint(Episode episode) {
        return EditionPosition.restore(checkpoint(episode),
            episode.editionKey, episode.listeningId, Integer.MAX_VALUE) > 0;
    }

    private void playBriefing(List<String> ids, String requestedId, boolean restorePosition) {
        List<Episode> saved = new ArrayList<>();
        if (ids != null) {
            for (String id : ids) {
                Source source = catalog.find(id);
                Episode episode = source == null ? null : bulletins.saved(source);
                if (episode != null) saved.add(episode);
            }
        }
        int start = 0;
        if (requestedId != null) {
            while (start < saved.size() && !requestedId.equals(saved.get(start).source.id)) start++;
        }
        if (start == saved.size()) {
            status = "No saved editions are available for this briefing.";
            if (!hasTrack()) stopPlayback("Playback unavailable");
            else publish();
            return;
        }
        cancelRefresh();
        savedBriefing = true;
        resumeLatest = false;
        handler.removeCallbacks(stopAfterPause);
        status = "Playing saved briefing.";
        queue.clear();
        queue.addAll(saved);
        for (Episode episode : saved) editions.put(episode.source, new Result(episode, true));
        pendingMediaVolume = requestedId == null || !hasTrack();
        playTrack(start, true, restorePosition);
    }

    private void playSource(Source source) {
        if (source == null) {
            if (!hasTrack()) stopPlayback("Source unavailable");
            return;
        }
        for (int index = 0; index < queue.size(); index++) {
            if (queue.get(index).source == source) {
                if (startingPlayback && refreshWork != null && !refreshWork.startedHead) {
                    cancelRefresh();
                    status = "";
                }
                if (index != current || !hasTrack()) playTrack(index, true);
                else if (!isPlaying()) resume();
                else publish();
                return;
            }
        }
        List<Source> selected = catalog.selected();
        refresh(selected.contains(source) ? selected : Collections.singletonList(source), source, PlaybackActions.SOURCE);
    }

    boolean heard(Episode episode) {
        return history(episode.source.id).contains(episode.listeningId);
    }

    private Set<String> history(String sourceId) {
        return ListeningHistory.read(settings.values.getStringSet("history." + sourceId, null),
            settings.values.getString("heard." + sourceId, null));
    }

    private long listeningSince = -1;

    // Track wall time, independent of seeks and speed. Exclude section previews.
    private void checkpointListening(boolean continuePlaying) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (listeningSince >= 0 && activeEdition != null) {
            String key = "listened_ms." + activeEdition.source.id;
            long elapsed = Math.max(0, now - listeningSince);
            if (elapsed > 0) {
                String daily = "listened_ms.days." + activeEdition.source.id;
                long end = System.currentTimeMillis();
                var edit = settings.values.edit().putLong(key, settings.values.getLong(key, 0) + elapsed)
                    .putString(daily, ListeningMetricsKt.addListeningTime(settings.values.getString(daily, ""),
                        elapsed, end, java.time.ZoneId.systemDefault()));
                if (!settings.values.contains("listened_ms.since")) edit.putLong("listened_ms.since", end - elapsed);
                if (activeEdition != pinned) {
                    edit.putLong("listened_ms.last." + activeEdition.source.id, end)
                        .putString("listened_ms.edition." + activeEdition.source.id, activeEdition.editionKey);
                }
                edit.apply();
            }
        }
        listeningSince = continuePlaying && preview == null ? now : -1;
    }

    // A negative value means the listener explicitly sought while paused.
    private long pausedAt;

    private int resumePosition(int at, long since) {
        if (at <= 0 || since <= 0 || !settings.flag(PlayerSettings.RESUME_CONTEXT, false)) return at;
        return EditionPosition.withContext(at, since, System.currentTimeMillis(), excludedAudio());
    }

    private long nextCheckpoint;

    private void savePosition() {
        nextCheckpoint = android.os.SystemClock.elapsedRealtime() + 15_000;
        if (!recordedListening || activeEdition == null || player == null) return;
        int millis = preview == null ? position() : preview.returnPosition();
        settings.values.edit().putString("position." + activeEdition.source.id,
            EditionPosition.encode(activeEdition.editionKey, activeEdition.listeningId, millis))
            .putLong("position.time." + activeEdition.source.id, pausedAt == 0 ? System.currentTimeMillis() : pausedAt)
            .apply();
    }

    private void completeEdition() {
        recordedListening = false;
        if (activeEdition == pinned) {
            playTrack(current + 1, false);
            return;
        }
        // Only this path completes a heard edition. Stop, preview, error and Next bypass it.
        int level = settings.finishChimeVolume(current, queue.size(), startingPlayback);
        if (level > 0 && startedTrack) playFinishChime(level);
        String id = activeEdition.source.id;
        settings.values.edit().remove("position." + id).remove("position.time." + id)
            .remove("lastSource").remove("beforeLastSource")
            .putStringSet("history." + id, ListeningHistory.complete(history(id), activeEdition.listeningId))
            .remove("heard." + id)
            .apply();
        if (sleep.stopAtBoundary()) {
            stopPlayback(getString(R.string.timer_finished));
            return;
        }
        playTrack(current + 1, true, resumeLatest);
    }

    private void playFinishChime(int level) {
        try {
            ToneGenerator tone = new ToneGenerator(AudioManager.STREAM_MUSIC, level);
            // The service clears its own callbacks on shutdown. Release independently.
            new Handler(Looper.getMainLooper()).postDelayed(tone::release, 500);
            tone.startTone(ToneGenerator.TONE_PROP_ACK, 250);
        } catch (RuntimeException unavailable) {
            Log.w("Headlines", "Completion tone unavailable", unavailable);
        }
    }

    private void refresh(List<Source> sources, Source first, String action) {
        refresh(sources, first, action, 0);
    }

    private void refresh(List<Source> sources, Source first, String action, int minutes) {
        if (sources.isEmpty()) {
            status = "Choose at least one news source.";
            if (!hasTrack()) stopPlayback("Ready to listen");
            else publish();
            return;
        }
        OfflineJob.cancelDownload(this);
        Source only = sources.size() == 1 ? sources.get(0) : null;
        cancelRefresh();
        cancelRecovery();
        DownloadWork work = new DownloadWork();
        refreshWork = work;
        startingPlayback = true;
        handler.removeCallbacks(stopAfterPause);
        status = only == null ? "Checking for the latest editions…" : "Checking " + only.title + "…";
        publish();
        Map<Source, CompletableFuture<Result>> requests = new LinkedHashMap<>();
        for (Source source : sources) {
            requests.put(source, work.submit(source, false));
        }
        // Never replace an active session early. Filtered queues need all durations/history.
        Source head = sources.get(0);
        if (sources.size() > 1 && !hasTrack() && (PlaybackActions.LATEST.equals(action)
                || (PlaybackActions.SOURCE.equals(action) && first == head))) {
            requests.get(head).thenAccept(result -> handler.post(() -> {
                if (destroyed || refreshWork != work || hasTrack() || result.episode == null) return;
                Episode item = result.episode;
                boolean restore = PlaybackActions.restoresPosition(action);
                if (restore) {
                    String last = settings.values.getString("lastSource", null);
                    boolean checkpoint = (last == null || last.equals(head.id)) && hasCheckpoint(item);
                    boolean unchanged = last == null ? heard(item)
                        : settings.values.getStringSet("beforeLastSource", Collections.emptySet()).contains(queueKey(item));
                    if (!EditionPosition.canStartHead(checkpoint, unchanged)) return;
                }
                work.startedHead = true;
                editions.put(head, result);
                queue.clear();
                queue.add(item);
                savedBriefing = false;
                resumeLatest = restore;
                pendingMediaVolume = true;
                status = getString(R.string.loading_tail);
                playTrack(0, true, restore);
            }));
        }
        CompletableFuture.allOf(requests.values().toArray(new CompletableFuture<?>[0]))
            .whenComplete((ignored, failure) -> handler.post(() -> {
                if (destroyed || refreshWork != work) return;
                refreshWork = null;
                startingPlayback = false;
                List<Episode> available = new ArrayList<>();
                boolean saved = false;
                if (failure != null) Log.w("Headlines", "Could not refresh briefing", failure);
                for (var entry : requests.entrySet()) {
                    if (entry.getValue().isCompletedExceptionally()) continue;
                    Result result = entry.getValue().join();
                    editions.put(entry.getKey(), result);
                    if (result.episode != null) {
                        available.add(result.episode);
                        saved |= result.savedCopy;
                    }
                }
                if (work.startedHead) {
                    // Preserve the running decoder, repaired audio and any pause/seek while the tail arrived.
                    for (Episode item : available) if (item.source != head) queue.add(item);
                    status = available.size() < requests.size() ? getString(R.string.ready_count, queue.size(), requests.size())
                        : saved ? getString(R.string.saved_fallback) : "";
                    if (current > 0 && !hasTrack() && recoveryWork == null) playTrack(current, true, resumeLatest);
                    else {
                        updateMetadata();
                        publish();
                        TransportKt.refreshWidgets(this, null);
                    }
                    return;
                }
                if (available.isEmpty()) {
                    status = only == null ? "Couldn’t load any editions. Check your connection and try again."
                        : "Couldn’t download " + only.title + ". Check your connection and try again.";
                    if (!hasTrack()) stopPlayback("Playback unavailable");
                    else publish();
                    return;
                }
                if (available.size() < requests.size()) status = available.size() + " of " + requests.size() + " editions ready.";
                else if (saved) status = "Using saved audio.";
                else if (only != null) status = "Latest edition ready";
                else status = "Latest editions ready";

                if (PlaybackActions.BUDGET.equals(action)) {
                    var budget = new BriefingClock.Budget(minutes);
                    available.removeIf(item -> {
                        Float speed = settings.sourceSpeed(item.source.id);
                        return heard(item) || !budget.include(item.seconds, speed == null ? settings.speed() : speed);
                    });
                    if (available.isEmpty()) {
                        status = getString(R.string.nothing_fits);
                        if (!hasTrack()) stopPlayback(status);
                        else publish();
                        return;
                    }
                }
                if (PlaybackActions.NEW.equals(action)) {
                    boolean complete = !saved && available.size() == requests.size();
                    available.removeIf(this::heard);
                    if (available.isEmpty()) {
                        status = getString(complete ? R.string.caught_up : R.string.no_new_saved);
                        if (!hasTrack()) stopPlayback(getString(R.string.app_name));
                        else publish();
                        return;
                    }
                }
                int start = 0;
                if (first != null) {
                    int firstIndex = sources.indexOf(first);
                    while (start < available.size() && sources.indexOf(available.get(start).source) < firstIndex) start++;
                    if (start == available.size()) {
                        status = first.title + " is unavailable.";
                        if (!hasTrack()) stopPlayback("Playback unavailable");
                        else publish();
                        return;
                    }
                }
                resumeLatest = PlaybackActions.restoresPosition(action);
                if (resumeLatest) {
                    savePosition();
                    String last = settings.values.getString("lastSource", null);
                    Set<String> preceding = settings.values.getStringSet("beforeLastSource", Collections.emptySet());
                    start = EditionPosition.latestStart(available,
                        item -> (last == null || last.equals(item.source.id)) && hasCheckpoint(item),
                        item -> last == null ? heard(item) : preceding.contains(queueKey(item)));
                }
                queue.clear();
                queue.addAll(available);
                savedBriefing = false;
                pendingMediaVolume = first == null || !hasTrack();
                playTrack(start, true, resumeLatest);
            }));
    }

    private int initialPosition;

    private void playTrack(int index, boolean canRecover) {
        playTrack(index, canRecover, false);
    }

    private void playTrack(int index, boolean canRecover, boolean restorePosition) {
        cancelRecovery();
        int request = ++playbackId;
        releasePlayer();
        current = index;
        if (index >= queue.size()) {
            if (startingPlayback) {
                title = "Checking for the latest news…";
                publish();
            } else finishPlayback("Queue finished");
            return;
        }
        Episode queued = queue.get(index);
        Bulletins.OpenedEdition opened;
        try {
            opened = queued == pinned
                ? new Bulletins.OpenedEdition(queued, new FileInputStream(queued.audio))
                : bulletins.openSaved(queued);
        } catch (IOException failure) {
            Log.w("Headlines", "Could not open " + queued.source.id, failure);
            recover(queued, index, request, canRecover);
            return;
        }
        Episode episode = opened.episode();
        if (!episode.editionKey.equals(queued.editionKey)) {
            queue.set(index, episode);
            editions.put(episode.source, new Result(episode, false));
        }
        trackAudio = opened.stream();
        player = new MediaPlayer();
        settings = settings.forSource(episode.source.id);
        trackSpeedOverride = settings.sourceSpeed(episode.source.id);
        try {
            correctionKey = episode.editionKey;
            activeEdition = episode;
            if (correctionKey.equals(adCorrections.getString(episode.source.id + ".edition", ""))) {
                for (String marker : adCorrections.getStringSet(episode.source.id, Collections.emptySet())) {
                    try { restoredAds.add(Integer.parseInt(marker)); }
                    catch (NumberFormatException ignored) { }
                }
            }
            player.setAudioAttributes(attributes);
            player.setDataSource(trackAudio.getFD());
            player.prepare();
            // Android 8 uses the MediaRouter callbacks alone.
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                player.addOnRoutingChangedListener(source -> {
                    if (player == source) checkPlayingOutput();
                }, handler);
            }
            player.setOnSeekCompleteListener(seeker -> {
                if (player != seeker) return;
                boolean pending = seekingTo != seekTarget;
                seekingTo = -1;
                if (pending) startSeek();
                else {
                    seekTarget = -1;
                    if (playAfterInitialSeek) {
                        playAfterInitialSeek = false;
                        resume();
                        return;
                    }
                }
                publish();
            });
            player.setOnCompletionListener(finished -> {
                if (player != finished) return;
                if (preview == null) completeEdition();
                else stopPreview(true);
            });
            player.setOnErrorListener((failed, what, extra) -> {
                if (player == failed) recover(episode, index, request, canRecover);
                return true;
            });
            loadingTrack = false;
            title = episode.source.title;
            boolean allowArtwork = episode != pinned || episode.source.bundledArtwork();
            cover = allowArtwork ? artwork.cached(episode.source) : null;
            updateMetadata();
            if (allowArtwork) artwork.load(episode.source, bitmap -> {
                if (destroyed || !hasTrack() || playbackId != request || bitmap == null) return;
                cover = bitmap;
                updateMetadata();
                publish();
            });
            if (episode != pinned) analyze(episode);
            if (restorePosition) {
                int saved = EditionPosition.restore(checkpoint(episode), episode.editionKey,
                    episode.listeningId, duration());
                initialPosition = resumePosition(saved, settings.values.getLong("position.time." + episode.source.id, 0));
            }
            if (initialPosition == 0 && settings.trimStart() > 0) seek(startTrim());
            // Gain, silence and later breaks can be applied while playing. Only opening edits need a head start.
            if (analyzing != null && (settings.intro() || (settings.flag(PlayerSettings.SCAN_ADS, episode.source.scanAds)
                    && (settings.ads() || settings.repeatedAds())))) {
                playAfterAnalysis = true;
                loadingTrack = true;
                publish();
                handler.postDelayed(() -> {
                    if (playbackId == request && playAfterAnalysis && hasTrack()) resume();
                }, 300);
            } else resume();
        } catch (IOException | IllegalStateException failure) {
            Log.w("Headlines", "Could not play " + episode.source.id, failure);
            recover(episode, index, request, canRecover);
        }
    }

    private void recover(Episode episode, int index, int request, boolean canRecover) {
        cancelRecovery();
        recordedListening = false;
        releasePlayer();
        if (!canRecover || savedBriefing) {
            status = "Couldn’t play " + episode.source.title + ".";
            playTrack(index + 1, true);
            return;
        }
        loadingTrack = true;
        DownloadWork work = new DownloadWork();
        recoveryWork = work;
        status = "Getting a fresh copy of " + episode.source.title + "…";
        publish();
        work.submit(episode.source, true)
            .whenComplete((result, failure) -> handler.post(() -> {
                if (destroyed || playbackId != request || recoveryWork != work) return;
                recoveryWork = null;
                if (result != null) editions.put(episode.source, result);
                if (result == null || result.episode == null) recover(episode, index, request, false);
                else {
                    queue.set(index, result.episode);
                    status = "Fresh audio downloaded";
                    playTrack(index, false);
                }
            }));
    }

    private final SleepTimer sleep = new SleepTimer(handler::postDelayed, handler::removeCallbacks, () -> {
        if (hasTrack()) {
            pause();
            // pause() can return without publishing if already paused.
            publish();
        } else if (foreground) stopPlayback(getString(R.string.timer_finished));
    });

    int sleepMinutes() { return sleep.minutes(); }

    void setSleep(int minutes) {
        sleep.set(minutes);
        publish();
    }

    void toggle() { if (isPlaying() || resumeOnFocusGain || preparingPlayback()) pause(); else resume(); }

    void next() { if (canSkip()) playTrack(current + 1, true); }

    void previous() {
        if (!hasTrack()) return;
        if (position() > 3000) seek(startTrim());
        else if (current > 0) playTrack(current - 1, true);
    }

    int backSeconds() { return settings.back(); }
    int forwardSeconds() { return settings.forward(); }
    int queueNumber() { return current + 1; }
    int queueSize() { return queue.size(); }
    Bitmap widgetCover() { return hasTrack() ? artwork.cached(currentSource(), true) : null; }
    Bitmap cover() { return cover; }
    AudioProfile.Progress sectionProgress() { return sectionProgress; }
    AudioProfile.Range preview() { return preview == null ? null : preview.range(); }

    int detectedIntroEnd() {
        int intro = profile == null ? matchedIntro : profile.edges.introEnd();
        return Math.min(intro, Math.max(0, duration() - 1000));
    }

    int detectedOutroStart() {
        int outro = profile == null ? matchedOutro : profile.edges.outroStart();
        return outro > 0 && outro < duration() ? outro : 0;
    }
    List<AudioProfile.Range> adBreaks() {
        return profile == null ? matchedAds : profile.ads;
    }
    Set<Integer> skippedAds() { return new HashSet<>(skippedAds); }
    boolean restored(AudioProfile.Range ad) {
        for (int marker : restoredAds) if (ad.sameStart(marker)) return true;
        return false;
    }
    boolean autoSkipsAd(AudioProfile.Range ad) {
        return ad.autoSkip(settings.ads(), settings.repeatedAds(), restored(ad));
    }

    int previewReturnPosition() { return preview == null ? 0 : preview.returnPosition(); }

    void returnFromPreview(int request) {
        if (preview != null && request == playbackId) stopPreview(true);
    }

    void previewSection(int request, int from, int to) {
        if (request != playbackId || !hasTrack() || from < 0 || to <= from || to > duration()) return;
        AudioProfile.Range active = preview();
        if (active != null && active.from == from && active.to == to) {
            stopPreview(true);
            return;
        }
        boolean playing = isPlaying();
        int returnPosition = preview == null ? position() : preview.returnPosition();
        boolean resumeAfter = preview == null
            ? playing || resumeOnFocusGain || playAfterInitialSeek || playAfterAnalysis
            : preview.resumeAfter();
        checkpointListening(false);
        preview = new SectionPreview(new AudioProfile.Range(from, to), returnPosition, resumeAfter);
        if (playing) player.pause();
        playAfterAnalysis = false;
        playAfterInitialSeek = true;
        lastJump = 0;
        requestSeek(from);
    }

    private void stopPreview(boolean restorePlaying) {
        SectionPreview finished = preview;
        pausePlayback();
        preview = null;
        playAfterInitialSeek = restorePlaying && finished.resumeAfter();
        requestSeek(finished.returnPosition());
    }

    void playAdSection(int from) {
        AudioProfile.Range range = adBreaks().stream().filter(ad -> ad.from == from).findFirst().orElse(null);
        if (!hasTrack() || range == null) return;
        int paddedStart = adStart(range);
        restoredAds.add(from);
        saveAdCorrections();
        skippedAds.remove(from);
        seek(paddedStart);
        if (!isPlaying()) resume();
    }

    void skipAdSection(int from) {
        int currentPosition = position();
        AudioProfile.Range range = adBreaks().stream().filter(ad -> ad.from == from).findFirst().orElse(null);
        if (range == null || currentPosition < adStart(range) || currentPosition >= adEnd(range)) return;
        skippedAds.add(from);
        restoredAds.removeIf(range::sameStart);
        saveAdCorrections();
        preview = null;
        requestSeek(adEnd(range));
    }

    private void saveAdCorrections() {
        Source source = currentSource();
        if (source == null || correctionKey == null) return;
        Set<String> starts = new HashSet<>();
        for (int start : restoredAds) starts.add(Integer.toString(start));
        adCorrections.edit().putString(source.id + ".edition", correctionKey)
            .putStringSet(source.id, starts).apply();
    }

    private void skipForward() {
        if (settings.forward() > 0) skipAhead(settings.forward());
    }

    private void skipBack() {
        if (settings.back() > 0) skipAhead(-settings.back());
    }

    void skipAhead(int seconds) { seek(position() + seconds * 1000L); }

    void seek(long position) {
        if (hasTrack()) {
            if (!isPlaying() && startedTrack) pausedAt = -1;
            preview = null;
            lastJump = 0;
            requestSeek((int) Math.max(0, Math.min(position, duration())));
        }
    }

    private void requestSeek(int target) {
        seekTarget = target;
        if (seekingTo < 0) startSeek();
        publish();
    }

    private void startSeek() {
        seekingTo = seekTarget;
        player.seekTo(seekingTo, MediaPlayer.SEEK_CLOSEST);
    }

    private void resume() {
        if (!hasTrack() || !foreground || playAfterInitialSeek || resumeOnFocusGain) return;
        playAfterAnalysis = false;
        int target = EditionPosition.initialSeek(initialPosition, startTrim());
        if (preview == null && !startedTrack && position() <= target && target > 0) {
            startedTrack = true;
            playAfterInitialSeek = true;
            if (seekTarget != target) requestSeek(target);
            return;
        }
        startedTrack = true;
        loadingTrack = false;
        handler.removeCallbacks(stopAfterPause);
        int result = audioManager.requestAudioFocus(focus);
        if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) startWithFocus();
        else if (result == AudioManager.AUDIOFOCUS_REQUEST_DELAYED) resumeOnFocusGain = true;
        else {
            status = "Audio is busy. Tap Resume to try again.";
            handler.postDelayed(stopAfterPause, 300_000);
        }
        publish();
    }

    private static String queueKey(Episode episode) {
        return episode.source.id + "|" + episode.editionKey;
    }

    private void startWithFocus() {
        if (preview == null) {
            int at = position();
            int target = resumePosition(at, pausedAt);
            pausedAt = 0;
            if (target < at) requestSeek(target);
            applyMediaVolume(pendingMediaVolume);
            pendingMediaVolume = false;
        }
        applySound();
        checkpointListening(true);
        player.start();
        if (!recordedListening && preview == null && activeEdition != null && activeEdition != pinned) {
            recordedListening = true;
            // Remember skipped sources too, without marking them as heard.
            Set<String> preceding = new HashSet<>();
            for (int i = 0; i < current; i++) preceding.add(queueKey(queue.get(i)));
            settings.values.edit().putString("lastSource", activeEdition.source.id)
                .putStringSet("beforeLastSource", preceding).apply();
            schedule.played(activeEdition);
        }
        applySpeed();
        handler.removeCallbacks(editPlayback);
        handler.post(editPlayback);
    }

    private void audioFocusChanged(int change) {
        if (destroyed || !foreground || !hasTrack()) return;
        switch (change) {
            case AudioManager.AUDIOFOCUS_GAIN:
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false;
                    if (!playAfterInitialSeek) startWithFocus();
                    publish();
                }
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                if (isPlaying()) {
                    if (preview == null) pausedAt = System.currentTimeMillis();
                    resumeOnFocusGain = true;
                    checkpointListening(false);
                    player.pause();
                    savePosition();
                    handler.removeCallbacks(editPlayback);
                    publish();
                }
                break;
            case AudioManager.AUDIOFOCUS_LOSS:
                pause();
                break;
            default:
                break;
        }
    }

    private void pause() {
        if (preview != null) {
            stopPreview(false);
            return;
        }
        if (!isPlaying() && !resumeOnFocusGain && !playAfterAnalysis && !playAfterInitialSeek) return;
        pausePlayback();
        publish();
    }

    private void pausePlayback() {
        playAfterAnalysis = false;
        playAfterInitialSeek = false;
        resumeOnFocusGain = false;
        loadingTrack = false;
        checkpointListening(false);
        if (isPlaying()) {
            if (preview == null) pausedAt = System.currentTimeMillis();
            player.pause();
        }
        savePosition();
        handler.removeCallbacks(editPlayback);
        audioManager.abandonAudioFocusRequest(focus);
        handler.removeCallbacks(stopAfterPause);
        handler.postDelayed(stopAfterPause, 300_000);
    }

    private void releasePlayer() {
        checkpointListening(false);
        savePosition();
        pausedAt = 0;
        removed = null;
        nextCheckpoint = 0;
        trackSpeedOverride = null;
        settings = settings.forSource(null);
        handler.removeCallbacks(editPlayback);
        if (analyzing != null) analyzing.cancel(true);
        analyzing = null;
        sectionProgress = null;
        profile = null;
        matchedAds = Collections.emptyList();
        matchedIntro = 0;
        matchedOutro = 0;
        preview = null;
        playAfterAnalysis = false;
        playAfterInitialSeek = false;
        resumeOnFocusGain = false;
        initialPosition = 0;
        startedTrack = false;
        recordedListening = false;
        activeEdition = null;
        cover = null;
        lastJump = 0;
        seekTarget = -1;
        seekingTo = -1;
        skippedAds.clear();
        restoredAds.clear();
        correctionKey = null;
        if (enhancer != null) enhancer.release();
        enhancer = null;
        if (player == null) return;
        player.release();
        player = null;
        if (trackAudio != null) {
            try {
                trackAudio.close();
            } catch (IOException failure) {
                Log.d("Headlines", "Could not close audio", failure);
            }
            trackAudio = null;
        }
        audioManager.abandonAudioFocusRequest(focus);
    }

    private void analyze(Episode episode) {
        int duration = duration();
        boolean scanAds = settings.flag(PlayerSettings.SCAN_ADS, episode.source.scanAds);
        String editionKey = DownloadAnalysis.key(episode, scanAds);
        String previousKey = correctionKey + ":" + duration + ":" + episode.source.sponsorBreaks;
        String key = episode.source.id + ":" + editionKey;
        profile = profiles.get(key);
        if (profile != null) {
            sectionProgress = new AudioProfile.Progress(AudioProfile.Stage.COMPLETE);
            applySound();
            return;
        }
        int request = playbackId;
        FileInputStream audio = trackAudio;
        sectionProgress = new AudioProfile.Progress(scanAds ? AudioProfile.Stage.PREPARING : AudioProfile.Stage.AUDIO);
        analyzing = analysis.submit(() -> {
            long started = android.os.SystemClock.elapsedRealtime();
            AudioProfile cached = AudioProfileCache.read(getCacheDir(), episode.source.id, editionKey);
            if (scanAds && cached == null) cached = AudioProfileCache.read(getCacheDir(), episode.source.id, previousKey);
            boolean fromCache = cached != null;
            AudioProfile measured = cached;
            try {
                if (cached == null && edgeTemplates == null) edgeTemplates = BriefingEdges.load(this);
                if (cached == null && scanAds && adTemplates == null) adTemplates = AdPatterns.load(this);
                if (cached == null) measured = AudioProfile.read(audio, episode.source.sponsorBreaks, scanAds ? adTemplates : null,
                    matches -> handler.post(() -> {
                    if (destroyed || request != playbackId || !hasTrack()) return;
                    if (matchedAds.isEmpty()) Log.d("Headlines", "First ad match after "
                        + (android.os.SystemClock.elapsedRealtime() - started) + " ms");
                    matchedAds = matches;
                    sectionsChanged();
                }), edgeTemplates, duration, intro -> handler.post(() -> {
                    if (destroyed || request != playbackId || !hasTrack()) return;
                    matchedIntro = intro;
                    Log.d("Headlines", "Intro match after " + (android.os.SystemClock.elapsedRealtime() - started) + " ms");
                    if (playAfterAnalysis && !settings.normalize() && !settings.ads() && !settings.repeatedAds()
                            && !settings.outro() && !settings.silence()) resume();
                    else sectionsChanged();
                }), outro -> handler.post(() -> {
                    if (destroyed || request != playbackId || !hasTrack()) return;
                    matchedOutro = outro;
                    Log.d("Headlines", "Outro match after " + (android.os.SystemClock.elapsedRealtime() - started)
                        + " ms at episode position " + outro + " ms");
                    sectionsChanged();
                }), progress -> handler.post(() -> {
                    if (destroyed || request != playbackId || !hasTrack()) return;
                    sectionProgress = progress;
                }));
            } catch (IOException | RuntimeException failure) {
                Log.d("Headlines", "Audio analysis unavailable for " + episode.source.id, failure);
            }
            AudioProfile result = measured;
            handler.post(() -> {
                if (destroyed || request != playbackId || !hasTrack()) return;
                analyzing = null;
                profile = result;
                sectionProgress = new AudioProfile.Progress(result == null ? AudioProfile.Stage.FAILED : AudioProfile.Stage.COMPLETE);
                if (result != null) {
                    profiles.put(key, result);
                    applySound();
                    Log.d("Headlines", (fromCache ? "Loaded analyzed " : "Analyzed ") + episode.source.id + " in "
                        + (android.os.SystemClock.elapsedRealtime() - started) + " ms: gain " + result.gainDb
                        + " dB, " + result.silence.size() + " silences, " + result.ads.size()
                        + " possible ad breaks, " + result.edges);
                }
                if (playAfterAnalysis) resume();
                else sectionsChanged();
            });
            if (cached == null && result != null && !Thread.currentThread().isInterrupted()) {
                bulletins.storeAnalysis(episode, result, scanAds);
            }
        });
    }

    private void sectionsChanged() {
        int request = playbackId;
        if (isPlaying() && preview == null) applyEdits(position());
        if (request == playbackId) publish();
    }

    private void checkPlayingOutput() {
        if (!destroyed && foreground && preview == null && isPlaying()) applyMediaVolume(false);
    }

    private boolean restoreEnabled() {
        return settings.values.getBoolean(PlayerSettings.SET_MEDIA_VOLUME, false)
            && settings.values.getBoolean(PlayerSettings.RESTORE_MEDIA_VOLUME, false);
    }

    private void finishMediaVolume() {
        pendingMediaVolume = false;
        if (volumeRouter == null) {
            volumes.clear();
            return;
        }
        try {
            int stream = AudioManager.STREAM_MUSIC;
            int original = volumes.finish(MediaOutput.current(this), audioManager.getStreamVolume(stream));
            if (original >= 0 && restoreEnabled() && !audioManager.isVolumeFixed()) {
                audioManager.setStreamVolume(stream, original, 0);
            }
        } catch (SecurityException denied) {
            Log.w("Headlines", "Media volume restore denied", denied);
        } finally {
            volumeRouter.removeCallback(volumeChanges);
            volumeRouter = null;
            volumes.clear();
        }
    }

    private void applyMediaVolume(boolean starting) {
        if (!settings.values.getBoolean(PlayerSettings.SET_MEDIA_VOLUME, false)) return;
        boolean byOutput = settings.values.getBoolean(PlayerSettings.OUTPUT_VOLUMES, false);
        if (!starting && !byOutput) return;
        try {
            if (audioManager.isVolumeFixed()) return;
            int stream = AudioManager.STREAM_MUSIC;
            MediaOutput output = MediaOutput.current(this);
            if (!volumes.needsPreset(output, starting, byOutput)) return;
            int target = PlayerSettings.mediaStep(settings.mediaVolume(output), audioManager.getStreamMaxVolume(stream));
            int before = audioManager.getStreamVolume(stream);
            if (before != target) audioManager.setStreamVolume(stream, target, 0);
            boolean restore = restoreEnabled();
            volumes.applied(output, before, target, restore);
            if ((restore || byOutput) && volumeRouter == null) {
                volumeRouter = getSystemService(MediaRouter.class);
                volumeRouter.addCallback(MediaRouter.ROUTE_TYPE_LIVE_AUDIO, volumeChanges);
            }
        } catch (SecurityException denied) {
            Log.w("Headlines", "Media volume change denied", denied);
        }
    }

    private void applySound() {
        double gain = settings.normalize() && profile != null ? profile.gainDb : 0;
        float volume = settings.playerVolume() / 100f * (float) Math.pow(10, Math.min(0, gain) / 20);
        player.setVolume(volume, volume);
        try {
            if (gain > 0.1 && enhancer == null) enhancer = new LoudnessEnhancer(player.getAudioSessionId());
            if (enhancer != null) {
                if (gain > 0.1) enhancer.setTargetGain((int) Math.round(gain * 100));
                enhancer.setEnabled(gain > 0.1);
            }
        } catch (RuntimeException unsupported) {
            Log.d("Headlines", "Loudness boost unavailable on this device", unsupported);
        }
    }

    private void applySpeed() {
        try {
            player.setPlaybackParams(player.getPlaybackParams().setSpeed(playbackSpeed()).setPitch(1f));
        } catch (IllegalArgumentException | IllegalStateException unsupported) {
            Log.d("Headlines", "Playback speed unavailable", unsupported);
        }
    }

    int adStart(AudioProfile.Range range) {
        int padding = range.repeatedAudio || restored(range) ? 0 : settings.adLead();
        return Math.max(0, range.from - padding);
    }

    int adEnd(AudioProfile.Range range) {
        int padding = range.repeatedAudio || restored(range) ? 0 : settings.adTail();
        return Math.min(duration(), range.to + padding);
    }

    private int startTrim() {
        int cut = Math.max(settings.trimStart(), settings.intro() ? detectedIntroEnd() : 0);
        return Math.min(cut, Math.max(0, duration() - 1000));
    }

    private int endTrim() {
        int end = Math.max(startTrim() + 1000, duration() - settings.trimEnd());
        if (settings.outro() && detectedOutroStart() > startTrim() + 1000) {
            end = Math.min(end, detectedOutroStart());
        }
        return Math.min(end, duration());
    }

    List<AudioProfile.Range> excludedAudio() {
        if (!hasTrack()) return Collections.emptyList();
        List<AudioProfile.Range> ranges = new ArrayList<>();
        if (startTrim() > 0) ranges.add(new AudioProfile.Range(0, startTrim()));
        if (endTrim() < duration()) ranges.add(new AudioProfile.Range(endTrim(), duration()));
        if (settings.silence() && profile != null) ranges.addAll(profile.silence);
        for (AudioProfile.Range ad : adBreaks()) {
            if (autoSkipsAd(ad) || skippedAds.contains(ad.from)) {
                ranges.add(new AudioProfile.Range(adStart(ad), adEnd(ad)));
            }
        }
        ranges.sort(Comparator.comparingInt(range -> range.from));
        List<AudioProfile.Range> union = new ArrayList<>();
        for (AudioProfile.Range range : ranges) {
            if (!union.isEmpty() && union.get(union.size() - 1).to >= range.from) {
                AudioProfile.Range prior = union.get(union.size() - 1);
                union.set(union.size() - 1, new AudioProfile.Range(prior.from, Math.max(prior.to, range.to)));
            } else union.add(range);
        }
        return union;
    }

    private void applyEdits(int position) {
        if (seekingTo >= 0) return;
        if (preview != null) {
            if (position >= preview.range().to) stopPreview(true);
            return;
        }
        int end = endTrim();
        if (position >= end && end < duration()) {
            completeEdition();
            return;
        }
        int target = position < startTrim() ? startTrim() : 0;
        if (profile != null && settings.silence()) {
            AudioProfile.Range silence = rangeAt(profile.silence, position);
            if (silence != null) target = Math.max(target, silence.to);
        }
        if (settings.ads() || settings.repeatedAds()) {
            for (AudioProfile.Range ad : adBreaks()) {
                if (!autoSkipsAd(ad)) continue;
                int from = adStart(ad);
                int to = adEnd(ad);
                if (position < from || position >= to) continue;
                target = Math.max(target, to);
                if (skippedAds.add(ad.from)) {
                    String kind = ad.repeatedAudio ? "repeated-audio guess"
                        : ad.matchedPattern ? "matched ad pattern" : "suspected advert";
                    Log.d("Headlines", "Skipped " + kind + " at " + from + " to " + to + " ms");
                }
            }
        }
        if (target > position && target != lastJump) {
            lastJump = target;
            requestSeek(Math.min(target, end));
        } else if (target <= position) lastJump = 0;
    }

    private static AudioProfile.Range rangeAt(List<AudioProfile.Range> ranges, int position) {
        for (AudioProfile.Range range : ranges) {
            if (range.from > position) break;
            if (position < range.to) return range;
        }
        return null;
    }

    private void updateMetadata() {
        MediaMetadata.Builder metadata = new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Headlines")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, duration());
        if (cover != null) metadata.putBitmap(MediaMetadata.METADATA_KEY_ART, cover)
            .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover);
        session.setMetadata(metadata.build());
    }

    private void stopPlayback(String message) {
        cancelRefresh();
        cancelRecovery();
        finishPlayback(message);
    }

    private void finishPlayback(String message) {
        sleep.set(0);
        playbackId++;
        handler.removeCallbacks(stopAfterPause);
        releasePlayer();
        finishMediaVolume();
        queue.clear();
        current = -1;
        loadingTrack = false;
        title = message;
        foreground = false;
        session.setActive(false);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        publish();
    }

    // Android exempts notifications associated with a media session.
    @android.annotation.SuppressLint("NotificationPermission")
    private void publish() {
        if (foreground) {
            boolean playing = isPlaying();
            int state = playing ? PlaybackState.STATE_PLAYING : loadingTrack ? PlaybackState.STATE_BUFFERING
                : hasTrack() ? PlaybackState.STATE_PAUSED : refreshWork != null ? PlaybackState.STATE_BUFFERING : PlaybackState.STATE_NONE;
            long actions = PlaybackState.ACTION_STOP | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID | PlaybackState.ACTION_PLAY_FROM_SEARCH;
            if (hasTrack()) actions |= PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SEEK_TO;
            if (hasTrack() && settings.forward() > 0) actions |= PlaybackState.ACTION_FAST_FORWARD;
            if (canSkip()) actions |= PlaybackState.ACTION_SKIP_TO_NEXT;
            if (hasTrack()) actions |= PlaybackState.ACTION_SKIP_TO_PREVIOUS;
            PlaybackState.Builder stateBuilder = new PlaybackState.Builder().setActions(actions)
                .setState(state, position(), playing ? playbackSpeed() : 0f);
            if (hasTrack()) {
                if (settings.forward() > 0) stateBuilder.addCustomAction(FORWARD, "Forward " + settings.forward() + " seconds", R.drawable.ic_forward);
                if (settings.back() > 0) {
                    stateBuilder.setActions(actions | PlaybackState.ACTION_REWIND);
                    stateBuilder.addCustomAction(BACK, "Back " + settings.back() + " seconds", R.drawable.ic_rewind);
                }
            }
            session.setPlaybackState(stateBuilder.addCustomAction(STOP, "Stop", R.drawable.ic_stop).build());
            notifications.notify(NOTIFICATION, notification(displayStatus()));
        }
        TransportKt.publishTransport(this, foreground ? this : null);
        for (Runnable observer : observers) observer.run();
    }

    private Notification notification(String detail) {
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_play).setContentTitle(hasTrack() ? title : "Headlines")
            .setContentText(detail).setContentIntent(openPlayer()).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(isPlaying() || resumeOnFocusGain || canCancelDownload() || loadingTrack);
        if (cover != null) builder.setLargeIcon(cover);
        if (hasTrack()) {
            boolean playing = isPlaying() || resumeOnFocusGain || preparingPlayback();
            builder.addAction(new Notification.Action.Builder(
                playing ? R.drawable.ic_pause : R.drawable.ic_play, playing ? "Pause" : "Play", command(TOGGLE)).build());
        }
        if (canSkip()) builder.addAction(new Notification.Action.Builder(R.drawable.ic_next, "Next", command(NEXT)).build());
        if (hasTrack()) {
            if (settings.forward() > 0) builder.addAction(new Notification.Action.Builder(
                R.drawable.ic_forward, "Forward " + settings.forward() + " seconds", command(FORWARD)).build());
            if (settings.back() > 0) builder.addAction(new Notification.Action.Builder(
                R.drawable.ic_rewind, "Back " + settings.back() + " seconds", command(BACK)).build());
        }
        builder.addAction(new Notification.Action.Builder(R.drawable.ic_stop, "Stop", command(STOP)).build());
        return builder.setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken())
            .setShowActionsInCompactView(0)).build();
    }

    private PendingIntent openPlayer() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).setAction(Intent.ACTION_MAIN)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent command(String action) {
        return PendingIntent.getService(this, 0, new Intent(this, PlaybackService.class).setAction(action),
            PendingIntent.FLAG_IMMUTABLE);
    }

    @Override public void onDestroy() {
        TransportKt.publishTransport(this, null);
        OfflineJob.observe(this, null);
        destroyed = true;
        cancelRefresh();
        cancelRecovery();
        handler.removeCallbacksAndMessages(null);
        network.shutdownNow();
        analysis.shutdownNow();
        settings.values.unregisterOnSharedPreferenceChangeListener(soundChanged);
        releasePlayer();
        finishMediaVolume();
        session.release();
        super.onDestroy();
    }
}
