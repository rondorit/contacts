package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** The phone's call recordings (Samsung: Recordings/Call): who each one is with (client / supplier / contact), which are
 * already transcribed, and transcribing any of them now - also older calls - linked to a client or a supplier. */
public class CallRecsActivity extends Activity {
    private LinearLayout list;
    private String filter = "all", q = "";
    private final List<Rec> recs = new ArrayList<>();

    static final class Rec {
        Uri uri;
        long date, dur;
        String file, who = "", number = "", client = "", supplier = "";
        boolean done;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle(T.t("\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA"));
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 12);
        box.setPadding(p, p, p, p);
        box.addView(Theme.header(this, T.t("\uD83C\uDF99\uFE0F \u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA")));
        final EditText search = new EditText(this);
        search.setHint(T.t("\u05D7\u05D9\u05E4\u05D5\u05E9 \u05DC\u05E4\u05D9 \u05E9\u05DD \u05D0\u05D5 \u05DE\u05E1\u05E4\u05E8"));
        search.setSingleLine(true);
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
            public void onTextChanged(CharSequence s, int a, int b2, int c) { q = s.toString().trim().toLowerCase(java.util.Locale.ROOT); draw(); }
            public void afterTextChanged(android.text.Editable s) { }
        });
        box.addView(search);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        box.addView(list);
        sv.addView(box);
        setContentView(sv);
        He.rtl(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        for (String pm : CallRec.perms()) if (checkSelfPermission(pm) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(CallRec.perms(), 78);
            return;
        }
        load();
        draw();
    }

    @Override
    public void onRequestPermissionsResult(int rc, String[] p, int[] g) {
        if (g.length > 0 && g[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) { load(); draw(); }
        else { list.removeAllViews(); list.addView(Ui.text(this, T.t("\u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05D4 \u05DC\u05E7\u05D5\u05D1\u05E6\u05D9 \u05E9\u05DE\u05E2 \u2013 \u05D0\u05D9 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E7\u05E8\u05D5\u05D0 \u05D0\u05EA \u05D4\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA"), 15, Ui.RED, true)); }
    }

    /** The recordings of the last 180 days, newest first; the file name carries the name / number (Samsung). */
    private void load() {
        recs.clear();
        Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String where = MediaStore.Audio.Media.DATE_ADDED + ">=? AND (" + (Build.VERSION.SDK_INT >= 29 ? MediaStore.Audio.Media.RELATIVE_PATH + " LIKE ? OR " : "")
                + MediaStore.Audio.Media.DATA + " LIKE ?)";
        List<String> args = new ArrayList<>();
        args.add(String.valueOf(System.currentTimeMillis() / 1000 - 180L * 86400));
        if (Build.VERSION.SDK_INT >= 29) args.add("%Call%");
        args.add("%/Call/%");
        ClientStore cs = Data.get(this);
        java.util.Set<String> doneIds = new java.util.HashSet<>();
        try {
            org.json.JSONArray a = MeetingsActivity.Store.all(this);
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject m = a.getJSONObject(i);
                if (m.optString("id").startsWith("call") && m.optString("transcript").length() > 0) doneIds.add(m.optString("id"));
            }
        } catch (Exception ignored) { }
        try (Cursor c = getContentResolver().query(base, new String[]{MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DURATION}, where, args.toArray(new String[0]), MediaStore.Audio.Media.DATE_ADDED + " DESC")) {
            while (c != null && c.moveToNext() && recs.size() < 400) {
                Rec r = new Rec();
                r.uri = ContentUris.withAppendedId(base, c.getLong(0));
                r.file = String.valueOf(c.getString(1));
                r.dur = c.getLong(3);
                r.date = c.getLong(2) * 1000 - r.dur;   // the file is saved at the call's end
                parse(r);
                int row = CallPopup.findClientRow(this, !r.number.isEmpty() ? r.number : r.who);
                if (row < 0 && !r.number.isEmpty() && !r.who.isEmpty()) row = CallPopup.findClientRow(this, r.who);
                if (row >= 0) r.client = cs.name(row);
                else {
                    TicketDb.Provider pv = null;
                    try { pv = Outsource.sender(this, !r.number.isEmpty() ? r.number : r.who); } catch (Exception ignored) { }
                    if (pv == null && !r.who.isEmpty()) try { pv = Outsource.sender(this, r.who); } catch (Exception ignored) { }
                    if (pv != null) r.supplier = pv.name;
                }
                r.done = doneIds.contains("call" + r.date) || doneIds.contains(doneIdFor(r));
                recs.add(r);
            }
        } catch (Exception ignored) { }
    }

    private static String doneIdFor(Rec r) { return "call" + (r.date / 60000) * 60000; }

    /** "Call recording Yossi Cohen_241205_103015.m4a" / "Yossi_0521234567_241205_103015" / "0521234567_..." -> name, number. */
    private static void parse(Rec r) {
        String n = r.file.replaceAll("\\.[A-Za-z0-9]{2,4}$", "").replaceFirst("(?i)^call recording\\s*", "").replaceFirst("^\u05D4\u05E7\u05DC\u05D8\u05EA \u05E9\u05D9\u05D7\u05D4\\s*", "");
        n = n.replaceAll("_\\d{6}_\\d{4,6}$", "").replaceAll("[ _-]\\d{8}[ _-]?\\d{4,6}$", "");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\+?\\d[\\d -]{6,}\\d").matcher(n);
        if (m.find()) {
            r.number = m.group().replaceAll("[ -]", "");
            n = (n.substring(0, m.start()) + " " + n.substring(m.end())).trim();
        }
        r.who = n.replace('_', ' ').trim();
        if (r.who.isEmpty()) r.who = r.number;
    }

    private void draw() {
        list.removeAllViews();
        LinearLayout seg = new LinearLayout(this);
        String[][] fs = {{"all", T.t("\u05D4\u05DB\u05D5\u05DC")}, {"client", T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA")}, {"supplier", T.t("\u05E1\u05E4\u05E7\u05D9\u05DD")}, {"none", T.t("\u05DC\u05D0 \u05DE\u05E9\u05D5\u05D9\u05DB\u05D5\u05EA")}, {"done", T.t("\u05EA\u05D5\u05DE\u05DC\u05DC\u05D5")}};
        for (String[] f : fs) {
            TextView b = Ui.text(this, f[1], 13, f[0].equals(filter) ? Theme.ON_MINT : Theme.TEXT_PRIMARY, true);
            b.setGravity(android.view.Gravity.CENTER);
            b.setPadding(Ui.dp(this, 4), Ui.dp(this, 7), Ui.dp(this, 4), Ui.dp(this, 7));
            if (f[0].equals(filter)) b.setBackground(Ui.rounded(Theme.MINT, 6, this));
            b.setOnClickListener(v -> { filter = f[0]; draw(); });
            seg.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        list.addView(seg);
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("dd/MM/yy HH:mm", java.util.Locale.ROOT);
        int shown = 0;
        for (final Rec r : recs) {
            boolean ok = filter.equals("all") || (filter.equals("client") && !r.client.isEmpty()) || (filter.equals("supplier") && !r.supplier.isEmpty())
                    || (filter.equals("none") && r.client.isEmpty() && r.supplier.isEmpty()) || (filter.equals("done") && r.done);
            if (!ok) continue;
            if (!q.isEmpty() && !(r.who + " " + r.number + " " + r.client + " " + r.supplier).toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
            shown++;
            String party = !r.client.isEmpty() ? "\uD83D\uDC64 " + r.client : !r.supplier.isEmpty() ? "\uD83C\uDFED " + r.supplier : T.t("\u2754 \u05DC\u05D0 \u05DE\u05E9\u05D5\u05D9\u05DA");
            String sub = fmt.format(new java.util.Date(r.date)) + " \u2022 " + Math.max(1, Math.round(r.dur / 60000.0)) + T.t(" \u05D3\u05E7'") + " \u2022 " + party
                    + (r.done ? " \u2022 " + T.t("\u2705 \u05EA\u05D5\u05DE\u05DC\u05DC") : "");
            list.addView(Ui.rowCard(this, "\uD83C\uDF99\uFE0F " + r.who + (r.number.isEmpty() || r.who.equals(r.number) ? "" : " \u00B7 " + r.number), sub, "", 0, v -> act(r)),
                    Ui.cardParams(this));
        }
        if (shown == 0) list.addView(Ui.text(this, recs.isEmpty() ? T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D5 \u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF (\u05D1\u05D3\u05D5\u05E7 \u05E9\u05D4\u05E7\u05DC\u05D8\u05EA \u05D4\u05E9\u05D9\u05D7\u05D5\u05EA \u05E4\u05D5\u05E2\u05DC\u05EA \u05D1\u05D7\u05D9\u05D9\u05D2\u05DF)") : T.t("\u05D0\u05D9\u05DF \u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05D1\u05E1\u05D9\u05E0\u05D5\u05DF \u05D4\u05D6\u05D4"), 14, Ui.MUTED, false));
    }

    private void act(final Rec r) {
        if (r.done) {
            String id = "call" + r.date;
            if (MeetRec.meeting(this, id) == null) id = doneIdFor(r);
            startActivity(new Intent(this, MeetingsActivity.class).putExtra("show", id));
            return;
        }
        final List<String> labels = new ArrayList<>();
        final List<Runnable> runs = new ArrayList<>();
        if (!r.client.isEmpty() || !r.supplier.isEmpty()) {
            labels.add(T.t("\uD83C\uDF99\uFE0F \u05EA\u05DE\u05DC\u05DC \u05D5\u05E1\u05DB\u05DD \u2013 ") + (!r.client.isEmpty() ? r.client : r.supplier));
            runs.add(() -> go(r, r.client, r.supplier));
        }
        labels.add(T.t("\uD83D\uDC64 \u05E9\u05D9\u05D9\u05DA \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D5\u05EA\u05DE\u05DC\u05DC\u2026"));
        runs.add(() -> pick(r, true));
        labels.add(T.t("\uD83C\uDFED \u05E9\u05D9\u05D9\u05DA \u05DC\u05E1\u05E4\u05E7 / \u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA \u05D5\u05EA\u05DE\u05DC\u05DC\u2026"));
        runs.add(() -> pick(r, false));
        labels.add(T.t("\uD83C\uDF99\uFE0F \u05EA\u05DE\u05DC\u05DC \u05D1\u05DC\u05D9 \u05E9\u05D9\u05D5\u05DA"));
        runs.add(() -> go(r, "", ""));
        labels.add(T.t("\u25B6\uFE0F \u05D4\u05E9\u05DE\u05E2"));
        runs.add(() -> { try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(r.uri, "audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); } catch (Exception ignored) { } });
        new AlertDialog.Builder(this).setTitle(r.who).setItems(labels.toArray(new String[0]), (d, w) -> runs.get(w).run())
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private void pick(final Rec r, final boolean client) {
        final List<String> names = new ArrayList<>();
        if (client) { ClientStore cs = Data.get(this); for (int i = 0; i < cs.rows.size(); i++) if (!cs.name(i).trim().isEmpty()) names.add(cs.name(i)); }
        else for (TicketDb.Provider p : TicketDb.get(this).providers()) names.add(p.name);
        java.util.Collections.sort(names);
        final EditText f = new EditText(this);
        f.setHint(T.t("\u05D7\u05D9\u05E4\u05D5\u05E9"));
        final android.widget.ListView lv = new android.widget.ListView(this);
        final android.widget.ArrayAdapter<String> ad = new android.widget.ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>(names));
        lv.setAdapter(ad);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.addView(f);
        l.addView(lv, new LinearLayout.LayoutParams(-1, Ui.dp(this, 360)));
        final AlertDialog dlg = new AlertDialog.Builder(this).setTitle(client ? T.t("\u05DC\u05D0\u05D9\u05D6\u05D4 \u05DC\u05E7\u05D5\u05D7?") : T.t("\u05DC\u05D0\u05D9\u05D6\u05D4 \u05E1\u05E4\u05E7?")).setView(l)
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).create();
        f.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { ad.getFilter().filter(s); }
            public void afterTextChanged(android.text.Editable s) { }
        });
        lv.setOnItemClickListener((pa, v, pos, id) -> {
            String n = ad.getItem(pos);
            dlg.dismiss();
            if (client) go(r, n, ""); else go(r, "", n);
        });
        dlg.show();
    }

    private void go(Rec r, String client, String supplier) {
        Intent w = new Intent(this, CallRec.Work.class).putExtra("uri", r.uri.toString()).putExtra("date", r.date).putExtra("dur", r.dur)
                .putExtra("name", !client.isEmpty() ? client : !supplier.isEmpty() ? supplier : r.who).putExtra("client", client).putExtra("supplier", supplier)
                .putExtra("number", r.number);
        startForegroundService(w);
        r.done = true;
        android.widget.Toast.makeText(this, T.t("\u05DE\u05EA\u05DE\u05DC\u05DC \u05D1\u05E8\u05E7\u05E2 \u2013 \u05EA\u05D2\u05D9\u05E2 \u05D4\u05EA\u05E8\u05D0\u05D4 \u05DB\u05E9\u05D4\u05E1\u05D9\u05DB\u05D5\u05DD \u05DE\u05D5\u05DB\u05DF"), android.widget.Toast.LENGTH_LONG).show();
        draw();
    }
}
