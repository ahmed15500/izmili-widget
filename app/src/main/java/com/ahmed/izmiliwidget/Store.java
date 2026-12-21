package com.ahmed.izmiliwidget;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Widget specs + per-instance bindings, stored locally only. */
public final class Store {
    private Store() {}
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("izmiliwidget", Context.MODE_PRIVATE);
    }

    public static List<Spec> all(Context ctx) {
        SharedPreferences p = prefs(ctx);
        if (!p.contains("specs")) { // first run: seed ready widgets
            List<Spec> ready = Spec.ready();
            saveAll(ctx, ready);
            return ready;
        }
        List<Spec> out = new ArrayList<>();
        try {
            for (Object o : Json.arr(Json.parse(p.getString("specs", "[]"))))
                out.add(Spec.fromMap(Json.obj(o)));
        } catch (Exception ignored) {}
        return out;
    }
    public static void saveAll(Context ctx, List<Spec> specs) {
        List<Object> arr = new ArrayList<>();
        for (Spec s : specs) arr.add(s.toMap());
        prefs(ctx).edit().putString("specs", Json.write(arr)).apply();
    }
    public static Spec byId(Context ctx, String id) {
        for (Spec s : all(ctx)) if (s.id.equals(id)) return s;
        return null;
    }
    /** Insert or replace by id. Returns the stored spec. */
    public static Spec upsert(Context ctx, Spec spec) {
        List<Spec> specs = all(ctx);
        boolean replaced = false;
        for (int i = 0; i < specs.size(); i++)
            if (specs.get(i).id.equals(spec.id)) { specs.set(i, spec); replaced = true; }
        if (!replaced) specs.add(spec);
        saveAll(ctx, specs);
        return spec;
    }
    public static void delete(Context ctx, String id) {
        List<Spec> specs = all(ctx);
        specs.removeIf(s -> s.id.equals(id));
        saveAll(ctx, specs);
    }

    // per home-screen instance -> spec id + style/opacity overrides
    public static void bindInstance(Context ctx, int widgetId, String specId) {
        prefs(ctx).edit().putString("inst_" + widgetId, specId).apply();
    }
    public static String specForInstance(Context ctx, int widgetId) {
        return prefs(ctx).getString("inst_" + widgetId, null);
    }
    public static void unbindInstance(Context ctx, int widgetId) {
        prefs(ctx).edit().remove("inst_" + widgetId)
                .remove("inst_style_" + widgetId).remove("inst_opacity_" + widgetId).apply();
    }
    public static void setInstanceStyle(Context ctx, int widgetId, String style, double opacity) {
        prefs(ctx).edit().putString("inst_style_" + widgetId, style)
                .putFloat("inst_opacity_" + widgetId, (float) opacity).apply();
    }
    public static String instanceStyle(Context ctx, int widgetId, String def) {
        return prefs(ctx).getString("inst_style_" + widgetId, def);
    }
    public static double instanceOpacity(Context ctx, int widgetId, double def) {
        return prefs(ctx).getFloat("inst_opacity_" + widgetId, (float) def);
    }

    /** Bridge secret: generated on device, shown only in app settings. */
    public static String bridgeToken(Context ctx) {
        SharedPreferences p = prefs(ctx);
        String t = p.getString("bridge_token", null);
        if (t == null) {
            t = UUID.randomUUID().toString().replace("-", "");
            p.edit().putString("bridge_token", t).apply();
        }
        return t;
    }
    /** Hub deployed for Ahmed on his Cloudflare (v1.1); editable in wizard. */
    public static final String DEFAULT_HUB =
            "https://izmili-widget-hub.usabahrawy.workers.dev";
    public static String hubUrl(Context ctx) {
        String u = prefs(ctx).getString("hub_url", "");
        return u.isEmpty() ? DEFAULT_HUB : u;
    }
    public static void setLastReceived(Context ctx, String title) {
        prefs(ctx).edit().putString("last_received_title", title)
                .putString("last_received_at",
                        TimeFmt.hm(java.util.Calendar.getInstance())).apply();
    }
    public static String lastReceived(Context ctx) {
        String t = prefs(ctx).getString("last_received_title", "");
        String at = prefs(ctx).getString("last_received_at", "");
        return t.isEmpty() ? "" : "«" + t + "»" + (at.isEmpty() ? "" : " — " + at);
    }
    public static void setHubUrl(Context ctx, String url) {
        prefs(ctx).edit().putString("hub_url", url.trim()).apply();
    }
}
