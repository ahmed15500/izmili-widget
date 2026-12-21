package com.ahmed.izmiliwidget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;

import java.util.List;

/**
 * One provider; each home-screen instance is bound to a spec id.
 * Centralized update scheduling: a single alarm refreshes every widget
 * at the shortest spec interval (battery-friendly), plus on-demand refresh.
 */
public class WidgetProvider extends AppWidgetProvider {
    public static final String ACTION_REFRESH = "com.ahmed.izmiliwidget.REFRESH";
    public static final String ACTION_TICK = "com.ahmed.izmiliwidget.TICK";

    @Override public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        refresh(ctx, ids);
        schedule(ctx);
    }
    @Override public void onAppWidgetOptionsChanged(Context ctx, AppWidgetManager mgr,
                                                    int id, Bundle options) {
        refresh(ctx, new int[]{id}); // reflow for new size
    }
    @Override public void onDeleted(Context ctx, int[] ids) {
        for (int id : ids) Store.unbindInstance(ctx, id);
    }
    @Override public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        String a = intent.getAction();
        if (ACTION_REFRESH.equals(a) || ACTION_TICK.equals(a)) {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, WidgetProvider.class));
            refresh(ctx, ids);
            if (ACTION_TICK.equals(a)) schedule(ctx);
        }
    }

    public static void refreshAll(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        refresh(ctx, mgr.getAppWidgetIds(new ComponentName(ctx, WidgetProvider.class)));
    }

    private static void refresh(Context ctx, int[] ids) {
        if (ids == null || ids.length == 0) return;
        new Thread(() -> {
            // pull any specs ChatGPT queued since last tick, so new/updated
            // widgets land without Ahmed opening the app first
            try { Bridge.pollHub(ctx); } catch (Exception ignored) {}
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            for (int id : ids) {
                String specId = Store.specForInstance(ctx, id);
                Spec spec = specId == null ? null : Store.byId(ctx, specId);
                if (spec == null) {
                    List<Spec> all = Store.all(ctx);
                    if (all.isEmpty()) continue;
                    spec = all.get(0);
                    Store.bindInstance(ctx, id, spec.id);
                }
                Sources.Result res = Sources.fetch(ctx, spec);
                String style = Store.instanceStyle(ctx, id, spec.style);
                double opacity = Store.instanceOpacity(ctx, id, spec.opacity);
                Bundle options = mgr.getAppWidgetOptions(id);
                mgr.updateAppWidget(id, Render.build(ctx, spec, res, style, opacity, options));
            }
        }).start();
    }

    /** Single alarm at the shortest refresh interval among placed specs. */
    public static void schedule(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, WidgetProvider.class));
        if (ids.length == 0) return;
        int minutes = 60;
        for (int id : ids) {
            Spec s = Store.byId(ctx, Store.specForInstance(ctx, id));
            if (s != null) minutes = Math.min(minutes, s.refreshMinutes);
        }
        Intent intent = new Intent(ctx, WidgetProvider.class).setAction(ACTION_TICK);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 42, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + minutes * 60000L, minutes * 60000L, pi);
    }
}
