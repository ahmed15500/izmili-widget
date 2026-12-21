package com.ahmed.izmiliwidget;

import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/** Binds a pinned widget instance to the spec chosen in the app. */
public class PinCallbackReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        Bundle extras = intent.getExtras();
        if (extras == null) return;
        int widgetId = extras.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        String specId = intent.getStringExtra("specId");
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || specId == null) return;
        Spec spec = Store.byId(ctx, specId);
        Store.bindInstance(ctx, widgetId, specId);
        if (spec != null) Store.setInstanceStyle(ctx, widgetId, spec.style, spec.opacity);
        WidgetProvider.refreshAll(ctx);
        WidgetProvider.schedule(ctx);
    }
}
