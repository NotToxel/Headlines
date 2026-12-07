package uk.headlines.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.util.ArrayList;

final class BriefingNotification {
    static final String CHANNEL = "briefings_ready";
    static final String PLAY = "uk.headlines.app.PLAY_BRIEFING";
    static final String ROUTINE = "routine";
    static final String SOURCES = "sources";
    private static final int ID = 2;

    static NotificationManager manager(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Briefings ready",
            NotificationManager.IMPORTANCE_DEFAULT));
        return manager;
    }

    static boolean enabled(Context context) {
        NotificationManager manager = manager(context);
        return manager.areNotificationsEnabled()
            && manager.getNotificationChannel(CHANNEL).getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static void show(Context context, DownloadSchedule.Routine routine, ArrayList<String> ready, int total) {
        if (!enabled(context)) return;
        Intent intent = new Intent(context, PlaybackService.class).setAction(PLAY)
            .setData(new Uri.Builder().scheme("headlines").authority("briefing").appendPath(routine.id()).build())
            .putExtra(ROUTINE, routine.id()).putStringArrayListExtra(SOURCES, ready);
        PendingIntent play = PendingIntent.getForegroundService(context, 0, intent,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String summary = ready.size() == total
            ? (total == 1 ? "1 edition available offline" : total + " editions available offline")
            : ready.size() + " of " + total + " editions available offline";
        manager(context).notify(routine.id(), ID, new Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(routine.title() + " ready")
            .setContentText(summary)
            .setContentIntent(play)
            .setAutoCancel(true)
            .addAction(new Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_play), "Play briefing", play).build())
            .build());
    }

    static void cancel(Context context, String routineId) {
        context.getSystemService(NotificationManager.class).cancel(routineId, ID);
    }
}
