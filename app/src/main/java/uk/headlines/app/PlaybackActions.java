package uk.headlines.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

final class PlaybackActions {
    static final String LATEST = "uk.headlines.app.PLAY_LATEST";
    static final String RESUME = "uk.headlines.app.RESUME_SOURCE";
    static final String NEW = "uk.headlines.app.PLAY_NEW";
    static final String FIRST = "uk.headlines.app.PLAY_FIRST";
    static final String SOURCE = "uk.headlines.app.PLAY_SOURCE";
    static final String SOURCE_ID = "source_id";

    static boolean startsPlayback(String action) {
        return RESUME.equals(action) || NEW.equals(action) || LATEST.equals(action) || FIRST.equals(action) || SOURCE.equals(action);
    }

    static void start(Context context, String action) {
        context.startForegroundService(intent(context, action));
    }

    static void resumeSource(Context context, String id) {
        context.startForegroundService(intent(context, RESUME).putExtra(SOURCE_ID, id));
    }

    static void startSource(Context context, String id) {
        context.startForegroundService(intent(context, SOURCE).putExtra(SOURCE_ID, id));
    }

    private static Intent intent(Context context, String action) {
        return new Intent(context, PlaybackService.class).setAction(action);
    }

    static PendingIntent pendingIntent(Context context, String action) {
        return PendingIntent.getForegroundService(context, 0, intent(context, action), PendingIntent.FLAG_IMMUTABLE);
    }
}
