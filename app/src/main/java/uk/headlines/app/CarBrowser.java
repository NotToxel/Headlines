package uk.headlines.app;

import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.media.MediaDescription;
import android.media.browse.MediaBrowser.MediaItem;
import android.os.Bundle;
import android.os.IBinder;
import android.service.media.MediaBrowserService;

import java.util.ArrayList;
import java.util.List;

/** Android Auto browses a small library and controls the existing phone session. */
public final class CarBrowser extends MediaBrowserService {
    private static final String ROOT = "briefings";
    private boolean bound;
    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            if (getSessionToken() == null) {
                setSessionToken(((PlaybackService.LocalBinder) binder).service().token());
            }
        }
        @Override public void onServiceDisconnected(ComponentName name) { stopSelf(); }
    };

    @Override public void onCreate() {
        super.onCreate();
        bound = bindService(new Intent(this, PlaybackService.class), connection, BIND_AUTO_CREATE);
    }

    @Override public BrowserRoot onGetRoot(String client, int uid, Bundle hints) {
        // MediaBrowserService verifies that the supplied package belongs to the caller.
        if (uid != getApplicationInfo().uid && uid != android.os.Process.SYSTEM_UID
                && !"com.google.android.projection.gearhead".equals(client)) return null;
        return new BrowserRoot(ROOT, null);
    }

    @Override public void onLoadChildren(String parent, Result<List<MediaItem>> result) {
        List<MediaItem> items = new ArrayList<>();
        if (ROOT.equals(parent)) {
            items.add(item(PlaybackActions.LATEST, getString(R.string.play_latest)));
            items.add(item(PlaybackActions.NEW, getString(R.string.play_new)));
            items.add(item(PlaybackActions.OFFLINE, getString(R.string.pin_play)));
            var library = new Briefings(this);
            for (String name : library.names()) {
                if (!library.load(name, SourceCatalog.get(this)).isEmpty()) {
                    items.add(item("briefing:" + name, name));
                }
            }
            for (var source : SourceCatalog.get(this).selected()) {
                items.add(item("source:" + source.id, source.title));
            }
        }
        result.sendResult(items);
    }

    private MediaItem item(String id, String title) {
        return new MediaItem(new MediaDescription.Builder().setMediaId(id).setTitle(title).build(),
            MediaItem.FLAG_PLAYABLE);
    }

    @Override public void onDestroy() {
        if (bound) unbindService(connection);
        super.onDestroy();
    }
}
