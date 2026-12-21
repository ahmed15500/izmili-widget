package com.ahmed.izmiliwidget;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Data sources. Centralized refresh: one scheduler updates every widget;
 * on outage the last-good data stays, stamped with its update time.
 */
public final class Sources {
    private Sources() {}

    public static final class Result {
        public Map<String, Object> data;
        public String updatedLabel; // "آخر تحديث 5:56 م" or stale note
        public boolean stale;
    }

    public static Result fetch(Context ctx, Spec spec) {
        Result r = new Result();
        try {
            switch (spec.source) {
                case "ahly": r.data = ahly(); break;
                case "prayer": r.data = prayer(); break;
                case "myday": r.data = myday(spec); break;
                case "http-json": r.data = httpJson(spec); break;
                case "weather": r.data = weather(spec); break;
                case "battery": r.data = battery(ctx); break;
                case "countdown": r.data = countdown(spec); break;
                default: r.data = "countdown".equals(spec.template)
                        ? countdown(spec) : new LinkedHashMap<>(spec.data);
            }
            saveLastGood(ctx, spec.id, r.data);
            r.updatedLabel = "آخر تحديث " + TimeFmt.hm(Calendar.getInstance());
        } catch (Exception e) {
            Map<String, Object> last = loadLastGood(ctx, spec.id);
            r.data = last != null ? last : new LinkedHashMap<>(spec.data);
            r.stale = true;
            String when = prefs(ctx).getString("good_at_" + spec.id, "");
            r.updatedLabel = last != null
                    ? "بيانات آخر تحديث ناجح" + (when.isEmpty() ? "" : " " + when)
                    : "مفيش بيانات لسه — افتح البرنامج وحدّث";
        }
        return r;
    }

    // ---- Al Ahly via TheSportsDB free test key (team 138995) ----
    static Map<String, Object> ahly() throws Exception {
        Map<String, Object> next = Json.obj(Json.parse(get(
                "https://www.thesportsdb.com/api/v1/json/123/eventsnext.php?id=138995")));
        Map<String, Object> last = Json.obj(Json.parse(get(
                "https://www.thesportsdb.com/api/v1/json/123/eventslast.php?id=138995")));
        Map<String, Object> d = new LinkedHashMap<>();
        List<Object> rows = new ArrayList<>();
        List<Object> ev = Json.arr(next.get("events"));
        if (!ev.isEmpty()) {
            Map<String, Object> e = Json.obj(ev.get(0));
            Calendar kick = parseUtc(Json.str(e, "strTimestamp", ""));
            d.put("headline", NamesAr.team(Json.str(e, "strHomeTeam", ""))
                    + " × " + NamesAr.team(Json.str(e, "strAwayTeam", "")));
            if (kick != null) {
                d.put("big", TimeFmt.hm(kick));
                d.put("subline", TimeFmt.dayAr(kick) + " — " + TimeFmt.countdown(
                        kick.getTimeInMillis() - System.currentTimeMillis()));
            }
            rows.add(row("البطولة", NamesAr.league(Json.str(e, "strLeague", ""))));
        } else {
            d.put("headline", "مفيش ماتش جاي متسجل");
        }
        List<Object> res = Json.arr(last.get("results"));
        if (!res.isEmpty()) {
            Map<String, Object> e = Json.obj(res.get(0));
            rows.add(row("آخر نتيجة", NamesAr.scoreLine(
                    Json.str(e, "strHomeTeam", ""), Json.str(e, "intHomeScore", "-"),
                    Json.str(e, "intAwayScore", "-"), Json.str(e, "strAwayTeam", ""))));
        }
        d.put("rows", rows);
        return d;
    }

    // ---- Next prayer via Aladhan, مدينة السلام, method 5 (same as reminders) ----
    static Map<String, Object> prayer() throws Exception {
        Calendar now = Calendar.getInstance();
        String date = new SimpleDateFormat("dd-MM-yyyy", Locale.US).format(now.getTime());
        Map<String, Object> root = Json.obj(Json.parse(get(
                "https://api.aladhan.com/v1/timings/" + date
                        + "?latitude=30.16&longitude=31.43&method=5")));
        Map<String, Object> t = Json.obj(Json.obj(root.get("data")).get("timings"));
        String[][] names = {{"Fajr", "الفجر"}, {"Dhuhr", "الظهر"}, {"Asr", "العصر"},
                {"Maghrib", "المغرب"}, {"Isha", "العشاء"}};
        Map<String, Object> d = new LinkedHashMap<>();
        List<Object> rows = new ArrayList<>();
        boolean found = false;
        for (String[] n : names) {
            String hhmm = Json.str(t, n[0], "");
            rows.add(row(n[1], TimeFmt.fromHhMm(hhmm)));
            if (!found) {
                Calendar c = todayAt(hhmm);
                if (c != null && c.after(now)) {
                    d.put("headline", "صلاة " + n[1]);
                    d.put("big", TimeFmt.fromHhMm(hhmm));
                    d.put("subline", TimeFmt.countdown(c.getTimeInMillis() - now.getTimeInMillis()));
                    found = true;
                }
            }
        }
        if (!found) { // after Isha: tomorrow's Fajr
            String hhmm = Json.str(t, "Fajr", "");
            d.put("headline", "صلاة الفجر (بكرة)");
            d.put("big", TimeFmt.fromHhMm(hhmm));
            Calendar c = todayAt(hhmm);
            if (c != null) {
                c.add(Calendar.DAY_OF_YEAR, 1);
                d.put("subline", TimeFmt.countdown(c.getTimeInMillis() - now.getTimeInMillis()));
            }
        }
        d.put("rows", rows);
        return d;
    }

    // ---- My day: manual entry/checkout, local only (labelled يدوي) ----
    static Map<String, Object> myday(Spec spec) {
        Map<String, Object> d = new LinkedHashMap<>();
        String entry = Json.str(spec.config, "entry", "");
        String checkout = Json.str(spec.config, "checkout", "");
        Calendar now = Calendar.getInstance();
        if (entry.isEmpty()) {
            d.put("headline", "لسه ما سجلتش دخولك");
            d.put("big", "—");
            d.put("subline", "افتح البرنامج وسجّل بصمة يدوية");
            d.put("progress", 0.0);
            return d;
        }
        Calendar in = todayAt(entry);
        Calendar expected = (Calendar) in.clone();
        expected.add(Calendar.HOUR_OF_DAY, 8);
        long total = 8L * 3600 * 1000;
        double p = Math.max(0, Math.min(1,
                (double) (now.getTimeInMillis() - in.getTimeInMillis()) / total));
        d.put("progress", p);
        d.put("big", Math.round(p * 100) + "%");
        if (!checkout.isEmpty()) {
            d.put("headline", "يومك اكتمل ✓");
            d.put("subline", "دخلت " + TimeFmt.fromHhMm(entry)
                    + " ← خرجت " + TimeFmt.fromHhMm(checkout) + " (يدوي)");
        } else if (now.after(expected)) {
            d.put("headline", "اكتملت 8 ساعات ✓");
            d.put("subline", "دخلت " + TimeFmt.fromHhMm(entry)
                    + " — الانصراف المتوقع " + TimeFmt.hm(expected) + " (يدوي)");
        } else {
            d.put("headline", "في الشغل");
            d.put("subline", "دخلت " + TimeFmt.fromHhMm(entry)
                    + " — " + TimeFmt.countdown(expected.getTimeInMillis() - now.getTimeInMillis())
                    + " على الانصراف (يدوي)");
        }
        return d;
    }

    // ---- Generic https JSON with dotted paths (ChatGPT-created widgets) ----
    static Map<String, Object> httpJson(Spec spec) throws Exception {
        Object root = Json.parse(get(Json.str(spec.config, "url", "")));
        Map<String, Object> d = new LinkedHashMap<>(spec.data);
        putPath(d, "headline", root, Json.str(spec.config, "headlinePath", ""));
        putPath(d, "big", root, Json.str(spec.config, "bigPath", ""));
        putPath(d, "subline", root, Json.str(spec.config, "sublinePath", ""));
        putPath(d, "delta", root, Json.str(spec.config, "deltaPath", ""));
        Object pts = resolve(root, Json.str(spec.config, "pointsPath", ""));
        if (pts instanceof List) {
            List<Object> points = new ArrayList<>();
            for (Object v : (List<?>) pts) {
                if (v instanceof Number) points.add(((Number) v).doubleValue());
                else if (v instanceof Map) {
                    Object n = ((Map<?, ?>) v).get("value");
                    if (n instanceof Number) points.add(((Number) n).doubleValue());
                }
                if (points.size() >= 48) break;
            }
            if (points.size() >= 2) d.put("points", points);
        }
        Object prog = resolve(root, Json.str(spec.config, "progressPath", ""));
        if (prog instanceof Number) {
            double v = ((Number) prog).doubleValue();
            d.put("progress", Spec.clamp(v > 1 ? v / 100.0 : v, 0, 1));
        }
        // chart delta from points when not supplied
        if (!d.containsKey("delta") && d.get("points") instanceof List) {
            List<?> pts2 = (List<?>) d.get("points");
            double first = ((Number) pts2.get(0)).doubleValue();
            double last = ((Number) pts2.get(pts2.size() - 1)).doubleValue();
            if (first != 0) {
                double pct = (last - first) / Math.abs(first) * 100;
                d.put("delta", (pct >= 0 ? "▲ " : "▼ ")
                        + String.format(Locale.US, "%.1f%%", Math.abs(pct)));
            }
        }
        return d;
    }
    static Object resolve(Object root, String path) {
        if (path == null || path.isEmpty()) return null;
        Object cur = root;
        for (String part : path.split("\\.")) {
            if (cur instanceof Map) cur = ((Map<?, ?>) cur).get(part);
            else if (cur instanceof List) {
                try { cur = ((List<?>) cur).get(Integer.parseInt(part)); }
                catch (Exception e) { return null; }
            } else return null;
            if (cur == null) return null;
        }
        return cur;
    }
    private static void putPath(Map<String, Object> d, String key, Object root, String path) {
        if (path.isEmpty()) return;
        Object cur = root;
        for (String part : path.split("\\.")) {
            if (cur instanceof Map) cur = ((Map<?, ?>) cur).get(part);
            else if (cur instanceof List) {
                try { cur = ((List<?>) cur).get(Integer.parseInt(part)); }
                catch (Exception e) { cur = null; }
            } else cur = null;
            if (cur == null) return;
        }
        d.put(key, Spec.limit(String.valueOf(cur instanceof Double
                ? trimNum((Double) cur) : cur), 120));
    }
    private static String trimNum(double v) {
        return v == Math.rint(v) ? Long.toString((long) v) : Double.toString(v);
    }

    // ---- Countdown to config.target (yyyy-MM-dd[THH:mm]) ----
    static Map<String, Object> countdown(Spec spec) {
        Map<String, Object> d = new LinkedHashMap<>(spec.data);
        String target = Json.str(spec.config, "target", "");
        Calendar t = parseTarget(target);
        if (t == null) {
            d.put("headline", Json.str(d, "headline", "عدّاد"));
            d.put("big", "—");
            d.put("subline", "حدّد التاريخ في config.target");
            return d;
        }
        long diff = t.getTimeInMillis() - System.currentTimeMillis();
        if (!d.containsKey("headline")) d.put("headline", spec.title);
        if (diff <= 0) {
            d.put("big", "🎉");
            d.put("subline", "وصلنا! " + TimeFmt.dayAr(t) + " " + target.substring(0, 10));
            d.put("progress", 1.0);
        } else {
            long days = diff / 86400000L;
            long hours = (diff % 86400000L) / 3600000L;
            long mins = (diff % 3600000L) / 60000L;
            d.put("big", days > 0 ? days + " يوم" : hours + ":" + String.format(Locale.US, "%02d", mins));
            d.put("subline", TimeFmt.countdown(diff) + " — " + TimeFmt.dayAr(t)
                    + " " + target.substring(0, 10));
        }
        return d;
    }
    static Calendar parseTarget(String target) {
        try {
            String norm = target.replace(' ', 'T');
            SimpleDateFormat f = new SimpleDateFormat(
                    norm.length() > 10 ? "yyyy-MM-dd'T'HH:mm" : "yyyy-MM-dd", Locale.US);
            f.setLenient(false);
            Calendar c = Calendar.getInstance();
            c.setTime(f.parse(norm.length() > 16 ? norm.substring(0, 16) : norm));
            return c;
        } catch (Exception e) { return null; }
    }

    // ---- Weather via Open-Meteo (no key) ----
    static Map<String, Object> weather(Spec spec) throws Exception {
        try { return weatherOpenMeteo(spec); }
        catch (Exception e) { return weatherMetNo(spec); } // daily-limit fallback
    }
    static Map<String, Object> weatherMetNo(Spec spec) throws Exception {
        double lat = Json.num(spec.config, "lat", 30.16);
        double lon = Json.num(spec.config, "lon", 31.43);
        String place = Json.str(spec.config, "place", "مدينة السلام");
        Map<String, Object> root = Json.obj(Json.parse(get(
                "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat="
                + lat + "&lon=" + lon)));
        List<Object> series = Json.arr(Json.obj(root.get("properties")).get("timeseries"));
        if (series.isEmpty()) throw new Exception("met.no empty");
        Map<String, Object> now = Json.obj(series.get(0));
        Map<String, Object> data = Json.obj(now.get("data"));
        Map<String, Object> det = Json.obj(Json.obj(data.get("instant")).get("details"));
        String symbol = Json.str(Json.obj(Json.obj(data.get("next_1_hours"))
                .get("summary")), "symbol_code", "");
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("headline", place + " — " + symbolAr(symbol));
        d.put("big", Math.round(Json.num(det, "air_temperature", 0)) + "°");
        d.put("subline", "من met.no");
        List<Object> rows = new ArrayList<>();
        rows.add(row("الرطوبة", Math.round(Json.num(det, "relative_humidity", 0)) + "%"));
        rows.add(row("الرياح", Math.round(Json.num(det, "wind_speed", 0) * 3.6) + " كم/س"));
        d.put("rows", rows);
        return d;
    }
    static String symbolAr(String symbol) {
        if (symbol.startsWith("clearsky")) return "مشمس ☀️";
        if (symbol.startsWith("fair")) return "صافي غالبًا 🌤️";
        if (symbol.startsWith("partlycloudy")) return "غائم جزئيًا 🌤️";
        if (symbol.startsWith("cloudy")) return "غائم ☁️";
        if (symbol.startsWith("fog")) return "ضباب 🌫️";
        if (symbol.contains("thunder")) return "عاصفة رعدية ⛈️";
        if (symbol.contains("rain")) return "مطر 🌧️";
        if (symbol.contains("snow")) return "تلج ❄️";
        if (symbol.contains("sleet")) return "مطر متجمد 🌨️";
        return "الجو";
    }
    static Map<String, Object> weatherOpenMeteo(Spec spec) throws Exception {
        double lat = Json.num(spec.config, "lat", 30.16);
        double lon = Json.num(spec.config, "lon", 31.43);
        String place = Json.str(spec.config, "place", "مدينة السلام");
        Map<String, Object> root = Json.obj(Json.parse(get(
                "https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m"
                + "&daily=temperature_2m_max,temperature_2m_min&timezone=Africa%2FCairo&forecast_days=1")));
        if (Boolean.TRUE.equals(root.get("error"))) throw new Exception("open-meteo limit");
        Map<String, Object> cur = Json.obj(root.get("current"));
        if (cur.isEmpty()) throw new Exception("open-meteo empty");
        Map<String, Object> daily = Json.obj(root.get("daily"));
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("headline", place + " — " + weatherAr((int) Json.num(cur, "weather_code", -1)));
        d.put("big", Math.round(Json.num(cur, "temperature_2m", 0)) + "°");
        d.put("subline", "المحسوسة " + Math.round(Json.num(cur, "apparent_temperature", 0)) + "°");
        List<Object> rows = new ArrayList<>();
        List<Object> max = Json.arr(daily.get("temperature_2m_max"));
        List<Object> min = Json.arr(daily.get("temperature_2m_min"));
        if (!max.isEmpty() && !min.isEmpty())
            rows.add(row("النهاردة", Math.round(((Number) min.get(0)).doubleValue())
                    + "° / " + Math.round(((Number) max.get(0)).doubleValue()) + "°"));
        rows.add(row("الرطوبة", Math.round(Json.num(cur, "relative_humidity_2m", 0)) + "%"));
        rows.add(row("الرياح", Math.round(Json.num(cur, "wind_speed_10m", 0)) + " كم/س"));
        d.put("rows", rows);
        return d;
    }
    static String weatherAr(int code) {
        if (code == 0) return "مشمس ☀️";
        if (code <= 2) return "غائم جزئيًا 🌤️";
        if (code == 3) return "غائم ☁️";
        if (code == 45 || code == 48) return "ضباب 🌫️";
        if (code >= 51 && code <= 57) return "رذاذ 🌦️";
        if (code >= 61 && code <= 67) return "مطر 🌧️";
        if (code >= 71 && code <= 77) return "تلج ❄️";
        if (code >= 80 && code <= 82) return "زخات مطر 🌦️";
        if (code >= 95) return "عاصفة رعدية ⛈️";
        return "الجو";
    }

    // ---- Battery (sticky intent, local only) ----
    static Map<String, Object> battery(Context ctx) {
        android.content.Intent i = ctx.registerReceiver(null,
                new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
        Map<String, Object> d = new LinkedHashMap<>();
        if (i == null) { d.put("headline", "البطارية"); d.put("big", "—"); return d; }
        int level = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
        int scale = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
        int status = i.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1);
        int pct = scale > 0 ? Math.round(level * 100f / scale) : 0;
        boolean charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING
                || status == android.os.BatteryManager.BATTERY_STATUS_FULL;
        d.put("headline", charging ? "بيتشحن ⚡" : pct <= 20 ? "بطارية ضعيفة 🪫" : "البطارية");
        d.put("big", pct + "%");
        d.put("subline", pct >= 100 ? "مشحونة بالكامل ✓"
                : charging ? "على الشاحن" : pct <= 20 ? "وصّل الشاحن" : "شغالة على البطارية");
        d.put("progress", pct / 100.0);
        return d;
    }

    // ---- helpers ----
    static Map<String, Object> row(String label, String value) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("label", label); r.put("value", value); return r;
    }
    static Calendar todayAt(String hhmm) {
        try {
            String[] p = hhmm.split(":");
            Calendar c = Calendar.getInstance();
            c.set(Calendar.HOUR_OF_DAY, Integer.parseInt(p[0]));
            c.set(Calendar.MINUTE, Integer.parseInt(p[1]));
            c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
            return c;
        } catch (Exception e) { return null; }
    }
    static Calendar parseUtc(String ts) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            Calendar c = Calendar.getInstance();
            c.setTime(f.parse(ts));
            return c;
        } catch (Exception e) { return null; }
    }
    public static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(10000);
        c.setRequestProperty("User-Agent", "IzmiliWidget/1.0");
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder b = new StringBuilder(); String line;
            while ((line = r.readLine()) != null) b.append(line);
            return b.toString();
        } finally { c.disconnect(); }
    }
    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("izmiliwidget", Context.MODE_PRIVATE);
    }
    private static void saveLastGood(Context ctx, String id, Map<String, Object> data) {
        prefs(ctx).edit()
                .putString("good_" + id, Json.write(data))
                .putString("good_at_" + id, TimeFmt.hm(Calendar.getInstance()))
                .apply();
    }
    private static Map<String, Object> loadLastGood(Context ctx, String id) {
        String s = prefs(ctx).getString("good_" + id, null);
        if (s == null) return null;
        try { return Json.obj(Json.parse(s)); } catch (Exception e) { return null; }
    }
}
