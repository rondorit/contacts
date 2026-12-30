package com.clientcaller.app;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * \uD83C\uDF9B\uFE0F The automations watchdog. Every 15 min / 30 min / hour (the user chooses) it checks that everything the bots need is open
 * and working \u2013 notification access and the listener really receiving (a silent self-test), WhatsApp / Business, auto-send
 * (accessibility), On IT's own notifications, battery limits, internet, the cloud and the Meta service bot \u2013 and alerts at once
 * when something that was working stops. Also called right away when the listener or the accessibility service is cut off.
 */
public class Watchdog {
    static final int JOB = 47131;
    static final String CH = "watchdog";
    static final int NID = 889100;
    static final int[] EVERY = {15, 30, 60, 0};

    /** One checked thing. level: 0 ok, 1 warning, 2 broken (alerts), -1 off by choice. */
    static final class Item {
        final String key, group, title, detail;
        final int level;
        Item(String key, String group, String title, int level, String detail) {
            this.key = key; this.group = group; this.title = title; this.level = level; this.detail = detail;
        }
    }

    private static SharedPreferences sp(Context c) { return CallLogger.prefs(c); }

    /** Minutes between checks; 0 = no routine check. */
    static int every(Context c) { return sp(c).getInt("wd_every", 15); }

    static String everyName(int m) { return m <= 0 ? "\u05DB\u05D1\u05D5\u05D9" : m < 60 ? "\u05DB\u05DC " + m + " \u05D3\u05E7'" : "\u05DB\u05DC \u05E9\u05E2\u05D4"; }

    static void schedule(Context c) {
        try {
            JobScheduler js = c.getSystemService(JobScheduler.class);
            int m = every(c);
            if (m <= 0) { js.cancel(JOB); return; }
            long ms = Math.max(15, m) * 60_000L;
            JobInfo cur = js.getPendingJob(JOB);
            if (cur != null && cur.getIntervalMillis() == ms) return;
            js.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Job.class)).setPeriodic(ms).setPersisted(true).build());
        } catch (Throwable ignored) { Err.log(ignored); }
    }

    static String ago(long t) {
        if (t <= 0) return "\u05D0\u05E3 \u05E4\u05E2\u05DD";
        long m = (System.currentTimeMillis() - t) / 60_000L;
        return m < 1 ? "\u05E2\u05DB\u05E9\u05D9\u05D5" : m < 60 ? "\u05DC\u05E4\u05E0\u05D9 " + m + " \u05D3\u05E7'" : m < 1440 ? "\u05DC\u05E4\u05E0\u05D9 " + m / 60 + " \u05E9\u05E2'" : "\u05DC\u05E4\u05E0\u05D9 " + m / 1440 + " \u05D9\u05DE\u05D9\u05DD";
    }

    private static boolean appOn(Context c, String pkg) {
        try { return c.getPackageManager().getApplicationInfo(pkg, 0).enabled; } catch (Exception e) { return false; }
    }

    // ------------------------------------------------------------------ the checks

    static List<Item> scan(Context c) {
        List<Item> l = new ArrayList<>();
        SharedPreferences p = sp(c);
        long now = System.currentTimeMillis();
        boolean bot = WaBot.on(c), commit = ChatCommit.on(c);
        boolean need = bot || commit;   // these read WhatsApp's notifications

        // the phone bot
        l.add(new Item("bot", "\uD83D\uDCF1 \u05D1\u05D5\u05D8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF", "\uD83E\uDD16 \u05D4\u05D1\u05D5\u05D8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF", bot ? 0 : -1,
                bot ? (WaBot.redirect(c) ? "\u05E4\u05E2\u05D9\u05DC \u2013 \u05DE\u05E4\u05E0\u05D4 \u05DC\u05D1\u05D5\u05D8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA" : "\u05E4\u05E2\u05D9\u05DC \u2013 \u05E4\u05D5\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA") + ("all".equals(p.getString("bot_who", "clients")) ? " \u00B7 \u05DC\u05DB\u05DC \u05DE\u05D9 \u05E9\u05DB\u05D5\u05EA\u05D1" : " \u00B7 \u05DC\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4") : "\u05DB\u05D1\u05D5\u05D9"));
        String nl = android.provider.Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        boolean access = nl != null && nl.contains(c.getPackageName());
        l.add(new Item("access", "\uD83D\uDCF1 \u05D1\u05D5\u05D8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF", "\uD83D\uDD14 \u05D2\u05D9\u05E9\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA", access ? 0 : need ? 2 : 1,
                access ? "\u05DE\u05D0\u05D5\u05E9\u05E8\u05EA" : "\u05DC\u05D0 \u05DE\u05D0\u05D5\u05E9\u05E8\u05EA \u2013 On IT \u05DC\u05D0 \u05E8\u05D5\u05D0\u05D4 \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"));
        boolean conn = p.getBoolean("wa_listening", true);
        long test = p.getLong("wd_selftest_at", 0), got = p.getLong("nl_self", 0);
        int lv; String d;
        if (!access) { lv = need ? 2 : 1; d = "\u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05D4"; }
        else if (!conn) { lv = need ? 2 : 1; d = "\u05DE\u05E0\u05D5\u05EA\u05E7 \u05DE\u05D0\u05D6 " + ago(p.getLong("wa_disconnected", 0)); }
        else if (test > 0 && got < test && now - test > 8_000) { lv = need ? 2 : 1; d = "\u05D1\u05D3\u05D9\u05E7\u05D4 " + ago(test) + " \u05DC\u05D0 \u05E0\u05E7\u05DC\u05D8\u05D4 \u2013 \u05D0\u05E0\u05D3\u05E8\u05D5\u05D0\u05D9\u05D3 \u05D4\u05E4\u05E1\u05D9\u05E7 \u05DC\u05D4\u05E2\u05D1\u05D9\u05E8 \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA. \u05DB\u05D1\u05D4 \u05D5\u05D4\u05D3\u05DC\u05E7 \u05D0\u05EA \"\u05D2\u05D9\u05E9\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA\""; }
        else { lv = 0; d = "\u05E7\u05D5\u05DC\u05D8 \u00B7 \u05D1\u05D3\u05D9\u05E7\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 " + ago(got) + " \u00B7 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D0\u05D7\u05E8\u05D5\u05DF " + ago(Math.max(p.getLong("wa_seen_b", 0), p.getLong("wa_seen_p", 0))); }
        l.add(new Item("listen", "\uD83D\uDCF1 \u05D1\u05D5\u05D8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF", "\uD83D\uDCE5 \u05E7\u05DC\u05D9\u05D8\u05EA \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA", lv, d));

        // WhatsApp
        boolean w4b = appOn(c, "com.whatsapp.w4b"), wa = appOn(c, "com.whatsapp");
        l.add(new Item("w4b", "\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\uD83D\uDCBC WhatsApp Business", w4b ? 0 : bot ? 2 : 1, w4b ? "\u05DE\u05D5\u05EA\u05E7\u05DF \u05D5\u05E4\u05E2\u05D9\u05DC" : "\u05DC\u05D0 \u05DE\u05D5\u05EA\u05E7\u05DF \u05D0\u05D5 \u05DE\u05D5\u05E9\u05D1\u05EA"));
        l.add(new Item("wa", "\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\uD83D\uDCAC WhatsApp", wa ? 0 : -1, wa ? "\u05DE\u05D5\u05EA\u05E7\u05DF \u05D5\u05E4\u05E2\u05D9\u05DC" : "\u05DC\u05D0 \u05DE\u05D5\u05EA\u05E7\u05DF"));
        boolean acc = WaSendService.enabled(c), up = p.getBoolean("acc_up", false);
        l.add(new Item("acc", "\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\uD83D\uDCE4 \u05E9\u05DC\u05D9\u05D7\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA (\u05E0\u05D2\u05D9\u05E9\u05D5\u05EA)", !acc ? 1 : up ? 0 : 2,
                !acc ? "\u05DB\u05D1\u05D5\u05D9 \u2013 \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05E8\u05E7 \u05E0\u05DB\u05EA\u05D1\u05D5\u05EA \u05D5\u05DC\u05D0 \u05E0\u05E9\u05DC\u05D7\u05D5\u05EA, \u05D5\u05D0\u05D9\u05DF \u05D6\u05D9\u05D4\u05D5\u05D9 \u05D1\u05D6\u05DE\u05DF \u05D4\u05E7\u05DC\u05D3\u05D4" : up ? "\u05E4\u05D5\u05E2\u05DC \u00B7 \u05D4\u05E7\u05DC\u05D3\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 \u05E9\u05E0\u05E7\u05DC\u05D8\u05D4 " + ago(p.getLong("wa_typed_at", 0))
                        : "\u05DE\u05D5\u05E4\u05E2\u05DC \u05D1\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D0\u05D1\u05DC \u05DC\u05D0 \u05E8\u05E5 \u2013 \u05DB\u05D1\u05D4 \u05D5\u05D4\u05D3\u05DC\u05E7 \u05D0\u05EA On IT \u05D1\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u2190 \u05E0\u05D2\u05D9\u05E9\u05D5\u05EA"));
        l.add(new Item("commit", "\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\uD83D\uDCC5 \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05DE\u05D4\u05E6'\u05D0\u05D8", commit ? 0 : -1,
                commit ? (ChatCommit.typingOn(c) ? "\u05E4\u05D5\u05E2\u05DC \u00B7 \u05D2\u05DD \u05D1\u05D6\u05DE\u05DF \u05D4\u05E7\u05DC\u05D3\u05D4" : "\u05E4\u05D5\u05E2\u05DC") : "\u05DB\u05D1\u05D5\u05D9"));

        // the phone
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        boolean notif = nm == null || nm.areNotificationsEnabled();
        l.add(new Item("notif", "\u2699\uFE0F \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF", "\uD83D\uDCE3 \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05E9\u05DC On IT", notif ? 0 : 2, notif ? "\u05DE\u05D5\u05EA\u05E8\u05D5\u05EA" : "\u05D7\u05E1\u05D5\u05DE\u05D5\u05EA \u2013 \u05DC\u05D0 \u05EA\u05E7\u05D1\u05DC \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA, \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05D0\u05D6\u05D4\u05E8\u05D5\u05EA"));
        PowerManager pm = c.getSystemService(PowerManager.class);
        boolean bat = pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
        ActivityManager am = c.getSystemService(ActivityManager.class);
        boolean restricted = am != null && am.isBackgroundRestricted();
        l.add(new Item("battery", "\u2699\uFE0F \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF", "\uD83D\uDD0B \u05E1\u05D5\u05DC\u05DC\u05D4 \u05D5\u05E2\u05D1\u05D5\u05D3\u05D4 \u05D1\u05E8\u05E7\u05E2", restricted ? (need ? 2 : 1) : bat ? 0 : 1,
                restricted ? "On IT \u05D7\u05E1\u05D5\u05DD \u05D1\u05E8\u05E7\u05E2 \u2013 \u05D4\u05D1\u05D5\u05D8 \u05DC\u05D0 \u05D9\u05E2\u05E0\u05D4. \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u2190 \u05E1\u05D5\u05DC\u05DC\u05D4 \u2190 \u05DC\u05DC\u05D0 \u05D4\u05D2\u05D1\u05DC\u05D4" : bat ? "\u05DC\u05DC\u05D0 \u05D4\u05D2\u05D1\u05DC\u05D4" : "\u05DE\u05D5\u05D2\u05D1\u05DC \u2013 \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05E2\u05DC\u05D5\u05DC \u05DC\u05E2\u05E6\u05D5\u05E8 \u05D0\u05EA \u05D4\u05D1\u05D5\u05D8 \u05D1\u05E8\u05E7\u05E2"));
        boolean net = false;
        try {
            android.net.ConnectivityManager cm = c.getSystemService(android.net.ConnectivityManager.class);
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            net = nc != null && nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception ignored) { Err.log(ignored); }
        l.add(new Item("net", "\u2699\uFE0F \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF", "\uD83C\uDF10 \u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8", net ? 0 : 1, net ? "\u05DE\u05D7\u05D5\u05D1\u05E8" : "\u05D0\u05D9\u05DF \u05D7\u05D9\u05D1\u05D5\u05E8 \u05EA\u05E7\u05D9\u05DF"));

        // the cloud
        Sync.ensure(c);
        boolean cloud = Sync.on() && Cloud.user() != null;
        l.add(new Item("cloud", "\u2601\uFE0F \u05E2\u05E0\u05DF", "\u2601\uFE0F \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E2\u05E0\u05DF", cloud ? 0 : 1, cloud ? "\u05DE\u05D7\u05D5\u05D1\u05E8" : Sync.whyOff()));
        String cj = p.getString("wd_cloud", null);
        if (cloud && cj != null) try {
            JSONArray a = new JSONArray(cj);
            for (int i = 0; i < a.length(); i++) {
                JSONObject b = a.getJSONObject(i);
                boolean on = b.optBoolean("on"), tok = b.optBoolean("tokenOk");
                l.add(new Item("meta:" + b.optString("pid"), "\u2601\uFE0F \u05E2\u05E0\u05DF", "\uD83E\uDD16 " + (b.optString("name").isEmpty() ? "\u05D1\u05D5\u05D8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA (Meta)" : b.optString("name")),
                        !on ? -1 : tok ? 0 : 2,
                        (b.optString("phone").isEmpty() ? "" : b.optString("phone") + " \u00B7 ") + (!on ? "\u05DB\u05D1\u05D5\u05D9" : tok ? "\u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC-Meta" : "\u05D4\u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC-Meta \u05E0\u05DB\u05E9\u05DC: " + b.optString("err"))
                                + " \u00B7 \u05D4\u05D5\u05D3\u05E2\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 " + ago(b.optLong("lastIn")) + " \u00B7 \u05E0\u05D1\u05D3\u05E7 " + ago(p.getLong("wd_cloud_at", 0))));
            }
        } catch (Exception ignored) { Err.log(ignored); }
        // not in the Google Play edition: the phone bot (reads notifications) and pressing "send" in WhatsApp
        if (BuildConfig.PLAY) l.removeIf(x -> java.util.Arrays.asList("bot", "access", "listen", "w4b", "acc", "commit").contains(x.key));
        return l;
    }

    // ------------------------------------------------------------------ running a check

    /** Posts a silent notification; the listener notes it (nl_self). The result is read by scan() a few seconds later. */
    static void selfTest(Context c) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("selftest", "\u05D1\u05D3\u05D9\u05E7\u05EA \u05E7\u05DC\u05D9\u05D8\u05D4", NotificationManager.IMPORTANCE_MIN));
            android.os.Bundle ex = new android.os.Bundle();
            ex.putBoolean("onit_selftest", true);
            sp(c).edit().putLong("wd_selftest_at", System.currentTimeMillis()).apply();
            nm.notify(889001, new Notification.Builder(c, "selftest").setSmallIcon(android.R.drawable.ic_popup_sync)
                    .setContentTitle("\uD83E\uDDEA \u05D1\u05D3\u05D9\u05E7\u05EA \u05E7\u05DC\u05D9\u05D8\u05D4 \u05E9\u05DC On IT").setContentText("\u05E0\u05DE\u05D7\u05E7\u05EA \u05DC\u05D1\u05D3").addExtras(ex).setAutoCancel(true).build());
            new Handler(Looper.getMainLooper()).postDelayed(() -> { try { nm.cancel(889001); } catch (Exception ignored) { Err.log(ignored); } }, 4000);
        } catch (Throwable ignored) { Err.log(ignored); }
    }

    /** The Meta service bot, from the server (about once an hour). */
    static void cloudCheck(Context c, boolean force) {
        final SharedPreferences p = sp(c);
        if (!force && System.currentTimeMillis() - p.getLong("wd_cloud_at", 0) < 50 * 60_000L) return;
        try {
            if (!Sync.on() || Cloud.user() == null) return;
            java.util.Map<String, Object> m = new java.util.HashMap<>();
            m.put("kind", "bothealth");
            m.put("text", "health");
            m.put("by", Cloud.user().getUid());
            m.put("at", System.currentTimeMillis());
            Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
                final com.google.firebase.firestore.ListenerRegistration[] reg = new com.google.firebase.firestore.ListenerRegistration[1];
                reg[0] = ref.addSnapshotListener((d, err) -> {
                    if (d == null || d.getString("status") == null) return;
                    if (reg[0] != null) reg[0].remove();
                    ref.delete();
                    if ("done".equals(d.getString("status"))) saveCloud(c, d.getString("healthJson"));
                });
            });
        } catch (Throwable ignored) { Err.log(ignored); }
    }

    static void saveCloud(Context c, String json) {
        sp(c).edit().putString("wd_cloud", json == null ? "[]" : json).putLong("wd_cloud_at", System.currentTimeMillis()).apply();
    }

    /** A full check: self-test, the cloud bot when due, then (a few seconds later) the verdict and any alert. */
    static void run(Context c0, final Runnable done) {
        final Context c = c0.getApplicationContext();
        Sync.ensure(c);
        String nl = android.provider.Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        if (nl != null && nl.contains(c.getPackageName())) selfTest(c);
        cloudCheck(c, false);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try { judge(c); } catch (Throwable ignored) { Err.log(ignored); }
            if (done != null) done.run();
        }, 9000);
    }

    /** Something was just cut off (the listener, the accessibility service): check soon, alert if it did not come back. */
    static void soon(Context c0) {
        final Context c = c0.getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(() -> run(c, null), 45_000);
    }

    /** Minutes of silence before the server alerts; 0 = the server does not watch. */
    static int serverAfter(Context c) { return sp(c).getInt("wd_srv_after", 90); }

    static String serverName(int m) { return m <= 0 ? "\u05DB\u05D1\u05D5\u05D9" : m % 60 == 0 ? (m == 60 ? "\u05D0\u05D7\u05E8\u05D9 \u05E9\u05E2\u05D4" : "\u05D0\u05D7\u05E8\u05D9 " + m / 60 + " \u05E9\u05E2\u05D5\u05EA") : "\u05D0\u05D7\u05E8\u05D9 " + m + " \u05D3\u05E7'"; }

    /** Tells the server this phone checked its bots (and what is broken), so the server can alert when the phone goes silent. */
    static void beat(Context c, List<Item> l) {
        try {
            Sync.ensure(c);
            if (!Sync.on() || Cloud.user() == null) return;
            SharedPreferences p = sp(c);
            List<String> bad = new ArrayList<>();
            for (Item i : l) if (i.level == 2) bad.add(i.title + " \u2013 " + i.detail);
            long since = p.getLong("wd_bad_since", 0);
            if (bad.isEmpty()) since = 0; else if (since == 0) since = System.currentTimeMillis();
            p.edit().putLong("wd_bad_since", since).apply();
            java.util.Map<String, Object> m = new java.util.HashMap<>();
            m.put("at", System.currentTimeMillis());
            m.put("every", every(c));
            m.put("after", serverAfter(c));
            m.put("watch", every(c) > 0 && serverAfter(c) > 0);
            m.put("bad", bad);
            m.put("badSince", since);
            m.put("bot", WaBot.on(c));
            m.put("name", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL);
            m.put("uname", Cloud.user().getDisplayName() == null ? "" : Cloud.user().getDisplayName());
            m.put("ver", Updater.myName(c));
            m.put("token", p.getString("fcm_tok", ""));
            Cloud.col("heartbeat").document(Cloud.user().getUid()).set(m, com.google.firebase.firestore.SetOptions.merge())
                    .addOnSuccessListener(x -> p.edit().putLong("wd_beat_ok", System.currentTimeMillis()).apply())
                    .addOnFailureListener(e -> p.edit().putString("wd_beat_err", String.valueOf(e.getMessage())).apply());
        } catch (Throwable ignored) { Err.log(ignored); }
    }

    /** The verdict: saves it and alerts when something broke (again every 3 hours while it stays broken). */
    static void judge(Context c) {
        List<Item> l = scan(c);
        beat(c, l);
        SharedPreferences p = sp(c);
        Set<String> was = new HashSet<>(Arrays.asList(p.getString("wd_bad", "").split(",")));
        was.remove("");
        List<Item> bad = new ArrayList<>();
        StringBuilder keys = new StringBuilder();
        boolean fresh = false;
        for (Item i : l) if (i.level == 2) { bad.add(i); keys.append(i.key).append(','); if (!was.contains(i.key)) fresh = true; }
        long now = System.currentTimeMillis();
        p.edit().putString("wd_bad", keys.toString()).putLong("wd_at", now).apply();
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, "\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05EA\u05E7\u05DC\u05D4 \u05D1\u05D1\u05D5\u05D8\u05D9\u05DD \u05D5\u05D1\u05D0\u05D5\u05D8\u05D5\u05DE\u05E6\u05D9\u05D5\u05EA", NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open = PendingIntent.getActivity(c, NID, new Intent(c, BotHealthActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (bad.isEmpty()) {
            nm.cancel(NID);
            if (!was.isEmpty()) try {
                nm.notify(NID + 1, new Notification.Builder(c, CH).setSmallIcon(android.R.drawable.ic_dialog_info)
                        .setContentTitle("\u2705 \u05D4\u05D1\u05D5\u05D8\u05D9\u05DD \u05D5\u05D4\u05D0\u05D5\u05D8\u05D5\u05DE\u05E6\u05D9\u05D5\u05EA \u05D7\u05D6\u05E8\u05D5 \u05DC\u05E2\u05D1\u05D5\u05D3").setContentIntent(open).setAutoCancel(true)
                        .setTimeoutAfter(30 * 60_000L).setOnlyAlertOnce(true).build());
            } catch (SecurityException ignored) { Err.log(ignored); }
            return;
        }
        if (!fresh && now - p.getLong("wd_alerted", 0) < 3 * 3600_000L) return;
        p.edit().putLong("wd_alerted", now).apply();
        StringBuilder b = new StringBuilder();
        for (Item i : bad) b.append("\u26D4 ").append(i.title).append(" \u2013 ").append(i.detail).append('\n');
        Item first = bad.get(0);
        Intent fix = fixIntent(c, first.key);
        Notification.Builder n = new Notification.Builder(c, CH).setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(bad.size() == 1 ? "\u26A0\uFE0F \u05EA\u05E7\u05DC\u05D4: " + first.title : "\u26A0\uFE0F " + bad.size() + " \u05EA\u05E7\u05DC\u05D5\u05EA \u05D1\u05D1\u05D5\u05D8\u05D9\u05DD \u05D5\u05D1\u05D0\u05D5\u05D8\u05D5\u05DE\u05E6\u05D9\u05D5\u05EA")
                .setContentText(first.detail)
                .setStyle(new Notification.BigTextStyle().bigText(b.toString().trim() + "\n\u05D4\u05D1\u05D5\u05D8 / \u05D4\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05D0 \u05D9\u05E2\u05D1\u05D3\u05D5 \u05DB\u05E8\u05D0\u05D5\u05D9 \u05E2\u05D3 \u05D4\u05EA\u05D9\u05E7\u05D5\u05DF."))
                .setContentIntent(open).setCategory(Notification.CATEGORY_ERROR).setPriority(Notification.PRIORITY_HIGH).setAutoCancel(true)
                .addAction(0, "\uD83C\uDF9B\uFE0F \u05DC\u05D5\u05D7 \u05D1\u05E7\u05E8\u05D4", open);
        if (fix != null) n.addAction(0, "\uD83D\uDD27 \u05EA\u05E7\u05DF", PendingIntent.getActivity(c, NID + 2, fix.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        try { nm.notify(NID, n.build()); } catch (SecurityException ignored) { Err.log(ignored); }
    }

    /** Where the fix for an item is. */
    static Intent fixIntent(Context c, String key) {
        switch (key) {
            case "access": case "listen": return new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS");
            case "acc": return new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
            case "notif": return new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, c.getPackageName());
            case "battery": return new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + c.getPackageName()));
            case "w4b": return new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:com.whatsapp.w4b"));
            case "net": return new Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS);
            case "cloud": return new Intent(c, CloudActivity.class);
            default: return null;
        }
    }

    public static class Job extends JobService {
        @Override
        public boolean onStartJob(final JobParameters jp) {
            run(this, () -> jobFinished(jp, false));
            return true;
        }

        @Override
        public boolean onStopJob(JobParameters jp) { return false; }
    }
}
