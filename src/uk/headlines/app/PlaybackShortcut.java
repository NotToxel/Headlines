package uk.headlines.app;

import android.app.Activity;
import android.os.Bundle;

public final class PlaybackShortcut extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String action = getIntent().getAction();
        if (state == null && PlaybackActions.startsPlayback(action)) PlaybackActions.start(this, action);
        finish();
    }
}
