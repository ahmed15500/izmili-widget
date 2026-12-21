package com.ahmed.izmiliwidget;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Declarative widget spec. ChatGPT (or the user) only ever supplies a spec;
 * the app validates it against approved components/actions and renders it.
 * AI picks content from approved components — it never invents whole UI.
 */
public final class Spec {
    public static final List<String> TEMPLATES =
            Arrays.asList("big-number", "list", "progress-ring", "chips", "buttons", "countdown", "chart");
    public static final List<String> STYLES =
            Arrays.asList("glass", "dark", "soft", "colorful", "simple"); // زجاجي/داكن/ناعم/ملون/بسيط
    public static final List<String> SOURCES =
            Arrays.asList("static", "ahly", "prayer", "myday", "http-json", "weather", "battery", "countdown");
    /** Buttons may only trigger approved actions. */
    public static final List<String> ACTIONS =
            Arrays.asList("open-app", "refresh", "open-url");

    public String id, title, template, style, source, accent, primary, sourceLabel;
    public int refreshMinutes;
    public double opacity; // 0.35..1
    public Map<String, Object> data = new LinkedHashMap<>();   // static/display fields
    public Map<String, Object> config = new LinkedHashMap<>(); // source config (url, path...)

    public static Spec parse(String json) {
        Object root = Json.parse(json);
        if (!(root instanceof Map)) throw new IllegalArgumentException("الوصف لازم يكون JSON object");
        return fromMap(Json.obj(root));
    }

    public static Spec fromMap(Map<String, Object> m) {
        Spec s = new Spec();
        s.id = Json.str(m, "id", "");
        if (s.id.isEmpty() || !s.id.matches("[A-Za-z0-9_-]{1,64}"))
            s.id = "w-" + UUID.randomUUID().toString().substring(0, 8);
        s.title = limit(Json.str(m, "title", "ويدجت"), 60);
        s.template = oneOf(Json.str(m, "template", "big-number"), TEMPLATES, "template");
        s.style = oneOf(Json.str(m, "style", "glass"), STYLES, "style");
        s.source = oneOf(Json.str(m, "source", "static"), SOURCES, "source");
        s.accent = color(Json.str(m, "accent", "#7C4DFF"));
        s.primary = color(Json.str(m, "primary", "#5B3BB1"));
        s.sourceLabel = limit(Json.str(m, "sourceLabel", ""), 30);
        s.refreshMinutes = (int) clamp(Json.num(m, "refreshMinutes", 60), 5, 1440);
        s.opacity = clamp(Json.num(m, "opacity", 0.92), 0.35, 1.0);
        s.data = sanitizeData(Json.obj(m.get("data")));
        s.config = sanitizeConfig(s.source, Json.obj(m.get("config")));
        return s;
    }

    private static String oneOf(String v, List<String> allowed, String field) {
        if (!allowed.contains(v))
            throw new IllegalArgumentException(field + " غير مدعوم: " + v + " (المسموح: " + allowed + ")");
        return v;
    }
    static String color(String c) {
        if (c == null || !c.matches("#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?"))
            throw new IllegalArgumentException("لون غير صالح: " + c);
        return c.toUpperCase();
    }
    static String limit(String v, int n) { return v.length() > n ? v.substring(0, n) : v; }
    static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    /** Display data: strings/numbers + rows/chips/buttons from approved shapes only. */
    static Map<String, Object> sanitizeData(Map<String, Object> d) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String k : new String[]{"headline", "subline", "big", "unit", "footer", "delta"})
            if (d.get(k) instanceof String) out.put(k, limit((String) d.get(k), 120));
        for (String k : new String[]{"headline", "big"})
            if (d.get(k) instanceof Number && !out.containsKey(k))
                out.put(k, limit(String.valueOf(((Number) d.get(k)).doubleValue()
                        == Math.rint(((Number) d.get(k)).doubleValue())
                        ? Long.toString(((Number) d.get(k)).longValue())
                        : d.get(k)), 120));
        List<Object> points = new ArrayList<>();
        for (Object v : Json.arr(d.get("points"))) {
            if (v instanceof Number && Double.isFinite(((Number) v).doubleValue()))
                points.add(((Number) v).doubleValue());
            if (points.size() >= 48) break;
        }
        if (points.size() >= 2) out.put("points", points);
        if (d.get("progress") instanceof Number)
            out.put("progress", clamp(((Number) d.get("progress")).doubleValue(), 0, 1));
        List<Object> rows = new ArrayList<>();
        for (Object r : Json.arr(d.get("rows"))) {
            Map<String, Object> rm = Json.obj(r);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("label", limit(Json.str(rm, "label", ""), 60));
            row.put("value", limit(Json.str(rm, "value", ""), 60));
            if (!row.get("label").equals("") || !row.get("value").equals("")) rows.add(row);
            if (rows.size() >= 6) break;
        }
        if (!rows.isEmpty()) out.put("rows", rows);
        List<Object> chips = new ArrayList<>();
        for (Object c : Json.arr(d.get("chips"))) {
            if (c instanceof String) chips.add(limit((String) c, 40));
            if (chips.size() >= 8) break;
        }
        if (!chips.isEmpty()) out.put("chips", chips);
        List<Object> buttons = new ArrayList<>();
        for (Object b : Json.arr(d.get("buttons"))) {
            Map<String, Object> bm = Json.obj(b);
            String action = Json.str(bm, "action", "open-app");
            if (!ACTIONS.contains(action))
                throw new IllegalArgumentException("أكشن زرار غير مسموح: " + action);
            Map<String, Object> btn = new LinkedHashMap<>();
            btn.put("label", limit(Json.str(bm, "label", "افتح"), 30));
            btn.put("action", action);
            if ("open-url".equals(action)) {
                String url = Json.str(bm, "url", "");
                if (!url.startsWith("https://")) throw new IllegalArgumentException("open-url لازم https");
                btn.put("url", limit(url, 300));
            }
            buttons.add(btn);
            if (buttons.size() >= 4) break;
        }
        if (!buttons.isEmpty()) out.put("buttons", buttons);
        return out;
    }

    static Map<String, Object> sanitizeConfig(String source, Map<String, Object> c) {
        Map<String, Object> out = new LinkedHashMap<>();
        if ("http-json".equals(source)) {
            String url = Json.str(c, "url", "");
            if (!url.startsWith("https://"))
                throw new IllegalArgumentException("مصدر http-json لازم رابط https");
            out.put("url", limit(url, 500));
            // dotted paths into the JSON for headline/big/subline
            for (String k : new String[]{"headlinePath", "bigPath", "sublinePath", "pointsPath", "progressPath", "deltaPath"})
                if (c.get(k) instanceof String) out.put(k, limit((String) c.get(k), 120));
        }
        if ("countdown".equals(source) || c.get("target") instanceof String) {
            String t = Json.str(c, "target", "");
            if (t.matches("\\d{4}-\\d{2}-\\d{2}([T ]\\d{2}:\\d{2}(:\\d{2})?)?"))
                out.put("target", t);
        }
        if ("weather".equals(source)) {
            out.put("lat", clamp(Json.num(c, "lat", 30.16), -90, 90));
            out.put("lon", clamp(Json.num(c, "lon", 31.43), -180, 180));
            if (c.get("place") instanceof String) out.put("place", limit((String) c.get("place"), 40));
        }
        if ("myday".equals(source)) {
            // manual entry/checkout "HH:mm" (local only, never sent anywhere)
            for (String k : new String[]{"entry", "checkout"})
                if (c.get(k) instanceof String && ((String) c.get(k)).matches("\\d{1,2}:\\d{2}"))
                    out.put(k, c.get(k));
        }
        return out;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("title", title); m.put("template", template);
        m.put("style", style); m.put("source", source); m.put("accent", accent);
        m.put("primary", primary); m.put("sourceLabel", sourceLabel);
        m.put("refreshMinutes", (double) refreshMinutes); m.put("opacity", opacity);
        m.put("data", data); m.put("config", config);
        return m;
    }
    public String toJson() { return Json.write(toMap()); }

    /** The three ready widgets shipped with the app. */
    public static List<Spec> ready() {
        List<Spec> l = new ArrayList<>();
        l.add(parse("{\"id\":\"ahly\",\"title\":\"ماتشات الأهلي 🦅\",\"template\":\"list\","
                + "\"style\":\"colorful\",\"source\":\"ahly\",\"primary\":\"#B71C1C\",\"accent\":\"#E53935\","
                + "\"sourceLabel\":\"جاهز\",\"refreshMinutes\":180}"));
        l.add(parse("{\"id\":\"myday\",\"title\":\"يومي\",\"template\":\"progress-ring\","
                + "\"style\":\"glass\",\"source\":\"myday\",\"primary\":\"#5B3BB1\",\"accent\":\"#16A34A\","
                + "\"sourceLabel\":\"يدوي\",\"refreshMinutes\":15}"));
        l.add(parse("{\"id\":\"prayer\",\"title\":\"الصلاة الجاية\",\"template\":\"big-number\","
                + "\"style\":\"glass\",\"source\":\"prayer\",\"primary\":\"#14532D\",\"accent\":\"#16A34A\","
                + "\"sourceLabel\":\"جاهز\",\"refreshMinutes\":60}"));
        l.add(parse("{\"id\":\"weather\",\"title\":\"الجو 🌤️\",\"template\":\"big-number\","
                + "\"style\":\"glass\",\"source\":\"weather\",\"primary\":\"#0369A1\",\"accent\":\"#F59E0B\","
                + "\"sourceLabel\":\"جاهز\",\"refreshMinutes\":60,"
                + "\"config\":{\"lat\":30.16,\"lon\":31.43,\"place\":\"مدينة السلام\"}}"));
        l.add(parse("{\"id\":\"battery\",\"title\":\"البطارية 🔋\",\"template\":\"progress-ring\","
                + "\"style\":\"dark\",\"source\":\"battery\",\"primary\":\"#1B1826\",\"accent\":\"#22C55E\","
                + "\"sourceLabel\":\"جاهز\",\"refreshMinutes\":15}"));
        return l;
    }

    public static String styleNameAr(String style) {
        switch (style) {
            case "dark": return "داكن";
            case "soft": return "ناعم";
            case "colorful": return "ملون";
            case "simple": return "بسيط";
            default: return "زجاجي";
        }
    }
}
