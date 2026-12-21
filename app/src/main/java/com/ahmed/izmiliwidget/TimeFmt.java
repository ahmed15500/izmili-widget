package com.ahmed.izmiliwidget;

import java.util.Calendar;

/** 12-hour Arabic times everywhere (Ahmed: nobody in Egypt reads 24h). */
public final class TimeFmt {
    public static String hm(int hour24, int minute) {
        int h = hour24 % 12; if (h == 0) h = 12;
        // Bidi-isolated so «8:00 م» stays glued in RTL text instead of the
        // ص/م drifting to the far side of the digits (Ahmed's screenshot).
        return "\u2066" + String.format("%d:%02d %s", h, minute, hour24 < 12 ? "ص" : "م") + "\u2069";
    }
    public static String hm(Calendar c) {
        return hm(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }
    /** "HH:mm" (24h storage) -> "h:mm ص/م" display. */
    public static String fromHhMm(String hhmm) {
        try {
            String[] p = hhmm.split(":");
            return hm(Integer.parseInt(p[0]), Integer.parseInt(p[1]));
        } catch (Exception e) { return hhmm == null ? "" : hhmm; }
    }
    public static String countdown(long millis) {
        if (millis <= 0) return "دلوقتي";
        long min = millis / 60000;
        long d = min / 1440, h = (min % 1440) / 60, m = min % 60;
        if (d > 0) return "فاضل " + d + " يوم و" + h + " ساعة";
        if (h > 0) return "فاضل " + h + " ساعة و" + m + " دقيقة";
        return "فاضل " + m + " دقيقة";
    }
    public static final String[] DAYS_AR =
            {"الأحد", "الاتنين", "التلات", "الأربع", "الخميس", "الجمعة", "السبت"};
    public static String dayAr(Calendar c) { return DAYS_AR[c.get(Calendar.DAY_OF_WEEK) - 1]; }
}
