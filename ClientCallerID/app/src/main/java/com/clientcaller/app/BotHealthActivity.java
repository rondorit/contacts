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
        if (!Modules.gate(this, Modules.BOT)) return;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.CANVAS);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.text(this, "\uD83C\uDF9B\uFE0F \u05DC\u05D5\u05D7 \u05D1\u05E7\u05E8\u05D4 \u2013 \u05D1\u05D5\u05D8\u05D9\u05DD", 22, Theme.TEXT_PRIMARY, true), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView again = chip("\uD83D\uDD04 \u05D1\u05D3\u05D5\u05E7 \u05E2\u05DB\u05E9\u05D9\u05D5", v -> runNow());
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

    /** A full check now (self-test + Meta), then the screen again. */
    private void runNow() {
        android.widget.Toast.makeText(this, "\uD83D\uDD04 \u05D1\u05D5\u05D3\u05E7 \u05D4\u05DB\u05D5\u05DC\u2026 (\u05DB-10 \u05E9\u05E0\u05D9\u05D5\u05EA)", android.widget.Toast.LENGTH_SHORT).show();
        Watchdog.cloudCheck(this, true);
        Watchdog.run(this, () -> { if (!isFinishing()) check(); });
    }

    private static int color(int level) {
        return level == 0 ? Theme.MINT : level == 1 ? Theme.WARNING : level == 2 ? Theme.DANGER : Theme.TEXT_TERTIARY;
    }

    private static String word(int level) {
        return level == 0 ? "\u05EA\u05E7\u05D9\u05DF" : level == 1 ? "\u05D0\u05D6\u05D4\u05E8\u05D4" : level == 2 ? "\u05EA\u05E7\u05DC\u05D4" : "\u05DB\u05D1\u05D5\u05D9";
    }

    /** A round gauge: how much of what is switched on works. */
    private static final class Gauge extends View {
        float part; int col; String big, small;
        final android.graphics.Paint pa = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Gauge(android.content.Context c) { super(c); }
        @Override protected void onDraw(android.graphics.Canvas cv) {
            float w = getWidth(), h = getHeight(), s = Math.min(w, h), st = s * 0.09f;
            android.graphics.RectF r = new android.graphics.RectF((w - s) / 2 + st, (h - s) / 2 + st, (w + s) / 2 - st, (h + s) / 2 - st);
            pa.setStyle(android.graphics.Paint.Style.STROKE); pa.setStrokeWidth(st); pa.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            pa.setColor(Theme.HAIRLINE); cv.drawArc(r, 135, 270, false, pa);
            pa.setColor(col); cv.drawArc(r, 135, Math.max(2, 270 * part), false, pa);
            pa.setStyle(android.graphics.Paint.Style.FILL); pa.setTextAlign(android.graphics.Paint.Align.CENTER);
            pa.setTextSize(s * 0.24f); pa.setFakeBoldText(true); pa.setColor(Theme.TEXT_PRIMARY);
            cv.drawText(big, w / 2, h / 2 + s * 0.06f, pa);
            pa.setTextSize(s * 0.11f); pa.setFakeBoldText(false); pa.setColor(col);
            cv.drawText(small, w / 2, h / 2 + s * 0.24f, pa);
        }
    }

    /** The dashboard: a gauge per area + a tile per check, the routine check's timing. */
    private void dashboard() {
        final android.content.SharedPreferences sp = CallLogger.prefs(this);
        java.util.List<Watchdog.Item> items = Watchdog.scan(this);
        java.util.LinkedHashMap<String, java.util.List<Watchdog.Item>> groups = new java.util.LinkedHashMap<>();
        for (Watchdog.Item i : items) { if (!groups.containsKey(i.group)) groups.put(i.group, new java.util.ArrayList<>()); groups.get(i.group).add(i); }
        // the gauges
        LinearLayout gs = new LinearLayout(this);
        gs.setPadding(0, Ui.dp(this, 8), 0, 0);
        for (java.util.Map.Entry<String, java.util.List<Watchdog.Item>> e : groups.entrySet()) {
            int on = 0, ok = 0, worst = -1;
            for (Watchdog.Item i : e.getValue()) if (i.level >= 0) { on++; if (i.level == 0) ok++; worst = Math.max(worst, i.level); }
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            Gauge g = new Gauge(this);
            g.part = on == 0 ? 0 : ok / (float) on;
            g.col = color(worst);
            g.big = on == 0 ? "\u2013" : ok + "/" + on;
            g.small = word(worst);
            col.addView(g, new LinearLayout.LayoutParams(Ui.dp(this, 74), Ui.dp(this, 74)));
            TextView t = Ui.text(this, e.getKey(), 12, Theme.TEXT_SECONDARY, true);
            t.setGravity(Gravity.CENTER);
            col.addView(t);
            gs.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        list.addView(gs);
        // the routine check
        int ev = Watchdog.every(this);
        LinearLayout rt = new LinearLayout(this);
        rt.setGravity(Gravity.CENTER_VERTICAL);
        rt.setPadding(0, Ui.dp(this, 10), 0, 0);
        rt.addView(Ui.text(this, "\u23F1\uFE0F \u05D1\u05D3\u05D9\u05E7\u05D4 \u05E9\u05D2\u05E8\u05EA\u05D9\u05EA: " + Watchdog.everyName(ev) + " \u00B7 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 " + Watchdog.ago(sp.getLong("wd_at", 0))
                + (ev > 0 ? " \u00B7 \u05D4\u05EA\u05E8\u05D0\u05D4 \u05DE\u05D9\u05D9\u05D3\u05D9\u05EA \u05D1\u05EA\u05E7\u05DC\u05D4" : ""), 13, Theme.TEXT_SECONDARY, false), new LinearLayout.LayoutParams(0, -2, 1f));
        rt.addView(chip("\u05E9\u05E0\u05D4", v -> {
            String[] names = new String[Watchdog.EVERY.length];
            for (int i = 0; i < names.length; i++) names[i] = Watchdog.everyName(Watchdog.EVERY[i]);
            new android.app.AlertDialog.Builder(this).setTitle("\u23F1\uFE0F \u05D1\u05D3\u05D9\u05E7\u05D4 \u05E9\u05D2\u05E8\u05EA\u05D9\u05EA \u05E9\u05DC \u05D4\u05D1\u05D5\u05D8\u05D9\u05DD").setItems(names, (d, w) -> {
                sp.edit().putInt("wd_every", Watchdog.EVERY[w]).apply();
                Watchdog.schedule(this);
                check();
            }).show();
        }));
        list.addView(rt);
        // the server's watch
        int sa = Watchdog.serverAfter(this);
        boolean cl = Sync.on() && Cloud.user() != null;
        LinearLayout sr = new LinearLayout(this);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        sr.setPadding(0, Ui.dp(this, 6), 0, 0);
        String err = sp.getString("wd_beat_err", "");
        sr.addView(Ui.text(this, "\uD83D\uDEF0\uFE0F \u05D1\u05D3\u05D9\u05E7\u05D4 \u05DE\u05D4\u05E9\u05E8\u05EA: " + (!cl ? "\u05D3\u05D5\u05E8\u05E9 \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E2\u05E0\u05DF" : ev <= 0 ? "\u05DB\u05D1\u05D5\u05D9\u05D4 (\u05D4\u05D1\u05D3\u05D9\u05E7\u05D4 \u05D4\u05E9\u05D2\u05E8\u05EA\u05D9\u05EA \u05DB\u05D1\u05D5\u05D9\u05D4)" : sa <= 0 ? "\u05DB\u05D1\u05D5\u05D9\u05D4"
                : "\u05DE\u05EA\u05E8\u05D9\u05E2 \u05DC\u05DE\u05D7\u05E9\u05D1 / \u05DC\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05D4\u05D0\u05D7\u05E8\u05D9\u05DD \u05D0\u05DD \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D0 \u05DE\u05D3\u05D5\u05D5\u05D7 " + Watchdog.serverName(sa) + " \u00B7 \u05D3\u05D9\u05D5\u05D5\u05D7 \u05D0\u05D7\u05E8\u05D5\u05DF \u05DC\u05E9\u05E8\u05EA " + Watchdog.ago(sp.getLong("wd_beat_ok", 0))
                + (err.isEmpty() || sp.getLong("wd_beat_ok", 0) > 0 ? "" : " \u00B7 \u26A0\uFE0F " + err)), 13, Theme.TEXT_SECONDARY, false), new LinearLayout.LayoutParams(0, -2, 1f));
        sr.addView(chip("\u05E9\u05E0\u05D4", v -> {
            final int[] opts = {60, 90, 180, 0};
            String[] names = new String[opts.length];
            for (int i = 0; i < opts.length; i++) names[i] = Watchdog.serverName(opts[i]);
            new android.app.AlertDialog.Builder(this).setTitle("\uD83D\uDEF0\uFE0F \u05DC\u05D4\u05EA\u05E8\u05D9\u05E2 \u05DB\u05E9\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D0 \u05DE\u05D3\u05D5\u05D5\u05D7")
                    .setItems(names, (d, w) -> { sp.edit().putInt("wd_srv_after", opts[w]).apply(); Watchdog.run(this, null); check(); }).show();
        }));
        list.addView(sr);
        TextView sh = Ui.text(this, "\u05D4\u05E9\u05E8\u05EA \u05D1\u05D5\u05D3\u05E7 \u05DB\u05DC 10 \u05D3\u05E7\u05D5\u05EA. \u05D8\u05DC\u05E4\u05D5\u05DF \u05E9\u05DC\u05D0 \u05D3\u05D9\u05D5\u05D5\u05D7 \u05DE\u05E7\u05D1\u05DC \u05E7\u05D5\u05D3\u05DD \"\u05D4\u05E9\u05DB\u05DE\u05D4\"; \u05D0\u05DD \u05E2\u05D3\u05D9\u05D9\u05DF \u05DC\u05D0 \u05E2\u05D5\u05E0\u05D4 \u2013 \u05D4\u05EA\u05E8\u05D0\u05D4 \u05DC\u05DE\u05D7\u05E9\u05D1 (\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05D4\u05D5\u05D5\u05D1 / \u05D7\u05DC\u05D5\u05E0\u05D5\u05EA), \u05DC\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05D4\u05D0\u05D7\u05E8\u05D9\u05DD \u05E9\u05DC\u05DA \u05D5\u05DC\u05D1\u05E2\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF. \u05EA\u05E7\u05DC\u05D4 \u05E9\u05E0\u05DE\u05E9\u05DB\u05EA 20 \u05D3\u05E7\u05D5\u05EA \u05DE\u05D5\u05E2\u05D1\u05E8\u05EA \u05DC\u05E9\u05DD \u05D2\u05DD \u05DB\u05DF.", 11, Theme.TEXT_TERTIARY, false);
        list.addView(sh);
        // the tiles, two in a row
        LinearLayout line = null;
        int n = 0;
        for (final Watchdog.Item i : items) {
            if (n % 2 == 0) { line = new LinearLayout(this); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = Ui.dp(this, 8); list.addView(line, lp); }
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            android.graphics.drawable.GradientDrawable bg = Theme.shape(Theme.SURFACE, 12, this);
            bg.setStroke(Ui.dp(this, 2), color(i.level));
            tile.setBackground(bg);
            tile.addView(Ui.text(this, i.title, 13, Theme.TEXT_PRIMARY, true));
            tile.addView(Ui.text(this, "\u25CF " + word(i.level), 13, color(i.level), true));
            TextView dt = Ui.text(this, i.detail, 11, Theme.TEXT_SECONDARY, false);
            dt.setMaxLines(3);
            dt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tile.addView(dt);
            final Intent fix = Watchdog.fixIntent(this, i.key);
            if (fix != null && i.level > 0) tile.setOnClickListener(v -> { try { startActivity(fix); } catch (Exception ignored) { Err.log(ignored); } });
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -1, 1f);
            if (n % 2 == 0) tp.setMarginEnd(Ui.dp(this, 8));
            line.addView(tile, tp);
            n++;
        }
        if (n % 2 == 1 && line != null) line.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        TextView hint = Ui.text(this, "\u05E0\u05D2\u05D9\u05E2\u05D4 \u05D1\u05D0\u05E8\u05D9\u05D7 \u05E6\u05D4\u05D5\u05D1 / \u05D0\u05D3\u05D5\u05DD \u05E4\u05D5\u05EA\u05D7\u05EA \u05D0\u05EA \u05D4\u05D4\u05D2\u05D3\u05E8\u05D4 \u05DC\u05EA\u05D9\u05E7\u05D5\u05DF. \u05E4\u05E8\u05D8\u05D9\u05DD \u05D5\u05DE\u05EA\u05D2\u05D9\u05DD \u2013 \u05DC\u05DE\u05D8\u05D4.", 12, Theme.TEXT_TERTIARY, false);
        hint.setPadding(0, Ui.dp(this, 6), 0, 0);
        list.addView(hint);
    }

    private void check() {
        list.removeAllViews();
        android.content.SharedPreferences sp = CallLogger.prefs(this);
        dashboard();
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
                    try { android.service.notification.NotificationListenerService.requestRebind(new android.content.ComponentName(this, WaCallListener.class)); } catch (Throwable ignored) { Err.log(ignored); }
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
        if ("done".equals(st)) Watchdog.saveCloud(this, json);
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
                final boolean locked = b.optBoolean("locked");   // switched off by the platform: only the platform switches it back on
                if (locked) detail = "\uD83D\uDD12 \u05DB\u05D5\u05D1\u05D4 \u05E2\u05DC \u05D9\u05D3\u05D9 On IT \u2013 \u05DC\u05D4\u05E4\u05E2\u05DC\u05D4 \u05DE\u05D7\u05D3\u05E9 \u05E4\u05D5\u05E0\u05D9\u05DD \u05DC-On IT \u00B7 " + detail;
                row(ok ? "\u2705" : "\u26D4", "\uD83E\uDD16 " + (b.optString("name").isEmpty() ? "\u05D1\u05D5\u05D8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA" : b.optString("name")), detail, locked ? null : isOn ? "\u05DB\u05D1\u05D4" : "\u05D4\u05E4\u05E2\u05DC",
                        locked ? null : v -> { row("\u23F3", "\u05DE\u05E2\u05D3\u05DB\u05DF\u2026", "", null, null); cloud(pid, !isOn, list.getChildCount() - 1); });
            }
        } catch (Exception e) { row("\u26A0\uFE0F", "\u05D1\u05D5\u05D8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF", "\u05EA\u05E9\u05D5\u05D1\u05D4 \u05DC\u05D0 \u05DE\u05D5\u05D1\u05E0\u05EA", null, null); }
        for (int i = before; i < list.getChildCount(); i++) rows.add(list.getChildAt(i));
        for (View v : rows) list.removeView(v);
        for (int i = 0; i < rows.size(); i++) list.addView(rows.get(i), Math.min(at + i, list.getChildCount()));
    }
}
