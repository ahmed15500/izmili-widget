package com.ahmed.izmiliwidget;

import java.util.Map;

/**
 * Pure update-decision logic (no Android imports; host-testable).
 *
 * Source of truth is version.json on the repo's main branch: its integer
 * versionCode is compared against the installed versionCode. The release
 * tag must NEVER be compared against versionCode here — tags are dotted
 * versionNames ("v1.2"), and the old code parsed the first integer out of
 * the tag (1) and compared it with versionCode (3), so latest <= current
 * was always true and no update was ever offered, automatically or
 * manually. The GitHub Releases API is only a fallback for when
 * version.json cannot be fetched, and then the dotted versionNames are
 * compared properly ("1.3" > "1.2").
 */
public final class UpdateLogic {
    private UpdateLogic() {}

    /** Minimum gap between automatic (on-open / on-resume) checks. */
    public static final long AUTO_CHECK_MIN_INTERVAL_MS = 60_000L;

    /** Only APKs published from this repo may be downloaded/installed. */
    static final String ALLOWED_APK_PREFIX =
            "https://github.com/ahmed15500/izmili-widget/";

    /** What the server says the latest release is. */
    public static final class Remote {
        /** versionCode from version.json; -1 when unknown (API fallback). */
        public final int versionCode;
        /** Dotted versionName, e.g. "1.3" (may be "" if unknown). */
        public final String versionName;
        public final String apkUrl;
        public final String notes;

        Remote(int versionCode, String versionName, String apkUrl, String notes) {
            this.versionCode = versionCode;
            this.versionName = versionName == null ? "" : versionName;
            this.apkUrl = apkUrl;
            this.notes = notes == null ? "" : notes;
        }

        /** Display label, e.g. "v1.3". */
        public String label() {
            if (!versionName.isEmpty()) return "v" + versionName;
            return versionCode > 0 ? "v" + versionCode : "جديد";
        }

        /** Identity for "prompt once per version per session". */
        public String promptKey() {
            return versionCode > 0 ? "code:" + versionCode : "name:" + versionName;
        }
    }

    /**
     * Parse version.json:
     * {"versionCode":4,"versionName":"1.3","apkUrl":"https://…","notes":"…"}
     * Returns null on anything malformed or untrusted.
     */
    public static Remote parseVersionJson(String text) {
        try {
            Map<String, Object> m = Json.obj(Json.parse(text));
            Object code = m.get("versionCode");
            if (!(code instanceof Number)) return null;
            int versionCode = ((Number) code).intValue();
            if (versionCode <= 0) return null;
            String apkUrl = Json.str(m, "apkUrl", "");
            if (!isAllowedApkUrl(apkUrl)) return null;
            return new Remote(versionCode, Json.str(m, "versionName", ""),
                    apkUrl, Json.str(m, "notes", ""));
        } catch (Exception e) {
            return null;
        }
    }

    static boolean isAllowedApkUrl(String url) {
        return url != null && url.startsWith(ALLOWED_APK_PREFIX)
                && url.toLowerCase().endsWith(".apk");
    }

    /**
     * Build a Remote from the Releases-API fallback: dotted tag as the
     * versionName ("v1.3" -> "1.3"), versionCode unknown (-1).
     * Returns null when the tag carries no dotted version or the APK URL
     * is not from this repo.
     */
    public static Remote fromReleaseTag(String tag, String apkUrl) {
        String name = tagVersionName(tag);
        if (name.isEmpty() || !isAllowedApkUrl(apkUrl)) return null;
        return new Remote(-1, name, apkUrl, "");
    }

    /** "v1.2" / "V1.2.1" / "1.2" -> "1.2" / "1.2.1"; no leading digits -> "". */
    static String tagVersionName(String tag) {
        if (tag == null) return "";
        String t = tag.trim();
        if (t.startsWith("v") || t.startsWith("V")) t = t.substring(1);
        int end = 0;
        while (end < t.length()
                && (Character.isDigit(t.charAt(end)) || t.charAt(end) == '.')) end++;
        String name = t.substring(0, end);
        while (name.startsWith(".")) name = name.substring(1);
        while (name.endsWith(".")) name = name.substring(0, name.length() - 1);
        return name.isEmpty() || !Character.isDigit(name.charAt(0)) ? "" : name;
    }

    /**
     * The old, broken comparison, kept only so the regression test can pin
     * down why it must not be used: parseTagVersion("v1.2") == 1, which is
     * <= versionCode 3 even though 1.2 is the newer release. Do not call
     * this for update decisions.
     */
    static int parseTagVersionBroken(String tag) {
        if (tag == null) return -1;
        String t = tag.trim();
        if (t.startsWith("v") || t.startsWith("V")) t = t.substring(1);
        int end = 0;
        while (end < t.length() && Character.isDigit(t.charAt(end))) end++;
        if (end == 0) return -1;
        try { return Integer.parseInt(t.substring(0, end)); }
        catch (NumberFormatException e) { return -1; }
    }

    /**
     * Is {@code remote} newer than the installed build? versionCode decides
     * when known (version.json); the dotted versionName comparison is only
     * for the Releases-API fallback where no versionCode is available.
     */
    public static boolean isUpdateAvailable(Remote remote, int currentCode,
                                            String currentName) {
        if (remote == null) return false;
        if (remote.versionCode > 0) return remote.versionCode > currentCode;
        return compareVersionNames(remote.versionName, currentName) > 0;
    }

    /** Dotted numeric compare: "1.10" > "1.9", "1.2" == "1.2.0", "2" > "1.9". */
    public static int compareVersionNames(String a, String b) {
        String[] pa = (a == null ? "" : a).split("\\.");
        String[] pb = (b == null ? "" : b).split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = i < pa.length ? leadingInt(pa[i]) : 0;
            int vb = i < pb.length ? leadingInt(pb[i]) : 0;
            if (va != vb) return va < vb ? -1 : 1;
        }
        return 0;
    }

    private static int leadingInt(String part) {
        int end = 0;
        while (end < part.length() && Character.isDigit(part.charAt(end))) end++;
        if (end == 0) return 0;
        try { return Integer.parseInt(part.substring(0, end)); }
        catch (NumberFormatException e) { return 0; }
    }

    /**
     * May an automatic check run now? No while one is already in flight,
     * and at most once per {@link #AUTO_CHECK_MIN_INTERVAL_MS} — so
     * onCreate followed immediately by onResume checks once, while
     * returning from the background a minute later checks again.
     * lastCheckAtMs <= 0 means "never checked this session".
     */
    public static boolean shouldAutoCheck(long nowMs, long lastCheckAtMs,
                                          boolean inFlight) {
        if (inFlight) return false;
        if (lastCheckAtMs <= 0) return true;
        return nowMs - lastCheckAtMs >= AUTO_CHECK_MIN_INTERVAL_MS;
    }

    /** Automatic dialog at most once per remote version per session. */
    public static boolean shouldPrompt(Remote remote, String lastPromptedKey) {
        return remote != null && !remote.promptKey().equals(lastPromptedKey);
    }
}
