package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * \uD83E\uDE7A The bots at a glance: what works and what does not, with an on/off switch or a "fix" for each \u2013
 * the phone bot (WhatsApp Business), notification access, battery, the cloud service bot (Meta), auto-send, chat reminders, read aloud.
 */
public class BotHealthActivity extends Activity {
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Sync.ensure(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.CANVAS);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.text(this, "\uD83E\uDE7A \u05DE\u05E6\u05D1 \u05D4\u05D1\u05D5\u05D8\u05D9\u05DD", 22, Theme.TEXT_PRIMARY, true), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView again = chip("\uD83D\uDD04 \u05D1\u05D3\u05D5\u05E7 \u05E9\u05D5\u05D1", v -> check());
        top.addView(again);
        root.addView(top);
        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        check();
    }

    private TextView chip(String s, View.OnClickListener l) {
        TextView t = Ui.text(this, s, 15, Theme.TEXT_PRIMARY, true);
        t.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        t.setBackground(Theme.shape(Theme.SURFACE_RAISED, 14, this));
        t.setOnClickListener(l);
        return t;
    }

    /** One line: state icon, title, detail \u2013 and a switch / fix on the side. */
    private void row(String state, String title, String detail, String action, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        r.setBackground(Theme.shape(Theme.SURFACE, 14, this));
        TextView ic = Ui.text(this, state, 24, Theme.TEXT_PRIMARY, false);
        ic.setPadding(0, 0, Ui.dp(this, 10), 0);
        r.addView(ic);
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.text(this, title, 16, Theme.TEXT_PRIMARY, true));
        if (detail != null && !detail.isEmpty()) tx.addView(Ui.text(this, detail, 13, Theme.TEXT_SECONDARY, false));
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));
        if (action != null) r.addView(chip(action, l));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 8);
        list.addView(r, lp);
    }

    private void head(String s) {
        TextView t = Ui.text(this, s, 14, Theme.MINT, true);
        t.setPadding(0, Ui.dp(this, 16), 0, 0);
        list.addView(t);
    }

    private static String ago(long t) {
        if (t <= 0) return "\u05D0\u05E3 \u05E4\u05E2\u05DD";
        long m = (System.currentTimeMillis() - t) / 60_000L;
        return m < 1 ? "\u05E2\u05DB\u05E9\u05D9\u05D5" : m < 60 ? "\u05DC\u05E4\u05E0\u05D9 " + m + " \u05D3\u05E7'" : m < 1440 ? "\u05DC\u05E4\u05E0\u05D9 " + m / 60 + " \u05E9\u05E2'" : "\u05DC\u05E4\u05E0\u05D9 " + m / 1440 + " \u05D9\u05DE\u05D9\u05DD";
    }

    private boolean installed(String pkg) {
        try { getPackageManager().getPackageInfo(pkg, 0); return true; } catch (Exception e) { return false; }
    }

    private void check() {
        list.removeAllViews();
        android.content.SharedPreferences sp = CallLogger.prefs(this);
        boolean listen = false;
        String l = android.provider.Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        if (l != null && l.contains(getPackageName())) listen = true;

        head("\uD83E\uDD16 \u05D1\u05D5\u05D8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u2013 WhatsApp Business");
        boolean on = WaBot.on(this);
        row(on ? "\u2705" : "\u26D4", "\u05D4\u05D1\u05D5\u05D8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF", on ? (WaBot.redirect(this) ? "\u05E4\u05E2\u05D9\u05DC \u2013 \u05DE\u05E4\u05E0\u05D4 \u05DC\u05D1\u05D5\u05D8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA" : "\u05E4\u05E2\u05D9\u05DC \u2013 \u05E4\u05D5\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D1\u05E2\u05E6\u05DE\u05D5")
                + ("all".equals(sp.getString("bot_who", "clients")) ? " \u00B7 \u05DC\u05DB\u05DC \u05DE\u05D9 \u05E9\u05DB\u05D5\u05EA\u05D1" : " \u00B7 \u05E8\u05E7 \u05DC\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4") : "\u05DB\u05D1\u05D5\u05D9",
                on ? "\u05DB\u05D1\u05D4" : "\u05D4\u05E4\u05E2\u05DC", v -> { sp.edit().putBoolean("bot_on", !WaBot.on(this)).apply(); check(); });
        row(listen ? "\u2705" : "\u26D4", "\u05D2\u05D9\u05E9\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA", listen ? "On IT \u05E8\u05D5\u05D0\u05D4 \u05D0\u05EA \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D4\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4" : "\u05D1\u05DC\u05D9 \u05D6\u05D4 \u05D4\u05D1\u05D5\u05D8 \u05DC\u05D0 \u05E8\u05D5\u05D0\u05D4 \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA",
                listen ? null : "\u05EA\u05E7\u05DF", v -> startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")));
        long any = sp.getLong("nl_any", 0);
        row(any > 0 ? "\u2705" : "\u26A0\uFE0F", "\u05E7\u05DC\u05D9\u05D8\u05EA \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u2013 \u05D1\u05D3\u05D9\u05E7\u05D4 \u05E2\u05E6\u05DE\u05D9\u05EA",
                "\u05D4\u05EA\u05E8\u05D0\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 \u05E9\u05E0\u05E7\u05DC\u05D8\u05D4 (\u05DE\u05DB\u05DC \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4): " + ago(any) + " \u00B7 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4: " + ago(sp.getLong(WaCallListener.KEY_CONNECTED, 0)),
                "\uD83E\uDDEA \u05D1\u05D3\u05D5\u05E7", v -> selfTest());
        boolean conn = sp.getBoolean("wa_listening", true);
        long seenB = sp.getLong("wa_seen_b", 0), seenP = sp.getLong("wa_seen_p", 0);
        row(listen && conn ? "\u2705" : "\u26A0\uFE0F", "\u05E7\u05E8\u05D9\u05D0\u05EA \u05D4\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05D1\u05E4\u05D5\u05E2\u05DC",
                (conn ? "\u05DE\u05D7\u05D5\u05D1\u05E8" : "\u05DE\u05E0\u05D5\u05EA\u05E7 \u05DE\u05D0\u05D6 " + ago(sp.getLong("wa_disconnected", 0))) + " \u00B7 \u05D4\u05EA\u05E8\u05D0\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 \u05DE-Business: " + ago(seenB) + " \u00B7 \u05DE\u05D4\u05E4\u05E8\u05D8\u05D9: " + ago(seenP),
                "\u05D7\u05D1\u05E8 \u05DE\u05D7\u05D3\u05E9", v -> {
                    try { android.service.notification.NotificationListenerService.requestRebind(new android.content.ComponentName(this, WaCallListener.class)); } catch (Throwable ignored) { }
                    android.widget.Toast.makeText(this, "\uD83D\uDD04 \u05E0\u05E9\u05DC\u05D7\u05D4 \u05D1\u05E7\u05E9\u05EA \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DE\u05D7\u05D3\u05E9. \u05D0\u05DD \u05E2\u05D3\u05D9\u05D9\u05DF \u05DC\u05D0 \u05DE\u05D2\u05D9\u05E2: \u05DB\u05D1\u05D4 \u05D5\u05D4\u05D3\u05DC\u05E7 \u05D0\u05EA \"\u05D2\u05D9\u05E9\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA\" \u05DC-On IT", android.widget.Toast.LENGTH_LONG).show();
                    startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
                });
        boolean w4b = installed("com.whatsapp.w4b");
        row(w4b ? "\u2705" : "\u26A0\uFE0F", "WhatsApp Business \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF", w4b ? "\u05DE\u05D5\u05EA\u05E7\u05DF" : "\u05DC\u05D0 \u05DE\u05D5\u05EA\u05E7\u05DF \u2013 \u05D4\u05D1\u05D5\u05D8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05E2\u05D5\u05E0\u05D4 \u05E8\u05E7 \u05DE-Business (\u05D0\u05D5 \u05E9\u05E0\u05D4 \u05D1\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D4\u05D1\u05D5\u05D8)", null, null);
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        boolean bat = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        row(bat ? "\u2705" : "\u26A0\uFE0F", "\u05D7\u05D9\u05E1\u05DB\u05D5\u05DF \u05D1\u05E1\u05D5\u05DC\u05DC\u05D4", bat ? "On IT \u05DC\u05D0 \u05DE\u05D5\u05D2\u05D1\u05DC \u2013 \u05E8\u05E5 \u05D2\u05DD \u05D1\u05E8\u05E7\u05E2" : "\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05E2\u05DC\u05D5\u05DC \u05DC\u05E2\u05E6\u05D5\u05E8 \u05D0\u05EA On IT \u05D1\u05E8\u05E7\u05E2 \u2013 \u05D4\u05D1\u05D5\u05D8 \u05DC\u05D0 \u05D9\u05E2\u05E0\u05D4",
                bat ? null : "\u05EA\u05E7\u05DF", v -> {
                    try { startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + getPackageName()))); }
                    catch (Exception e) { startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
                });
        String last = "";
        for (String e : sp.getString(WaCallListener.KEY_LOG, "").split("\\n\\n")) if (e.contains("\uD83D\uDCBC")) { last = e; break; }
        if (last.isEmpty()) row("\u26A0\uFE0F", "\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 \u05DC-Business", "\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05E7\u05DC\u05D8\u05D4 \u2013 \u05E9\u05DC\u05D7 \u05D4\u05D5\u05D3\u05E2\u05EA \u05D1\u05D3\u05D9\u05E7\u05D4 \u05DE\u05D4\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D4\u05E4\u05E8\u05D8\u05D9", null, null);
        else {
            String when = last.length() > 16 ? last.substring(0, 16) : last;
            String res = last.contains("\u2192") ? last.substring(last.indexOf("\u2192") + 1).trim() : "";
            row(res.contains("\uD83E\uDD16") || res.startsWith("\u05D1\u05D5\u05D8") ? "\u2705" : "\u2139\uFE0F", "\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 \u05DC-Business: " + when, res.replace("\n", " \u00B7 "), "\u05E4\u05E8\u05D8\u05D9\u05DD",
                    v -> WaBot.settings(this, this::check));
        }
        row("\u2699\uFE0F", "\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D4\u05D1\u05D5\u05D8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF", "\u05DE\u05D4 \u05D4\u05D1\u05D5\u05D8 \u05E2\u05D5\u05E9\u05D4, \u05DC\u05DE\u05D9 \u05E2\u05D5\u05E0\u05D4, \u05D4\u05E9\u05DD \u05E9\u05DC\u05DA, \u05D1\u05D3\u05D9\u05E7\u05D4 \u05D5\u05D0\u05D9\u05E4\u05D5\u05E1", "\u05E4\u05EA\u05D7", v -> WaBot.settings(this, this::check));

        head("\u2601\uFE0F \u05D1\u05D5\u05D8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF (\u05DE\u05E1\u05E4\u05E8 Meta)");
        if (!Sync.on() || Cloud.user() == null) row("\u26D4", "\u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E2\u05E0\u05DF", Sync.whyOff() + " \u00B7 \u05D1\u05DC\u05D9 \u05E2\u05E0\u05DF: \u05D0\u05D9\u05DF \u05E7\u05D5\u05DC \u05D8\u05D1\u05E2\u05D9 \u05D1\u05D4\u05E7\u05E8\u05D0\u05D4 \u05D5\u05D0\u05D9\u05DF \u05D6\u05D9\u05D4\u05D5\u05D9 AI", "\u2601\uFE0F \u05E2\u05E0\u05DF",
                v -> startActivity(new Intent(this, CloudActivity.class)));
        else {
            row("\u23F3", "\u05D1\u05D5\u05D3\u05E7 \u05DE\u05D5\u05DC Meta\u2026", "", null, null);
            final int at = list.getChildCount() - 1;
            cloud(null, null, at);
        }

        head("\uD83D\uDD27 \u05E2\u05D5\u05D3");
        boolean auto = WaSendService.enabled(this);
        row(auto ? "\u2705" : "\u26D4", "\u05E9\u05DC\u05D9\u05D7\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", auto ? "On IT \u05DC\u05D5\u05D7\u05E5 \"\u05E9\u05DC\u05D7\" \u05DC\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05E9\u05DC\u05D5" : "\u05DB\u05D1\u05D5\u05D9 \u2013 \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05DE\u05D4\u05E9\u05D1 \u05D1\u05E7\u05D5\u05DC \u05E8\u05E7 \u05E0\u05DB\u05EA\u05D1\u05D5\u05EA",
                auto ? "\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA" : "\u05D4\u05E4\u05E2\u05DC", v -> { if (WaSendService.enabled(this)) startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); else WaSendService.ask(this); });
        boolean cm = ChatCommit.on(this);
        row(cm ? "\u2705" : "\u26D4", "\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05DE\u05D4\u05E6'\u05D0\u05D8", cm ? "\u05E4\u05D5\u05E2\u05DC" : "\u05DB\u05D1\u05D5\u05D9", cm ? "\u05DB\u05D1\u05D4" : "\u05D4\u05E4\u05E2\u05DC",
                v -> { sp.edit().putBoolean("commit_on", !ChatCommit.on(this)).apply(); check(); });
        boolean ty = ChatCommit.typingOn(this) && cm;
        row(ty && auto ? "\u2705" : "\u26D4", "\u05D6\u05D9\u05D4\u05D5\u05D9 \u05EA\u05D5\u05DA \u05DB\u05D3\u05D9 \u05D4\u05E7\u05DC\u05D3\u05D4 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4",
                !auto ? "\u05D3\u05D5\u05E8\u05E9 \u05D0\u05EA \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \"\u05E9\u05DC\u05D9\u05D7\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA\" (\u05E0\u05D2\u05D9\u05E9\u05D5\u05EA)" : !cm ? "\u05DB\u05D1\u05D5\u05D9 \u2013 \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05DE\u05D4\u05E6'\u05D0\u05D8 \u05DB\u05D1\u05D5\u05D9\u05D5\u05EA" : ty ? "\u05DE\u05E6\u05D9\u05E2 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA / \u05E4\u05D2\u05D9\u05E9\u05D4 \u05DB\u05E9\u05D0\u05EA\u05D4 \u05DB\u05D5\u05EA\u05D1 \u05D0\u05D5 \u05DE\u05DB\u05EA\u05D9\u05D1 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u00B7 \u05D4\u05E7\u05DC\u05D3\u05D4 \u05E0\u05E7\u05DC\u05D8\u05D4 \u05DC\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4: " + (sp.getLong("wa_typed_at", 0) == 0 ? "\u05D0\u05E3 \u05E4\u05E2\u05DD (\u05DB\u05D1\u05D4 \u05D5\u05D4\u05D3\u05DC\u05E7 \u05D0\u05EA On IT \u05D1\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u2190 \u05E0\u05D2\u05D9\u05E9\u05D5\u05EA)" : android.text.format.DateUtils.getRelativeTimeSpanString(sp.getLong("wa_typed_at", 0))) : "\u05DB\u05D1\u05D5\u05D9",
                !auto ? "\u05D4\u05E4\u05E2\u05DC" : ChatCommit.typingOn(this) ? "\u05DB\u05D1\u05D4" : "\u05D4\u05E4\u05E2\u05DC",
                v -> { if (!WaSendService.enabled(this)) { sp.edit().putBoolean("commit_typing", true).putBoolean("commit_on", true).apply(); WaSendService.ask(this); }
                       else { sp.edit().putBoolean("commit_typing", !ChatCommit.typingOn(this)).apply(); if (ChatCommit.typingOn(this)) sp.edit().putBoolean("commit_on", true).apply(); check(); } });
        row("\uD83D\uDD0A", "\u05D4\u05E7\u05E8\u05D0\u05EA \u05EA\u05D2\u05D5\u05D1\u05D5\u05EA", Speak.MODES[Speak.mode(this)] + " \u00B7 " + Speak.voiceName(this), "\u05E9\u05E0\u05D4", v -> Speak.choose(this));
    }

    /** Posts a notification and checks that On IT's listener received it. */
    private void selfTest() {
        final long t0 = System.currentTimeMillis();
        android.app.NotificationManager nm = getSystemService(android.app.NotificationManager.class);
        nm.createNotificationChannel(new android.app.NotificationChannel("selftest", "\u05D1\u05D3\u05D9\u05E7\u05EA \u05E7\u05DC\u05D9\u05D8\u05D4", android.app.NotificationManager.IMPORTANCE_LOW));
        Bundle ex = new Bundle();
        ex.putBoolean("onit_selftest", true);
        try {
            nm.notify(889001, new android.app.Notification.Builder(this, "selftest").setSmallIcon(android.R.drawable.ic_popup_sync)
                    .setContentTitle("\uD83E\uDDEA \u05D1\u05D3\u05D9\u05E7\u05EA \u05E7\u05DC\u05D9\u05D8\u05D4 \u05E9\u05DC On IT").setContentText("\u05D0\u05E4\u05E9\u05E8 \u05DC\u05DE\u05D7\u05D5\u05E7").addExtras(ex).setAutoCancel(true).build());
        } catch (SecurityException e) { android.widget.Toast.makeText(this, "\u26D4 \u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05D4 \u05DC\u05D4\u05E6\u05D9\u05D2 \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05DC-On IT", android.widget.Toast.LENGTH_LONG).show(); return; }
        android.widget.Toast.makeText(this, "\uD83E\uDDEA \u05D1\u05D5\u05D3\u05E7\u2026", android.widget.Toast.LENGTH_SHORT).show();
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            nm.cancel(889001);
            boolean ok = CallLogger.prefs(this).getLong("nl_self", 0) >= t0;
            new android.app.AlertDialog.Builder(this).setTitle(ok ? "\u2705 \u05D4\u05E7\u05DC\u05D9\u05D8\u05D4 \u05E2\u05D5\u05D1\u05D3\u05EA" : "\u26D4 On IT \u05DC\u05D0 \u05E7\u05D5\u05DC\u05D8 \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA")
                    .setMessage(ok ? "On IT \u05E7\u05D5\u05DC\u05D8 \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA. \u05D0\u05DD \u05D4\u05D1\u05D5\u05D8 \u05DC\u05D0 \u05E2\u05D5\u05E0\u05D4 \u2013 \u05D4\u05D4\u05EA\u05E8\u05D0\u05D4 \u05E9\u05DC WhatsApp Business \u05DC\u05D0 \u05D4\u05D5\u05E4\u05D9\u05E2\u05D4 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF (\u05DE\u05D5\u05E9\u05EA\u05E7\u05EA, \u05D0\u05D5 \u05E9\u05D4\u05E6'\u05D0\u05D8 \u05D4\u05D9\u05D4 \u05E4\u05EA\u05D5\u05D7 \u05E2\u05DC \u05D4\u05DE\u05E1\u05DA), \u05D0\u05D5 \u05E9\u05D4\u05D1\u05D5\u05D8 \u05D1\u05D7\u05E8 \u05DC\u05D0 \u05DC\u05E2\u05E0\u05D5\u05EA \u2013 \u05E8\u05D0\u05D4 \"\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D4\u05D1\u05D5\u05D8\" \u2190 \u05D1\u05D3\u05D9\u05E7\u05D4."
                            : "\u05D4\u05D4\u05E8\u05E9\u05D0\u05D4 \u05E7\u05D9\u05D9\u05DE\u05EA, \u05D0\u05D1\u05DC \u05D0\u05E0\u05D3\u05E8\u05D5\u05D0\u05D9\u05D3 \u05DC\u05D0 \u05DE\u05E2\u05D1\u05D9\u05E8 \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05DC-On IT (\u05E7\u05D5\u05E8\u05D4 \u05D0\u05D7\u05E8\u05D9 \u05E2\u05D3\u05DB\u05D5\u05DF).\n\n\u05DC\u05EA\u05D9\u05E7\u05D5\u05DF: \u05D1\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05E9\u05E0\u05E4\u05EA\u05D7\u05D5\u05EA \u2013 \u05DB\u05D1\u05D4 \u05D0\u05EA On IT \u05D1\"\u05D2\u05D9\u05E9\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA\", \u05D4\u05D3\u05DC\u05E7 \u05E9\u05D5\u05D1, \u05D5\u05D7\u05D6\u05D5\u05E8 \u05DC\u05DC\u05D7\u05D5\u05E5 \"\uD83E\uDDEA \u05D1\u05D3\u05D5\u05E7\".\n\u05D1\u05E1\u05DE\u05E1\u05D5\u05E0\u05D2: \u05D2\u05DD \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u2190 \u05E1\u05D5\u05DC\u05DC\u05D4 \u2190 On IT \u2190 \"\u05DC\u05DC\u05D0 \u05D4\u05D2\u05D1\u05DC\u05D4\".")
                    .setPositiveButton(ok ? "\u05E1\u05D2\u05D5\u05E8" : "\u05E4\u05EA\u05D7 \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA", (d, w) -> { if (!ok) startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); })
                    .setOnDismissListener(d -> check()).show();
        }, 2500);
    }

    /** The cloud bots, from the server (and switching one on/off). */
    private void cloud(final String pid, final Boolean turnOn, final int at) {
        try {
            java.util.Map<String, Object> m = new java.util.HashMap<>();
            m.put("kind", pid == null ? "bothealth" : "bottoggle");
            m.put("text", "health");
            if (pid != null) { m.put("q", pid); m.put("type", Boolean.TRUE.equals(turnOn) ? "on" : "off"); }
            m.put("by", Cloud.user().getUid());
            m.put("at", System.currentTimeMillis());
            Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
                final com.google.firebase.firestore.ListenerRegistration[] reg = new com.google.firebase.firestore.ListenerRegistration[1];
                reg[0] = ref.addSnapshotListener((d, err) -> {
                    if (d == null || d.getString("status") == null) return;
                    if (reg[0] != null) reg[0].remove();
                    ref.delete();
                    if (isFinishing()) return;
                    showCloud(d.getString("status"), d.getString("error"), d.getString("healthJson"), at);
                });
            }).addOnFailureListener(e -> showCloud("error", e.getMessage(), null, at));
        } catch (Exception e) { showCloud("error", e.getMessage(), null, at); }
    }

    private void showCloud(String st, String err, String json, int at) {
        if (at < list.getChildCount()) list.removeViewAt(at);
        int before = list.getChildCount();
        java.util.List<View> rows = new java.util.ArrayList<>();
        // draw into the list, then move the new rows to where the "checking\u2026" row was
        if (!"done".equals(st)) row("\u26A0\uFE0F", "\u05D1\u05D5\u05D8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF", "\u05DC\u05D0 \u05E0\u05D1\u05D3\u05E7: " + ("only managers".equals(err) ? "\u05E8\u05E7 \u05DE\u05E0\u05D4\u05DC\u05D9\u05DD" : err), null, null);
        else try {
            JSONArray a = new JSONArray(json == null ? "[]" : json);
            if (a.length() == 0) row("\u2139\uFE0F", "\u05D1\u05D5\u05D8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF", "\u05D0\u05D9\u05DF \u05D1\u05D5\u05D8 \u05E2\u05E0\u05DF \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC\u05D0\u05E8\u05D2\u05D5\u05DF", null, null);
            for (int i = 0; i < a.length(); i++) {
                final JSONObject b = a.getJSONObject(i);
                boolean ok = b.optBoolean("on") && b.optBoolean("tokenOk");
                String detail = (b.optString("phone").isEmpty() ? "" : b.optString("phone") + " \u00B7 ")
                        + (b.optBoolean("on") ? "\u05E4\u05E2\u05D9\u05DC" : "\u05DB\u05D1\u05D5\u05D9")
                        + (b.optBoolean("tokenOk") ? " \u00B7 \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC-Meta \u05EA\u05E7\u05D9\u05DF" : " \u00B7 \u26A0\uFE0F \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC-Meta \u05E0\u05DB\u05E9\u05DC: " + b.optString("err"))
                        + (b.optString("quality").isEmpty() ? "" : " \u00B7 \u05D0\u05D9\u05DB\u05D5\u05EA: " + b.optString("quality"))
                        + " \u00B7 \u05D4\u05D5\u05D3\u05E2\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 \u05E0\u05DB\u05E0\u05E1\u05D4: " + ago(b.optLong("lastIn"));
                final String pid = b.optString("pid");
                final boolean isOn = b.optBoolean("on");
                row(ok ? "\u2705" : "\u26D4", "\uD83E\uDD16 " + (b.optString("name").isEmpty() ? "\u05D1\u05D5\u05D8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA" : b.optString("name")), detail, isOn ? "\u05DB\u05D1\u05D4" : "\u05D4\u05E4\u05E2\u05DC",
                        v -> { row("\u23F3", "\u05DE\u05E2\u05D3\u05DB\u05DF\u2026", "", null, null); cloud(pid, !isOn, list.getChildCount() - 1); });
            }
        } catch (Exception e) { row("\u26A0\uFE0F", "\u05D1\u05D5\u05D8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF", "\u05EA\u05E9\u05D5\u05D1\u05D4 \u05DC\u05D0 \u05DE\u05D5\u05D1\u05E0\u05EA", null, null); }
        for (int i = before; i < list.getChildCount(); i++) rows.add(list.getChildAt(i));
        for (View v : rows) list.removeView(v);
        for (int i = 0; i < rows.size(); i++) list.addView(rows.get(i), Math.min(at + i, list.getChildCount()));
    }
}
