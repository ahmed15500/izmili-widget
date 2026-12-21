import com.ahmed.izmiliwidget.Json;
import com.ahmed.izmiliwidget.Spec;
import com.ahmed.izmiliwidget.NamesAr;
import com.ahmed.izmiliwidget.TimeFmt;
import com.ahmed.izmiliwidget.UpdateLogic;

import java.util.List;
import java.util.Map;

/** Host tests: spec parsing/validation + rendering decisions + time format. */
public class TestMain {
    static int passed = 0, failed = 0;
    static void ok(boolean cond, String name) {
        if (cond) { passed++; } else { failed++; System.out.println("FAIL: " + name); }
    }
    static void throws_(Runnable r, String name) {
        try { r.run(); ok(false, name + " (no throw)"); }
        catch (Exception e) { ok(true, name); }
    }

    public static void main(String[] args) {
        // JSON round-trip with Arabic
        Object parsed = Json.parse("{\"a\":\"الأهلي\",\"n\":3.5,\"arr\":[1,\"x\"],\"b\":true}");
        ok("الأهلي".equals(Json.obj(parsed).get("a")), "json arabic");
        ok(Json.write(parsed).contains("الأهلي"), "json write arabic");
        throws_(() -> Json.parse("{bad"), "json invalid throws");

        // ready widgets valid
        List<Spec> ready = Spec.ready();
        ok(ready.size() == 5, "ready count");
        ok("ahly".equals(ready.get(0).source), "ready ahly source");
        ok("prayer".equals(ready.get(2).source), "ready prayer source");

        // validation: approved components only
        throws_(() -> Spec.parse("{\"title\":\"x\",\"template\":\"webview\"}"), "bad template rejected");
        throws_(() -> Spec.parse("{\"title\":\"x\",\"style\":\"neon\"}"), "bad style rejected");
        throws_(() -> Spec.parse("{\"title\":\"x\",\"source\":\"erp\"}"), "bad source rejected");
        throws_(() -> Spec.parse("{\"title\":\"x\",\"accent\":\"red\"}"), "bad color rejected");
        throws_(() -> Spec.parse("{\"title\":\"x\",\"data\":{\"buttons\":[{\"label\":\"امسح\",\"action\":\"delete\"}]}}"),
                "destructive button rejected");
        throws_(() -> Spec.parse("{\"title\":\"x\",\"data\":{\"buttons\":[{\"label\":\"افتح\",\"action\":\"open-url\",\"url\":\"http://x.com\"}]}}"),
                "http open-url rejected");
        throws_(() -> Spec.parse("{\"title\":\"x\",\"source\":\"http-json\",\"config\":{\"url\":\"http://x.com\"}}"),
                "http source rejected");

        // clamping + sanitizing
        Spec s = Spec.parse("{\"title\":\"دولار\",\"template\":\"big-number\",\"source\":\"http-json\","
                + "\"refreshMinutes\":1,\"opacity\":5,"
                + "\"config\":{\"url\":\"https://open.er-api.com/v6/latest/USD\",\"bigPath\":\"rates.EGP\"},"
                + "\"data\":{\"big\":\"48\",\"progress\":7,\"rows\":[{\"label\":\"a\",\"value\":\"b\"}]}}");
        ok(s.refreshMinutes == 5, "refresh clamped min 5");
        ok(s.opacity == 1.0, "opacity clamped");
        ok(((Number) s.data.get("progress")).doubleValue() == 1.0, "progress clamped");
        ok(s.id.startsWith("w-"), "id generated");

        // spec round-trip
        Spec back = Spec.parse(s.toJson());
        ok(back.title.equals(s.title) && back.source.equals("http-json"), "spec round-trip");
        ok("rates.EGP".equals(back.config.get("bigPath")), "config round-trip");

        // myday manual config kept, junk dropped
        Spec day = Spec.parse("{\"id\":\"myday\",\"title\":\"يومي\",\"template\":\"progress-ring\","
                + "\"source\":\"myday\",\"config\":{\"entry\":\"08:56\",\"checkout\":\"bad\",\"secret\":\"x\"}}");
        ok("08:56".equals(day.config.get("entry")), "myday entry kept");
        ok(!day.config.containsKey("checkout"), "myday bad checkout dropped");
        ok(!day.config.containsKey("secret"), "unknown config dropped");

        // 12-hour times
        ok(TimeFmt.hm(17, 56).contains("5:56 م"), "17:56 -> 5:56 م");
        ok(TimeFmt.hm(8, 56).contains("8:56 ص"), "08:56 ص");
        ok(TimeFmt.hm(0, 5).contains("12:05 ص"), "midnight");
        ok(TimeFmt.hm(12, 0).contains("12:00 م"), "noon");
        ok(TimeFmt.hm(20, 0).startsWith("\u2066"), "time bidi-isolated");
        ok(TimeFmt.countdown(90 * 60000).contains("ساعة"), "countdown hours");

        // Arabic team/league names (Ahmed screenshot regression)
        ok(NamesAr.team("Ceramica Cleopatra").equals("سيراميكا كليوباترا"), "ceramica ar");
        ok(NamesAr.team("Al Ahly").equals("الأهلي"), "ahly ar");
        ok(NamesAr.team("Raja Casablanca").equals("الرجاء المغربي"), "raja ar");
        ok(NamesAr.team("Zamalek SC").equals("الزمالك"), "zamalek suffix stripped");
        ok(NamesAr.league("Egyptian Premier League").equals("الدوري المصري الممتاز"), "league ar");
        ok(NamesAr.league("CAF Champions League").equals("دوري أبطال إفريقيا"), "caf ar");
        ok(NamesAr.scoreLine("Al Ahly", "3", "1", "Raja Casablanca").contains("الأهلي")
                && NamesAr.scoreLine("Al Ahly", "3", "1", "Raja Casablanca").contains("الرجاء المغربي"),
                "score line ar");
        ok(!NamesAr.team("Some Unknown FC").contains("FC"), "unknown team cleaned");

        // --- self-update (v1.3 fix) ---
        // Regression: the old code parsed the first integer of the tag
        // ("v1.2" -> 1) and compared it with versionCode 3, so an update
        // was never offered. version.json's versionCode decides now.
        String vjson = "{\"versionCode\":4,\"versionName\":\"1.3\","
                + "\"apkUrl\":\"https://github.com/ahmed15500/izmili-widget/releases/latest/download/IzmiliWidget.apk\","
                + "\"notes\":\"إصلاح التحديث التلقائي\"}";
        UpdateLogic.Remote remote = UpdateLogic.parseVersionJson(vjson);
        ok(remote != null && remote.versionCode == 4, "version.json code parsed");
        ok(remote != null && "1.3".equals(remote.versionName), "version.json name parsed");
        ok(remote != null && remote.apkUrl.endsWith("/IzmiliWidget.apk"), "version.json apkUrl used");
        ok(remote != null && "v1.3".equals(remote.label()), "remote label v1.3");
        ok(UpdateLogic.isUpdateAvailable(remote, 3, "1.2"),
                "code 4 > installed code 3 -> update (v1.2-tag regression)");
        ok(!UpdateLogic.isUpdateAvailable(remote, 4, "1.3"), "same code -> no update");
        ok(!UpdateLogic.isUpdateAvailable(remote, 5, "1.4"), "newer installed -> no update");
        ok(UpdateLogic.parseVersionJson("{bad") == null, "bad version.json rejected");
        ok(UpdateLogic.parseVersionJson("{\"versionName\":\"9.9\"}") == null,
                "version.json without versionCode rejected");
        ok(UpdateLogic.parseVersionJson("{\"versionCode\":9,\"apkUrl\":\"https://evil.example/x.apk\"}") == null,
                "version.json with foreign apkUrl rejected");
        ok(UpdateLogic.parseVersionJson("{\"versionCode\":9,\"apkUrl\":\"http://github.com/ahmed15500/izmili-widget/x.apk\"}") == null,
                "version.json with http apkUrl rejected");

        // Releases-API fallback: dotted versionNames, never tag-vs-code.
        UpdateLogic.Remote fb = UpdateLogic.fromReleaseTag("v1.3",
                "https://github.com/ahmed15500/izmili-widget/releases/download/v1.3/IzmiliWidget.apk");
        ok(fb != null && fb.versionCode == -1 && "1.3".equals(fb.versionName),
                "fallback tag -> dotted name, code unknown");
        ok(UpdateLogic.isUpdateAvailable(fb, 3, "1.2"), "fallback 1.3 > 1.2 -> update");
        ok(!UpdateLogic.isUpdateAvailable(fb, 4, "1.3"), "fallback 1.3 == 1.3 -> no update");
        ok(UpdateLogic.fromReleaseTag("release-x",
                "https://github.com/ahmed15500/izmili-widget/x.apk") == null,
                "fallback junk tag rejected");
        ok(UpdateLogic.compareVersionNames("1.10", "1.9") > 0, "1.10 > 1.9");
        ok(UpdateLogic.compareVersionNames("1.2", "1.2.0") == 0, "1.2 == 1.2.0");
        ok(UpdateLogic.compareVersionNames("2", "1.9") > 0, "2 > 1.9");
        ok(UpdateLogic.compareVersionNames("1.2", "1.10") < 0, "1.2 < 1.10");

        // Automatic-check throttle: onCreate+onResume = one check,
        // background return after a minute re-checks, never overlapping.
        long t0 = 1_000_000L;
        ok(UpdateLogic.shouldAutoCheck(t0, 0, false), "first auto check allowed");
        ok(!UpdateLogic.shouldAutoCheck(t0, t0, false), "immediate resume throttled");
        ok(!UpdateLogic.shouldAutoCheck(t0 + 59_999, t0, false), "59.999s still throttled");
        ok(UpdateLogic.shouldAutoCheck(t0 + 60_000, t0, false), "60s -> check again");
        ok(!UpdateLogic.shouldAutoCheck(t0 + 3_600_000, t0, true),
                "in-flight check blocks auto check");
        ok(!UpdateLogic.shouldAutoCheck(t0, 0, true), "in-flight blocks first auto check");

        // Dialog once per version per session.
        ok(UpdateLogic.shouldPrompt(remote, null), "first prompt allowed");
        ok(!UpdateLogic.shouldPrompt(remote, remote.promptKey()),
                "same version not prompted twice");
        UpdateLogic.Remote newer = UpdateLogic.parseVersionJson(
                vjson.replace("\"versionCode\":4", "\"versionCode\":5")
                     .replace("\"1.3\"", "\"1.4\""));
        ok(UpdateLogic.shouldPrompt(newer, remote.promptKey()),
                "newer version prompts again");

        // v1.4: countdown/chart/weather/battery
        Spec cd = Spec.parse("{\"title\":\"رمضان\",\"template\":\"countdown\",\"source\":\"countdown\","
                + "\"config\":{\"target\":\"2027-02-18\"}}");
        ok("2027-02-18".equals(cd.config.get("target")), "countdown target kept");
        Spec badCd = Spec.parse("{\"title\":\"x\",\"template\":\"countdown\",\"source\":\"countdown\","
                + "\"config\":{\"target\":\"tomorrow\"}}");
        ok(!badCd.config.containsKey("target"), "bad countdown target dropped");
        Spec chart = Spec.parse("{\"title\":\"دولار\",\"template\":\"chart\",\"source\":\"http-json\","
                + "\"config\":{\"url\":\"https://x.example/a\",\"pointsPath\":\"series\"},"
                + "\"data\":{\"big\":51.2,\"points\":[48,49.5,\"junk\",51.2]}}");
        ok("51.2".equals(chart.data.get("big")), "numeric big coerced");
        ok(((List<?>) chart.data.get("points")).size() == 3, "points sanitized");
        ok("series".equals(chart.config.get("pointsPath")), "pointsPath kept");
        Spec wx = Spec.parse("{\"title\":\"جو\",\"template\":\"big-number\",\"source\":\"weather\","
                + "\"config\":{\"lat\":999,\"lon\":31.43,\"place\":\"العبور\"}}");
        ok(((Number) wx.config.get("lat")).doubleValue() == 90.0, "weather lat clamped");
        ok("العبور".equals(wx.config.get("place")), "weather place kept");
        throws_(() -> Spec.parse("{\"title\":\"x\",\"source\":\"gps\"}"), "bad source gps rejected");

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
