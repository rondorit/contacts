package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CallLog;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * \uD83D\uDCE5 Leads: people who call by themselves for a quote or a service call, referred by a service such as Midrag.
 * A lead is opened from the "who is this?" notification after a call from an unknown number (or by hand), gets a
 * reminder to call back, moves through stages (new \u2192 contacted \u2192 quote sent \u2192 won / lost with a reason), and with one
 * tap becomes a client (its referral source already set, so the commission goes to \uD83E\uDD1D Referrals) with a quote or a
 * service call. Per source: leads, % closed, turnover, what was paid to the source and the cost per closed deal.
 */
final class Leads {
    private Leads() { }

    private static final String KEY = "leads", CH = "leads", LAST_SRC = "lead_last_src", WAIT = "lead_wait_min", LAST_CALL = "lead_last_call";
    static final String[] STAGES = {"new", "contact", "quote", "won", "lost"};
    static final String[] STAGE_HE = {"\uD83C\uDD95 \u05D7\u05D3\u05E9", "\uD83D\uDCDE \u05E0\u05D5\u05E6\u05E8 \u05E7\u05E9\u05E8", "\uD83D\uDCC4 \u05D4\u05E6\u05E2\u05D4 / \u05E1\u05D9\u05D5\u05E8", "\u2705 \u05E0\u05E1\u05D2\u05E8", "\u274C \u05DC\u05D0 \u05E0\u05E1\u05D2\u05E8"};
    static final String[] LOST = {"\u05DE\u05D7\u05D9\u05E8", "\u05DC\u05D0 \u05E2\u05E0\u05D4 / \u05E0\u05E2\u05DC\u05DD", "\u05DC\u05D0 \u05E8\u05DC\u05D5\u05D5\u05E0\u05D8\u05D9 \u05DC\u05EA\u05D7\u05D5\u05DD \u05E9\u05DC\u05D9", "\u05D0\u05D6\u05D5\u05E8 \u05E8\u05D7\u05D5\u05E7", "\u05DB\u05D1\u05E8 \u05E1\u05D2\u05E8 \u05E2\u05DD \u05D0\u05D7\u05E8", "\u05DC\u05D9\u05D3 \u05DB\u05E4\u05D5\u05DC / \u05E9\u05D2\u05D5\u05D9", "\u05D0\u05D7\u05E8"};
    private static final SimpleDateFormat DM = new SimpleDateFormat("dd/MM HH:mm", Locale.ROOT);

    static String stageHe(String s) {
        for (int i = 0; i < STAGES.length; i++) if (STAGES[i].equals(s)) return T.t(STAGE_HE[i]);
        return s;
    }

    static boolean open(JSONObject l) { String s = l.optString("stage"); return !"won".equals(s) && !"lost".equals(s); }

    static JSONArray all(Context c) {
        try { return new JSONArray(CallLogger.prefs(c).getString(KEY, "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    private static void saveAll(Context c, JSONArray a) { CallLogger.prefs(c).edit().putString(KEY, a.toString()).apply(); }

    static JSONObject byId(Context c, String id) {
        JSONArray a = all(c);
        for (int i = 0; i < a.length(); i++) if (id.equals(a.optJSONObject(i).optString("id"))) return a.optJSONObject(i);
        return null;
    }

    /** The newest lead of this number, or null. */
    static JSONObject byPhone(Context c, String phone) {
        String k = ClientStore.key(phone);
        if (k.length() < 7) return null;
        JSONArray a = all(c);
        JSONObject best = null;
        for (int i = 0; i < a.length(); i++) {
            JSONObject l = a.optJSONObject(i);
            if (l != null && k.equals(ClientStore.key(l.optString("phone"))) && (best == null || l.optLong("at") > best.optLong("at"))) best = l;
        }
        return best;
    }

    static void put(Context c, JSONObject l) {
        JSONArray a = all(c), out = new JSONArray();
        boolean found = false;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null) continue;
            if (x.optString("id").equals(l.optString("id"))) { out.put(l); found = true; } else out.put(x);
        }
        if (!found) out.put(l);
        saveAll(c, out);
    }

    static void remove(Context c, String id) {
        JSONArray a = all(c), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!id.equals(a.optJSONObject(i).optString("id"))) out.put(a.optJSONObject(i));
        saveAll(c, out);
    }

    static void stage(Context c, JSONObject l, String st) {
        try {
            if ("new".equals(l.optString("stage")) && !"new".equals(st) && l.optLong("contactAt") == 0) l.put("contactAt", System.currentTimeMillis());
            l.put("stage", st).put("updated", System.currentTimeMillis());
        } catch (Exception ignored) { Err.log(ignored); }
        put(c, l);
    }

    static int waitMin(Context c) { return CallLogger.prefs(c).getInt(WAIT, 30); }

    // ------------------------------------------------------------------ call-back reminder

    private static PendingIntent alarm(Context c, String id) {
        Intent i = new Intent(c, Remind.class).putExtra("id", id);
        return PendingIntent.getBroadcast(c, ("lead" + id).hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void schedule(Context c, JSONObject l) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        am.cancel(alarm(c, l.optString("id")));
        if (!"new".equals(l.optString("stage")) || waitMin(c) <= 0) return;
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, l.optLong("at") + waitMin(c) * 60_000L, alarm(c, l.optString("id")));
    }

    static void channel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CH) == null) nm.createNotificationChannel(new NotificationChannel(CH, T.t("\u05DC\u05D9\u05D3\u05D9\u05DD"), NotificationManager.IMPORTANCE_HIGH));
    }

    static PendingIntent openLead(Context c, String id) {
        Intent i = new Intent(c, Board.class).putExtra("lead", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, ("leadopen" + id).hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    public static class Remind extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent in) {
            JSONObject l = byId(c, String.valueOf(in.getStringExtra("id")));
            if (l == null || !"new".equals(l.optString("stage"))) return;
            channel(c);
            String who = l.optString("name").isEmpty() ? ClientStore.pretty(l.optString("phone")) : l.optString("name");
            Intent call = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + l.optString("phone"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pc = PendingIntent.getActivity(c, ("leadcall" + l.optString("id")).hashCode(), call, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n = new Notification.Builder(c, CH).setSmallIcon(android.R.drawable.sym_call_outgoing)
                    .setContentTitle("\uD83D\uDCE5 " + T.t("\u05DC\u05D9\u05D3 \u05DE\u05DE\u05EA\u05D9\u05DF: ") + who)
                    .setContentText((l.optString("src").isEmpty() ? "" : l.optString("src") + " \u00B7 ") + T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D7\u05D6\u05E8\u05EA \u05D0\u05DC\u05D9\u05D5") + " (" + DM.format(new Date(l.optLong("at"))) + ")")
                    .setContentIntent(openLead(c, l.optString("id"))).setAutoCancel(true)
                    .addAction(new Notification.Action.Builder(null, "\uD83D\uDCDE " + T.t("\u05D7\u05D9\u05D9\u05D2"), pc).build()).build();
            c.getSystemService(NotificationManager.class).notify(("lead" + l.optString("id")).hashCode(), n);
        }
    }

    /** After a call: a call (out, or answered in) with a new lead's number moves it to "contacted". */
    static void afterCall(Context c) {
        if (c.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return;
        SharedPreferences p = CallLogger.prefs(c);
        try (Cursor cur = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DURATION},
                null, null, CallLog.Calls.DATE + " DESC")) {
            if (cur == null || !cur.moveToFirst()) return;
            long id = cur.getLong(0);
            if (id <= p.getLong(LAST_CALL, 0)) return;
            p.edit().putLong(LAST_CALL, id).apply();
            int type = cur.getInt(2);
            if (cur.getLong(3) <= 0 || (type != CallLog.Calls.OUTGOING_TYPE && type != CallLog.Calls.INCOMING_TYPE)) return;
            JSONObject l = byPhone(c, cur.getString(1));
            if (l != null && "new".equals(l.optString("stage")) && System.currentTimeMillis() - l.optLong("at") > 2 * 60_000L) {
                stage(c, l, "contact");
                c.getSystemService(NotificationManager.class).cancel(("lead" + l.optString("id")).hashCode());
            }
        } catch (Exception ignored) { Err.log(ignored); }
    }

    // ------------------------------------------------------------------ new lead / lead screen

    static Intent newLead(Context c, String phone) {
        return new Intent(c, Board.class).putExtra("newPhone", phone == null ? "" : phone).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** One stats line per source: leads, closed %, turnover, paid to the source, cost per closed deal. */
    static String stats(Context c, String src, long from) {
        JSONArray a = all(c);
        int n = 0, won = 0, lost = 0;
        List<String> clients = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject l = a.optJSONObject(i);
            if (l == null || !l.optString("src").equalsIgnoreCase(src) || l.optLong("at") < from) continue;
            n++;
            if ("won".equals(l.optString("stage"))) { won++; clients.add(ClientStore.key(l.optString("phone"))); }
            if ("lost".equals(l.optString("stage"))) lost++;
        }
        if (n == 0) return null;
        double turnover = 0;
        for (QuoteDb.Quote q : QuoteDb.get(c).all())
            if ("Approved".equals(q.status) && q.created >= from && clients.contains(ClientStore.key(q.clientPhone)) && !ClientStore.key(q.clientPhone).isEmpty()) turnover += q.net();
        double cost = 0;
        JSONObject s = Referrals.source(c, src);
        if (s != null) for (Referrals.Line ln : Referrals.lines(c, s, from, System.currentTimeMillis())) cost += ln.fee;
        StringBuilder b = new StringBuilder();
        b.append(n).append(T.t(" \u05DC\u05D9\u05D3\u05D9\u05DD \u00B7 ")).append(won).append(T.t(" \u05E0\u05E1\u05D2\u05E8\u05D5"));
        if (won + lost > 0) b.append(" (").append(Math.round(won * 100.0 / (won + lost))).append("%)");
        if (turnover > 0) b.append(" \u00B7 ").append(T.t("\u05DE\u05D7\u05D6\u05D5\u05E8 ")).append(QuoteDb.money(QuoteDb.round(turnover)));
        if (cost > 0) b.append("\n").append(T.t("\u05E2\u05DC\u05D5\u05EA \u05D4\u05DE\u05E7\u05D5\u05E8: ")).append(QuoteDb.money(QuoteDb.round(cost)))
                .append(won > 0 ? " \u00B7 " + T.t("\u05DC\u05E2\u05E1\u05E7\u05D4 \u05E9\u05E0\u05E1\u05D2\u05E8\u05D4: ") + QuoteDb.money(QuoteDb.round(cost / won)) : "");
        return b.toString();
    }

    public static class Board extends Activity {
        private LinearLayout page;
        private int filter = 0;   // 0 open, 1 won, 2 lost, 3 all
        private String srcFilter = "";

        @Override
        protected void onCreate(Bundle b) {
            super.onCreate(b);
            Theme.applyWindow(this);
            page = new LinearLayout(this);
            page.setOrientation(LinearLayout.VERTICAL);
            page.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 60));
            ScrollView sv = new ScrollView(this);
            sv.addView(page);
            setContentView(sv);
            He.rtl(this);
            handle(getIntent());
        }

        @Override
        protected void onNewIntent(Intent in) { super.onNewIntent(in); handle(in); }

        @Override
        protected void onResume() { super.onResume(); if (shown == null) list(); }

        private String shown;

        private void handle(Intent in) {
            if (in.hasExtra("newPhone")) { String p = in.getStringExtra("newPhone"); in.removeExtra("newPhone"); create(p); return; }
            if (in.hasExtra("lead")) { String id = in.getStringExtra("lead"); in.removeExtra("lead"); JSONObject l = byId(this, id); if (l != null) { one(l); return; } }
            list();
        }

        private LinearLayout.LayoutParams gap(int top) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(this, top);
            return lp;
        }

        private LinearLayout row(Button... bs) {
            LinearLayout r = new LinearLayout(this);
            for (Button bt : bs) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMarginEnd(Ui.dp(this, 3));
                r.addView(bt, lp);
            }
            return r;
        }

        private void list() {
            shown = null;
            page.removeAllViews();
            page.addView(Theme.header(this, "\uD83D\uDCE5 " + T.t("\u05DC\u05D9\u05D3\u05D9\u05DD")));
            page.addView(Ui.text(this, T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05E9\u05E4\u05E0\u05D5 \u05D1\u05E2\u05E6\u05DE\u05DD \u05DC\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05D0\u05D5 \u05DC\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA, \u05E9\u05D4\u05D5\u05E4\u05E0\u05D5 \u05DE\u05E9\u05D9\u05E8\u05D5\u05EA \u05DB\u05DE\u05D5 \u05DE\u05D9\u05D3\u05E8\u05D2. \u05DC\u05D9\u05D3 \u05E0\u05E4\u05EA\u05D7 \u05DE\u05D4\u05D4\u05EA\u05E8\u05D0\u05D4 \"\u2753 \u05DE\u05D9 \u05D6\u05D4?\" \u05D0\u05D7\u05E8\u05D9 \u05E9\u05D9\u05D7\u05D4 \u05DE\u05DE\u05E1\u05E4\u05E8 \u05DC\u05D0 \u05DE\u05D5\u05DB\u05E8, \u05D0\u05D5 \u05DB\u05D0\u05DF."), 13, Theme.TEXT_SECONDARY, false));
            Button add = Theme.primaryButton(this, "\u2795 " + T.t("\u05DC\u05D9\u05D3 \u05D7\u05D3\u05E9"));
            add.setOnClickListener(v -> create(""));
            page.addView(add, gap(10));

            String[] f = {T.t("\u05E4\u05EA\u05D5\u05D7\u05D9\u05DD"), T.t("\u05E0\u05E1\u05D2\u05E8\u05D5"), T.t("\u05DC\u05D0 \u05E0\u05E1\u05D2\u05E8\u05D5"), T.t("\u05D4\u05DB\u05DC")};
            Button[] fb = new Button[f.length];
            for (int i = 0; i < f.length; i++) {
                final int w = i;
                fb[i] = i == filter ? Theme.primaryButton(this, f[i]) : Theme.secondaryButton(this, f[i]);
                fb[i].setOnClickListener(v -> { filter = w; list(); });
            }
            page.addView(row(fb), gap(10));
            final List<String> srcs = new ArrayList<>();
            JSONArray sa = Referrals.sources(this);
            for (int i = 0; i < sa.length(); i++) srcs.add(sa.optJSONObject(i).optString("name"));
            if (!srcs.isEmpty()) {
                Button sf = Theme.secondaryButton(this, "\uD83E\uDD1D " + (srcFilter.isEmpty() ? T.t("\u05DB\u05DC \u05D4\u05DE\u05E7\u05D5\u05E8\u05D5\u05EA") : srcFilter));
                sf.setOnClickListener(v -> {
                    List<String> it = new ArrayList<>(srcs);
                    it.add(0, T.t("\u05DB\u05DC \u05D4\u05DE\u05E7\u05D5\u05E8\u05D5\u05EA"));
                    new AlertDialog.Builder(this).setItems(it.toArray(new String[0]), (d, w) -> { srcFilter = w == 0 ? "" : srcs.get(w - 1); list(); }).show();
                });
                page.addView(sf, gap(6));
            }

            JSONArray a = all(this);
            List<JSONObject> ls = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) {
                JSONObject l = a.optJSONObject(i);
                if (l == null) continue;
                if (!srcFilter.isEmpty() && !l.optString("src").equalsIgnoreCase(srcFilter)) continue;
                String st = l.optString("stage");
                if (filter == 0 && !open(l) || filter == 1 && !"won".equals(st) || filter == 2 && !"lost".equals(st)) continue;
                ls.add(l);
            }
            java.util.Collections.sort(ls, (x, y) -> Long.compare(y.optLong("at"), x.optLong("at")));
            if (ls.isEmpty()) page.addView(Ui.text(this, T.t("\u05D0\u05D9\u05DF \u05DC\u05D9\u05D3\u05D9\u05DD \u05DB\u05D0\u05DF."), 14, Theme.TEXT_TERTIARY, false), gap(12));
            long now = System.currentTimeMillis();
            for (final JSONObject l : ls) {
                LinearLayout card = Theme.card(this);
                String who = l.optString("name").isEmpty() ? ClientStore.pretty(l.optString("phone")) : l.optString("name") + " \u00B7 " + ClientStore.pretty(l.optString("phone"));
                card.addView(Ui.text(this, ("quote".equals(l.optString("kind")) ? "\uD83D\uDCB0 " : "\uD83D\uDEE0\uFE0F ") + who, 16, Theme.TEXT_PRIMARY, true));
                String sub = stageHe(l.optString("stage")) + (l.optString("src").isEmpty() ? "" : " \u00B7 \uD83E\uDD1D " + l.optString("src")) + " \u00B7 " + DM.format(new Date(l.optLong("at")));
                if (!l.optString("what").isEmpty()) sub += "\n" + l.optString("what");
                if ("lost".equals(l.optString("stage")) && !l.optString("why").isEmpty()) sub += "\n" + T.t("\u05E1\u05D9\u05D1\u05D4: ") + l.optString("why");
                card.addView(Ui.text(this, sub, 13, Theme.TEXT_SECONDARY, false));
                if ("new".equals(l.optString("stage"))) {
                    long m = (now - l.optLong("at")) / 60000;
                    card.addView(Ui.text(this, "\u23F1\uFE0F " + T.t("\u05DE\u05DE\u05EA\u05D9\u05DF ") + (m < 60 ? m + T.t(" \u05D3\u05E7'") : m / 60 + T.t(" \u05E9\u05E2'")), 13, m >= waitMin(this) ? Theme.DANGER : Theme.WARNING, true));
                }
                card.setOnClickListener(v -> one(l));
                page.addView(card, gap(8));
            }

            // per-source picture, this year
            Calendar k = Calendar.getInstance();
            k.set(k.get(Calendar.YEAR), 0, 1, 0, 0, 0);
            boolean head = false;
            List<String> names = new ArrayList<>(srcs);
            if (names.isEmpty()) for (int i = 0; i < a.length(); i++) { String s = a.optJSONObject(i).optString("src"); if (!s.isEmpty() && !names.contains(s)) names.add(s); }
            for (String s : names) {
                String st = stats(this, s, k.getTimeInMillis());
                if (st == null) continue;
                if (!head) { page.addView(Theme.sectionHeader(this, "\uD83D\uDCCA " + T.t("\u05DC\u05E4\u05D9 \u05DE\u05E7\u05D5\u05E8 \u2013 \u05D4\u05E9\u05E0\u05D4"))); head = true; }
                LinearLayout card = Theme.card(this);
                card.addView(Ui.text(this, "\uD83E\uDD1D " + s, 15, Theme.TEXT_PRIMARY, true));
                card.addView(Ui.text(this, st, 13, Theme.TEXT_SECONDARY, false));
                page.addView(card, gap(6));
            }

            Button wait = Theme.secondaryButton(this, "\u23F0 " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DC\u05D7\u05D6\u05D5\u05E8 \u05DC\u05DC\u05D9\u05D3 \u05D7\u05D3\u05E9 \u05D0\u05D7\u05E8\u05D9: ") + (waitMin(this) <= 0 ? T.t("\u05DB\u05D1\u05D5\u05D9") : waitMin(this) + T.t(" \u05D3\u05E7'")));
            wait.setOnClickListener(v -> {
                final int[] opts = {15, 30, 60, 120, 0};
                String[] lb = {"15 " + T.t("\u05D3\u05E7'"), "30 " + T.t("\u05D3\u05E7'"), T.t("\u05E9\u05E2\u05D4"), T.t("\u05E9\u05E2\u05EA\u05D9\u05D9\u05DD"), T.t("\u05DB\u05D1\u05D5\u05D9")};
                new AlertDialog.Builder(this).setItems(lb, (d, w) -> { CallLogger.prefs(this).edit().putInt(WAIT, opts[w]).apply(); list(); }).show();
            });
            page.addView(wait, gap(16));
            Button ref = Theme.secondaryButton(this, "\uD83E\uDD1D " + T.t("\u05DE\u05E7\u05D5\u05E8\u05D5\u05EA, \u05E2\u05DE\u05DC\u05D5\u05EA \u05D5\u05D4\u05EA\u05D7\u05E9\u05D1\u05E0\u05D5\u05EA"));
            ref.setOnClickListener(v -> startActivity(new Intent(this, Referrals.Report.class)));
            page.addView(ref, gap(6));
        }

        private EditText field(LinearLayout box, String hint, String val, int type) {
            EditText e = new EditText(this);
            e.setHint(hint);
            e.setText(val);
            e.setInputType(type);
            e.setBackground(Theme.fieldBg(this));
            e.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            box.addView(e, gap(6));
            return e;
        }

        /** A new lead: number (from the call), name, source, quote / service call, what is asked. */
        private void create(String phone) {
            JSONObject old = phone.isEmpty() ? null : byPhone(this, phone);
            if (old != null && open(old)) { one(old); return; }
            JSONObject l = new JSONObject();
            try {
                l.put("id", Long.toString(System.currentTimeMillis(), 36)).put("at", System.currentTimeMillis()).put("phone", phone)
                        .put("stage", "new").put("kind", "quote").put("src", CallLogger.prefs(this).getString(LAST_SRC, ""));
            } catch (Exception ignored) { Err.log(ignored); }
            edit(l, true);
        }

        private void edit(final JSONObject l, final boolean isNew) {
            shown = l.optString("id");
            page.removeAllViews();
            page.addView(Theme.header(this, "\uD83D\uDCE5 " + (isNew ? T.t("\u05DC\u05D9\u05D3 \u05D7\u05D3\u05E9") : T.t("\u05E2\u05E8\u05D9\u05DB\u05EA \u05DC\u05D9\u05D3"))));
            final EditText ph = field(page, T.t("\u05D8\u05DC\u05E4\u05D5\u05DF"), l.optString("phone"), InputType.TYPE_CLASS_PHONE);
            final EditText nm = field(page, T.t("\u05E9\u05DD"), l.optString("name"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            final EditText city = field(page, T.t("\u05E2\u05D9\u05E8 / \u05DB\u05EA\u05D5\u05D1\u05EA"), l.optString("city"), InputType.TYPE_CLASS_TEXT);
            final EditText what = field(page, T.t("\u05DE\u05D4 \u05DE\u05D1\u05D5\u05E7\u05E9 (\u05DC\u05DE\u05E9\u05DC: \u05D4\u05EA\u05E7\u05E0\u05EA 4 \u05DE\u05E6\u05DC\u05DE\u05D5\u05EA, \u05E8\u05E9\u05EA \u05DC\u05DE\u05E9\u05E8\u05D3)"), l.optString("what"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            final String[] kind = {l.optString("kind", "quote")};
            final Button kq = Theme.secondaryButton(this, ""), kt = Theme.secondaryButton(this, "");
            Runnable kr = () -> {
                kq.setText(("quote".equals(kind[0]) ? "\u2705 " : "") + "\uD83D\uDCB0 " + T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8"));
                kt.setText(("ticket".equals(kind[0]) ? "\u2705 " : "") + "\uD83D\uDEE0\uFE0F " + T.t("\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA"));
            };
            kr.run();
            kq.setOnClickListener(v -> { kind[0] = "quote"; kr.run(); });
            kt.setOnClickListener(v -> { kind[0] = "ticket"; kr.run(); });
            page.addView(row(kq, kt), gap(8));
            final String[] src = {l.optString("src")};
            final Button sb = Theme.secondaryButton(this, "");
            Runnable sr = () -> sb.setText("\uD83E\uDD1D " + T.t("\u05D4\u05D5\u05E4\u05E0\u05D4 \u05E2\"\u05D9: ") + (src[0].isEmpty() ? T.t("\u05DC\u05DC\u05D0") : src[0]));
            sr.run();
            sb.setOnClickListener(v -> {
                JSONArray sa = Referrals.sources(this);
                final List<String> names = new ArrayList<>();
                for (int i = 0; i < sa.length(); i++) names.add(sa.optJSONObject(i).optString("name"));
                List<String> it = new ArrayList<>();
                it.add(T.t("\u05DC\u05DC\u05D0"));
                it.addAll(names);
                it.add("\u2795 " + T.t("\u05DE\u05E7\u05D5\u05E8 \u05D4\u05E4\u05E0\u05D9\u05D4 \u05D7\u05D3\u05E9\u2026"));
                new AlertDialog.Builder(this).setItems(it.toArray(new String[0]), (d, w) -> {
                    if (w == 0) { src[0] = ""; sr.run(); }
                    else if (w == it.size() - 1) Referrals.edit(this, null, n -> { if (n != null) { src[0] = n; sr.run(); } });
                    else { src[0] = names.get(w - 1); sr.run(); }
                }).show();
            });
            page.addView(sb, gap(6));
            final EditText note = field(page, T.t("\u05D4\u05E2\u05E8\u05D5\u05EA"), l.optString("notes"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            Button save = Theme.primaryButton(this, "\uD83D\uDCBE " + T.t("\u05E9\u05DE\u05D5\u05E8"));
            save.setOnClickListener(v -> {
                if (ClientStore.key(ph.getText().toString()).length() < 7 && nm.getText().toString().trim().isEmpty()) { ph.setError(T.t("\u05D7\u05E1\u05E8 \u05D8\u05DC\u05E4\u05D5\u05DF")); return; }
                try {
                    l.put("phone", ph.getText().toString().trim()).put("name", nm.getText().toString().trim()).put("city", city.getText().toString().trim())
                            .put("what", what.getText().toString().trim()).put("kind", kind[0]).put("src", src[0]).put("notes", note.getText().toString().trim())
                            .put("updated", System.currentTimeMillis());
                } catch (Exception ignored) { Err.log(ignored); }
                if (!src[0].isEmpty()) CallLogger.prefs(this).edit().putString(LAST_SRC, src[0]).apply();
                put(this, l);
                schedule(this, l);
                one(l);
            });
            page.addView(save, gap(12));
            Button cancel = Theme.secondaryButton(this, T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"));
            cancel.setOnClickListener(v -> { if (isNew) list(); else one(l); });
            page.addView(cancel, gap(6));
        }

        private void one(final JSONObject l) {
            shown = l.optString("id");
            page.removeAllViews();
            String who = l.optString("name").isEmpty() ? ClientStore.pretty(l.optString("phone")) : l.optString("name");
            page.addView(Theme.header(this, "\uD83D\uDCE5 " + who));
            StringBuilder d = new StringBuilder();
            d.append("\uD83D\uDCDE ").append(ClientStore.pretty(l.optString("phone"))).append("\n");
            d.append("quote".equals(l.optString("kind")) ? "\uD83D\uDCB0 " + T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8") : "\uD83D\uDEE0\uFE0F " + T.t("\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA"));
            if (!l.optString("src").isEmpty()) d.append(" \u00B7 \uD83E\uDD1D ").append(l.optString("src"));
            d.append("\n\uD83D\uDD52 ").append(DM.format(new Date(l.optLong("at"))));
            if (l.optLong("contactAt") > 0) {
                long m = (l.optLong("contactAt") - l.optLong("at")) / 60000;
                d.append(" \u00B7 ").append(T.t("\u05D6\u05DE\u05DF \u05EA\u05D2\u05D5\u05D1\u05D4: ")).append(m < 60 ? m + T.t(" \u05D3\u05E7'") : m / 60 + T.t(" \u05E9\u05E2'"));
            }
            if (!l.optString("city").isEmpty()) d.append("\n\uD83D\uDCCD ").append(l.optString("city"));
            if (!l.optString("what").isEmpty()) d.append("\n\uD83D\uDCDD ").append(l.optString("what"));
            if (!l.optString("notes").isEmpty()) d.append("\n").append(l.optString("notes"));
            if (!l.optString("why").isEmpty()) d.append("\n").append(T.t("\u05E1\u05D9\u05D1\u05D4: ")).append(l.optString("why"));
            page.addView(Ui.text(this, d.toString(), 15, Theme.TEXT_PRIMARY, false));
            page.addView(Ui.text(this, T.t("\u05E9\u05DC\u05D1: ") + stageHe(l.optString("stage")), 16, open(l) ? Theme.WARNING : Theme.MINT, true));

            Button call = Theme.secondaryButton(this, "\uD83D\uDCDE " + T.t("\u05D7\u05D9\u05D9\u05D2"));
            call.setOnClickListener(v -> { try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + l.optString("phone")))); } catch (Exception ignored) { Err.log(ignored); } });
            Button wa = Theme.secondaryButton(this, "\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"));
            wa.setOnClickListener(v -> TeamNames.whatsapp(this, l.optString("phone")));
            Button ed = Theme.secondaryButton(this, "\u270F\uFE0F " + T.t("\u05E2\u05E8\u05D9\u05DB\u05D4"));
            ed.setOnClickListener(v -> edit(l, false));
            page.addView(row(call, wa, ed), gap(10));

            if (open(l)) {
                page.addView(Theme.sectionHeader(this, T.t("\u05D4\u05E2\u05D1\u05E8 \u05DC\u05E9\u05DC\u05D1")));
                List<Button> st = new ArrayList<>();
                for (int i = 1; i <= 2; i++) {
                    final String s = STAGES[i];
                    if (s.equals(l.optString("stage"))) continue;
                    Button bt = Theme.secondaryButton(this, T.t(STAGE_HE[i]));
                    bt.setOnClickListener(v -> { stage(this, l, s); schedule(this, l); one(l); });
                    st.add(bt);
                }
                if (!st.isEmpty()) page.addView(row(st.toArray(new Button[0])), gap(4));
                Button won = Theme.primaryButton(this, "\u2705 " + T.t("\u05D4\u05E4\u05D5\u05DA \u05DC\u05DC\u05E7\u05D5\u05D7 + ") + ("quote".equals(l.optString("kind")) ? T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8") : T.t("\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA")));
                won.setOnClickListener(v -> convert(l));
                page.addView(won, gap(8));
                Button lost = Theme.secondaryButton(this, "\u274C " + T.t("\u05DC\u05D0 \u05E0\u05E1\u05D2\u05E8\u2026"));
                lost.setOnClickListener(v -> {
                    String[] it = new String[LOST.length];
                    for (int i = 0; i < LOST.length; i++) it[i] = T.t(LOST[i]);
                    new AlertDialog.Builder(this).setTitle(T.t("\u05DC\u05DE\u05D4 \u05DC\u05D0 \u05E0\u05E1\u05D2\u05E8?")).setItems(it, (dd, w) -> {
                        try { l.put("why", it[w]); } catch (Exception ignored) { Err.log(ignored); }
                        stage(this, l, "lost");
                        schedule(this, l);
                        one(l);
                    }).show();
                });
                page.addView(lost, gap(6));
            } else {
                Button re = Theme.secondaryButton(this, "\u21A9\uFE0F " + T.t("\u05E4\u05EA\u05D7 \u05DE\u05D7\u05D3\u05E9"));
                re.setOnClickListener(v -> { try { l.remove("why"); } catch (Exception ignored) { Err.log(ignored); } stage(this, l, "contact"); one(l); });
                page.addView(re, gap(10));
                if ("won".equals(l.optString("stage"))) {
                    Button cl = Theme.secondaryButton(this, "\uD83D\uDC64 " + T.t("\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7"));
                    cl.setOnClickListener(v -> {
                        int r = Data.get(this).find(l.optString("phone"));
                        if (r >= 0) startActivity(new Intent(this, DetailActivity.class).putExtra(DetailActivity.EXTRA_ROW, r));
                    });
                    page.addView(cl, gap(6));
                }
            }
            Button del = Theme.secondaryButton(this, "\uD83D\uDDD1\uFE0F " + T.t("\u05DE\u05D7\u05E7 \u05DC\u05D9\u05D3"));
            del.setOnClickListener(v -> new AlertDialog.Builder(this).setMessage(T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05D4\u05DC\u05D9\u05D3?"))
                    .setPositiveButton(T.t("\u05DE\u05D7\u05E7"), (dd, w) -> { remove(this, l.optString("id")); list(); }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show());
            page.addView(del, gap(16));
            Button back = Theme.secondaryButton(this, T.t("\u05DC\u05DB\u05DC \u05D4\u05DC\u05D9\u05D3\u05D9\u05DD"));
            back.setOnClickListener(v -> list());
            page.addView(back, gap(6));
        }

        /** Won: the client (with its referral source), then a quote or a service call. */
        private void convert(JSONObject l) {
            ClientStore s = Data.get(this);
            String phone = l.optString("phone"), name = l.optString("name").isEmpty() ? ClientStore.pretty(phone) : l.optString("name");
            int r = phone.isEmpty() ? -1 : s.find(phone);
            if (r < 0 && !s.headers.isEmpty()) {
                List<String> v = new ArrayList<>();
                for (int c = 0; c < s.headers.size(); c++) v.add("");
                if (s.nameCol >= 0 && s.nameCol < v.size()) v.set(s.nameCol, name);
                if (!s.phoneCols.isEmpty() && s.phoneCols.get(0) < v.size()) v.set(s.phoneCols.get(0), phone);
                r = s.setRow(-1, v);
                Data.recordEdit(this, Data.identity(s, r));
                try { Data.saveEdits(this); } catch (Exception e) { Toast.makeText(this, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show(); }
            }
            if (r >= 0 && !l.optString("src").isEmpty() && Referrals.of(this, r).isEmpty()) Referrals.set(this, r, l.optString("src"), l.optLong("at"));
            stage(this, l, "won");
            schedule(this, l);
            if ("quote".equals(l.optString("kind"))) {
                Intent q = new Intent(this, QuoteActivity.class);
                if (r >= 0) q.putExtra(DetailActivity.EXTRA_ROW, r);
                startActivity(q);
            } else {
                startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_NAME, name).putExtra(TicketActivity.EXTRA_PHONE, phone)
                        .putExtra(TicketActivity.EXTRA_DESC, l.optString("what") + (l.optString("city").isEmpty() ? "" : " \u2013 " + l.optString("city"))));
            }
            if (r < 0) Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05E7\u05D5\u05D1\u05E5 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u2013 \u05D4\u05DC\u05E7\u05D5\u05D7 \u05DC\u05D0 \u05E0\u05D5\u05E1\u05E3 \u05DC\u05E8\u05E9\u05D9\u05DE\u05D4"), Toast.LENGTH_LONG).show();
            one(l);
        }
    }
}
