package com.ahmed.izmiliwidget;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ImageView;

import java.util.List;
import java.util.Map;

/**
 * «IzmiliWidget» — قول اللي محتاج تشوفه، وحطّه على شاشتك.
 * Screens (one activity, sections): ويدجتاتي list + preview over real
 * wallpaper + customize (5 styles/opacity) + import spec by paste/share +
 * manual my-day + bridge settings + update check.
 */
public class MainActivity extends Activity {
    private LinearLayout root;
    private TextView status;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        build();
        UpdateChecker.checkOnOpen(this);
        new Thread(() -> Bridge.pollHub(this)).start();
        // share-intent import: JSON spec shared from ChatGPT/other apps
        Intent intent = getIntent();
        if (Intent.ACTION_SEND.equals(intent.getAction())
                && intent.getStringExtra(Intent.EXTRA_TEXT) != null) {
            importSpec(intent.getStringExtra(Intent.EXTRA_TEXT));
        }
    }

    @Override protected void onResume() {
        super.onResume();
        // Re-check when returning from the background, not only on cold
        // open. UpdateChecker throttles this to once a minute and stays
        // silent when there is nothing new, so onCreate→onResume is one
        // check and later resumes are cheap.
        UpdateChecker.checkOnOpen(this);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        build();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private TextView text(String s, int sp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }
    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(999));
        if (primary) g.setColors(new int[]{0xFF7C4DFF, 0xFF5B3BB1}); else g.setColor(0xFFEDE6FF);
        g.setOrientation(GradientDrawable.Orientation.RIGHT_LEFT);
        b.setBackground(g);
        b.setTextColor(primary ? Color.WHITE : 0xFF493095);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(48));
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        return b;
    }
    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(22));
        g.setColor(0xF2F7F5FF);
        g.setStroke(dp(1), 0xFFE2DBF5);
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        c.setLayoutParams(lp);
        return c;
    }

    private void build() {
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(28));
        GradientDrawable appBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFF1EEFB, 0xFFE9F5EC});
        scroll.setBackground(appBg);
        scroll.addView(root);
        setContentView(scroll);

        root.addView(text("IzmiliWidget 🧩", 26, true, 0xFF241B3A));
        root.addView(text("قول اللي محتاج تشوفه، وحطّه على شاشتك", 14, false, 0xFF6A6475));
        status = text("", 13, false, 0xFF493095);
        root.addView(status);

        // generation moment (mockup 3): chat first, raw JSON tucked away
        LinearLayout gen = card();
        gen.addView(text("اعمل ويدجت جديد بالكلام 💬", 18, true, 0xFF241B3A));
        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable bub = new GradientDrawable();
        bub.setCornerRadius(dp(18)); bub.setColor(0xFF7C4DFF);
        bubble.setBackground(bub);
        TextView bubText = text("تمام يا أحمد! قول لشات: «اعملي ويدجت لماتشات الأهلي» "
                + "وهو هيبعت الوصف هنا، والويدجت هيظهر تحت جاهز تضيفه لشاشتك 👇",
                14, false, Color.WHITE);
        bubble.addView(bubText);
        LinearLayout.LayoutParams bubLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bubLp.setMargins(0, dp(8), 0, dp(8));
        bubble.setLayoutParams(bubLp);
        gen.addView(bubble);

        LinearLayout advanced = new LinearLayout(this);
        advanced.setOrientation(LinearLayout.VERTICAL);
        advanced.setVisibility(View.GONE);
        EditText paste = new EditText(this);
        paste.setHint("الصق وصف الويدجت هنا");
        paste.setMinLines(2);
        advanced.addView(paste);
        LinearLayout genBtns = row();
        Button importBtn = button("＋ ضيف الويدجت", true);
        importBtn.setOnClickListener(v -> importSpec(paste.getText().toString()));
        Button exampleBtn = button("مثال جاهز (الدولار)", false);
        exampleBtn.setOnClickListener(v -> paste.setText(
                "{\"id\":\"dollar\",\"title\":\"الدولار 💵\",\"template\":\"big-number\","
                + "\"style\":\"glass\",\"source\":\"http-json\",\"primary\":\"#14532D\","
                + "\"accent\":\"#16A34A\",\"sourceLabel\":\"من شات\",\"refreshMinutes\":360,"
                + "\"config\":{\"url\":\"https://open.er-api.com/v6/latest/USD\","
                + "\"bigPath\":\"rates.EGP\",\"headlinePath\":\"base_code\"},"
                + "\"data\":{\"headline\":\"USD\",\"subline\":\"سعر الدولار بالجنيه\"}}"));
        genBtns.addView(importBtn); genBtns.addView(exampleBtn);
        advanced.addView(genBtns);
        Button toggle = button("لصق وصف يدويًا (متقدم)", false);
        toggle.setOnClickListener(v -> advanced.setVisibility(
                advanced.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        gen.addView(toggle);
        gen.addView(advanced);
        root.addView(gen);

        root.addView(text("ويدجتاتي", 20, true, 0xFF241B3A));
        List<Spec> specs = Store.all(this);
        String focus = getIntent() == null ? null : getIntent().getStringExtra("specId");
        for (Spec spec : specs) root.addView(specCard(spec, spec.id.equals(focus)));

        root.addView(bridgeCard());
        root.addView(updateCard());
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private View specCard(Spec spec, boolean focused) {
        LinearLayout c = card();
        if (focused) {
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(22)); g.setColor(0xFFF2EFFF);
            g.setStroke(dp(2), 0xFF5B3BB1);
            c.setBackground(g);
        }
        LinearLayout head = row();
        TextView title = text(spec.title, 17, true, 0xFF241B3A);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        head.addView(title);
        head.addView(text((spec.sourceLabel.isEmpty() ? "" : spec.sourceLabel + "  ·  ")
                + Spec.styleNameAr(spec.style), 12, false, 0xFF6A6475));
        c.addView(head);

        // live preview: the actual glass card over the user's real wallpaper
        LinearLayout preview = new LinearLayout(this);
        preview.setOrientation(LinearLayout.VERTICAL);
        preview.setPadding(dp(12), dp(12), dp(12), dp(12));
        GradientDrawable previewFrame = new GradientDrawable();
        previewFrame.setCornerRadius(dp(22));
        previewFrame.setColor(0xFF2E7D32);
        preview.setBackground(previewFrame);
        try {
            android.graphics.drawable.Drawable wp =
                    WallpaperManager.getInstance(this).getDrawable();
            if (wp != null) preview.setBackground(wp);
        } catch (Exception ignored) {}
        LinearLayout previewCard = new LinearLayout(this);
        previewCard.setOrientation(LinearLayout.VERTICAL);
        previewCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        previewCard.addView(text("جارٍ جلب البيانات…", 14, true, 0xFF241B3A));
        preview.addView(previewCard);
        c.addView(preview);
        new Thread(() -> {
            Sources.Result res = Sources.fetch(this, spec);
            runOnUiThread(() -> fillPreview(previewCard, spec, res));
        }).start();

        LinearLayout btns = row();
        Button pin = button("＋ ضيفه للشاشة", true);
        pin.setOnClickListener(v -> pinToHome(spec));
        Button customize = button("خصّص", false);
        customize.setOnClickListener(v -> customizeDialog(spec));
        Button refresh = button("حدّث", false);
        refresh.setOnClickListener(v -> {
            WidgetProvider.refreshAll(this);
            build();
        });
        btns.addView(pin); btns.addView(customize); btns.addView(refresh);
        Button delete = button("حذف", false);
        delete.setTextColor(0xFFB91C1C);
        delete.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("حذف «" + spec.title + "»؟")
                .setMessage("هيتشال من البرنامج، ولو محطوط على الشاشة هيبقى مكانه فاضي لحد ما تشيله. تقدر ترجعه بأنك تطلبه من شات تاني.")
                .setPositiveButton("احذف", (d, w) -> {
                    Store.delete(this, spec.id);
                    WidgetProvider.refreshAll(this);
                    Toast.makeText(this, "اتحذف «" + spec.title + "»", Toast.LENGTH_SHORT).show();
                    build();
                })
                .setNegativeButton("إلغاء", null)
                .show());
        btns.addView(delete);
        if ("myday".equals(spec.source)) {
            Button manual = button("بصمة يدوية", false);
            manual.setOnClickListener(v -> manualDayDialog(spec));
            btns.addView(manual);
        }
        c.addView(btns);
        return c;
    }

    private void pinToHome(Spec spec) {
        // Remember the choice so the launcher config screen highlights it
        // even if the user ends up adding the widget manually.
        getSharedPreferences("izmiliwidget", MODE_PRIVATE).edit()
                .putString("pending_spec", spec.id).apply();
        AppWidgetManager mgr = AppWidgetManager.getInstance(this);
        ComponentName provider = new ComponentName(this, WidgetProvider.class);
        boolean supported = Build.VERSION.SDK_INT >= 26
                && mgr.isRequestPinAppWidgetSupported();
        boolean sent = false;
        if (supported) {
            Intent callback = new Intent(this, PinCallbackReceiver.class);
            callback.putExtra("specId", spec.id);
            android.app.PendingIntent pi = android.app.PendingIntent.getBroadcast(this,
                    spec.id.hashCode(), callback,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT
                            | android.app.PendingIntent.FLAG_MUTABLE);
            try { sent = mgr.requestPinAppWidget(provider, null, pi); }
            catch (Exception ignored) { sent = false; }
        }
        // Never silent: toast now + a dialog with the manual route, because
        // some launchers (realme/ColorOS) accept the request and do nothing,
        // and the old status line sat off-screen at the top of the list.
        Toast.makeText(this, sent ? "وافق على الإضافة من اللانشر ✓"
                : "ضيفه يدويًا من قائمة الويدجتات", Toast.LENGTH_LONG).show();
        new AlertDialog.Builder(this)
                .setTitle("ضيف «" + spec.title + "» لشاشتك")
                .setMessage((sent
                        ? "لو ظهرت لك رسالة تأكيد من اللانشر وافق عليها وهيتضاف على طول.\n\n"
                        : "")
                        + "لو ما اتضافش لوحده (بعض اللانشرات زي ريلمي بترفض الإضافة المباشرة):\n"
                        + "1) دوس مطولًا على مكان فاضي في الشاشة الرئيسية\n"
                        + "2) اختار «الويدجتات» (Widgets)\n"
                        + "3) دور على «IzmiliWidget» واسحبه للشاشة\n"
                        + "4) اختار «" + spec.title + "» من القائمة اللي هتظهر")
                .setPositiveButton("تمام", null)
                .show();
    }

    /** Render the preview card natively, mirroring the RemoteViews widget. */
    private void fillPreview(LinearLayout card, Spec spec, Sources.Result res) {
        card.removeAllViews();
        Render.Palette pal = Render.palette(spec, spec.style, spec.opacity);
        int primary = Color.parseColor(spec.primary);
        int accent = Color.parseColor(spec.accent);
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Render.withAlpha(Render.mix(primary, 0xFFFFFF,
                        "colorful".equals(spec.style) ? 0.18f : 0.88f), 245),
                        Render.withAlpha(Render.mix(primary, "colorful".equals(spec.style)
                                ? 0x000000 : 0xFFFFFF, "colorful".equals(spec.style) ? 0.22f : 0.72f), 245)});
        bg.setCornerRadius(dp(22));
        bg.setStroke(dp(1), 0xCCFFFFFF);
        card.setBackground(bg);
        Map<String, Object> d = res.data;

        LinearLayout head = row();
        TextView title = text(spec.title, 14, true, pal.text);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        head.addView(title);
        if (!spec.sourceLabel.isEmpty()) {
            TextView badge = text(spec.sourceLabel, 11, true, pal.badgeText);
            badge.setPadding(dp(10), dp(3), dp(10), dp(3));
            GradientDrawable pill = new GradientDrawable();
            pill.setCornerRadius(dp(999)); pill.setColor(0x66FFFFFF);
            badge.setBackground(pill);
            head.addView(badge);
        }
        card.addView(head);

        LinearLayout mid = row();
        if ("progress-ring".equals(spec.template) && d.get("progress") instanceof Number) {
            ImageView ring = new ImageView(this);
            ring.setImageBitmap(Render.ringBitmap(
                    ((Number) d.get("progress")).doubleValue(), accent, pal.sub));
            ring.setLayoutParams(new LinearLayout.LayoutParams(dp(72), dp(72)));
            mid.addView(ring);
        }
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        String headline = Json.str(d, "headline", "");
        String big = Json.str(d, "big", "");
        String sub = Json.str(d, "subline", "");
        if (!headline.isEmpty()) texts.addView(text(headline, 20, true, pal.text));
        if (!big.isEmpty()) texts.addView(text(big, 40, true, accent));
        if (!sub.isEmpty()) texts.addView(text(sub, 13, false, pal.sub));
        mid.addView(texts);
        card.addView(mid);

        String delta = Json.str(d, "delta", "");
        if (!delta.isEmpty()) card.addView(text(delta, 13, true, accent));
        java.util.List<Object> points = Json.arr(d.get("points"));
        if (points.size() >= 2) {
            ImageView chart = new ImageView(this);
            chart.setImageBitmap(Render.chartBitmap(points, accent, pal.sub));
            chart.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(64)));
            chart.setScaleType(ImageView.ScaleType.FIT_XY);
            card.addView(chart);
        }
        for (Object o : Json.arr(d.get("rows"))) {
            Map<String, Object> r = Json.obj(o);
            LinearLayout rowL = row();
            TextView label = text(Json.str(r, "label", ""), 13, false, pal.sub);
            label.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            rowL.addView(label);
            rowL.addView(text(Json.str(r, "value", ""), 13, true, pal.text));
            card.addView(rowL);
        }
        java.util.List<Object> chips = Json.arr(d.get("chips"));
        if (!chips.isEmpty()) {
            LinearLayout chipRow = row();
            for (int i = 0; i < Math.min(chips.size(), 4); i++) {
                TextView chip = text(String.valueOf(chips.get(i)), 12, true, pal.badgeText);
                chip.setPadding(dp(10), dp(4), dp(10), dp(4));
                GradientDrawable pill = new GradientDrawable();
                pill.setCornerRadius(dp(999)); pill.setColor(0x66FFFFFF);
                chip.setBackground(pill);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                chip.setLayoutParams(lp);
                chipRow.addView(chip);
            }
            card.addView(chipRow);
        }
        java.util.List<Object> btnsData = Json.arr(d.get("buttons"));
        if (!btnsData.isEmpty()) {
            LinearLayout btnRow = row();
            for (int i = 0; i < Math.min(btnsData.size(), 3); i++) {
                Map<String, Object> b = Json.obj(btnsData.get(i));
                Button btn = button(Json.str(b, "label", "افتح"), true);
                btnRow.addView(btn);
            }
            card.addView(btnRow);
        }
        if (res.updatedLabel != null && !res.updatedLabel.isEmpty())
            card.addView(text(res.updatedLabel, 10, false, pal.sub));
    }

    private void customizeDialog(Spec spec) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));
        box.addView(text("الستايل", 15, true, 0xFF241B3A));
        final String[] chosen = {spec.style};
        LinearLayout styles = row();
        for (String st : Spec.STYLES) {
            Button b = button(Spec.styleNameAr(st), st.equals(spec.style));
            b.setOnClickListener(v -> {
                chosen[0] = st;
                Toast.makeText(this, Spec.styleNameAr(st), Toast.LENGTH_SHORT).show();
            });
            styles.addView(b);
        }
        box.addView(styles);
        box.addView(text("الشفافية", 15, true, 0xFF241B3A));
        SeekBar opacity = new SeekBar(this);
        opacity.setMax(65);
        opacity.setProgress((int) ((spec.opacity - 0.35) * 100));
        box.addView(opacity);
        new AlertDialog.Builder(this)
                .setTitle("تخصيص «" + spec.title + "»")
                .setView(box)
                .setPositiveButton("حفظ", (d, w) -> {
                    spec.style = chosen[0];
                    spec.opacity = 0.35 + opacity.getProgress() / 100.0;
                    Store.upsert(this, spec);
                    // apply to placed instances of this spec too
                    AppWidgetManager mgr = AppWidgetManager.getInstance(this);
                    int[] ids = mgr.getAppWidgetIds(new ComponentName(this, WidgetProvider.class));
                    for (int id : ids)
                        if (spec.id.equals(Store.specForInstance(this, id)))
                            Store.setInstanceStyle(this, id, spec.style, spec.opacity);
                    WidgetProvider.refreshAll(this);
                    build();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void manualDayDialog(Spec spec) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));
        box.addView(text("بصمة يدوية لليوم (محلية، متعلمة «يدوي»)", 14, false, 0xFF5E5872));
        EditText entry = new EditText(this);
        entry.setHint("وقت الدخول HH:mm — مثال 08:56");
        entry.setText(Json.str(spec.config, "entry", ""));
        EditText checkout = new EditText(this);
        checkout.setHint("وقت الخروج HH:mm (اختياري)");
        checkout.setText(Json.str(spec.config, "checkout", ""));
        box.addView(entry); box.addView(checkout);
        LinearLayout nowRow = row();
        Button inNow = button("دخول دلوقتي", false);
        inNow.setOnClickListener(v -> entry.setText(nowHhMm()));
        Button outNow = button("خروج دلوقتي", false);
        outNow.setOnClickListener(v -> checkout.setText(nowHhMm()));
        nowRow.addView(inNow); nowRow.addView(outNow);
        box.addView(nowRow);
        new AlertDialog.Builder(this)
                .setTitle("يومي — بصمة يدوية")
                .setView(box)
                .setPositiveButton("حفظ", (d, w) -> {
                    if (entry.getText().toString().matches("\\d{1,2}:\\d{2}"))
                        spec.config.put("entry", entry.getText().toString());
                    if (checkout.getText().toString().matches("\\d{1,2}:\\d{2}"))
                        spec.config.put("checkout", checkout.getText().toString());
                    else spec.config.remove("checkout");
                    Store.upsert(this, spec);
                    WidgetProvider.refreshAll(this);
                    build();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }
    private String nowHhMm() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        return String.format(java.util.Locale.US, "%02d:%02d",
                c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE));
    }

    /** Generation moment: فهم طلبك / بناء التصميم / تجهيز مصدر البيانات. */
    private void importSpec(String json) {
        if (json == null || json.trim().isEmpty()) return;
        status.setText("① فهم طلبك… ② بناء التصميم… ③ تجهيز مصدر البيانات…");
        try {
            Spec spec = Spec.parse(json.trim());
            if (spec.sourceLabel.isEmpty()) spec.sourceLabel = "من شات";
            Store.upsert(this, spec);
            WidgetProvider.refreshAll(this);
            status.setText("✓ اتعمل ويدجت «" + spec.title + "» — ضيفه للشاشة من تحت. "
                    + "عايز تعديل؟ قوله لشات «تعديل بالكلام» أو خصّصه من هنا.");
            build();
        } catch (Exception e) {
            status.setText("⚠ الوصف ما اتقبلش: " + e.getMessage());
        }
    }

    /**
     * «اربط بشات» wizard: the hub is already deployed on Ahmed's Cloudflare;
     * remaining steps are (1) paste the app secret into the hub once,
     * (2) add the MCP server in ChatGPT, (3) test. Copy buttons everywhere.
     */
    private View bridgeCard() {
        LinearLayout c = card();
        c.addView(text("اربط بشات 🔌", 18, true, 0xFF241B3A));
        String hub = Store.hubUrl(this);
        String token = Store.bridgeToken(this);
        String last = Store.lastReceived(this);
        TextView linkStatus = text(last.isEmpty()
                ? "الحالة: لسه ما وصلش ويدجت من شات"
                : "الحالة: مربوط ✓ — آخر ويدجت وصل: " + last,
                13, true, last.isEmpty() ? 0xFFB45309 : 0xFF15803D);
        c.addView(linkStatus);
        c.addView(text("الـhub جاهز ومنشور على حساب Cloudflare بتاعك:\n" + hub,
                12, false, 0xFF5E5872));

        c.addView(text("الخطوة 1 — حط سر الربط في الـhub (مرة واحدة)", 15, true, 0xFF241B3A));
        c.addView(text("افتح dash.cloudflare.com ← Workers & Pages ← izmili-widget-hub "
                + "← Settings ← Variables and Secrets ← Add ← النوع Secret، "
                + "الاسم CHAT_TOKEN، والقيمة الصق السر اللي هتنسخه من الزرار اللي تحت، "
                + "وبعدين Deploy. (لو CHAT_TOKEN موجود أصلًا، عدّل قيمته.)",
                13, false, 0xFF5E5872));
        LinearLayout step1 = row();
        Button copySecret = button("انسخ سر الربط", true);
        copySecret.setOnClickListener(v -> copy("سر الربط", token));
        Button openCf = button("افتح Cloudflare", false);
        openCf.setOnClickListener(v -> openUrl("https://dash.cloudflare.com/"));
        step1.addView(copySecret); step1.addView(openCf);
        c.addView(step1);

        c.addView(text("الخطوة 2 — ضيف البرنامج لشات", 15, true, 0xFF241B3A));
        c.addView(text("في ChatGPT: الإعدادات ← Plugins (أو Connectors) ← "
                + "Add custom MCP server ← الاسم IzmiliWidget، والصق رابط الـMCP "
                + "اللي هتنسخه من الزرار اللي تحت، واختار Authentication: OAuth، "
                + "وبعدين دخّل سر الربط في صفحة التفويض اللي هتفتح. "
                + "بعدها قوله في أي محادثة: «اعملي ويدجت لماتشات الأهلي».",
                13, false, 0xFF5E5872));
        LinearLayout step2 = row();
        Button copyMcp = button("انسخ رابط MCP لشات", true);
        copyMcp.setOnClickListener(v -> copy("رابط MCP", hub + "/mcp/" + token));
        Button copyCfg = button("انسخ الإعداد كامل", false);
        copyCfg.setOnClickListener(v -> copy("إعداد MCP",
                "{\"name\":\"IzmiliWidget\",\"url\":\"" + hub + "/mcp\","
                + "\"headers\":{\"Authorization\":\"Bearer " + token + "\"}}"));
        step2.addView(copyMcp); step2.addView(copyCfg);
        c.addView(step2);

        c.addView(text("الخطوة 3 — جرّب الربط", 15, true, 0xFF241B3A));
        LinearLayout step3 = row();
        Button test = button("اختبر الربط دلوقتي", true);
        test.setOnClickListener(v -> {
            linkStatus.setText("جارٍ الاختبار…");
            new Thread(() -> {
                int code = Bridge.testHub(this);
                runOnUiThread(() -> {
                    if (code == 200) {
                        linkStatus.setText("الحالة: مربوط ✓ — السر مظبوط والـhub بيرد");
                        linkStatus.setTextColor(0xFF15803D);
                        build();
                    } else if (code == 401) {
                        linkStatus.setText("الـhub شغال بس السر لسه ما اتحطش — "
                                + "كمّل الخطوة 1 في Cloudflare");
                        linkStatus.setTextColor(0xFFB45309);
                    } else {
                        linkStatus.setText("مش قادر أوصل للـhub — اتأكد من النت وحاول تاني");
                        linkStatus.setTextColor(0xFFB91C1C);
                    }
                });
            }).start();
        });
        Button pull = button("اسحب الويدجتات", false);
        pull.setOnClickListener(v -> new Thread(() -> {
            int n = Bridge.pollHub(this);
            runOnUiThread(() -> {
                Toast.makeText(this, n > 0 ? "✓ وصل " + n + " ويدجت من شات"
                        : "مفيش ويدجتات جديدة", Toast.LENGTH_LONG).show();
                build();
            });
        }).start());
        step3.addView(test); step3.addView(pull);
        c.addView(step3);

        // advanced: change hub / local receiver
        Button advancedToggle = button("إعدادات متقدمة", false);
        LinearLayout advanced = new LinearLayout(this);
        advanced.setOrientation(LinearLayout.VERTICAL);
        advanced.setVisibility(View.GONE);
        EditText hubField = new EditText(this);
        hubField.setHint("رابط الـhub");
        hubField.setText(hub);
        advanced.addView(hubField);
        LinearLayout advBtns = row();
        Button saveHub = button("حفظ رابط الـhub", false);
        saveHub.setOnClickListener(v -> {
            Store.setHubUrl(this, hubField.getText().toString());
            build();
        });
        Button local = button(Bridge.localRunning() ? "إيقاف المستقبِل المحلي"
                : "تشغيل المستقبِل المحلي", false);
        local.setOnClickListener(v -> {
            if (Bridge.localRunning()) Bridge.stopLocal();
            else Bridge.startLocal(this);
            Toast.makeText(this, Bridge.localRunning()
                    ? "المستقبِل شغال على المنفذ " + Bridge.PORT + " (نفس الواي فاي)"
                    : "المستقبِل وقف", Toast.LENGTH_LONG).show();
            build();
        });
        advBtns.addView(saveHub); advBtns.addView(local);
        advanced.addView(advBtns);
        advancedToggle.setOnClickListener(v -> advanced.setVisibility(
                advanced.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        c.addView(advancedToggle);
        c.addView(advanced);
        return c;
    }

    private void copy(String label, String value) {
        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText(label, value));
        Toast.makeText(this, "اتنسخ ✓ الصقه في مكانه", Toast.LENGTH_SHORT).show();
    }
    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "مش قادر أفتح المتصفح", Toast.LENGTH_SHORT).show();
        }
    }

    private View updateCard() {
        LinearLayout c = card();
        c.addView(text("التحديثات", 17, true, 0xFF241B3A));
        TextView updateStatus = text("النسخة الحالية v"
                + UpdateChecker.currentVersionName(this)
                + " — بيتم الفحص عن تحديث تلقائيًا مع كل فتحة ورجوع للبرنامج",
                13, false, 0xFF5E5872);
        c.addView(updateStatus);
        Button check = button("البحث عن آخر تحديث", true);
        check.setOnClickListener(v ->
                UpdateChecker.checkManually(this, updateStatus::setText));
        c.addView(check);
        return c;
    }
}
