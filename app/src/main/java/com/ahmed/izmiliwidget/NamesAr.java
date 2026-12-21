package com.ahmed.izmiliwidget;

import java.util.HashMap;
import java.util.Map;

/**
 * Arabic names for teams/competitions coming from English APIs (TheSportsDB).
 * Known Egyptian/African/Arab teams map exactly; anything else falls back to
 * a cleaned version of the original (suffixes like FC/SC stripped) so the
 * widget never shows raw "Ceramica Cleopatra × Al Ahly" again.
 */
public final class NamesAr {
    private NamesAr() {}

    private static final Map<String, String> TEAMS = new HashMap<>();
    private static final Map<String, String> LEAGUES = new HashMap<>();
    static {
        // Egypt
        t("Al Ahly", "الأهلي"); t("Al-Ahly", "الأهلي"); t("Ahly", "الأهلي");
        t("Zamalek", "الزمالك"); t("Al Zamalek", "الزمالك");
        t("Ceramica Cleopatra", "سيراميكا كليوباترا");
        t("Pyramids", "بيراميدز"); t("Pyramids FC", "بيراميدز");
        t("Al Masry", "المصري"); t("El Masry", "المصري");
        t("Ismaily", "الإسماعيلي"); t("Al Ismaily", "الإسماعيلي");
        t("Al Ittihad Alexandria", "الاتحاد السكندري");
        t("Al Mokawloon", "المقاولون العرب"); t("Arab Contractors", "المقاولون العرب");
        t("ENPPI", "إنبي"); t("Enppi", "إنبي");
        t("Smouha", "سموحة"); t("Tala'ea El Gaish", "طلائع الجيش");
        t("National Bank of Egypt", "البنك الأهلي"); t("NBE", "البنك الأهلي");
        t("Pharco", "فاركو"); t("ZED", "زد"); t("Zed FC", "زد");
        t("Modern Sport", "مودرن سبورت"); t("Future FC", "فيوتشر");
        t("Ghazl El Mahalla", "غزل المحلة"); t("El Gouna", "الجونة");
        t("Petrojet", "بتروجيت"); t("Haras El Hodoud", "حرس الحدود");
        t("Al Masry Al Said", "المصري");
        // North Africa / Arab
        t("Raja Casablanca", "الرجاء المغربي"); t("Raja Club Athletic", "الرجاء المغربي");
        t("Wydad Casablanca", "الوداد المغربي"); t("Wydad AC", "الوداد المغربي");
        t("Esperance de Tunis", "الترجي التونسي"); t("ES Tunis", "الترجي التونسي");
        t("Etoile du Sahel", "النجم الساحلي"); t("Club Africain", "النادي الإفريقي");
        t("CS Sfaxien", "الصفاقسي"); t("JS Kabylie", "شبيبة القبائل");
        t("CR Belouizdad", "شباب بلوزداد"); t("MC Alger", "مولودية الجزائر");
        t("USM Alger", "اتحاد العاصمة"); t("Al Hilal Omdurman", "الهلال السوداني");
        t("Al Merrikh", "المريخ السوداني"); t("Al Hilal", "الهلال");
        t("Al Nassr", "النصر"); t("Al Ittihad", "الاتحاد"); t("Al Ahli Saudi", "الأهلي السعودي");
        t("Al Ain", "العين"); t("Al Sadd", "السد"); t("Al Duhail", "الدحيل");
        // Africa frequent opponents
        t("Mamelodi Sundowns", "ماميلودي صنداونز"); t("Orlando Pirates", "أورلاندو بايرتس");
        t("Kaizer Chiefs", "كايزر تشيفز"); t("TP Mazembe", "مازيمبي");
        t("AS Vita Club", "فيتا كلوب"); t("Simba SC", "سيمبا"); t("Young Africans", "يانج أفريكانز");
        t("ASEC Mimosas", "أسيك ميموزا"); t("Horoya AC", "هورويا");
        t("Petro de Luanda", "بترو أتلتيكو"); t("Al Merrikh SC", "المريخ السوداني");
        // Leagues / competitions
        l("Egyptian Premier League", "الدوري المصري الممتاز");
        l("Egyptian Second Division", "دوري الدرجة الثانية المصري");
        l("Egypt Cup", "كأس مصر");
        l("CAF Champions League", "دوري أبطال إفريقيا");
        l("CAF Confederation Cup", "كأس الكونفدرالية الإفريقية");
        l("CAF Super Cup", "كأس السوبر الإفريقي");
        l("FIFA Club World Cup", "كأس العالم للأندية");
        l("Egyptian Super Cup", "كأس السوبر المصري");
        l("Egyptian League Cup", "كأس الرابطة المصرية");
        l("Arab Club Champions Cup", "كأس الملك سلمان للأندية");
    }
    private static void t(String en, String ar) { TEAMS.put(norm(en), ar); }
    private static void l(String en, String ar) { LEAGUES.put(norm(en), ar); }
    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase().replaceAll("\\s+", " ");
    }

    public static String team(String en) {
        if (en == null || en.trim().isEmpty()) return "";
        String hit = TEAMS.get(norm(en));
        if (hit != null) return hit;
        // strip common suffixes/prefixes, then retry
        String cleaned = en.trim()
                .replaceAll("(?i)\\s+(FC|SC|CF|AC|AFC)$", "")
                .replaceAll("(?i)^(FC|SC|Al|El)\\s+", "")
                .trim();
        hit = TEAMS.get(norm(cleaned));
        if (hit != null) return hit;
        hit = TEAMS.get(norm("Al " + cleaned));
        return hit != null ? hit : cleaned;
    }

    public static String league(String en) {
        if (en == null || en.trim().isEmpty()) return "";
        String hit = LEAGUES.get(norm(en));
        return hit != null ? hit : en.trim();
    }

    /** "الأهلي 3-1 الرجاء المغربي" with the score bidi-isolated. */
    public static String scoreLine(String home, String hs, String as, String away) {
        return team(home) + " \u2066" + hs + "-" + as + "\u2069 " + team(away);
    }
}
