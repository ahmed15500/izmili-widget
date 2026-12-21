package com.ahmed.izmiliwidget;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Shown when a widget instance is placed: «الويدجت ده يعرض إيه؟» */
public class ConfigActivity extends Activity {
    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setResult(RESULT_CANCELED);
        Bundle extras = getIntent().getExtras();
        if (extras != null)
            widgetId = extras.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID);
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return; }
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 48, 48, 48);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFF1EEFB, 0xFFE9F5EC}));
        scroll.addView(root);
        TextView title = new TextView(this);
        title.setText("الويدجت ده يعرض إيه؟");
        title.setTextSize(22);
        title.setTextColor(0xFF241B3A);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        root.addView(title);

        String pending = getSharedPreferences("izmiliwidget", MODE_PRIVATE)
                .getString("pending_spec", "");
        java.util.List<Spec> specs = Store.all(this);
        specs.sort((a, b2) -> Boolean.compare(b2.id.equals(pending), a.id.equals(pending)));
        for (Spec spec : specs) {
            Button b = new Button(this);
            b.setText((spec.id.equals(pending) ? "⭐ " : "") + spec.title
                    + "  ·  " + Spec.styleNameAr(spec.style));
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(42);
            g.setColor(spec.id.equals(pending) ? 0xFF7C4DFF : 0xFFF2EFFF);
            g.setStroke(2, 0xFFE2DBF5);
            b.setBackground(g);
            b.setTextColor(spec.id.equals(pending) ? Color.WHITE : 0xFF241B3A);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 150);
            lp.setMargins(0, 12, 0, 12);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                Store.bindInstance(this, widgetId, spec.id);
                Store.setInstanceStyle(this, widgetId, spec.style, spec.opacity);
                WidgetProvider.refreshAll(this);
                WidgetProvider.schedule(this);
                Intent result = new Intent();
                result.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
                setResult(RESULT_OK, result);
                finish();
            });
            root.addView(b);
        }
        setContentView(scroll);
    }
}
