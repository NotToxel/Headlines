package uk.headlines.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

final class PlaybackActions {
    static final String LATEST = "uk.headlines.app.PLAY_LATEST";
    static final String REPLAY = "uk.headlines.app.REPLAY_SOURCE";
    static final String RESUME = "uk.headlines.app.RESUME_SOURCE";
    static final String NEW = "uk.headlines.app.PLAY_NEW";
    static final String FIRST = "uk.headlines.app.PLAY_FIRST";
    static final String SOURCE = "uk.headlines.app.PLAY_SOURCE";
    static final String SOURCE_ID = "source_id";

    static boolean startsPlayback(String action) {
        return opensSavedSource(action) || NEW.equals(action) || LATEST.equals(action) || FIRST.equals(action) || SOURCE.equals(action);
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
