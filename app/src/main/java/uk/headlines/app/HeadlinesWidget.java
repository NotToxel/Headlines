package uk.headlines.app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;

public final class HeadlinesWidget extends AppWidgetProvider {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (PlaybackService.TOGGLE.equals(action) || PlaybackService.NEXT.equals(action)) {
            TransportKt.handleWidgetControl(context, action);
        } else {
            super.onReceive(context, intent);
        }
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        TransportKt.renderWidget(context, manager, widgetIds);
    }
}
