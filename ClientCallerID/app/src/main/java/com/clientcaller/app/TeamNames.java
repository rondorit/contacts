package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.firestore.DocumentSnapshot;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * "The team's Truecaller": names the team gave to numbers that are neither clients nor phone contacts.
 * Kept in the team cloud (orgs/{org}/names/{number key}) and cached on the phone, so a number one member named
 * is shown with its name when it calls anyone in the team. After a call from an unknown number a notification asks
 * "\u2753 who is this?" (search in Truecaller / Google / WhatsApp, then give it a name).
 */
final class TeamNames {
    private TeamNames() { }

    private static final String CACHE = "team_names", LAST = "who_last_call", ASK = "who_ask", CH = "who";

    static boolean ask(Context c) { return CallLogger.prefs(c).getBoolean(ASK, true); }

    private static JSONObject cache(Context c) {
        try { return new JSONObject(CallLogger.prefs(c).getString(CACHE, "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    /** {n: name, note, byName, at} for this number, or null. */
    static JSONObject get(Context c, String number) {
        String k = ClientStore.key(number);
        return k.length() < 7 ? null : cache(c).optJSONObject(k);
    }

    static String name(Context c, String number) {
        JSONObject o = get(c, number);
        return o == null ? null : o.optString("n", null);
    }

    static boolean cloud() { return Sync.on() && Cloud.user() != null && Cloud.org() != null && !Cloud.org().isEmpty(); }

    /** Reads the team's names from the cloud into the phone's cache. */
    static void refresh(Context c) {
        if (!cloud()) return;
        final Context app = c.getApplicationContext();
        try {
            Cloud.col("names").get().addOnSuccessListener(q -> {
                JSONObject all = new JSONObject();
                for (DocumentSnapshot d : q.getDocuments()) {
                    try {
                        all.put(d.getId(), new JSONObject().put("n", String.valueOf(d.getString("name"))).put("note", d.getString("note") == null ? "" : d.getString("note"))
                                .put("byName", d.getString("byName") == null ? "" : d.getString("byName")).put("by", d.getString("by") == null ? "" : d.getString("by"))
                                .put("num", d.getString("num") == null ? "" : d.getString("num")).put("at", d.getLong("at") == null ? 0 : d.getLong("at")));
                    } catch (Exception ignored) { Err.log(ignored); }
                }
                CallLogger.prefs(app).edit().putString(CACHE, all.toString()).apply();
            });
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** Saves a name for a number: in the team cloud when there is one, and always on this phone. */
    static void save(Context c, String number, String name, String note) {
        String k = ClientStore.key(number);
        if (k.length() < 7) return;
        SharedPreferences p = CallLogger.prefs(c);
        JSONObject all = cache(c);
        try {
            if (name == null || name.trim().isEmpty()) all.remove(k);
            else all.put(k, new JSONObject().put("n", name.trim()).put("note", note == null ? "" : note.trim()).put("byName", Sync.myName())
                    .put("num", number).put("at", System.currentTimeMillis()));
        } catch (Exception ignored) { Err.log(ignored); }
        p.edit().putString(CACHE, all.toString()).apply();
        if (!cloud()) return;
        try {
            if (name == null || name.trim().isEmpty()) { Cloud.col("names").document(k).delete(); return; }
            Map<String, Object> d = new HashMap<>();
            d.put("name", name.trim());
            d.put("note", note == null ? "" : note.trim());
            d.put("num", ClientStore.pretty(number));
            d.put("by", Cloud.user().getUid());
            d.put("byName", Sync.myName());
            d.put("at", System.currentTimeMillis());
            Cloud.col("names").document(k).set(d);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** Recent calls (up to 15) from numbers that are not clients, contacts or named by the team. */
    static List<String[]> unknownCalls(Context c) {
        List<String[]> out = new ArrayList<>();
        if (c.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return out;
        Map<String, String[]> seen = new LinkedHashMap<>();
        ClientStore s = Data.get(c);
        try (Cursor cur = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE},
                null, null, CallLog.Calls.DATE + " DESC")) {
            int n = 0;
            while (cur != null && cur.moveToNext() && n++ < 300 && seen.size() < 15) {
                String num = cur.getString(0);
                String k = ClientStore.key(num);
                if (k.length() < 7 || seen.containsKey(k)) continue;
                if (s.find(num) >= 0 || PhoneContacts.name(c, num) != null) { seen.put(k, null); continue; }
                int t = cur.getInt(1);
                String ic = t == CallLog.Calls.MISSED_TYPE ? "\uD83D\uDCF5" : t == CallLog.Calls.OUTGOING_TYPE ? "\u2197\uFE0F" : "\uD83D\uDCDE";
                seen.put(k, new String[]{num, ic, new SimpleDateFormat("dd/MM HH:mm", Locale.ROOT).format(new Date(cur.getLong(2)))});
            }
        } catch (Exception ignored) { Err.log(ignored); }
        for (String[] v : seen.values()) if (v != null) out.add(v);
        return out;
    }

    /** A few seconds after a call: an incoming / missed call from an unknown number -> "\u2753 who is this?". */
    static void afterCall(Context c) {
        refresh(c);
        if (!ask(c) || c.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return;
        SharedPreferences p = CallLogger.prefs(c);
        try (Cursor cur = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE},
                null, null, CallLog.Calls.DATE + " DESC")) {
            if (cur == null || !cur.moveToFirst()) return;
            long id = cur.getLong(0);
            String num = cur.getString(1);
            int type = cur.getInt(2);
            if (id <= p.getLong(LAST, 0)) return;
            p.edit().putLong(LAST, id).apply();
            if (System.currentTimeMillis() - cur.getLong(3) > 10 * 60_000L) return;
            if (type != CallLog.Calls.INCOMING_TYPE && type != CallLog.Calls.MISSED_TYPE) return;
            if (ClientStore.key(num).length() < 7) return;
            if (Data.get(c).find(num) >= 0 || PhoneContacts.name(c, num) != null || Leads.byPhone(c, num) != null) return;
            JSONObject team = get(c, num);
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm.getNotificationChannel(CH) == null)
                nm.createNotificationChannel(new NotificationChannel(CH, T.t("\u05DE\u05D9 \u05D6\u05D4? (\u05DE\u05E1\u05E4\u05E8\u05D9\u05DD \u05DC\u05D0 \u05DE\u05D5\u05DB\u05E8\u05D9\u05DD)"), NotificationManager.IMPORTANCE_DEFAULT));
            Intent open = new Intent(c, Who.class).putExtra("num", num).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(c, ("who" + num).hashCode(), open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b = new Notification.Builder(c, CH).setSmallIcon(android.R.drawable.sym_call_incoming).setAutoCancel(true).setContentIntent(pi);
            if (team != null) {
                if (type != CallLog.Calls.MISSED_TYPE) return;   // a known (team) number that was answered: nothing to ask
                b.setContentTitle("\uD83D\uDCF5 " + team.optString("n") + " \u00B7 " + ClientStore.pretty(num))
                        .setContentText("\uD83E\uDD1D " + T.t("\u05D6\u05D5\u05D4\u05D4 \u05E2\"\u05D9 \u05D4\u05E6\u05D5\u05D5\u05EA") + (team.optString("byName").isEmpty() ? "" : " (" + team.optString("byName") + ")"));
            } else {
                b.setContentTitle("\u2753 " + T.t("\u05DE\u05D9 \u05D6\u05D4?") + " " + ClientStore.pretty(num))
                        .setContentText(T.t("\u05DE\u05E1\u05E4\u05E8 \u05DC\u05D0 \u05DE\u05D5\u05DB\u05E8 \u2013 \u05DC\u05D7\u05E5 \u05DC\u05D7\u05D9\u05E4\u05D5\u05E9 \u05D5\u05DC\u05EA\u05EA \u05DC\u05D5 \u05E9\u05DD"))
                        .addAction(new Notification.Action.Builder(null, "\uD83D\uDCE5 " + T.t("\u05DC\u05D9\u05D3 \u05D7\u05D3\u05E9"),
                                PendingIntent.getActivity(c, ("wholead" + num).hashCode(), Leads.newLead(c, num), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build())
                        .addAction(new Notification.Action.Builder(null, "\u270F\uFE0F " + T.t("\u05EA\u05DF \u05E9\u05DD / \u05D7\u05E4\u05E9"), pi).build());
            }
            nm.notify(("who" + ClientStore.key(num)).hashCode(), b.build());
        } catch (Exception ignored) { Err.log(ignored); }
    }

    // ------------------------------------------------------------------ searching a number

    static void truecaller(Activity a, String num) {
        copy(a, num);
        String intl = "+972" + ClientStore.key(num);
        Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.truecaller.com/search/il/" + Uri.encode(intl)));
        Intent app = a.getPackageManager().getLaunchIntentForPackage("com.truecaller");
        try {
            if (app != null) {
                Intent deep = new Intent(web).setPackage("com.truecaller");
                try { a.startActivity(deep); }
                catch (Exception e) {
                    a.startActivity(app);
                    Toast.makeText(a, T.t("\u05D4\u05DE\u05E1\u05E4\u05E8 \u05D4\u05D5\u05E2\u05EA\u05E7 \u2013 \u05D4\u05D3\u05D1\u05E7 \u05D0\u05D5\u05EA\u05D5 \u05D1\u05D7\u05D9\u05E4\u05D5\u05E9 \u05E9\u05DC Truecaller"), Toast.LENGTH_LONG).show();
                }
            } else a.startActivity(web);
        } catch (Exception e) {
            Toast.makeText(a, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    static void google(Activity a, String num) {
        String p = ClientStore.pretty(num), k = "0" + ClientStore.key(num);
        String q = "\"" + p + "\" OR \"" + k + "\"";
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q)))); } catch (Exception ignored) { Err.log(ignored); }
    }

    static void whatsapp(Activity a, String num) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/972" + ClientStore.key(num)))); } catch (Exception ignored) { Err.log(ignored); }
    }

    private static void copy(Context c, String num) {
        try {
            ((ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("num", "0" + ClientStore.key(num)));
        } catch (Exception ignored) { Err.log(ignored); }
    }

    // ------------------------------------------------------------------ the "who is this?" screen

    public static class Who extends Activity {
        private LinearLayout page;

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
            refresh(this);
            String num = getIntent().getStringExtra("num");
            if (num != null && !num.isEmpty()) one(num); else list();
        }

        private LinearLayout.LayoutParams gap(int top) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(this, top);
            return lp;
        }

        /** Type a number, recent unknown callers, and the names the team gave. */
        private void list() {
            page.removeAllViews();
            page.addView(Theme.header(this, "\u2753 " + T.t("\u05DE\u05D9 \u05D6\u05D4?")));
            page.addView(Ui.text(this, T.t("\u05DE\u05E1\u05E4\u05E8 \u05E9\u05D0\u05D9\u05E0\u05D5 \u05DC\u05E7\u05D5\u05D7 \u05D5\u05D0\u05D9\u05E0\u05D5 \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8: \u05D7\u05D9\u05E4\u05D5\u05E9 \u05D1-Truecaller, \u05D1\u05D2\u05D5\u05D2\u05DC \u05D5\u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4, \u05D5\u05D0\u05D6 \u05E9\u05DD \u05E9\u05E0\u05E9\u05DE\u05E8 \u05DC\u05DB\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA \u2013 \u05DB\u05E9\u05D4\u05DE\u05E1\u05E4\u05E8 \u05D9\u05EA\u05E7\u05E9\u05E8 \u05E9\u05D5\u05D1, \u05D0\u05E6\u05DC \u05DB\u05DC \u05D0\u05D7\u05D3 \u05D9\u05D5\u05E4\u05D9\u05E2 \u05D4\u05E9\u05DD."), 14, Theme.TEXT_SECONDARY, false));
            final EditText in = new EditText(this);
            in.setHint(T.t("\u05DE\u05E1\u05E4\u05E8 \u05D8\u05DC\u05E4\u05D5\u05DF"));
            in.setInputType(InputType.TYPE_CLASS_PHONE);
            in.setBackground(Theme.fieldBg(this));
            in.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            page.addView(in, gap(12));
            Button go = Theme.primaryButton(this, "\uD83D\uDD0D " + T.t("\u05D1\u05D3\u05D5\u05E7 \u05DE\u05E1\u05E4\u05E8"));
            go.setOnClickListener(v -> { if (ClientStore.key(in.getText().toString()).length() >= 7) one(in.getText().toString()); });
            page.addView(go, gap(8));
            List<String[]> rec = unknownCalls(this);
            if (!rec.isEmpty()) {
                page.addView(Theme.sectionHeader(this, T.t("\u05E9\u05D9\u05D7\u05D5\u05EA \u05D0\u05D7\u05E8\u05D5\u05E0\u05D5\u05EA \u05DE\u05DE\u05E1\u05E4\u05E8\u05D9\u05DD \u05DC\u05D0 \u05DE\u05D5\u05DB\u05E8\u05D9\u05DD")));
                for (String[] r : rec) {
                    JSONObject t = get(this, r[0]);
                    page.addView(row(r[1] + " " + (t != null ? t.optString("n") + " \u00B7 " : "") + ClientStore.pretty(r[0]), r[2] + (t != null ? " \u00B7 \uD83E\uDD1D " + T.t("\u05D6\u05D5\u05D4\u05D4 \u05E2\"\u05D9 \u05D4\u05E6\u05D5\u05D5\u05EA") : ""), v -> one(r[0])));
                }
            }
            JSONObject all = cache(this);
            if (all.length() > 0) {
                page.addView(Theme.sectionHeader(this, "\uD83E\uDD1D " + T.t("\u05E9\u05DE\u05D5\u05EA \u05E9\u05D4\u05E6\u05D5\u05D5\u05EA \u05E0\u05EA\u05DF") + " (" + all.length() + ")"));
                for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                    String k = it.next();
                    JSONObject t = all.optJSONObject(k);
                    if (t == null) continue;
                    String num = t.optString("num").isEmpty() ? "0" + k : t.optString("num");
                    page.addView(row("\uD83D\uDC64 " + t.optString("n") + " \u00B7 " + ClientStore.pretty(num),
                            (t.optString("note").isEmpty() ? "" : t.optString("note") + " \u00B7 ") + (t.optString("byName").isEmpty() ? "" : T.t("\u05E2\"\u05D9 ") + t.optString("byName")), v -> one(num)));
                }
            }
            if (!cloud()) page.addView(Ui.text(this, "\u2139\uFE0F " + T.t("\u05D1\u05DC\u05D9 \u05E2\u05E0\u05DF \u05E6\u05D5\u05D5\u05EA \u05D4\u05E9\u05DE\u05D5\u05EA \u05E0\u05E9\u05DE\u05E8\u05D9\u05DD \u05E8\u05E7 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05D6\u05D4."), 12, Theme.TEXT_TERTIARY, false));
            Button tg = Theme.secondaryButton(this, (ask(this) ? "\uD83D\uDD14 " : "\uD83D\uDD15 ") + T.t("\u05D4\u05EA\u05E8\u05D0\u05D4 \"\u05DE\u05D9 \u05D6\u05D4?\" \u05D0\u05D7\u05E8\u05D9 \u05E9\u05D9\u05D7\u05D4 \u05DE\u05DE\u05E1\u05E4\u05E8 \u05DC\u05D0 \u05DE\u05D5\u05DB\u05E8: ") + (ask(this) ? T.t("\u05E4\u05E2\u05D9\u05DC") : T.t("\u05DB\u05D1\u05D5\u05D9")));
            tg.setOnClickListener(v -> { CallLogger.prefs(this).edit().putBoolean(ASK, !ask(this)).apply(); list(); });
            page.addView(tg, gap(16));
        }

        private View row(String title, String sub, View.OnClickListener l) {
            LinearLayout c = Theme.card(this);
            c.addView(Ui.text(this, title, 16, Theme.TEXT_PRIMARY, true));
            if (!sub.isEmpty()) c.addView(Ui.text(this, sub, 13, Theme.TEXT_SECONDARY, false));
            c.setOnClickListener(l);
            LinearLayout.LayoutParams lp = gap(6);
            c.setLayoutParams(lp);
            return c;
        }

        /** One number: search it, give it a name. */
        private void one(final String num) {
            page.removeAllViews();
            page.addView(Theme.header(this, "\u2753 " + ClientStore.pretty(num)));
            ClientStore s = Data.get(this);
            int r = s.find(num);
            String contact = r < 0 ? PhoneContacts.name(this, num) : null;
            JSONObject t = get(this, num);
            if (r >= 0) page.addView(Ui.text(this, "\uD83C\uDFE2 " + T.t("\u05DC\u05E7\u05D5\u05D7: ") + s.name(r), 16, Theme.TEXT_PRIMARY, true));
            else if (contact != null) page.addView(Ui.text(this, "\uD83D\uDCC7 " + T.t("\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8: ") + contact, 16, Theme.TEXT_PRIMARY, true));
            else if (t != null) page.addView(Ui.text(this, "\uD83E\uDD1D " + t.optString("n") + (t.optString("byName").isEmpty() ? "" : " \u00B7 " + T.t("\u05E2\"\u05D9 ") + t.optString("byName")), 16, Theme.TEXT_PRIMARY, true));
            else page.addView(Ui.text(this, T.t("\u05DE\u05E1\u05E4\u05E8 \u05DC\u05D0 \u05DE\u05D5\u05DB\u05E8"), 15, Theme.TEXT_SECONDARY, false));

            page.addView(Theme.sectionHeader(this, "\uD83D\uDD0D " + T.t("\u05D7\u05D9\u05E4\u05D5\u05E9")));
            LinearLayout sr = new LinearLayout(this);
            Button tc = Theme.secondaryButton(this, "Truecaller");
            tc.setOnClickListener(v -> truecaller(this, num));
            Button gg = Theme.secondaryButton(this, "Google");
            gg.setOnClickListener(v -> google(this, num));
            Button wa = Theme.secondaryButton(this, T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"));
            wa.setOnClickListener(v -> whatsapp(this, num));
            for (Button bt : new Button[]{tc, gg, wa}) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMarginEnd(Ui.dp(this, 4));
                sr.addView(bt, lp);
            }
            page.addView(sr);
            page.addView(Ui.text(this, T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E4\u05D5\u05EA\u05D7 \u05E6'\u05D0\u05D8 \u05E2\u05DD \u05D4\u05DE\u05E1\u05E4\u05E8 \u2013 \u05D1\u05E8\u05D0\u05E9 \u05D4\u05E6'\u05D0\u05D8 \u05DE\u05D5\u05E4\u05D9\u05E2 \u05D4\u05E9\u05DD \u05E9\u05D1\u05E2\u05DC \u05D4\u05DE\u05E1\u05E4\u05E8 \u05E0\u05EA\u05DF \u05DC\u05E2\u05E6\u05DE\u05D5 (\u05D0\u05DD \u05D9\u05E9)."), 12, Theme.TEXT_TERTIARY, false));

            if (r >= 0 || contact != null) return;
            Button lead = Theme.primaryButton(this, "\uD83D\uDCE5 " + (Leads.byPhone(this, num) != null ? T.t("\u05E4\u05EA\u05D7 \u05D0\u05EA \u05D4\u05DC\u05D9\u05D3") : T.t("\u05DC\u05E7\u05D5\u05D7 \u05D7\u05D3\u05E9 \u05E9\u05E4\u05E0\u05D4? \u05E4\u05EA\u05D7 \u05DB\u05DC\u05D9\u05D3")));
            lead.setOnClickListener(v -> startActivity(Leads.newLead(this, num)));
            page.addView(lead, gap(12));
            page.addView(Theme.sectionHeader(this, "\u270F\uFE0F " + T.t("\u05DE\u05D9 \u05D6\u05D4?")));
            final EditText nm = new EditText(this);
            nm.setHint(T.t("\u05E9\u05DD (\u05DC\u05DE\u05E9\u05DC: \u05D9\u05D5\u05E1\u05D9 \u2013 \u05E1\u05E4\u05E7 \u05DE\u05E6\u05DC\u05DE\u05D5\u05EA)"));
            nm.setBackground(Theme.fieldBg(this));
            nm.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            if (t != null) nm.setText(t.optString("n"));
            page.addView(nm, gap(6));
            final EditText note = new EditText(this);
            note.setHint(T.t("\u05D4\u05E2\u05E8\u05D4 (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)"));
            note.setBackground(Theme.fieldBg(this));
            note.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            if (t != null) note.setText(t.optString("note"));
            page.addView(note, gap(6));
            Button team = Theme.primaryButton(this, "\uD83E\uDD1D " + (cloud() ? T.t("\u05E9\u05DE\u05D5\u05E8 \u05DC\u05DB\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA") : T.t("\u05E9\u05DE\u05D5\u05E8")));
            team.setOnClickListener(v -> {
                String n = nm.getText().toString().trim();
                if (n.isEmpty()) { nm.setError(T.t("\u05D7\u05E1\u05E8 \u05E9\u05DD")); return; }
                save(this, num, n, note.getText().toString());
                Toast.makeText(this, "\u2705 " + (cloud() ? T.t("\u05E0\u05E9\u05DE\u05E8 \u2013 \u05D9\u05D6\u05D5\u05D4\u05D4 \u05D0\u05E6\u05DC \u05DB\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA") : T.t("\u05E0\u05E9\u05DE\u05E8")), Toast.LENGTH_LONG).show();
                list();
            });
            page.addView(team, gap(10));
            Button pc = Theme.secondaryButton(this, "\uD83D\uDCC7 " + T.t("\u05E9\u05DE\u05D5\u05E8 \u05D2\u05DD \u05DB\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"));
            pc.setOnClickListener(v -> {
                Intent i = new Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE)
                        .putExtra(ContactsContract.Intents.Insert.PHONE, num).putExtra(ContactsContract.Intents.Insert.NAME, nm.getText().toString().trim())
                        .putExtra(ContactsContract.Intents.Insert.NOTES, note.getText().toString().trim());
                try { startActivity(i); } catch (Exception ignored) { Err.log(ignored); }
            });
            page.addView(pc, gap(6));
            if (t != null) {
                Button del = Theme.secondaryButton(this, "\uD83D\uDDD1\uFE0F " + T.t("\u05DE\u05D7\u05E7 \u05D0\u05EA \u05D4\u05E9\u05DD"));
                del.setOnClickListener(v -> new AlertDialog.Builder(this).setMessage(T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05D4\u05E9\u05DD \u05E9\u05DC \u05D4\u05DE\u05E1\u05E4\u05E8 \u05D4\u05D6\u05D4") + (cloud() ? T.t(" \u05D0\u05E6\u05DC \u05DB\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA?") : "?"))
                        .setPositiveButton(T.t("\u05DE\u05D7\u05E7"), (d, w) -> { save(this, num, "", ""); list(); }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show());
                page.addView(del, gap(6));
            }
            Button back = Theme.secondaryButton(this, T.t("\u05DC\u05DB\u05DC \u05D4\u05DE\u05E1\u05E4\u05E8\u05D9\u05DD"));
            back.setOnClickListener(v -> list());
            page.addView(back, gap(14));
        }
    }
}
