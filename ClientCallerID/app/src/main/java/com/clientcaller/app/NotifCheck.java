package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

/**
 * \uD83D\uDD14 Are the phone's notifications reaching me? Checks what silently stops them \u2013 the notification permission, the app's
 * notifications turned off, a channel muted or without pop-up, battery saving that kills the background \u2013 and fixes
 * each in one tap. Runs by itself on the home screens (at most once a day when something is wrong), and from \u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC.
 */
final class NotifCheck {
    private NotifCheck() { }

    private static final String[][] CHANNELS = {
            {TicketAlert.CH, "\u05E2\u05D3\u05DB\u05D5\u05E0\u05D9\u05DD \u05D1\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"}, {"app_update", "\u05D2\u05E8\u05E1\u05D4 \u05D7\u05D3\u05E9\u05D4"}, {"cloud", "\u05E2\u05D3\u05DB\u05D5\u05E0\u05D9 \u05E6\u05D5\u05D5\u05EA (\u05E2\u05E0\u05DF)"}};

    /** Automatic: quietly; only when something is wrong, at most once a day. */
    static void auto(Activity a) {
        ensureChannels(a);
        if (Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 9301);
            return;
        }
        long last = CallLogger.prefs(a).getLong("notif_check", 0);
        if (System.currentTimeMillis() - last < 24 * 3600_000L) return;
        if (problems(a).isEmpty()) return;
        CallLogger.prefs(a).edit().putLong("notif_check", System.currentTimeMillis()).apply();
        show(a);
    }

    /** The channels exist from the start \u2013 so they can be seen and set in the phone's settings. */
    static void ensureChannels(Activity a) {
        try {
            TicketAlert.channel(a);
            Reminders.channel(a);
            NotificationManager nm = a.getSystemService(NotificationManager.class);
            if (nm.getNotificationChannel("app_update") == null)
                nm.createNotificationChannel(new NotificationChannel("app_update", "\u05E2\u05D3\u05DB\u05D5\u05E0\u05D9 \u05D2\u05E8\u05E1\u05D4 \u05E9\u05DC On IT", NotificationManager.IMPORTANCE_HIGH));
            if (nm.getNotificationChannel("cloud") == null)
                nm.createNotificationChannel(new NotificationChannel("cloud", T.t("\u05E2\u05D3\u05DB\u05D5\u05E0\u05D9 \u05E6\u05D5\u05D5\u05EA (\u05E2\u05E0\u05DF)"), NotificationManager.IMPORTANCE_HIGH));
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** Each problem: {text, what fixes it}. */
    static java.util.List<String[]> problems(Activity a) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        NotificationManager nm = a.getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            out.add(new String[]{"\u274C " + T.t("\u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA"), "perm"});
        else if (!nm.areNotificationsEnabled())
            out.add(new String[]{"\u274C " + T.t("\u05D4\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05E9\u05DC On IT \u05DB\u05D1\u05D5\u05D9\u05D5\u05EA \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"), "app"});
        java.util.List<String[]> chs = new java.util.ArrayList<>(java.util.Arrays.asList(CHANNELS));
        chs.add(new String[]{RemNag.channelId(Reminders.sound(a)), "\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"});
        for (String[] ch : chs) {
            NotificationChannel c = nm.getNotificationChannel(ch[0]);
            if (c == null) continue;
            if (c.getImportance() == NotificationManager.IMPORTANCE_NONE)
                out.add(new String[]{"\u274C " + T.t("\u05D4\u05E2\u05E8\u05D5\u05E5 \"") + T.t(ch[1]) + T.t("\" \u05DB\u05D1\u05D5\u05D9"), "ch:" + ch[0]});
            else if (c.getImportance() < NotificationManager.IMPORTANCE_HIGH)
                out.add(new String[]{"\u26A0\uFE0F " + T.t("\u05D4\u05E2\u05E8\u05D5\u05E5 \"") + T.t(ch[1]) + T.t("\" \u05D1\u05DC\u05D9 \u05D7\u05DC\u05D5\u05DF \u05E7\u05D5\u05E4\u05E5"), "ch:" + ch[0]});
        }
        PowerManager pm = a.getSystemService(PowerManager.class);
        if (pm != null && !pm.isIgnoringBatteryOptimizations(a.getPackageName()))
            out.add(new String[]{"\u26A0\uFE0F " + T.t("\u05D7\u05D9\u05E1\u05DB\u05D5\u05DF \u05D1\u05E1\u05D5\u05DC\u05DC\u05D4 \u05E2\u05DC\u05D5\u05DC \u05DC\u05E2\u05E6\u05D5\u05E8 \u05D0\u05EA On IT \u05D1\u05E8\u05E7\u05E2"), "battery"});
        return out;
    }

    /** The check, with a fix button for each problem and a test notification. */
    static void show(final Activity a) {
        final java.util.List<String[]> ps = problems(a);
        java.util.List<String> items = new java.util.ArrayList<>();
        for (String[] p : ps) items.add(p[0] + "  \u2190 " + T.t("\u05EA\u05E7\u05DF"));
        items.add("\uD83D\uDD14 " + T.t("\u05E9\u05DC\u05D7 \u05D4\u05EA\u05E8\u05D0\u05EA \u05D1\u05D3\u05D9\u05E7\u05D4 (\u05E7\u05D5\u05E4\u05E6\u05EA)"));
        items.add("\u2699\uFE0F " + T.t("\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D4\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05E9\u05DC On IT"));
        new AlertDialog.Builder(a)
                .setTitle(ps.isEmpty() ? "\u2705 " + T.t("\u05D4\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05EA\u05E7\u05D9\u05E0\u05D5\u05EA") : "\uD83D\uDD14 " + T.t("\u05D4\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05DC\u05D0 \u05DE\u05D2\u05D9\u05E2\u05D5\u05EA \u2013 \u05DC\u05EA\u05E7\u05DF:"))
                .setItems(items.toArray(new String[0]), (d, w) -> {
                    if (w < ps.size()) fix(a, ps.get(w)[1]);
                    else if (w == ps.size()) test(a);
                    else fix(a, "app");
                })
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
    }

    /** "No battery limit": the direct question; in the Google Play edition (not allowed there) the phone's list. */
    static Intent batteryIntent(android.content.Context c) {
        return BuildConfig.PLAY ? new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                : new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + c.getPackageName()));
    }

    private static void fix(Activity a, String what) {
        try {
            if ("perm".equals(what) && Build.VERSION.SDK_INT >= 33) {
                a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 9301);
            } else if (what.startsWith("ch:")) {
                a.startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID, what.substring(3)));
            } else if ("battery".equals(what)) {
                a.startActivity(batteryIntent(a));
            } else {
                a.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName()));
            }
        } catch (Exception e) {
            a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName())));
        }
    }

    /** A real pop-up on the ticket channel: if it shows at the top of the screen \u2013 everything works. */
    private static void test(Activity a) {
        ensureChannels(a);
        android.app.Notification n = new android.app.Notification.Builder(a, TicketAlert.CH)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle("\uD83D\uDD14 " + T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u2013 On IT"))
                .setContentText(T.t("\u05D0\u05DD \u05D6\u05D4 \u05E7\u05E4\u05E5 \u05D1\u05E8\u05D0\u05E9 \u05D4\u05DE\u05E1\u05DA \u2013 \u05D4\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05E2\u05DC \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D9\u05D2\u05D9\u05E2\u05D5 \u05DB\u05DA"))
                .setAutoCancel(true).build();
        a.getSystemService(NotificationManager.class).notify(991300, n);
    }
}
