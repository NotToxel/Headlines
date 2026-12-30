package uk.headlines.app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;

public final class HeadlinesWidget extends AppWidgetProvider {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (TransportKt.isWidgetControl(action)) {
            TransportKt.handleWidgetControl(context, action);
        } else {
            super.onReceive(context, intent);
        }
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
            int widgetId, android.os.Bundle options) {
        TransportKt.refreshWidgets(context, goAsync());
    }

    @Override public void onDeleted(Context context, int[] ids) {
        WidgetBriefingKt.forgetWidgets(context, ids);
        TransportKt.refreshWidgets(context, goAsync());
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        TransportKt.refreshWidgets(context, goAsync());
    }
}
