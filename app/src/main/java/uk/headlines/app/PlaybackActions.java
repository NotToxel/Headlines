package uk.headlines.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

final class PlaybackActions {
    static final String LATEST = "uk.headlines.app.PLAY_LATEST";
    static final String REPLAY = "uk.headlines.app.REPLAY_SOURCE";
    static final String RESUME = "uk.headlines.app.RESUME_SOURCE";
    static final String BUDGET = "uk.headlines.app.BUDGET";
    static final String NEW = "uk.headlines.app.PLAY_NEW";
    static final String OFFLINE = "uk.headlines.app.OFFLINE";
    static final String FIRST = "uk.headlines.app.PLAY_FIRST";
    static final String SOURCE = "uk.headlines.app.PLAY_SOURCE";
    static final String NAMED = "named_briefing";
    static final String SOURCE_ID = "source_id";

    static boolean startsPlayback(String action) {
        return OFFLINE.equals(action) || BUDGET.equals(action) || opensSavedSource(action) || NEW.equals(action) || LATEST.equals(action) || FIRST.equals(action) || SOURCE.equals(action);
    }

    static void search(Context context, String query) {
        String term = query == null ? "" : query.trim().toLowerCase(java.util.Locale.ROOT);
        if (term.isEmpty()) {
            start(context, LATEST);
            return;
        }
        for (String name : new Briefings(context).names()) {
            if (name.equalsIgnoreCase(term)) {
                playNamed(context, name);
                return;
            }
        }
        if (LiveRadioKt.playStation(context, term)) return;
        for (var source : SourceCatalog.get(context).selected()) {
            if (source.title.toLowerCase(java.util.Locale.ROOT).contains(term)
                    || source.provider.toLowerCase(java.util.Locale.ROOT).contains(term)) {
                startSource(context, source.id, SOURCE);
                return;
            }
        }
        android.widget.Toast.makeText(context, R.string.no_voice_match, android.widget.Toast.LENGTH_SHORT).show();
    }

    static void start(Context context, String action) {
        context.startForegroundService(intent(context, action));
    }

    static boolean opensSavedSource(String action) {
        return RESUME.equals(action) || REPLAY.equals(action);
    }

    static boolean restoresPosition(String action) {
        return RESUME.equals(action) || LATEST.equals(action);
    }

    static void playNamed(Context context, String name) {
        context.startForegroundService(intent(context, LATEST).putExtra(NAMED, name));
    }

    static PendingIntent widgetPlay(Context context, int widgetId, String action, String name, String sourceId) {
        Intent play = intent(context, action).putExtra(NAMED, name);
        if (sourceId != null) play.setData(android.net.Uri.fromParts("headlines", sourceId, null))
            .putExtra(SOURCE_ID, sourceId);
        return PendingIntent.getForegroundService(context, widgetId, play,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void startSource(Context context, String id, String action) {
        context.startForegroundService(intent(context, action).putExtra(SOURCE_ID, id));
    }

    static String queueAction(boolean canResume) {
        return canResume ? RESUME : SOURCE;
    }

    private static Intent intent(Context context, String action) {
        return new Intent(context, PlaybackService.class).setAction(action);
    }

    static PendingIntent pendingSource(Context context, String id) {
        // Extras alone do not distinguish PendingIntents for different rows.
        Intent play = intent(context, SOURCE)
            .setData(android.net.Uri.fromParts("headlines", id, null))
            .putExtra(SOURCE_ID, id);
        return PendingIntent.getForegroundService(context, 0, play, PendingIntent.FLAG_IMMUTABLE);
    }

    static PendingIntent pendingIntent(Context context, String action) {
        return PendingIntent.getForegroundService(context, 0, intent(context, action), PendingIntent.FLAG_IMMUTABLE);
    }
}
