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
 * 🎛️ The automations watchdog. Every 15 min / 30 min / hour (the user chooses) it checks that everything the bots need is open
 * and working – notification access and the listener really receiving (a silent self-test), WhatsApp / Business, auto-send
 * (accessibility), On IT's own notifications, battery limits, internet, the cloud and the Meta service bot – and alerts at once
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

    static String everyName(int m) { return m <= 0 ? "כבוי" : m < 60 ? "כל " + m + " דק'" : "כל שעה"; }

    static void schedule(Context c) {
        try {
            JobScheduler js = c.getSystemService(JobScheduler.class);
            int m = every(c);
            if (m <= 0) { js.cancel(JOB); return; }
            long ms = Math.max(15, m) * 60_000L;
            JobInfo cur = js.getPendingJob(JOB);
            if (cur != null && cur.getIntervalMillis() == ms) return;
            js.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Job.class)).setPeriodic(ms).setPersisted(true).build());
        } catch (Throwable ignored) { }
    }

    static String ago(long t) {
        if (t <= 0) return "אף פעם";
        long m = (System.currentTimeMillis() - t) / 60_000L;
        return m < 1 ? "עכשיו" : m < 60 ? "לפני " + m + " דק'" : m < 1440 ? "לפני " + m / 60 + " שע'" : "לפני " + m / 1440 + " ימים";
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
        l.add(new Item("bot", "📱 בוט בטלפון", "🤖 הבוט בטלפון", bot ? 0 : -1,
                bot ? (WaBot.redirect(c) ? "פעיל – מפנה לבוט השירות" : "פעיל – פותח קריאות") + ("all".equals(p.getString("bot_who", "clients")) ? " · לכל מי שכותב" : " · ללקוחות מהרשימה") : "כבוי"));
        String nl = android.provider.Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        boolean access = nl != null && nl.contains(c.getPackageName());
        l.add(new Item("access", "📱 בוט בטלפון", "🔔 גישה להתראות", access ? 0 : need ? 2 : 1,
                access ? "מאושרת" : "לא מאושרת – On IT לא רואה הודעות וואטסאפ"));
        boolean conn = p.getBoolean("wa_listening", true);
        long test = p.getLong("wd_selftest_at", 0), got = p.getLong("nl_self", 0);
        int lv; String d;
        if (!access) { lv = need ? 2 : 1; d = "אין הרשאה"; }
        else if (!conn) { lv = need ? 2 : 1; d = "מנותק מאז " + ago(p.getLong("wa_disconnected", 0)); }
        else if (test > 0 && got < test && now - test > 8_000) { lv = need ? 2 : 1; d = "בדיקה " + ago(test) + " לא נקלטה – אנדרואיד הפסיק להעביר התראות. כבה והדלק את \"גישה להתראות\""; }
        else { lv = 0; d = "קולט · בדיקה אחרונה " + ago(got) + " · וואטסאפ אחרון " + ago(Math.max(p.getLong("wa_seen_b", 0), p.getLong("wa_seen_p", 0))); }
        l.add(new Item("listen", "📱 בוט בטלפון", "📥 קליטת התראות", lv, d));

        // WhatsApp
        boolean w4b = appOn(c, "com.whatsapp.w4b"), wa = appOn(c, "com.whatsapp");
        l.add(new Item("w4b", "💬 וואטסאפ", "💼 WhatsApp Business", w4b ? 0 : bot ? 2 : 1, w4b ? "מותקן ופעיל" : "לא מותקן או מושבת"));
        l.add(new Item("wa", "💬 וואטסאפ", "💬 WhatsApp", wa ? 0 : -1, wa ? "מותקן ופעיל" : "לא מותקן"));
        boolean acc = WaSendService.enabled(c), up = p.getBoolean("acc_up", false);
        l.add(new Item("acc", "💬 וואטסאפ", "📤 שליחה אוטומטית (נגישות)", !acc ? 1 : up ? 0 : 2,
                !acc ? "כבוי – הודעות רק נכתבות ולא נשלחות, ואין זיהוי בזמן הקלדה" : up ? "פועל · הקלדה אחרונה שנקלטה " + ago(p.getLong("wa_typed_at", 0))
                        : "מופעל בהגדרות אבל לא רץ – כבה והדלק את On IT בהגדרות ← נגישות"));
        l.add(new Item("commit", "💬 וואטסאפ", "📅 תזכורות ופגישות מהצ'אט", commit ? 0 : -1,
                commit ? (ChatCommit.typingOn(c) ? "פועל · גם בזמן הקלדה" : "פועל") : "כבוי"));

        // the phone
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        boolean notif = nm == null || nm.areNotificationsEnabled();
        l.add(new Item("notif", "⚙️ הטלפון", "📣 התראות של On IT", notif ? 0 : 2, notif ? "מותרות" : "חסומות – לא תקבל התראות, תזכורות ואזהרות"));
        PowerManager pm = c.getSystemService(PowerManager.class);
        boolean bat = pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
        ActivityManager am = c.getSystemService(ActivityManager.class);
        boolean restricted = am != null && am.isBackgroundRestricted();
        l.add(new Item("battery", "⚙️ הטלפון", "🔋 סוללה ועבודה ברקע", restricted ? (need ? 2 : 1) : bat ? 0 : 1,
                restricted ? "On IT חסום ברקע – הבוט לא יענה. הגדרות ← סוללה ← ללא הגבלה" : bat ? "ללא הגבלה" : "מוגבל – הטלפון עלול לעצור את הבוט ברקע"));
        boolean net = false;
        try {
            android.net.ConnectivityManager cm = c.getSystemService(android.net.ConnectivityManager.class);
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            net = nc != null && nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception ignored) { }
        l.add(new Item("net", "⚙️ הטלפון", "🌐 אינטרנט", net ? 0 : 1, net ? "מחובר" : "אין חיבור תקין"));

        // the cloud
        Sync.ensure(c);
        boolean cloud = Sync.on() && Cloud.user() != null;
        l.add(new Item("cloud", "☁️ ענן", "☁️ חיבור לענן", cloud ? 0 : 1, cloud ? "מחובר" : Sync.whyOff()));
        String cj = p.getString("wd_cloud", null);
        if (cloud && cj != null) try {
            JSONArray a = new JSONArray(cj);
            for (int i = 0; i < a.length(); i++) {
                JSONObject b = a.getJSONObject(i);
                boolean on = b.optBoolean("on"), tok = b.optBoolean("tokenOk");
                l.add(new Item("meta:" + b.optString("pid"), "☁️ ענן", "🤖 " + (b.optString("name").isEmpty() ? "בוט השירות (Meta)" : b.optString("name")),
                        !on ? -1 : tok ? 0 : 2,
                        (b.optString("phone").isEmpty() ? "" : b.optString("phone") + " · ") + (!on ? "כבוי" : tok ? "מחובר ל-Meta" : "החיבור ל-Meta נכשל: " + b.optString("err"))
                                + " · הודעה אחרונה " + ago(b.optLong("lastIn")) + " · נבדק " + ago(p.getLong("wd_cloud_at", 0))));
            }
        } catch (Exception ignored) { }
        return l;
    }

    // ------------------------------------------------------------------ running a check

    /** Posts a silent notification; the listener notes it (nl_self). The result is read by scan() a few seconds later. */
    static void selfTest(Context c) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("selftest", "בדיקת קליטה", NotificationManager.IMPORTANCE_MIN));
            android.os.Bundle ex = new android.os.Bundle();
            ex.putBoolean("onit_selftest", true);
            sp(c).edit().putLong("wd_selftest_at", System.currentTimeMillis()).apply();
            nm.notify(889001, new Notification.Builder(c, "selftest").setSmallIcon(android.R.drawable.ic_popup_sync)
                    .setContentTitle("🧪 בדיקת קליטה של On IT").setContentText("נמחקת לבד").addExtras(ex).setAutoCancel(true).build());
            new Handler(Looper.getMainLooper()).postDelayed(() -> { try { nm.cancel(889001); } catch (Exception ignored) { } }, 4000);
        } catch (Throwable ignored) { }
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
        } catch (Throwable ignored) { }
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
            try { judge(c); } catch (Throwable ignored) { }
            if (done != null) done.run();
        }, 9000);
    }

    /** Something was just cut off (the listener, the accessibility service): check soon, alert if it did not come back. */
    static void soon(Context c0) {
        final Context c = c0.getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(() -> run(c, null), 45_000);
    }

    /** The verdict: saves it and alerts when something broke (again every 3 hours while it stays broken). */
    static void judge(Context c) {
        List<Item> l = scan(c);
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
        nm.createNotificationChannel(new NotificationChannel(CH, "התראות תקלה בבוטים ובאוטומציות", NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open = PendingIntent.getActivity(c, NID, new Intent(c, BotHealthActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (bad.isEmpty()) {
            nm.cancel(NID);
            if (!was.isEmpty()) try {
                nm.notify(NID + 1, new Notification.Builder(c, CH).setSmallIcon(android.R.drawable.ic_dialog_info)
                        .setContentTitle("✅ הבוטים והאוטומציות חזרו לעבוד").setContentIntent(open).setAutoCancel(true)
                        .setTimeoutAfter(30 * 60_000L).setOnlyAlertOnce(true).build());
            } catch (SecurityException ignored) { }
            return;
        }
        if (!fresh && now - p.getLong("wd_alerted", 0) < 3 * 3600_000L) return;
        p.edit().putLong("wd_alerted", now).apply();
        StringBuilder b = new StringBuilder();
        for (Item i : bad) b.append("⛔ ").append(i.title).append(" – ").append(i.detail).append('\n');
        Item first = bad.get(0);
        Intent fix = fixIntent(c, first.key);
        Notification.Builder n = new Notification.Builder(c, CH).setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(bad.size() == 1 ? "⚠️ תקלה: " + first.title : "⚠️ " + bad.size() + " תקלות בבוטים ובאוטומציות")
                .setContentText(first.detail)
                .setStyle(new Notification.BigTextStyle().bigText(b.toString().trim() + "\nהבוט / הוואטסאפ לא יעבדו כראוי עד התיקון."))
                .setContentIntent(open).setCategory(Notification.CATEGORY_ERROR).setPriority(Notification.PRIORITY_HIGH).setAutoCancel(true)
                .addAction(0, "🎛️ לוח בקרה", open);
        if (fix != null) n.addAction(0, "🔧 תקן", PendingIntent.getActivity(c, NID + 2, fix.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        try { nm.notify(NID, n.build()); } catch (SecurityException ignored) { }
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
