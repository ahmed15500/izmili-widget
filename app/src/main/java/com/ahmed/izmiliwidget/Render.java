package com.ahmed.izmiliwidget;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

import java.util.List;
import java.util.Map;

/**
 * Spec -> RemoteViews. Adaptive Soft Glass: readable over any wallpaper,
 * radius 22dp, one primary + one accent per widget, 5 preset styles.
 * Size changes reflow content (rows/chips drop first), not just shrink.
 */
public final class Render {
    private Render() {}

    static final class Palette {
        int bg, text, sub, badgeBg, badgeText;
    }

    static Palette palette(Spec spec, String style, double opacity) {
        Palette p = new Palette();
        int primary = Color.parseColor(spec.primary);
        int accent = Color.parseColor(spec.accent);
        int alpha = (int) (255 * opacity);
        switch (style) {
            case "dark":
                p.bg = withAlpha(0x1B1826, Math.max(alpha, 220));
                p.text = 0xFFFFFFFF; p.sub = 0xFFCFC8E6;
                p.badgeBg = withAlpha(accent, 90); p.badgeText = 0xFFFFFFFF;
                break;
            case "soft":
                p.bg = withAlpha(0xF3EFFF, alpha);
                p.text = 0xFF241B3A; p.sub = 0xFF6A6475;
                p.badgeBg = withAlpha(primary, 40); p.badgeText = primary;
                break;
            case "colorful":
                p.bg = withAlpha(primary, Math.max(alpha, 225));
                p.text = 0xFFFFFFFF; p.sub = 0xFFE8E2FF;
                p.badgeBg = withAlpha(0xFFFFFF, 55); p.badgeText = 0xFFFFFFFF;
                break;
            case "simple":
                p.bg = withAlpha(0xFFFFFF, alpha);
                p.text = 0xFF1C1C1E; p.sub = 0xFF6E6E73;
                p.badgeBg = withAlpha(0x000000, 18); p.badgeText = 0xFF44444A;
                break;
            default: // glass — frosted tint of the widget's own primary color
                // (Ahly red -> pink glass, prayer green -> mint glass, like mockups)
                p.bg = withAlpha(mix(primary, 0xFFFFFF, 0.82f), Math.max(alpha, 218));
                p.text = 0xFF241B3A; p.sub = 0xFF5E5872;
                p.badgeBg = withAlpha(primary, 42); p.badgeText = primary;
        }
        return p;
    }
    static int withAlpha(int rgb, int alpha) {
        return (alpha << 24) | (rgb & 0x00FFFFFF);
    }
    /** Blend rgb toward target by f (0..1). */
    static int mix(int rgb, int target, float f) {
        int r = (int) (Color.red(rgb) + (Color.red(target) - Color.red(rgb)) * f);
        int g = (int) (Color.green(rgb) + (Color.green(target) - Color.green(rgb)) * f);
        int b = (int) (Color.blue(rgb) + (Color.blue(target) - Color.blue(rgb)) * f);
        return Color.rgb(r, g, b);
    }

    public static RemoteViews build(Context ctx, Spec spec, Sources.Result res,
                                    String style, double opacity, Bundle options) {
        Palette pal = palette(spec, style, opacity);
        int accent = Color.parseColor(spec.accent);
        Map<String, Object> d = res.data;
        int minH = options == null ? 110 : options.getInt("appWidgetMinHeight", 110);
        int minW = options == null ? 250 : options.getInt("appWidgetMinWidth", 250);
        boolean tall = minH >= 150, wide = minW >= 220;

        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget);
        // generated rounded-card bitmap as full-bleed background (fitXY stretches it)
        rv.setImageViewBitmap(R.id.bg, cardBitmap(spec, style, opacity, 600, 400));

        rv.setTextViewText(R.id.title, spec.title);
        rv.setTextColor(R.id.title, pal.text);
        String badge = spec.sourceLabel;
        rv.setTextViewText(R.id.badge, badge == null ? "" : badge);
        rv.setTextColor(R.id.badge, pal.badgeText);
        rv.setInt(R.id.badge, "setBackgroundResource", R.drawable.badge_pill);
        rv.setViewVisibility(R.id.badge, badge == null || badge.isEmpty() ? View.GONE : View.VISIBLE);

        String headline = Json.str(d, "headline", "");
        String big = Json.str(d, "big", "");
        String subline = Json.str(d, "subline", "");
        String delta = Json.str(d, "delta", "");
        if (!delta.isEmpty()) subline = delta + (subline.isEmpty() ? "" : "  ·  " + subline);
        rv.setTextViewText(R.id.headline, headline);
        rv.setTextColor(R.id.headline, pal.text);
        rv.setViewVisibility(R.id.headline, headline.isEmpty() ? View.GONE : View.VISIBLE);
        rv.setTextViewText(R.id.big, big);
        rv.setFloat(R.id.big, "setTextSize", big.length() <= 4 ? 40f
                : big.length() <= 7 ? 32f : big.length() <= 10 ? 26f : 20f);
        rv.setTextColor(R.id.big, accent);
        rv.setViewVisibility(R.id.big, big.isEmpty() ? View.GONE : View.VISIBLE);
        rv.setTextViewText(R.id.subline, subline);
        rv.setTextColor(R.id.subline, pal.sub);
        rv.setViewVisibility(R.id.subline, subline.isEmpty() ? View.GONE : View.VISIBLE);

        // progress ring
        if ("progress-ring".equals(spec.template) && d.get("progress") instanceof Number) {
            double p = ((Number) d.get("progress")).doubleValue();
            rv.setImageViewBitmap(R.id.ring, ringBitmap(p, accent, pal.sub));
            rv.setViewVisibility(R.id.ring, View.VISIBLE);
        } else {
            rv.setViewVisibility(R.id.ring, View.GONE);
        }

        // chart sparkline
        List<Object> points = Json.arr(d.get("points"));
        if (("chart".equals(spec.template) || points.size() >= 2) && points.size() >= 2) {
            rv.setImageViewBitmap(R.id.chart, chartBitmap(points, accent, pal.sub));
            rv.setViewVisibility(R.id.chart, View.VISIBLE);
        } else {
            rv.setViewVisibility(R.id.chart, View.GONE);
        }

        // rows reflow: tall shows up to 5, short shows 2, tiny shows 0
        rv.removeAllViews(R.id.rows);
        List<Object> rows = Json.arr(d.get("rows"));
        int maxRows = tall ? 5 : (minH >= 110 ? 2 : 0);
        for (int i = 0; i < Math.min(rows.size(), maxRows); i++) {
            Map<String, Object> row = Json.obj(rows.get(i));
            RemoteViews r = new RemoteViews(ctx.getPackageName(), R.layout.widget_row);
            r.setTextViewText(R.id.row_label, Json.str(row, "label", ""));
            r.setTextColor(R.id.row_label, pal.sub);
            r.setTextViewText(R.id.row_value, Json.str(row, "value", ""));
            r.setTextColor(R.id.row_value, pal.text);
            rv.addView(R.id.rows, r);
        }
        // chips
        rv.removeAllViews(R.id.chips);
        List<Object> chips = Json.arr(d.get("chips"));
        if (wide) {
            for (int i = 0; i < Math.min(chips.size(), 4); i++) {
                RemoteViews c = new RemoteViews(ctx.getPackageName(), R.layout.widget_chip);
                c.setTextViewText(R.id.chip, String.valueOf(chips.get(i)));
                c.setTextColor(R.id.chip, pal.badgeText);
                rv.addView(R.id.chips, c);
            }
        }
        // buttons (approved actions only — validated in Spec)
        rv.removeAllViews(R.id.buttons);
        List<Object> buttons = Json.arr(d.get("buttons"));
        for (int i = 0; i < Math.min(buttons.size(), 3); i++) {
            Map<String, Object> b = Json.obj(buttons.get(i));
            RemoteViews c = new RemoteViews(ctx.getPackageName(), R.layout.widget_chip);
            c.setTextViewText(R.id.chip, Json.str(b, "label", "افتح"));
            c.setTextColor(R.id.chip, Color.WHITE);
            c.setOnClickPendingIntent(R.id.chip, actionIntent(ctx, spec, b));
            rv.addView(R.id.buttons, c);
        }

        rv.setTextViewText(R.id.footer, res.updatedLabel == null ? "" : res.updatedLabel);
        rv.setTextColor(R.id.footer, pal.sub);
        rv.setViewVisibility(R.id.footer, tall ? View.VISIBLE : View.GONE);

        // tap widget -> open app at this widget
        Intent open = new Intent(ctx, MainActivity.class);
        open.putExtra("specId", spec.id);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        rv.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(ctx,
                spec.id.hashCode(), open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return rv;
    }

    private static PendingIntent actionIntent(Context ctx, Spec spec, Map<String, Object> b) {
        String action = Json.str(b, "action", "open-app");
        Intent intent;
        if ("open-url".equals(action)) {
            intent = new Intent(Intent.ACTION_VIEW, Uri.parse(Json.str(b, "url", "")));
            return PendingIntent.getActivity(ctx, (spec.id + b).hashCode(), intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        } else if ("refresh".equals(action)) {
            intent = new Intent(ctx, WidgetProvider.class);
            intent.setAction(WidgetProvider.ACTION_REFRESH);
            intent.putExtra("specId", spec.id);
            return PendingIntent.getBroadcast(ctx, (spec.id + "refresh").hashCode(), intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        }
        intent = new Intent(ctx, MainActivity.class);
        intent.putExtra("specId", spec.id);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(ctx, (spec.id + "open").hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Sparkline with soft area fill; RTL: newest point at left (time flows right->left). */
    public static Bitmap chartBitmap(List<Object> points, int accent, int track) {
        int w = 720, h = 192;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (Object v : points) {
            double n = ((Number) v).doubleValue();
            min = Math.min(min, n); max = Math.max(max, n);
        }
        double range = max - min == 0 ? 1 : max - min;
        float pad = 14f;
        android.graphics.Path line = new android.graphics.Path();
        android.graphics.Path area = new android.graphics.Path();
        int n = points.size();
        for (int i = 0; i < n; i++) {
            double v = ((Number) points.get(i)).doubleValue();
            float x = w - pad - (w - 2 * pad) * i / (n - 1); // newest left in RTL
            float y = (float) (h - pad - (h - 2 * pad) * (v - min) / range);
            if (i == 0) { line.moveTo(x, y); area.moveTo(x, h); area.lineTo(x, y); }
            else { line.lineTo(x, y); area.lineTo(x, y); }
            if (i == n - 1) area.lineTo(x, h);
        }
        area.close();
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(withAlpha(accent, 46));
        canvas.drawPath(area, fill);
        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(6f);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setColor(accent);
        canvas.drawPath(line, stroke);
        // last-point dot (left edge)
        double lastV = ((Number) points.get(n - 1)).doubleValue();
        float ly = (float) (h - pad - (h - 2 * pad) * (lastV - min) / range);
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        dot.setColor(accent);
        canvas.drawCircle(pad, ly, 10f, dot);
        dot.setColor(0xFFFFFFFF);
        canvas.drawCircle(pad, ly, 4.5f, dot);
        return bmp;
    }

    static Bitmap ringBitmap(double progress, int accent, int track) {
        int size = 216;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(22f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        RectF rect = new RectF(16, 16, size - 16, size - 16);
        paint.setColor(withAlpha(track, 70));
        canvas.drawArc(rect, 0, 360, false, paint);
        paint.setColor(accent);
        canvas.drawArc(rect, -90, (float) (360 * Math.max(0, Math.min(1, progress))), false, paint);
        return bmp;
    }

    /**
     * Card background bitmap: diagonal gradient in the style palette, a soft
     * accent glow in the corner, and a light glass border. This is what
     * makes the widget look like the mockups instead of a flat white card.
     */
    public static Bitmap cardBitmap(Spec spec, String style, double opacity, int w, int h) {
        Palette pal = palette(spec, style, opacity);
        int primary = Color.parseColor(spec.primary);
        int accent = Color.parseColor(spec.accent);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        float r = Math.min(w, h) * 0.11f;
        RectF rect = new RectF(0, 0, w, h);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        int top, bottom;
        switch (style) {
            case "colorful":
                top = withAlpha(mix(primary, 0xFFFFFF, 0.18f), Color.alpha(pal.bg));
                bottom = withAlpha(mix(primary, 0x000000, 0.22f), Color.alpha(pal.bg));
                break;
            case "dark":
                top = withAlpha(0x2A2440, Color.alpha(pal.bg));
                bottom = withAlpha(0x14111F, Color.alpha(pal.bg));
                break;
            default: // glass/soft/simple: primary-tinted frost, lighter at top
                top = withAlpha(mix(Color.rgb(Color.red(pal.bg), Color.green(pal.bg),
                        Color.blue(pal.bg)), 0xFFFFFF, 0.55f), Color.alpha(pal.bg));
                bottom = pal.bg;
        }
        paint.setShader(new LinearGradient(0, 0, w * 0.35f, h, top, bottom,
                Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, r, r, paint);
        paint.setShader(null);

        // accent glow, top corner (start side in RTL = right)
        paint.setShader(new RadialGradient(w * 0.92f, h * 0.05f, Math.max(w, h) * 0.55f,
                withAlpha(accent, "colorful".equals(style) || "dark".equals(style) ? 70 : 46),
                withAlpha(accent, 0), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, r, r, paint);
        paint.setShader(null);

        // glass border
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(2f, w * 0.0035f));
        paint.setColor(withAlpha(0xFFFFFF, 190));
        float inset = paint.getStrokeWidth() / 2f;
        canvas.drawRoundRect(new RectF(inset, inset, w - inset, h - inset), r, r, paint);
        return bmp;
    }
}
