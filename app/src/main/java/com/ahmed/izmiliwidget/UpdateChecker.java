package com.ahmed.izmiliwidget;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Self-update from GitHub (no libraries).
 *
 * Source of truth: version.json on the repo's main branch — its integer
 * versionCode is compared with the installed versionCode, and its apkUrl
 * is what gets downloaded. (The old code compared the first integer of
 * the release tag, e.g. 1 from "v1.2", against versionCode 3, so an
 * update was never offered.) The Releases API is only a fallback when
 * version.json cannot be fetched; then dotted versionNames are compared.
 * Decision logic lives in {@link UpdateLogic} (host-tested).
 *
 * Automatic checks run on open AND on resume (returning from the
 * background), at most once a minute, never overlapping, silent when
 * there is no update or no network, and the dialog shows at most once
 * per version per session. The «البحث عن آخر تحديث» button checks
 * immediately on tap and always shows the result inside the app.
 * Downloading happens entirely in-app via DownloadManager with live
 * progress, then the installer opens through UpdateProvider — no
 * external browser ever.
 */
public class UpdateChecker {
    private static final String VERSION_JSON_URL =
        "https://raw.githubusercontent.com/ahmed15500/izmili-widget/main/version.json";
    private static final String LATEST_RELEASE_API =
        "https://api.github.com/repos/ahmed15500/izmili-widget/releases/latest";

    public interface StatusListener { void onStatus(String text); }
    private static StatusListener statusListener;
    private static volatile boolean checking = false;
    private static volatile boolean downloading = false;
    private static volatile long lastCheckAtMs = 0;
    private static volatile String lastPromptedKey = null;

    private static void status(Activity activity, String text) {
        StatusListener l = statusListener;
        if (l != null) activity.runOnUiThread(() -> l.onStatus(text));
    }

    /** Manual immediate check from the button; result always shown in-app. */
    public static void checkManually(Activity activity, StatusListener listener) {
        statusListener = listener;
        if (downloading) { status(activity, "⏳ التحديث بيتنزّل دلوقتي… استنى لما يخلص."); return; }
        if (checking) { status(activity, "⏳ جارٍ البحث عن آخر تحديث…"); return; }
        status(activity, "⏳ جارٍ البحث عن آخر تحديث على GitHub…");
        runCheck(activity, true);
    }

    /**
     * Automatic silent check — call from onCreate and onResume. Throttled
     * to once a minute with an in-flight guard (see UpdateLogic), so the
     * onCreate→onResume pair checks once and coming back from the
     * background later re-checks.
     */
    public static void checkOnOpen(Activity activity) {
        if (downloading) return;
        if (!UpdateLogic.shouldAutoCheck(System.currentTimeMillis(),
                lastCheckAtMs, checking)) return;
        runCheck(activity, false);
    }

    private static void runCheck(Activity activity, boolean manual) {
        checking = true;
        lastCheckAtMs = System.currentTimeMillis();
        new Thread(() -> {
            try {
                UpdateLogic.Remote remote = fetchRemote();
                int currentCode = currentVersionCode(activity);
                String currentName = currentVersionName(activity);
                if (remote == null) {
                    if (manual) status(activity,
                        "⚠ ما قدرتش أوصل لGitHub — اتأكد من النت وجرّب تاني.");
                    return;
                }
                if (!UpdateLogic.isUpdateAvailable(remote, currentCode, currentName)) {
                    if (manual) status(activity,
                        "✅ أنت على آخر نسخة (v" + currentName + ").");
                    return;
                }
                if (manual) status(activity, "🆕 يوجد تحديث " + remote.label()
                        + " (نسختك v" + currentName
                        + ") — اضغط «تنزيل» وهيتنزّل من جوه البرنامج.");
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    // Automatic dialog: once per version per session.
                    // Manual tap always shows it — the user just asked.
                    if (!manual && !UpdateLogic.shouldPrompt(remote, lastPromptedKey)) return;
                    lastPromptedKey = remote.promptKey();
                    String msg = "نزل إصدار أحدث من IzmiliWidget (" + remote.label()
                            + ")، وانت على v" + currentName + ".";
                    if (!remote.notes.isEmpty()) msg += "\n" + remote.notes;
                    msg += "\nهيتنزّل من جوه البرنامج ويفتح المثبّت، من غير متصفح.";
                    new AlertDialog.Builder(activity)
                        .setTitle("فيه تحديث جديد")
                        .setMessage(msg)
                        .setPositiveButton("تنزيل من جوه البرنامج",
                            (d, w) -> downloadAndInstall(activity, remote.apkUrl, remote.label()))
                        .setNegativeButton("بعدين", null)
                        .show();
                });
            } catch (Exception e) {
                if (manual) status(activity,
                    "⚠ البحث عن التحديث فشل — اتأكد من النت وجرّب تاني.");
                // Automatic check is best-effort: never bother the user.
            } finally {
                checking = false;
            }
        }, manual ? "update-check-manual" : "update-check").start();
    }

    /** version.json first (source of truth); Releases API as fallback. */
    private static UpdateLogic.Remote fetchRemote() {
        try {
            // Cache-bust + no-cache: raw.githubusercontent serves through a
            // CDN, and a stale version.json would hide a fresh release.
            String url = VERSION_JSON_URL + "?t=" + System.currentTimeMillis();
            String body = fetchText(url, "application/json");
            UpdateLogic.Remote remote = UpdateLogic.parseVersionJson(body);
            if (remote != null) return remote;
        } catch (Exception ignored) {}
        try {
            String body = fetchText(LATEST_RELEASE_API, "application/vnd.github+json");
            if (body == null) return null;
            JSONObject release = new JSONObject(body);
            return UpdateLogic.fromReleaseTag(
                    release.optString("tag_name", ""), findApkUrl(release));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String fetchText(String url, String accept) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(10000);
        c.setUseCaches(false);
        c.setRequestProperty("Accept", accept);
        c.setRequestProperty("Cache-Control", "no-cache");
        c.setRequestProperty("Pragma", "no-cache");
        c.setRequestProperty("User-Agent", "IzmiliWidget-Android");
        try {
            if (c.getResponseCode() != 200) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
            }
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }

    static int currentVersionCode(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            long code = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            return (int) code;
        } catch (Exception e) {
            return 0;
        }
    }

    public static String currentVersionName(Context ctx) {
        try {
            String name = ctx.getPackageManager()
                    .getPackageInfo(ctx.getPackageName(), 0).versionName;
            return name == null || name.isEmpty() ? "?" : name;
        } catch (Exception e) {
            return "?";
        }
    }

    private static String findApkUrl(JSONObject release) {
        JSONArray assets = release.optJSONArray("assets");
        if (assets == null) return null;
        String named = null, fallback = null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.optJSONObject(i);
            if (a == null) continue;
            String name = a.optString("name", "");
            String url = a.optString("browser_download_url", "");
            if (url.isEmpty() || !name.toLowerCase().endsWith(".apk")) continue;
            if (name.equalsIgnoreCase("IzmiliWidget.apk")) return url;
            if (named == null && name.toLowerCase().contains("izmiliwidget")) named = url;
            if (fallback == null) fallback = url;
        }
        return named != null ? named : fallback;
    }

    private static void downloadAndInstall(Activity activity, String apkUrl, String label) {
        // Android 8+: the app needs the per-app "install unknown apps" grant.
        if (Build.VERSION.SDK_INT >= 26
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            status(activity, "⚠ اسمح لـIzmiliWidget بتثبيت التطبيقات من الإعدادات، وبعدين ارجع واضغط «البحث عن آخر تحديث» تاني.");
            Toast.makeText(activity, "اسمح لـIzmiliWidget بتثبيت التطبيقات وبعدين ارجع واضغط الزر تاني",
                Toast.LENGTH_LONG).show();
            activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + activity.getPackageName())));
            return;
        }
        String fileName = "IzmiliWidget-" + label + ".apk";
        File dir = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (dir == null) dir = activity.getFilesDir();
        File dest = new File(dir, fileName);
        if (dest.exists()) dest.delete();

        DownloadManager dm = (DownloadManager) activity.getSystemService(Context.DOWNLOAD_SERVICE);
        DownloadManager.Request req = new DownloadManager.Request(Uri.parse(apkUrl));
        req.setTitle("IzmiliWidget " + label);
        req.setDescription("بينزّل التحديث…");
        req.setMimeType("application/vnd.android.package-archive");
        req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        req.setDestinationUri(Uri.fromFile(dest));
        final long downloadId;
        try {
            downloadId = dm.enqueue(req);
        } catch (Exception e) {
            status(activity, "⚠ بدء التنزيل فشل — جرّب تاني.");
            return;
        }
        downloading = true;
        status(activity, "⏳ بيتنزّل التحديث " + label + " من جوه البرنامج… 0%");
        Toast.makeText(activity, "بينزّل التحديث…", Toast.LENGTH_SHORT).show();
        pollDownloadProgress(activity, dm, downloadId, label);

        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent intent) {
                if (intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != downloadId) return;
                try { ctx.unregisterReceiver(this); } catch (Exception ignored) {}
                boolean ok = false;
                try (Cursor cur = dm.query(new DownloadManager.Query().setFilterById(downloadId))) {
                    if (cur != null && cur.moveToFirst()) {
                        int status = cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                        ok = status == DownloadManager.STATUS_SUCCESSFUL;
                    }
                } catch (Exception ignored) {}
                downloading = false;
                if (ok && dest.exists()) {
                    status(activity, "✅ خلص التنزيل — بيفتح المثبّت دلوقتي.");
                    openInstaller(activity, dest);
                } else {
                    status(activity, "⚠ تنزيل التحديث فشل — اتأكد من النت واضغط الزر تاني.");
                    Toast.makeText(activity, "تنزيل التحديث فشل، جرّب تاني",
                        Toast.LENGTH_LONG).show();
                }
            }
        };
        IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) {
            activity.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            activity.registerReceiver(receiver, filter);
        }
    }

    private static void pollDownloadProgress(Activity activity, DownloadManager dm,
                                             long downloadId, String label) {
        new Thread(() -> {
            while (downloading) {
                try (Cursor cur = dm.query(
                        new DownloadManager.Query().setFilterById(downloadId))) {
                    if (cur == null || !cur.moveToFirst()) break;
                    int st = cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                    if (st == DownloadManager.STATUS_SUCCESSFUL
                            || st == DownloadManager.STATUS_FAILED) break;
                    long done = cur.getLong(cur.getColumnIndexOrThrow(
                            DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                    long total = cur.getLong(cur.getColumnIndexOrThrow(
                            DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                    if (total > 0)
                        status(activity, "⏳ بيتنزّل التحديث " + label
                                + " من جوه البرنامج… " + (done * 100 / total) + "%");
                } catch (Exception e) { break; }
                try { Thread.sleep(600); } catch (InterruptedException e) { break; }
            }
        }, "update-download-progress").start();
    }

    private static void openInstaller(Activity activity, File apk) {
        Uri uri = new Uri.Builder()
            .scheme("content")
            .authority(activity.getPackageName() + ".updateprovider")
            .appendPath(apk.getName())
            .build();
        Intent install = new Intent(Intent.ACTION_VIEW);
        install.setDataAndType(uri, "application/vnd.android.package-archive");
        install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        activity.startActivity(install);
    }
}
