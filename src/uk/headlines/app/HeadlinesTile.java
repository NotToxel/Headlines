package uk.headlines.app;

import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public final class HeadlinesTile extends TileService {
    @Override public void onStartListening() {
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(Tile.STATE_INACTIVE);
            tile.updateTile();
        }
    }

    @Override public void onClick() {
        if (isLocked()) unlockAndRun(this::openPlayer);
        else openPlayer();
    }

    // The PendingIntent overload requires Android 14.
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    private void openPlayer() {
        try {
            PlaybackActions.start(this, PlaybackActions.LATEST);
            return;
        } catch (IllegalStateException restricted) {
            // Some Android builds require a user-initiated activity to start playback from a tile.
        }
        Intent intent = new Intent(this, PlaybackShortcut.class).setAction(PlaybackActions.LATEST)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) {
            ActivityOptions options = ActivityOptions.makeBasic();
            options.setPendingIntentCreatorBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
            PendingIntent launch = PendingIntent.getActivity(this, 1, intent,
                PendingIntent.FLAG_IMMUTABLE, options.toBundle());
            startActivityAndCollapse(launch);
        } else {
            startActivityAndCollapse(intent);
        }
    }
}
