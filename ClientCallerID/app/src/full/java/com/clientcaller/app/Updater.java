package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * "A new version is available": the release (preview for test builds, latest for main) carries version.json
 * {code, name, notes}. Checked when the app opens (at most every 4 hours); one tap downloads and opens the install.
 */
final class Updater {
    private Updater() { }

    private static final String BASE = "https://github.com/rondorit/contacts/releases/download/";

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("updater", 0); }

    static int myCode(Context c) {
        try {
            android.content.pm.PackageInfo i = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) i.getLongVersionCode() : i.versionCode;
        } catch (Exception e) { return 0; }
    }

    static String myName(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { return ""; }
    }

    private static String tag(Context c) { return myName(c).contains("preview") ? "preview" : "latest"; }

    // ------------------------------------------------------------------ in the background: a notification

    static final String EXTRA_UPDATE = "do_update";
    private static final int NID = 991001;

    /** A job every 3 hours (with internet, also after a restart) that checks for a new version. */
    static void schedule(Context c) {
        try {
            android.app.job.JobScheduler js = c.getSystemService(android.app.job.JobScheduler.class);
            if (js == null || js.getPendingJob(9911) != null) return;
            js.schedule(new android.app.job.JobInfo.Builder(9911, new android.content.ComponentName(c, UpdateJob.class))
                    .setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(3 * 3600_000L)
                    .setPersisted(true)
                    .build());
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** Off the UI thread: a new version \u2192 "\uD83D\uDD04 \u05D2\u05E8\u05E1\u05D4 \u05D7\u05D3\u05E9\u05D4" in the status bar and as a pop-up; a tap downloads and installs. */
    static void checkInBackground(Context c) {
        JSONObject v;
        try { v = new JSONObject(read(BASE + tag(c) + "/version.json")); } catch (Exception e) { return; }
        int code = v.optInt("code");
        android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
        if (code <= myCode(c)) { nm.cancel(NID); return; }
        if (p(c).getInt("notified", 0) == code) return;   // once per version
        p(c).edit().putInt("notified", code).apply();
        notifyNew(c, v);
    }

    /** \uD83D\uDEDF Support asked for an update: the notification now, even if this version was already announced. */
    static void requested(Context c) {
        JSONObject v;
        try { v = new JSONObject(read(BASE + tag(c) + "/version.json")); } catch (Exception e) { return; }
        if (v.optInt("code") <= myCode(c)) return;   // already up to date
        p(c).edit().putInt("notified", v.optInt("code")).apply();
        notifyNew(c, v);
    }

    static void notifyNew(Context c, JSONObject v) {
        android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
        if (nm.getNotificationChannel("app_update") == null)
            nm.createNotificationChannel(new android.app.NotificationChannel("app_update", "\u05E2\u05D3\u05DB\u05D5\u05E0\u05D9 \u05D2\u05E8\u05E1\u05D4 \u05E9\u05DC On IT", android.app.NotificationManager.IMPORTANCE_HIGH));
        String name = v.optString("name").replace("-cloud-preview", "").replace("-preview", "");
        String notes = v.optString("notes");
        Intent go = new Intent(c, MainActivity.class).putExtra(EXTRA_UPDATE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        android.app.PendingIntent pi = android.app.PendingIntent.getActivity(c, NID, go, android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT);
        String body = "\u05D4\u05E7\u05E9 \u05DC\u05D4\u05D5\u05E8\u05D3\u05D4 \u05D5\u05D4\u05EA\u05E7\u05E0\u05D4" + (notes.isEmpty() ? "" : "\n\u05DE\u05D4 \u05D7\u05D3\u05E9: " + notes);
        android.app.Notification.Builder b = new android.app.Notification.Builder(c, "app_update")
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("\uD83D\uDD04 \u05D2\u05E8\u05E1\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05E9\u05DC On IT: " + name)
                .setContentText("\u05D4\u05E7\u05E9 \u05DC\u05D4\u05D5\u05E8\u05D3\u05D4 \u05D5\u05D4\u05EA\u05E7\u05E0\u05D4")
                .setStyle(new android.app.Notification.BigTextStyle().bigText(body))
                .setContentIntent(pi)
                .addAction(new android.app.Notification.Action.Builder(null, "\u2B07\uFE0F \u05D4\u05D5\u05E8\u05D3 \u05D5\u05D4\u05EA\u05E7\u05DF", pi).build())
                .setAutoCancel(true);
        nm.notify(NID, b.build());
    }

    /** Automatic: quietly, at most every 4 hours; a version the user postponed is offered again after a day. */
    static void auto(Activity a) {
        schedule(a);
        // opened from the notification "\uD83D\uDD04 \u05D2\u05E8\u05E1\u05D4 \u05D7\u05D3\u05E9\u05D4": straight to the download and the install
        if (a.getIntent() != null && a.getIntent().getBooleanExtra(EXTRA_UPDATE, false)) {
            a.getIntent().removeExtra(EXTRA_UPDATE);
            a.getSystemService(android.app.NotificationManager.class).cancel(NID);
            download(a);
            return;
        }
        long now = System.currentTimeMillis();
        if (now - p(a).getLong("checked", 0) < 4 * 3600_000L) return;
        p(a).edit().putLong("checked", now).apply();
        check(a, false);
    }

    /** manual = from the management button: also says "you have the latest". */
    static void check(final Activity a, final boolean manual) {
        if (manual) Toast.makeText(a, "\u05D1\u05D5\u05D3\u05E7 \u05E2\u05D3\u05DB\u05D5\u05E0\u05D9\u05DD\u2026", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            JSONObject v = null;
            try { v = new JSONObject(read(BASE + tag(a) + "/version.json")); } catch (Exception ignored) { Err.log(ignored); }
            final JSONObject ver = v;
            a.runOnUiThread(() -> {
                if (a.isFinishing()) return;
                if (ver == null) { if (manual) Toast.makeText(a, "\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05D1\u05D3\u05D5\u05E7 \u05E2\u05D3\u05DB\u05D5\u05E0\u05D9\u05DD \u05DB\u05E8\u05D2\u05E2", Toast.LENGTH_LONG).show(); return; }
                int code = ver.optInt("code");
                if (code <= myCode(a)) { if (manual) Toast.makeText(a, "\u2705 \u05D9\u05E9 \u05DC\u05DA \u05D0\u05EA \u05D4\u05D2\u05E8\u05E1\u05D4 \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 (" + myName(a) + ")", Toast.LENGTH_LONG).show(); return; }
                // also in the phone's notifications (once per version), not only this dialog
                if (p(a).getInt("notified", 0) != code) { p(a).edit().putInt("notified", code).apply(); notifyNew(a, ver); }
                long later = p(a).getLong("later_" + code, 0);
                if (!manual && System.currentTimeMillis() - later < 24 * 3600_000L) return;
                offer(a, ver);
            });
        }).start();
    }

    private static void offer(final Activity a, final JSONObject ver) {
        String name = ver.optString("name").replace("-cloud-preview", "").replace("-preview", "");
        String notes = ver.optString("notes");
        new AlertDialog.Builder(a).setTitle("\uD83D\uDD04 \u05D9\u05E9 \u05D2\u05E8\u05E1\u05D4 \u05D7\u05D3\u05E9\u05D4: " + name)
                .setMessage((notes.isEmpty() ? "" : "\u05DE\u05D4 \u05D7\u05D3\u05E9:\n" + notes + "\n\n") + "\u05D4\u05D2\u05E8\u05E1\u05D4 \u05E9\u05DC\u05DA: " + myName(a).replace("-cloud-preview", "")
                        + "\n\u05D4\u05E0\u05EA\u05D5\u05E0\u05D9\u05DD \u05D5\u05D4\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05E0\u05E9\u05DE\u05E8\u05D9\u05DD \u05D1\u05E2\u05D3\u05DB\u05D5\u05DF.")
                .setPositiveButton("\u2B07\uFE0F \u05E2\u05D3\u05DB\u05DF \u05E2\u05DB\u05E9\u05D9\u05D5", (d, w) -> download(a))
                .setNegativeButton("\u05D0\u05D7\u05E8 \u05DB\u05DA", (d, w) -> p(a).edit().putLong("later_" + ver.optInt("code"), System.currentTimeMillis()).apply())
                .show();
    }

    static void download(final Activity a) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(a).setTitle("\u05D4\u05E8\u05E9\u05D0\u05D4 \u05DC\u05D4\u05EA\u05E7\u05E0\u05D4")
                    .setMessage("\u05DB\u05D3\u05D9 \u05DC\u05E2\u05D3\u05DB\u05DF \u05DE\u05EA\u05D5\u05DA \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E6\u05E8\u05D9\u05DA \u05DC\u05D0\u05E9\u05E8 \u05E4\u05E2\u05DD \u05D0\u05D7\u05EA \"\u05D4\u05EA\u05E7\u05E0\u05EA \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA \u05DC\u05D0 \u05DE\u05D5\u05DB\u05E8\u05D5\u05EA\" \u05E2\u05D1\u05D5\u05E8 On IT.\n\u05D0\u05D7\u05E8\u05D9 \u05D4\u05D0\u05D9\u05E9\u05D5\u05E8 \u2013 \u05D7\u05D6\u05D5\u05E8 \u05D5\u05DC\u05D7\u05E5 \u05E9\u05D5\u05D1 \"\u05E2\u05D3\u05DB\u05DF \u05E2\u05DB\u05E9\u05D9\u05D5\".")
                    .setPositiveButton("\u05E4\u05EA\u05D7 \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA", (d, w) -> a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()))))
                    .setNeutralButton("\u05D4\u05D5\u05E8\u05D3 \u05D1\u05D3\u05E4\u05D3\u05E4\u05DF", (d, w) -> a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(BASE + tag(a) + "/ClientCallerID.apk"))))
                    .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
            return;
        }
        final ProgressDialog pd = new ProgressDialog(a);
        pd.setMessage("\u05DE\u05D5\u05E8\u05D9\u05D3 \u05D0\u05EA \u05D4\u05D2\u05E8\u05E1\u05D4 \u05D4\u05D7\u05D3\u05E9\u05D4\u2026");
        pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        pd.setMax(100);
        pd.setCancelable(false);
        pd.show();
        new Thread(() -> {
            File dir = new File(a.getCacheDir(), "share");
            dir.mkdirs();
            final File f = new File(dir, "OnIT-update.apk");
            String err = null;
            try {
                HttpURLConnection h = open(BASE + tag(a) + "/ClientCallerID.apk");
                int len = h.getContentLength();
                try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                    byte[] b = new byte[64 * 1024];
                    int n; long got = 0;
                    while ((n = in.read(b)) > 0) {
                        out.write(b, 0, n);
                        got += n;
                        if (len > 0) { final int pc = (int) (got * 100 / len); a.runOnUiThread(() -> pd.setProgress(pc)); }
                    }
                }
            } catch (Exception e) { err = e.getMessage(); }
            final String e2 = err;
            a.runOnUiThread(() -> {
                try { pd.dismiss(); } catch (Exception ignored) { Err.log(ignored); }
                if (e2 != null) { Toast.makeText(a, "\u05D4\u05D4\u05D5\u05E8\u05D3\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: " + e2, Toast.LENGTH_LONG).show(); return; }
                Uri u = FilesProvider.uriFor(f);
                Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                try { a.startActivity(i); } catch (Exception x) {
                    a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(BASE + tag(a) + "/ClientCallerID.apk")));
                }
            });
        }).start();
    }

    private static HttpURLConnection open(String url) throws Exception {
        for (int hop = 0; hop < 5; hop++) {   // GitHub redirects to its file host
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(15000);
            h.setReadTimeout(60000);
            int s = h.getResponseCode();
            if (s >= 300 && s < 400 && h.getHeaderField("Location") != null) { url = new URL(new URL(url), h.getHeaderField("Location")).toString(); h.disconnect(); continue; }
            if (s != 200) throw new java.io.IOException("HTTP " + s);
            return h;
        }
        throw new java.io.IOException("too many redirects");
    }

    private static String read(String url) throws Exception {
        HttpURLConnection h = open(url);
        try (InputStream in = h.getInputStream()) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toString("UTF-8");
        }
    }
}
