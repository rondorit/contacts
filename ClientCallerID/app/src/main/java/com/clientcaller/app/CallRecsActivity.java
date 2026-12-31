package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.Context;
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
    /** Opened from a ticket / task / meeting / client / provider: only the calls with forName / forPhone, attached to the link. */
    private String forName = "", forPhone = "", lKind, lId, lTitle;

    static void open(Context c, String name, String phone, String kind, String id, String title) {
        c.startActivity(new Intent(c, CallRecsActivity.class).putExtra("forName", name == null ? "" : name).putExtra("forPhone", phone == null ? "" : phone)
                .putExtra("linkKind", kind).putExtra("linkId", id).putExtra("linkTitle", title));
    }

    private static String digits9(String p) {
        String d = p == null ? "" : p.replaceAll("\\D", "");
        return d.length() > 9 ? d.substring(d.length() - 9) : d;
    }

    private boolean matchesFor(Rec r) {
        if (forName.isEmpty() && forPhone.isEmpty()) return true;
        String fp = digits9(forPhone);
        if (fp.length() >= 7 && fp.equals(digits9(r.number))) return true;
        if (forName.isEmpty()) return false;
        String n = forName.trim().toLowerCase(java.util.Locale.ROOT);
        return n.equals(r.client.trim().toLowerCase(java.util.Locale.ROOT)) || n.equals(r.supplier.trim().toLowerCase(java.util.Locale.ROOT))
                || (n.length() >= 3 && r.who.toLowerCase(java.util.Locale.ROOT).contains(n));
    }

    static final class Rec {
        Uri uri;
        long date, dur;
        String file, who = "", number = "", client = "", supplier = "", mime = "";
        boolean done;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Modules.gate(this, Modules.TRANSCRIBE)) return;
        forName = String.valueOf(getIntent().getStringExtra("forName") == null ? "" : getIntent().getStringExtra("forName"));
        forPhone = String.valueOf(getIntent().getStringExtra("forPhone") == null ? "" : getIntent().getStringExtra("forPhone"));
        lKind = getIntent().getStringExtra("linkKind");
        lId = getIntent().getStringExtra("linkId");
        lTitle = getIntent().getStringExtra("linkTitle");
        setTitle(T.t("\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA"));
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 12);
        box.setPadding(p, p, p, p);
        box.addView(Theme.header(this, T.t("\uD83C\uDF99\uFE0F \u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA")));
        if (!forName.isEmpty() || !forPhone.isEmpty()) {
            box.addView(Ui.text(this, "\uD83D\uDCDE " + T.t("\u05E9\u05D9\u05D7\u05D5\u05EA \u05DE\u05D5\u05E7\u05DC\u05D8\u05D5\u05EA \u05E2\u05DD") + " " + (forName.isEmpty() ? forPhone : forName)
                    + (lTitle == null ? "" : "\n\uD83D\uDD17 " + T.t("\u05EA\u05DE\u05DC\u05D5\u05DC \u05E9\u05EA\u05D1\u05D7\u05E8 \u05D9\u05E6\u05D5\u05E8\u05E3 \u05DC:") + " " + lTitle), 14, Theme.CALL_FG, true));
        }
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

    private boolean sharedShown = false;

    @Override
    protected void onResume() {
        super.onResume();
        String sf = getIntent().getStringExtra("sharedFile");
        if (sf != null && !sharedShown) {
            sharedShown = true;
            java.io.File f = new java.io.File(sf);
            Rec r = new Rec();
            r.uri = Uri.fromFile(f);
            r.file = f.getName();
            r.mime = String.valueOf(getIntent().getStringExtra("sharedMime"));
            r.date = System.currentTimeMillis();
            try {
                android.media.MediaMetadataRetriever mr = new android.media.MediaMetadataRetriever();
                mr.setDataSource(sf);
                r.dur = Long.parseLong(String.valueOf(mr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)));
                mr.release();
            } catch (Exception ignored) { Err.log(ignored); }
            r.who = T.t("\uD83C\uDFA4 \u05D4\u05D5\u05D3\u05E2\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA");
            act(r);
        }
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
        args.add(String.valueOf(System.currentTimeMillis() / 1000 - (forName.isEmpty() && forPhone.isEmpty() ? 180L : 730L) * 86400));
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
        } catch (Exception ignored) { Err.log(ignored); }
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
                    try { pv = Outsource.sender(this, !r.number.isEmpty() ? r.number : r.who); } catch (Exception ignored) { Err.log(ignored); }
                    if (pv == null && !r.who.isEmpty()) try { pv = Outsource.sender(this, r.who); } catch (Exception ignored) { Err.log(ignored); }
                    if (pv != null) r.supplier = pv.name;
                }
                r.done = doneIds.contains("call" + r.date) || doneIds.contains(doneIdFor(r));
                recs.add(r);
            }
        } catch (Exception ignored) { Err.log(ignored); }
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
            if (!ok || !matchesFor(r)) continue;
            if (!q.isEmpty() && !(r.who + " " + r.number + " " + r.client + " " + r.supplier).toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
            shown++;
            String party = !r.client.isEmpty() ? "\uD83D\uDC64 " + r.client : !r.supplier.isEmpty() ? "\uD83C\uDFED " + r.supplier : T.t("\u2754 \u05DC\u05D0 \u05DE\u05E9\u05D5\u05D9\u05DA");
            String sub = fmt.format(new java.util.Date(r.date)) + " \u2022 " + Math.max(1, Math.round(r.dur / 60000.0)) + T.t(" \u05D3\u05E7'") + " \u2022 " + party
                    + (r.done ? " \u2022 " + T.t("\u2705 \u05EA\u05D5\u05DE\u05DC\u05DC") : "");
            list.addView(Ui.rowCard(this, "\uD83C\uDF99\uFE0F " + r.who + (r.number.isEmpty() || r.who.equals(r.number) ? "" : " \u00B7 " + r.number), sub, "", 0, v -> act(r)),
                    Ui.cardParams(this));
        }
        if (!forName.isEmpty() || !forPhone.isEmpty()) {
            // calls with him in the phone's call log, and the way out when there is no recording of them
            if (shown == 0) list.addView(Ui.text(this, recs.isEmpty() ? T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D5 \u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF.")
                    : T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D4\u05E7\u05DC\u05D8\u05D4 \u05E9\u05DE\u05D6\u05D5\u05D4\u05D4 \u05E2\u05DD") + " " + (forName.isEmpty() ? forPhone : forName) + " (" + recs.size() + " " + T.t("\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05D1\u05E1\u05DA \u05D4\u05DB\u05D5\u05DC") + ")", 14, Ui.MUTED, false));
            if (!recs.isEmpty()) list.addView(Ui.rowCard(this, "\uD83D\uDCC2 " + T.t("\u05D4\u05E6\u05D2 \u05D0\u05EA \u05DB\u05DC \u05D4\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA") + " (" + recs.size() + ")",
                    T.t("\u05D5\u05D1\u05D7\u05E8 \u05D1\u05E2\u05E6\u05DE\u05DA \u05D0\u05EA \u05D4\u05E9\u05D9\u05D7\u05D4 \u2013 \u05D4\u05D9\u05D0 \u05EA\u05E6\u05D5\u05E8\u05E3 \u05DC:") + " " + (lTitle == null ? "" : lTitle), "", 0, v -> { forName = ""; forPhone = ""; draw(); }), Ui.cardParams(this));
            list.addView(Ui.rowCard(this, "\uD83D\uDCCE " + T.t("\u05D1\u05D7\u05E8 \u05E7\u05D5\u05D1\u05E5 \u05D4\u05E7\u05DC\u05D8\u05D4 \u05DE\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF"), T.t("\u05D4\u05E7\u05DC\u05D8\u05D4 \u05DE\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05D0\u05D7\u05E8\u05EA, \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D0\u05D5 \u05DE\u05D4\u05DE\u05D7\u05E9\u05D1"), "", 0, v -> {
                try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), 79); } catch (Exception ignored) { Err.log(ignored); }
            }), Ui.cardParams(this));
            callLog();
            if (recs.isEmpty()) list.addView(Ui.text(this, T.t("\u05DB\u05D3\u05D9 \u05E9\u05D4\u05E9\u05D9\u05D7\u05D5\u05EA \u05D9\u05D5\u05E7\u05DC\u05D8\u05D5: \u05D1\u05D7\u05D9\u05D9\u05D2\u05DF \u05E9\u05DC Samsung \u2190 \u22EE \u2190 \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u2190 \u05D4\u05E7\u05DC\u05D8\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA \u2190 \u05D4\u05E7\u05DC\u05D8\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u2190 \u05DB\u05DC \u05D4\u05E9\u05D9\u05D7\u05D5\u05EA."), 13, Ui.MUTED, false));
        } else if (shown == 0) list.addView(Ui.text(this, recs.isEmpty() ? T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D5 \u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF (\u05D1\u05D3\u05D5\u05E7 \u05E9\u05D4\u05E7\u05DC\u05D8\u05EA \u05D4\u05E9\u05D9\u05D7\u05D5\u05EA \u05E4\u05D5\u05E2\u05DC\u05EA \u05D1\u05D7\u05D9\u05D9\u05D2\u05DF)") : T.t("\u05D0\u05D9\u05DF \u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05D1\u05E1\u05D9\u05E0\u05D5\u05DF \u05D4\u05D6\u05D4"), 14, Ui.MUTED, false));
    }

    /** The calls with him in the call log (last 60 days), with whether a recording exists. */
    private void callLog() {
        String fp = digits9(forPhone);
        if (fp.length() < 7 || checkSelfPermission(android.Manifest.permission.READ_CALL_LOG) != android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("dd/MM/yy HH:mm", java.util.Locale.ROOT);
        int n = 0;
        try (Cursor c = getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI, new String[]{android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.DATE,
                android.provider.CallLog.Calls.DURATION, android.provider.CallLog.Calls.TYPE}, android.provider.CallLog.Calls.DATE + ">?",
                new String[]{String.valueOf(System.currentTimeMillis() - 60L * 86400000L)}, android.provider.CallLog.Calls.DATE + " DESC")) {
            while (c != null && c.moveToNext() && n < 15) {
                if (!fp.equals(digits9(c.getString(0))) || c.getLong(2) <= 0) continue;
                long d = c.getLong(1);
                Rec hit = null;
                for (Rec r : recs) if (Math.abs(r.date - d) < 5 * 60000L) hit = r;
                final Rec fhit = hit;
                final long fd = d, fsec = c.getLong(2);
                final boolean out = c.getInt(3) == android.provider.CallLog.Calls.OUTGOING_TYPE;
                if (n == 0) list.addView(Ui.sectionTitle(this, "\uD83D\uDCF1 " + T.t("\u05E9\u05D9\u05D7\u05D5\u05EA \u05D0\u05D7\u05E8\u05D5\u05E0\u05D5\u05EA \u05D0\u05D9\u05EA\u05D5 \u2013 \u05DC\u05D7\u05E5 \u05E2\u05DC \u05E9\u05D9\u05D7\u05D4 \u05DC\u05E6\u05D9\u05E8\u05D5\u05E3")));
                n++;
                String line = (out ? "\u2197\uFE0F " : "\u2199\uFE0F ") + fmt.format(new java.util.Date(d)) + " \u00B7 " + Math.max(1, Math.round(fsec / 60.0)) + " " + T.t("\u05D3\u05E7'");
                list.addView(Ui.rowCard(this, line, hit != null ? T.t("\uD83C\uDF99\uFE0F \u05D9\u05E9 \u05D4\u05E7\u05DC\u05D8\u05D4 \u2013 \u05DC\u05D7\u05E5 \u05DC\u05EA\u05DE\u05DC\u05D5\u05DC \u05D5\u05E6\u05D9\u05E8\u05D5\u05E3") : T.t("\u05DC\u05D0 \u05D4\u05D5\u05E7\u05DC\u05D8\u05D4 \u2013 \u05DC\u05D7\u05E5 \u05DC\u05D0\u05E4\u05E9\u05E8\u05D5\u05D9\u05D5\u05EA"), "", 0, v -> {
                    if (fhit != null) { act(fhit); return; }
                    callNoRec(fd, fsec, out);
                }), Ui.cardParams(this));
            }
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** A call with no recording: pick its file, or log it (date, length) in the linked item. */
    private void callNoRec(final long d, final long sec, final boolean out) {
        final String when = new java.text.SimpleDateFormat("dd/MM/yy HH:mm", java.util.Locale.ROOT).format(new java.util.Date(d));
        List<String> L = new ArrayList<>();
        L.add("\uD83D\uDCCE " + T.t("\u05D1\u05D7\u05E8 \u05D0\u05EA \u05E7\u05D5\u05D1\u05E5 \u05D4\u05D4\u05E7\u05DC\u05D8\u05D4 \u05E9\u05DC\u05D4"));
        if (lKind != null && lId != null) L.add("\uD83D\uDCDD " + T.t("\u05EA\u05E2\u05D3 \u05D0\u05EA \u05D4\u05E9\u05D9\u05D7\u05D4 \u05D1-") + lTitle + " " + T.t("(\u05EA\u05D0\u05E8\u05D9\u05DA \u05D5\u05DE\u05E9\u05DA, \u05D1\u05DC\u05D9 \u05EA\u05DE\u05DC\u05D5\u05DC)"));
        new AlertDialog.Builder(this).setTitle(T.t("\u05D4\u05E9\u05D9\u05D7\u05D4 \u05DC\u05D0 \u05D4\u05D5\u05E7\u05DC\u05D8\u05D4") + " \u00B7 " + when).setItems(L.toArray(new String[0]), (dd, w) -> {
            if (w == 0) {
                try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), 79); } catch (Exception ignored) { Err.log(ignored); }
                return;
            }
            final String note = "\uD83D\uDCDE " + (out ? T.t("\u05E9\u05D9\u05D7\u05D4 \u05D9\u05D5\u05E6\u05D0\u05EA") : T.t("\u05E9\u05D9\u05D7\u05D4 \u05E0\u05DB\u05E0\u05E1\u05EA")) + " " + T.t("\u05E2\u05DD") + " " + (forName.isEmpty() ? forPhone : forName)
                    + " \u00B7 " + when + " \u00B7 " + Math.max(1, Math.round(sec / 60.0)) + " " + T.t("\u05D3\u05E7'") + " " + T.t("(\u05DC\u05D0 \u05D4\u05D5\u05E7\u05DC\u05D8\u05D4)");
            new Thread(() -> {
                try {
                    if ("ticket".equals(lKind)) TicketDb.get(this).addNote(Long.parseLong(lId), note);
                    else if ("task".equals(lKind)) {
                        Tasks.Task t = Tasks.load(this, Long.parseLong(lId));
                        if (t != null) { t.notes = (t.notes.isEmpty() ? "" : t.notes + "\n\n") + note; Tasks.save(this, t); }
                    } else if ("meeting".equals(lKind)) {
                        org.json.JSONObject m = MeetRec.meeting(this, lId);
                        if (m != null) {
                            m.put("notes", (m.optString("notes").isEmpty() ? "" : m.optString("notes") + "\n\n") + note);
                            m.put("updated", System.currentTimeMillis());
                            MeetingsActivity.Store.save(this, m.toString());
                        }
                    }
                    runOnUiThread(() -> android.widget.Toast.makeText(this, T.t("\u05EA\u05D5\u05E2\u05D3 \u2713"), android.widget.Toast.LENGTH_SHORT).show());
                } catch (Exception ignored) { Err.log(ignored); }
            }).start();
        }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    @Override
    protected void onActivityResult(int rq, int rc, Intent data) {
        super.onActivityResult(rq, rc, data);
        if (rq != 79 || rc != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) { Err.log(ignored); }
        Rec r = new Rec();
        r.uri = u;
        r.file = String.valueOf(u.getLastPathSegment());
        try (Cursor c = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (c != null && c.moveToFirst()) r.file = c.getString(0); } catch (Exception ignored) { Err.log(ignored); }
        r.mime = String.valueOf(getContentResolver().getType(u));
        r.date = System.currentTimeMillis();
        try {
            android.media.MediaMetadataRetriever mr = new android.media.MediaMetadataRetriever();
            mr.setDataSource(this, u);
            r.dur = Long.parseLong(String.valueOf(mr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)));
            mr.release();
        } catch (Exception ignored) { Err.log(ignored); }
        parse(r);
        if (r.who.isEmpty()) r.who = r.file;
        if (r.client.isEmpty() && r.supplier.isEmpty()) r.client = forName;
        act(r);
    }

    private void act(final Rec r) {
        if (lKind != null && lId != null) {
            final boolean meeting = "meeting".equals(lKind);
            String doneId0 = null;
            if (r.done) { doneId0 = "call" + r.date; if (MeetRec.meeting(this, doneId0) == null) doneId0 = doneIdFor(r); }
            final String doneId = doneId0;
            List<String> L = new ArrayList<>();
            L.add((r.done ? "\uD83D\uDD17 " + T.t("\u05E6\u05E8\u05E3 \u05D0\u05EA \u05D4\u05EA\u05DE\u05DC\u05D5\u05DC \u05DC-") : "\uD83C\uDF99\uFE0F " + T.t("\u05EA\u05DE\u05DC\u05DC \u05D5\u05E6\u05E8\u05E3 \u05DC-")) + lTitle);
            L.add("\u25B6\uFE0F " + T.t("\u05D4\u05E9\u05DE\u05E2"));
            L.add("\u2699\uFE0F " + T.t("\u05D0\u05E4\u05E9\u05E8\u05D5\u05D9\u05D5\u05EA \u05E0\u05D5\u05E1\u05E4\u05D5\u05EA\u2026"));
            new AlertDialog.Builder(this).setTitle(r.who).setItems(L.toArray(new String[0]), (d, w) -> {
                if (w == 0) {
                    if (doneId != null) {
                        new Thread(() -> {
                            CallRec.attach(getApplicationContext(), doneId, lKind, lId, lTitle);
                            runOnUiThread(() -> android.widget.Toast.makeText(this, T.t("\u05E6\u05D5\u05E8\u05E3 \u2713"), android.widget.Toast.LENGTH_SHORT).show());
                        }).start();
                    } else go(r, r.client.isEmpty() && r.supplier.isEmpty() ? forName : r.client, r.supplier, lKind, lId, lTitle);
                } else if (w == 1) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(r.uri, "audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); } catch (Exception ignored) { Err.log(ignored); }
                } else actAll(r);
            }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
            return;
        }
        actAll(r);
    }

    private void actAll(final Rec r) {
        if (r.done) {
            String id0 = "call" + r.date;
            if (MeetRec.meeting(this, id0) == null) id0 = doneIdFor(r);
            final String id = id0;
            new AlertDialog.Builder(this).setTitle(r.who).setItems(new String[]{T.t("\uD83D\uDCDD \u05E4\u05EA\u05D7 \u05D0\u05EA \u05D4\u05E1\u05D9\u05DB\u05D5\u05DD \u05D5\u05D4\u05EA\u05DE\u05DC\u05D5\u05DC"), T.t("\uD83D\uDD17 \u05E7\u05E9\u05E8 \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4 / \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA / \u05E8\u05E9\u05D9\u05DE\u05D4 / \u05E7\u05E8\u05D9\u05D0\u05D4 / \u05DE\u05E9\u05D9\u05DE\u05D4 / \u05E4\u05E8\u05D5\u05D9\u05E7\u05D8\u2026")}, (d, w) -> {
                if (w == 0) startActivity(new Intent(this, MeetingsActivity.class).putExtra("show", id));
                else linkPick(r, id);
            }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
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
        labels.add(T.t("\uD83D\uDD17 \u05E7\u05E9\u05E8 \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4 / \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA / \u05E8\u05E9\u05D9\u05DE\u05D4 / \u05E7\u05E8\u05D9\u05D0\u05D4 / \u05DE\u05E9\u05D9\u05DE\u05D4 / \u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 \u05D5\u05EA\u05DE\u05DC\u05DC\u2026"));
        runs.add(() -> linkPick(r, null));
        labels.add(T.t("\uD83C\uDF99\uFE0F \u05EA\u05DE\u05DC\u05DC \u05D1\u05DC\u05D9 \u05E9\u05D9\u05D5\u05DA"));
        runs.add(() -> go(r, "", ""));
        labels.add(T.t("\u25B6\uFE0F \u05D4\u05E9\u05DE\u05E2"));
        runs.add(() -> { try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(r.uri, "audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); } catch (Exception ignored) { Err.log(ignored); } });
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

    private void go(Rec r, String client, String supplier) { go(r, client, supplier, null, null, null); }

    private void go(Rec r, String client, String supplier, String kind, String id, String title) {
        Intent w = new Intent(this, CallRec.Work.class).putExtra("uri", r.uri.toString()).putExtra("date", r.date).putExtra("dur", r.dur)
                .putExtra("name", !client.isEmpty() ? client : !supplier.isEmpty() ? supplier : r.who).putExtra("client", client).putExtra("supplier", supplier)
                .putExtra("number", r.number).putExtra("mime", r.mime).putExtra("title", r.uri.getScheme() != null && r.uri.getScheme().equals("file") ? r.who : null);
        if ("meeting".equals(kind) && lKind == null) w.putExtra("meetingId", id);   // from a ticket etc.: kept apart, then appended to the meeting
        else if (kind != null) w.putExtra("linkKind", kind).putExtra("linkId", id).putExtra("linkTitle", title);
        startForegroundService(w);
        r.done = true;
        android.widget.Toast.makeText(this, T.t("\u05DE\u05EA\u05DE\u05DC\u05DC \u05D1\u05E8\u05E7\u05E2 \u2013 \u05EA\u05D2\u05D9\u05E2 \u05D4\u05EA\u05E8\u05D0\u05D4 \u05DB\u05E9\u05D4\u05E1\u05D9\u05DB\u05D5\u05DD \u05DE\u05D5\u05DB\u05DF"), android.widget.Toast.LENGTH_LONG).show();
        draw();
    }

    /** Choose what to link the call to; done = the call's meeting id when it is already transcribed (then just linked). */
    private void linkPick(final Rec r, final String done) {
        final String[] kinds = {"meeting", "reminder", "list", "ticket", "task", "project"};
        final String[] names = {T.t("\uD83D\uDCC5 \u05E4\u05D2\u05D9\u05E9\u05D4"), T.t("\uD83D\uDD14 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA"), T.t("\uD83D\uDCCB \u05E8\u05E9\u05D9\u05DE\u05D4"), T.t("\uD83C\uDFAB \u05E7\u05E8\u05D9\u05D0\u05D4"), T.t("\u2705 \u05DE\u05E9\u05D9\u05DE\u05D4"), T.t("\uD83D\uDCD0 \u05E4\u05E8\u05D5\u05D9\u05E7\u05D8")};
        new AlertDialog.Builder(this).setTitle(T.t("\u05DC\u05E7\u05E9\u05E8 \u05DC\u2026")).setItems(names, (d, w) -> {
            final String kind = kinds[w];
            final List<String> ids = new ArrayList<>(), titles = new ArrayList<>();
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ROOT);
            try {
                if (kind.equals("meeting")) {
                    org.json.JSONArray a = MeetingsActivity.Store.all(this);
                    List<org.json.JSONObject> ms = new ArrayList<>();
                    for (int i = 0; i < a.length(); i++) {
                        org.json.JSONObject m = a.getJSONObject(i);
                        if (m.optBoolean("deleted") || m.optString("id").equals(done) || Math.abs(m.optLong("start") - r.date) > 60L * 86400000L) continue;
                        ms.add(m);
                    }
                    java.util.Collections.sort(ms, (x, y) -> Long.compare(Math.abs(x.optLong("start") - r.date), Math.abs(y.optLong("start") - r.date)));
                    for (org.json.JSONObject m : ms) { ids.add(m.optString("id")); titles.add(f.format(new java.util.Date(m.optLong("start"))) + "  " + m.optString("title")); }
                } else if (kind.equals("reminder") || kind.equals("list")) {
                    org.json.JSONArray a = Reminders.all(this);
                    for (int i = 0; i < a.length(); i++) {
                        org.json.JSONObject x = a.getJSONObject(i);
                        org.json.JSONArray it = x.optJSONArray("items");
                        boolean isList = it != null && it.length() > 0;
                        if (isList != kind.equals("list") || x.optBoolean("deleted")) continue;
                        ids.add(x.optString("id")); titles.add(x.optString("text"));
                    }
                } else if (kind.equals("ticket")) {
                    for (TicketDb.Ticket t : TicketDb.get(this).all()) { ids.add(String.valueOf(t.id)); titles.add("#" + t.id + " " + t.title + (t.clientName.isEmpty() ? "" : " \u2013 " + t.clientName)); }
                } else if (kind.equals("task")) {
                    for (Tasks.Task t : Tasks.all(this)) if (!t.isDone()) { ids.add(String.valueOf(t.id)); titles.add(t.title + (t.client.isEmpty() ? "" : " \u2013 " + t.client)); }
                } else {
                    org.json.JSONArray ps = ProjectsActivity.Store.all(this);
                    for (int i = 0; i < ps.length(); i++) { org.json.JSONObject p = ps.getJSONObject(i); ids.add(p.optString("id")); titles.add(p.optString("name")); }
                }
            } catch (Exception ignored) { Err.log(ignored); }
            if (ids.isEmpty()) { android.widget.Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05DE\u05D4\u05E1\u05D5\u05D2 \u05D4\u05D6\u05D4"), android.widget.Toast.LENGTH_SHORT).show(); return; }
            final EditText fl = new EditText(this);
            fl.setHint(T.t("\u05D7\u05D9\u05E4\u05D5\u05E9"));
            final android.widget.ListView lv = new android.widget.ListView(this);
            final android.widget.ArrayAdapter<String> ad = new android.widget.ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>(titles));
            lv.setAdapter(ad);
            LinearLayout l = new LinearLayout(this);
            l.setOrientation(LinearLayout.VERTICAL);
            l.addView(fl);
            l.addView(lv, new LinearLayout.LayoutParams(-1, Ui.dp(this, 360)));
            final AlertDialog dlg = new AlertDialog.Builder(this).setTitle(names[w]).setView(l).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).create();
            fl.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                public void onTextChanged(CharSequence s, int a, int b, int c) { ad.getFilter().filter(s); }
                public void afterTextChanged(android.text.Editable s) { }
            });
            lv.setOnItemClickListener((pa, v, pos, x) -> {
                String t = ad.getItem(pos);
                int k = titles.indexOf(t);
                dlg.dismiss();
                if (k < 0) return;
                if (done != null) {
                    final String lid = ids.get(k);
                    new Thread(() -> {
                        CallRec.attach(getApplicationContext(), done, kind, lid, t);
                        runOnUiThread(() -> android.widget.Toast.makeText(this, T.t("\u05E7\u05D5\u05E9\u05E8 \u2713 \u2013 \u05D4\u05E1\u05D9\u05DB\u05D5\u05DD \u05E0\u05D5\u05E1\u05E3 \u05DC") + t, android.widget.Toast.LENGTH_LONG).show());
                    }).start();
                } else go(r, r.client, r.supplier, kind, ids.get(k), t);
            });
            dlg.show();
        }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }
}
