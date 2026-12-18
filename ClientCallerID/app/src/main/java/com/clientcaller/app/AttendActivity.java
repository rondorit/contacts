package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Bundle;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.google.firebase.firestore.DocumentSnapshot;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** \u23F1\uFE0F Attendance: the punch button, the month (mine, or the whole team for admins), edits, Excel / PDF / share. */
public class AttendActivity extends Activity {
    private LinearLayout box, list;
    private TextView btn, monthT, totals;
    private final Calendar month = Calendar.getInstance();
    private String who = "me";              // "me", "all" or a uid (admins)
    private boolean onlyIssues;             // managers: only what needs a look
    private TextView guardT, signT;
    private final List<Shift> shifts = new ArrayList<>();
    private final Map<String, String> people = new LinkedHashMap<>();   // uid -> name (from the month's shifts)

    static final class Shift {
        String id = "", uid = "", name = "", note = "", via = "", place = "";
        long in, out, reqIn, reqOut;
        boolean gps, edited, pending, locked, checked, hasReq;
        String reqNote = "";
        final List<String> flags = new ArrayList<>();
        boolean issue() { return pending || hasReq || (!checked && (!flags.isEmpty() || edited)); }
        long len() { return out > 0 ? out - in : (dayOf(in) == dayOf(System.currentTimeMillis()) ? System.currentTimeMillis() - in : 0); }
    }

    private static long dayOf(long t) { return Attend.dayStart(t); }

    private int dp(int v) { return Ui.dp(this, v); }

    private static final String[] DAYS = {"\u05D0\u05F3", "\u05D1\u05F3", "\u05D2\u05F3", "\u05D3\u05F3", "\u05D4\u05F3", "\u05D5\u05F3", "\u05E9\u05F3"};
    private static final String[] MONTHS = {"\u05D9\u05E0\u05D5\u05D0\u05E8", "\u05E4\u05D1\u05E8\u05D5\u05D0\u05E8", "\u05DE\u05E8\u05E5", "\u05D0\u05E4\u05E8\u05D9\u05DC", "\u05DE\u05D0\u05D9", "\u05D9\u05D5\u05E0\u05D9", "\u05D9\u05D5\u05DC\u05D9", "\u05D0\u05D5\u05D2\u05D5\u05E1\u05D8", "\u05E1\u05E4\u05D8\u05DE\u05D1\u05E8", "\u05D0\u05D5\u05E7\u05D8\u05D5\u05D1\u05E8", "\u05E0\u05D5\u05D1\u05DE\u05D1\u05E8", "\u05D3\u05E6\u05DE\u05D1\u05E8"};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Modules.gate(this, Modules.ATTEND)) return;
        month.set(Calendar.DAY_OF_MONTH, 1);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Theme.CANVAS);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(16), dp(16), dp(24));
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sv.addView(box);
        setContentView(sv);
        box.addView(Ui.text(this, "\u23F1\uFE0F \u05E9\u05E2\u05D5\u05DF \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA", 24, Theme.TEXT_PRIMARY, true));

        btn = Ui.text(this, "", 22, Theme.ON_MINT, true);
        btn.setGravity(Gravity.CENTER);
        btn.setMinHeight(dp(76));
        btn.setOnClickListener(v -> Attend.toggle(this, () -> { state(); load(); }));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.topMargin = dp(12);
        box.addView(btn, bl);

        LinearLayout nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setPadding(0, dp(14), 0, dp(4));
        TextView prev = Ui.text(this, "  \u203A  ", 26, Theme.MINT, true), next = Ui.text(this, "  \u2039  ", 26, Theme.MINT, true);
        monthT = Ui.text(this, "", 19, Theme.TEXT_PRIMARY, true);
        monthT.setGravity(Gravity.CENTER);
        prev.setOnClickListener(v -> { month.add(Calendar.MONTH, -1); load(); });
        next.setOnClickListener(v -> { month.add(Calendar.MONTH, 1); load(); });
        nav.addView(prev);
        nav.addView(monthT, new LinearLayout.LayoutParams(0, -2, 1f));
        nav.addView(next);
        box.addView(nav);

        if (Sync.admin()) {
            TextView whoT = Ui.text(this, "", 15, Theme.MINT, true);
            whoT.setPadding(0, dp(6), 0, dp(6));
            whoT.setOnClickListener(v -> pickWho(whoT));
            whoT.setText("\uD83D\uDC64 \u05D4\u05E0\u05D5\u05DB\u05D7\u05D5\u05EA \u05E9\u05DC\u05D9 \u25BE");
            box.addView(whoT);
        }

        guardT = Ui.text(this, "", 14, Theme.TEXT_SECONDARY, false);
        guardT.setPadding(0, dp(8), 0, dp(4));
        guardT.setOnClickListener(v -> guardInfo());
        box.addView(guardT);
        if (Sync.admin() || Cloud.isOwner()) {
            LinearLayout mg = new LinearLayout(this);
            mg.setPadding(0, dp(6), 0, dp(6));
            mg.addView(chip("\uD83D\uDEE1\uFE0F \u05E8\u05DE\u05D5\u05EA \u05D0\u05DB\u05D9\u05E4\u05D4", v -> policies()), new LinearLayout.LayoutParams(0, dp(48), 1f));
            mg.addView(chip("\uD83D\uDCCD \u05DE\u05E7\u05D5\u05DE\u05D5\u05EA", v -> places()), gap48());
            final TextView iss = chip("\u26A0\uFE0F \u05D7\u05E8\u05D9\u05D2\u05D9\u05DD", null);
            iss.setOnClickListener(v -> { onlyIssues = !onlyIssues; iss.setText(onlyIssues ? "\uD83D\uDCCB \u05D4\u05DB\u05DC" : "\u26A0\uFE0F \u05D7\u05E8\u05D9\u05D2\u05D9\u05DD"); if (onlyIssues && "me".equals(who)) { who = "all"; } load(); });
            mg.addView(iss, gap48());
            box.addView(mg);
        }
        signT = Ui.text(this, "", 15, Theme.WARNING, true);
        signT.setPadding(0, dp(6), 0, dp(6));
        signT.setVisibility(View.GONE);
        box.addView(signT);
        totals = Ui.text(this, "", 15, Theme.TEXT_SECONDARY, false);
        totals.setPadding(0, dp(4), 0, dp(8));
        box.addView(totals);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        box.addView(list);

        LinearLayout acts = new LinearLayout(this);
        acts.setPadding(0, dp(14), 0, 0);
        acts.addView(chip("\uD83D\uDCCA Excel", v -> excel()), new LinearLayout.LayoutParams(0, dp(52), 1f));
        acts.addView(chip("\uD83D\uDCC4 PDF", v -> pdf()), gap());
        acts.addView(chip("\uD83D\uDCE4 \u05E9\u05EA\u05E3", v -> shareText()), gap());
        box.addView(acts);
        TextView set = Ui.text(this, "\u2699\uFE0F \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA: \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05DE\u05E7\u05D5\u05DD \u05D4\u05E2\u05D1\u05D5\u05D3\u05D4", 15, Theme.MINT, true);
        set.setPadding(0, dp(18), 0, dp(10));
        set.setOnClickListener(v -> settings());
        box.addView(set);
        if (!Attend.ready()) totals.setText("\u05E0\u05D5\u05DB\u05D7\u05D5\u05EA \u05E2\u05D5\u05D1\u05D3\u05EA \u05D3\u05E8\u05DA \u05D4\u05E2\u05E0\u05DF \u2013 \u05D9\u05E9 \u05DC\u05D4\u05EA\u05D7\u05D1\u05E8: \u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u2601\uFE0F \u05E2\u05E0\u05DF");
        if (getIntent().getBooleanExtra("issues", false) && boss()) { onlyIssues = true; who = "all"; }
        if (getIntent().getBooleanExtra("policies", false) && boss()) btn.postDelayed(this::policies, 350);
        if (getIntent().getBooleanExtra("punch", false)) btn.postDelayed(() -> Attend.toggle(this, () -> { state(); load(); }), 400);
    }

    private LinearLayout.LayoutParams gap48() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(48), 1f);
        l.setMarginStart(dp(8));
        return l;
    }

    private LinearLayout.LayoutParams gap() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(52), 1f);
        l.setMarginStart(dp(8));
        return l;
    }

    private TextView chip(String s, View.OnClickListener l) {
        TextView t = Ui.text(this, s, 16, Theme.TEXT_PRIMARY, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Theme.shape(Theme.SURFACE_RAISED, 14, this));
        t.setOnClickListener(l);
        return t;
    }

    @Override
    protected void onResume() {
        super.onResume();
        state();
        load();
        Attend.refresh(this, this::state);
    }

    private void state() {
        boolean in = Attend.isIn(this);
        btn.setText(in ? "\uD83D\uDC4B \u05D9\u05E6\u05D9\u05D0\u05D4\n" + "\u05E0\u05DB\u05E0\u05E1\u05EA \u05D1-" + Attend.hm(Attend.inAt(this)) + " \u00B7 " + Attend.dur(System.currentTimeMillis() - Attend.inAt(this))
                : "\u2705 \u05DB\u05E0\u05D9\u05E1\u05D4");
        btn.setTextColor(in ? Theme.TEXT_PRIMARY : Theme.ON_MINT);
        btn.setBackground(Theme.shape(in ? Theme.SURFACE_RAISED : Theme.MINT, 20, this));
        int lv = AttendGuard.level(this);
        java.util.List<String> fl = AttendGuard.myFlags(this);
        guardT.setText(fl.isEmpty() ? "" : "\uD83D\uDEE1\uFE0F \u05E8\u05DE\u05EA \u05D0\u05DB\u05D9\u05E4\u05D4: " + (lv >= 0 && lv < AttendGuard.LEVELS.length && fl.equals(AttendGuard.preset(lv)) ? AttendGuard.LEVELS[lv] : "\u05DE\u05D5\u05EA\u05D0\u05DE\u05EA") + " \u00B7 \u05DE\u05D4 \u05D6\u05D4 \u05D0\u05D5\u05DE\u05E8 \u203A");
        guardT.setVisibility(fl.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** What the enforcement means for me \u2013 shown openly to the worker. */
    private void guardInfo() {
        StringBuilder b = new StringBuilder();
        for (String f : AttendGuard.myFlags(this)) b.append("\u2022 ").append(AttendGuard.flagName(f)).append("\n");
        b.append("\n\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05E0\u05DC\u05E7\u05D7 \u05E8\u05E7 \u05D1\u05D3\u05D9\u05D5\u05D5\u05D7 \u05DB\u05E0\u05D9\u05E1\u05D4 / \u05D9\u05E6\u05D9\u05D0\u05D4 \u05D5\u05D1\u05D3\u05D9\u05D5\u05D5\u05D7 \"\u05D4\u05D2\u05E2\u05EA\u05D9\" \u2013 \u05DC\u05D0 \u05D1\u05DE\u05E9\u05DA \u05D4\u05D9\u05D5\u05DD \u05D5\u05DC\u05D0 \u05D0\u05D7\u05E8\u05D9 \u05D4\u05D9\u05E6\u05D9\u05D0\u05D4.");
        new AlertDialog.Builder(this).setTitle("\uD83D\uDEE1\uFE0F \u05E9\u05E2\u05D5\u05DF \u05D4\u05E0\u05D5\u05DB\u05D7\u05D5\u05EA \u05E9\u05DC\u05DA").setMessage(b.toString()).setPositiveButton("\u05D4\u05D1\u05E0\u05EA\u05D9", null).show();
    }

    // ------------------------------------------------------------------ loading

    private long from() { Calendar k = (Calendar) month.clone(); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0); return k.getTimeInMillis(); }
    private long to() { Calendar k = (Calendar) month.clone(); k.setTimeInMillis(from()); k.add(Calendar.MONTH, 1); return k.getTimeInMillis(); }

    private void load() {
        monthT.setText(MONTHS[month.get(Calendar.MONTH)] + " " + month.get(Calendar.YEAR));
        if (!Attend.ready()) return;
        final long f = from(), t = to();
        com.google.firebase.firestore.Query q = "me".equals(who)
                ? Cloud.col("attend").whereEqualTo("uid", Cloud.user().getUid())
                : Cloud.col("attend").whereGreaterThanOrEqualTo("inAt", f).whereLessThan("inAt", t);
        q.get().addOnSuccessListener(r -> {
            shifts.clear();
            for (DocumentSnapshot d : r.getDocuments()) {
                Shift s = new Shift();
                s.id = d.getId();
                s.uid = str(d, "uid"); s.name = str(d, "name"); s.note = str(d, "note"); s.via = str(d, "via");
                s.in = num(d, "inAt"); s.out = num(d, "outAt");
                s.gps = d.getDouble("inLat") != null && d.getDouble("inLat") != 0;
                s.edited = Boolean.TRUE.equals(d.getBoolean("edited"));
                s.pending = Boolean.TRUE.equals(d.getBoolean("pending"));
                s.locked = Boolean.TRUE.equals(d.getBoolean("locked"));
                s.checked = Boolean.TRUE.equals(d.getBoolean("checked"));
                s.place = str(d, "inPlace");
                Object fl = d.get("flags");
                if (fl instanceof List) for (Object x : (List<?>) fl) s.flags.add(String.valueOf(x));
                Object rq = d.get("req");
                if (rq instanceof Map) {
                    Map<?, ?> r0 = (Map<?, ?>) rq;
                    s.hasReq = true;
                    s.reqIn = r0.get("in") instanceof Number ? ((Number) r0.get("in")).longValue() : s.in;
                    s.reqOut = r0.get("out") instanceof Number ? ((Number) r0.get("out")).longValue() : s.out;
                    s.reqNote = r0.get("note") == null ? "" : String.valueOf(r0.get("note"));
                }
                if (s.in < f || s.in >= t) continue;
                if (onlyIssues && !s.issue()) continue;
                if (!"me".equals(who) && !"all".equals(who) && !who.equals(s.uid)) continue;
                if (!s.name.isEmpty()) people.put(s.uid, s.name);
                shifts.add(s);
            }
            java.util.Collections.sort(shifts, (a, b) -> a.name.equals(b.name) || "me".equals(who) ? Long.compare(a.in, b.in) : a.name.compareTo(b.name));
            show();
        }).addOnFailureListener(e -> totals.setText("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05D8\u05E2\u05D5\u05DF: " + e.getMessage()));
    }

    private static String str(DocumentSnapshot d, String k) { String v = d.getString(k); return v == null ? "" : v; }
    private static long num(DocumentSnapshot d, String k) { Long v = d.getLong(k); return v == null ? 0 : v; }

    private void show() {
        list.removeAllViews();
        long sum = 0;
        int pend = 0;
        java.util.Set<String> days = new java.util.HashSet<>();
        String lastName = null;
        boolean many = !"me".equals(who) && people.size() > 1 && "all".equals(who);
        for (final Shift s : shifts) {
            if (many && !s.name.equals(lastName)) {
                lastName = s.name;
                TextView h = Ui.text(this, "\uD83D\uDC64 " + s.name + " \u00B7 " + Attend.dur(total(s.uid)) + " \u05E9\u05E2\u05D5\u05EA", 16, Theme.MINT, true);
                h.setPadding(0, dp(12), 0, dp(4));
                list.addView(h);
            }
            if (s.pending) pend++; else sum += s.len();
            days.add(s.uid + dayOf(s.in));
            list.addView(row(s));
        }
        if ("me".equals(who)) { suggestions(); signOffer(); } else signT.setVisibility(View.GONE);
        totals.setText(shifts.isEmpty() ? (onlyIssues ? "\u2705 \u05D0\u05D9\u05DF \u05D7\u05E8\u05D9\u05D2\u05D9\u05DD \u05D1\u05D7\u05D5\u05D3\u05E9 \u05D4\u05D6\u05D4" : "\u05D0\u05D9\u05DF \u05D3\u05D9\u05D5\u05D5\u05D7\u05D9\u05DD \u05D1\u05D7\u05D5\u05D3\u05E9 \u05D4\u05D6\u05D4") : "\u05E1\u05D4\u05F4\u05DB " + Attend.dur(sum) + " \u05E9\u05E2\u05D5\u05EA \u00B7 " + days.size() + " \u05D9\u05DE\u05D9\u05DD"
                + ("me".equals(who) ? "" : " \u00B7 " + people.size() + " \u05E2\u05D5\u05D1\u05D3\u05D9\u05DD") + (pend > 0 ? " \u00B7 \u23F3 " + pend + " \u05DE\u05DE\u05EA\u05D9\u05E0\u05D9\u05DD \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8 (\u05DC\u05D0 \u05D1\u05E1\u05D4\u05F4\u05DB)" : ""));
    }

    private long total(String uid) { long t = 0; for (Shift s : shifts) if (s.uid.equals(uid)) t += s.len(); return t; }

    private String dayLabel(long t) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(t);
        return "\u05D9\u05D5\u05DD " + DAYS[k.get(Calendar.DAY_OF_WEEK) - 1] + " " + k.get(Calendar.DAY_OF_MONTH) + "/" + (k.get(Calendar.MONTH) + 1);
    }

    private View row(final Shift s) {
        String main = dayLabel(s.in) + "   " + Attend.hm(s.in) + "\u2013" + (s.out > 0 ? Attend.hm(s.out) : "\u2026") + "   " + Attend.dur(s.len());
        StringBuilder sub = new StringBuilder();
        if (s.pending) sub.append("\u23F3 \u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8 \u05DE\u05E0\u05D4\u05DC  ");
        if (s.hasReq) sub.append("\u270B \u05D1\u05E7\u05E9\u05EA \u05EA\u05D9\u05E7\u05D5\u05DF: ").append(Attend.hm(s.reqIn)).append("\u2013").append(s.reqOut > 0 ? Attend.hm(s.reqOut) : "\u2026").append(s.reqNote.isEmpty() ? "" : " (" + s.reqNote + ")").append("  ");
        if (s.locked) sub.append("\uD83D\uDD12 ");
        sub.append(s.gps ? "\uD83D\uDCCD " : "").append(s.place.isEmpty() ? "" : s.place + " ").append(s.edited ? "\u270F\uFE0F \u05EA\u05D5\u05E7\u05DF " : "")
                .append("tickets".equals(s.via) ? "\uD83D\uDCA1 \u05DC\u05E4\u05D9 \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA " : "").append("geo".equals(s.via) ? "\uD83D\uDCCD \u05D1\u05D4\u05D2\u05E2\u05D4 " : "").append(s.note);
        if (!s.flags.isEmpty() && !s.checked) for (String x : s.flags) sub.append("\n").append(AttendGuard.say(x));
        if (s.checked && !s.flags.isEmpty()) sub.append("  \u2714\uFE0F \u05E0\u05D1\u05D3\u05E7");
        boolean warn = s.pending || s.hasReq || (!s.checked && !s.flags.isEmpty());
        LinearLayout r = Ui.rowCard(this, main, sub.toString().trim(), s.out == 0 ? "\u05D1\u05E4\u05E0\u05D9\u05DD" : s.pending ? "\u23F3" : "", warn ? Theme.WARNING : Theme.MINT,
                v -> { if ((Sync.admin() || Cloud.isOwner()) && s.issue() && !mineShift(s)) review(s); else edit(s); });
        return r;
    }

    /** Work days of the month (up to today) with ticket activity and no shift: offer the hours. */
    private void suggestions() {
        long f = from(), t = Math.min(to(), Attend.dayStart(System.currentTimeMillis()));
        java.util.Set<Long> have = new java.util.HashSet<>();
        for (Shift s : shifts) have.add(dayOf(s.in));
        Calendar k = Calendar.getInstance();
        for (k.setTimeInMillis(f); k.getTimeInMillis() < t; k.add(Calendar.DAY_OF_YEAR, 1)) {
            long d = Attend.dayStart(k.getTimeInMillis());
            if (have.contains(d) || !Attend.workDay(this, k)) continue;
            final long[] act = TicketDb.get(this).activity(d, d + 86_400_000L);
            if (act == null || act[1] - act[0] < 30 * 60000) continue;
            TextView s = Ui.text(this, "\uD83D\uDCA1 " + dayLabel(d) + " \u2013 \u05D0\u05D9\u05DF \u05D3\u05D9\u05D5\u05D5\u05D7. \u05DC\u05E4\u05D9 \u05D4\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA: " + Attend.hm(act[0]) + "\u2013" + Attend.hm(act[1]) + "  \u00B7  \u05D4\u05D5\u05E1\u05E3", 14, Theme.WARNING, false);
            s.setPadding(dp(4), dp(10), dp(4), dp(10));
            s.setOnClickListener(v -> addShift(act[0], act[1], "tickets"));
            list.addView(s);
        }
    }

    // ------------------------------------------------------------------ editing

    private boolean mineShift(Shift s) { return Cloud.user() != null && Cloud.user().getUid().equals(s.uid); }

    private boolean boss() { return Sync.admin() || Cloud.isOwner(); }

    private void edit(final Shift s) {
        boolean mine = mineShift(s);
        if (!mine && !Sync.admin()) return;
        final boolean ask = !boss() && AttendGuard.on(this, AttendGuard.APPROVE);   // the worker: a request to the manager
        if (!boss() && s.locked) { Toast.makeText(this, "\uD83D\uDD12 \u05D4\u05D7\u05D5\u05D3\u05E9 \u05D0\u05D5\u05E9\u05E8 \u05D5\u05E0\u05E0\u05E2\u05DC \u2013 \u05DC\u05EA\u05D9\u05E7\u05D5\u05DF \u05E4\u05E0\u05D4 \u05DC\u05DE\u05E0\u05D4\u05DC", Toast.LENGTH_LONG).show(); return; }
        final long[] in = {s.in}, out = {s.out};
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(dp(20), dp(8), dp(20), 0);
        final TextView tin = Ui.text(this, "", 20, Theme.MINT, true), tout = Ui.text(this, "", 20, Theme.MINT, true);
        Runnable upd = () -> { tin.setText("\u05DB\u05E0\u05D9\u05E1\u05D4: " + Attend.hm(in[0]) + "  \u270F\uFE0F"); tout.setText("\u05D9\u05E6\u05D9\u05D0\u05D4: " + (out[0] > 0 ? Attend.hm(out[0]) : "\u2014") + "  \u270F\uFE0F"); };
        upd.run();
        tin.setPadding(0, dp(12), 0, dp(12));
        tout.setPadding(0, dp(12), 0, dp(12));
        tin.setOnClickListener(v -> time(in, s.in, upd));
        tout.setOnClickListener(v -> time(out, out[0] > 0 ? out[0] : s.in, upd));
        final EditText note = new EditText(this);
        note.setHint("\u05D4\u05E2\u05E8\u05D4 (\u05DE\u05D9\u05DC\u05D5\u05D0\u05D9\u05DD, \u05D7\u05D5\u05E4\u05E9, \u05E2\u05D1\u05D5\u05D3\u05D4 \u05DE\u05D4\u05D1\u05D9\u05EA\u2026)");
        note.setText(s.note);
        Ui.styleField(note);
        f.addView(tin); f.addView(tout); f.addView(note);
        if (ask) f.addView(Ui.text(this, "\u270B \u05D4\u05EA\u05D9\u05E7\u05D5\u05DF \u05D9\u05D9\u05E9\u05DC\u05D7 \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8 \u05D4\u05DE\u05E0\u05D4\u05DC", 14, Theme.WARNING, false));
        AlertDialog.Builder eb = new AlertDialog.Builder(this).setTitle(s.name.isEmpty() ? dayLabel(s.in) : s.name + " \u00B7 " + dayLabel(s.in)).setView(f)
                .setPositiveButton(ask ? "\u05E9\u05DC\u05D7 \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8" : "\u05E9\u05DE\u05D5\u05E8", (d, w) -> {
                    if (out[0] > 0 && out[0] <= in[0]) { Toast.makeText(this, "\u05E9\u05E2\u05EA \u05D4\u05D9\u05E6\u05D9\u05D0\u05D4 \u05DC\u05E4\u05E0\u05D9 \u05D4\u05DB\u05E0\u05D9\u05E1\u05D4", Toast.LENGTH_LONG).show(); return; }
                    Map<String, Object> m = new java.util.HashMap<>();
                    m.put("by", Cloud.user().getUid());
                    if (ask) {
                        Map<String, Object> r = new java.util.HashMap<>();
                        r.put("in", in[0]); r.put("out", out[0]); r.put("note", note.getText().toString().trim()); r.put("at", System.currentTimeMillis());
                        m.put("req", r);
                        Cloud.col("attend").document(s.id).update(m).addOnCompleteListener(x -> { load(); Toast.makeText(this, x.isSuccessful() ? "\u270B \u05E0\u05E9\u05DC\u05D7 \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8 \u05D4\u05DE\u05E0\u05D4\u05DC" : "\u05DC\u05D0 \u05E0\u05E9\u05DC\u05D7", Toast.LENGTH_LONG).show(); });
                        return;
                    }
                    m.put("inAt", in[0]); m.put("outAt", out[0]); m.put("note", note.getText().toString().trim());
                    if (boss() && !mineShift(s)) { m.put("pending", false); m.put("approvedBy", Cloud.user().getUid()); m.put("checked", true); m.put("req", com.google.firebase.firestore.FieldValue.delete()); }
                    m.put("edited", s.edited || in[0] != s.in || out[0] != s.out); m.put("at", System.currentTimeMillis());
                    Cloud.col("attend").document(s.id).update(m).addOnCompleteListener(x -> load());
                    if (s.out == 0 && out[0] > 0 && s.id.equals(Attend.p(this).getString("open", ""))) Attend.p(this).edit().remove("open").remove("open_at").apply();
                    state();
                })
                .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null);
        if (!ask) eb.setNeutralButton("\uD83D\uDDD1\uFE0F \u05DE\u05D7\u05E7", (d, w) -> new AlertDialog.Builder(this).setMessage("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05D4\u05D3\u05D9\u05D5\u05D5\u05D7 \u05E9\u05DC " + dayLabel(s.in) + "?")
                        .setPositiveButton("\u05DE\u05D7\u05E7", (x, y) -> {
                            Cloud.col("attend").document(s.id).delete().addOnCompleteListener(z -> load());
                            if (s.id.equals(Attend.p(this).getString("open", ""))) Attend.p(this).edit().remove("open").remove("open_at").apply();
                            state();
                        }).setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show());
        eb.show();
    }

    // ------------------------------------------------------------------ the manager: approvals, levels, places

    /** A shift that needs a look: approve, edit, reject, or mark as checked. */
    private void review(final Shift s) {
        StringBuilder b = new StringBuilder(dayLabel(s.in) + "  " + Attend.hm(s.in) + "\u2013" + (s.out > 0 ? Attend.hm(s.out) : "\u2026") + "\n");
        if (s.pending) b.append("\n\u23F3 \u05D3\u05D9\u05D5\u05D5\u05D7 \u05D1\u05E9\u05E2\u05D4 \u05E9\u05E2\u05D1\u05E8\u05D4 \u2013 \u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8");
        if (s.hasReq) b.append("\n\u270B \u05DE\u05D1\u05E7\u05E9 \u05DC\u05EA\u05E7\u05DF \u05DC-").append(Attend.hm(s.reqIn)).append("\u2013").append(s.reqOut > 0 ? Attend.hm(s.reqOut) : "\u2026").append(s.reqNote.isEmpty() ? "" : "\n   \"" + s.reqNote + "\"");
        for (String x : s.flags) b.append("\n").append(AttendGuard.say(x));
        if (!s.note.isEmpty()) b.append("\n\n\uD83D\uDCDD ").append(s.note);
        final String[] acts = {"\u2705 \u05D0\u05E9\u05E8" + (s.hasReq ? " \u05D0\u05EA \u05D4\u05EA\u05D9\u05E7\u05D5\u05DF" : ""), "\u270F\uFE0F \u05E2\u05E8\u05D5\u05DA \u05E9\u05E2\u05D5\u05EA", s.hasReq ? "\u274C \u05D3\u05D7\u05D4 \u05D0\u05EA \u05D1\u05E7\u05E9\u05EA \u05D4\u05EA\u05D9\u05E7\u05D5\u05DF" : s.pending ? "\u274C \u05D3\u05D7\u05D4 (\u05DE\u05D7\u05E7 \u05D0\u05EA \u05D4\u05D3\u05D9\u05D5\u05D5\u05D7)" : "\u2714\uFE0F \u05E1\u05DE\u05DF \u05DB\u05E0\u05D1\u05D3\u05E7"};
        new AlertDialog.Builder(this).setTitle("\uD83D\uDC64 " + s.name).setMessage(b.toString())
                .setPositiveButton(acts[0], (d, w) -> {
                    Map<String, Object> m = new java.util.HashMap<>();
                    m.put("by", Cloud.user().getUid()); m.put("pending", false); m.put("checked", true); m.put("approvedBy", Cloud.user().getUid());
                    if (s.hasReq) { m.put("inAt", s.reqIn); m.put("outAt", s.reqOut); if (!s.reqNote.isEmpty()) m.put("note", s.reqNote); m.put("edited", true); m.put("req", com.google.firebase.firestore.FieldValue.delete()); }
                    Cloud.col("attend").document(s.id).update(m).addOnCompleteListener(x -> load());
                })
                .setNeutralButton(acts[1], (d, w) -> edit(s))
                .setNegativeButton(acts[2], (d, w) -> {
                    Map<String, Object> m = new java.util.HashMap<>();
                    m.put("by", Cloud.user().getUid());
                    if (s.hasReq) { m.put("req", com.google.firebase.firestore.FieldValue.delete()); m.put("checked", true); }
                    else if (s.pending) { Cloud.col("attend").document(s.id).delete().addOnCompleteListener(x -> load()); return; }
                    else m.put("checked", true);
                    Cloud.col("attend").document(s.id).update(m).addOnCompleteListener(x -> load());
                }).show();
    }

    /** Enforcement level for each worker. Managers set the workers'; the owner (super user) \u2013 the managers' too. */
    private void policies() {
        Cloud.col("members").get().addOnSuccessListener(mq -> Cloud.col("attendPolicy").get().addOnCompleteListener(pq -> {
            final Map<String, DocumentSnapshot> pol = new java.util.HashMap<>();
            if (pq.isSuccessful() && pq.getResult() != null) for (DocumentSnapshot d : pq.getResult().getDocuments()) pol.put(d.getId(), d);
            final List<DocumentSnapshot> ms = new ArrayList<>(mq.getDocuments());
            String[] rows = new String[ms.size()];
            for (int i = 0; i < ms.size(); i++) {
                DocumentSnapshot m = ms.get(i);
                DocumentSnapshot p = pol.get(m.getId());
                rows[i] = (Cloud.ROLE_ADMIN.equals(m.getString("role")) ? "\uD83E\uDDD1\u200D\uD83D\uDCBC " : "\uD83D\uDC77 ") + (m.getString("name") == null ? m.getString("email") : m.getString("name"))
                        + " \u00B7 " + levelName(p);
            }
            new AlertDialog.Builder(this).setTitle("\uD83D\uDEE1\uFE0F \u05E8\u05DE\u05EA \u05D0\u05DB\u05D9\u05E4\u05D4 \u05DC\u05DB\u05DC \u05E2\u05D5\u05D1\u05D3").setItems(rows, (d, w) -> {
                DocumentSnapshot m = ms.get(w);
                boolean isAdmin = Cloud.ROLE_ADMIN.equals(m.getString("role"));
                String me = Cloud.user().getUid();
                if (!Cloud.isOwner() && (isAdmin || m.getId().equals(me))) {
                    Toast.makeText(this, "\u05D0\u05EA \u05E8\u05DE\u05EA \u05D4\u05D0\u05DB\u05D9\u05E4\u05D4 \u05E9\u05DC \u05DE\u05E0\u05D4\u05DC\u05D9\u05DD \u05E7\u05D5\u05D1\u05E2 \u05DE\u05E0\u05D4\u05DC \u05D4\u05E2\u05DC (\u05D1\u05E2\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF)", Toast.LENGTH_LONG).show();
                    return;
                }
                setLevel(m.getId(), m.getString("name") == null ? "" : m.getString("name"), pol.get(m.getId()));
            }).setNegativeButton("\u05E1\u05D2\u05D5\u05E8", null).show();
        })).addOnFailureListener(e -> Toast.makeText(this, "\u05DC\u05D0 \u05E0\u05D8\u05E2\u05DF: " + e.getMessage(), Toast.LENGTH_LONG).show());
    }

    private static List<String> flagsOf(DocumentSnapshot p) {
        List<String> out = new ArrayList<>();
        if (p != null && p.get("f") instanceof List) for (Object x : (List<?>) p.get("f")) out.add(String.valueOf(x));
        return out;
    }

    private static String levelName(DocumentSnapshot p) {
        if (p == null || !p.exists()) return AttendGuard.LEVELS[0];
        Long l = p.getLong("level");
        int lv = l == null ? 0 : l.intValue();
        return lv >= 0 && lv < AttendGuard.LEVELS.length && flagsOf(p).equals(AttendGuard.preset(lv)) ? AttendGuard.LEVELS[lv] : "\u05DE\u05D5\u05EA\u05D0\u05DE\u05EA (" + flagsOf(p).size() + ")";
    }

    private void setLevel(final String uid, final String name, DocumentSnapshot cur) {
        String[] items = new String[AttendGuard.LEVELS.length];
        for (int i = 0; i < items.length; i++) items[i] = AttendGuard.LEVELS[i] + "\n" + AttendGuard.LEVEL_INFO[i];
        Long l = cur == null ? null : cur.getLong("level");
        final List<String> curF = flagsOf(cur);
        new AlertDialog.Builder(this).setTitle("\uD83D\uDEE1\uFE0F " + name)
                .setSingleChoiceItems(items, l == null ? 0 : Math.max(0, Math.min(3, l.intValue())), (d, w) -> {
                    d.dismiss();
                    savePolicy(uid, name, w, AttendGuard.preset(w));
                })
                .setNeutralButton("\u2699\uFE0F \u05D4\u05EA\u05D0\u05DE\u05D4 \u05D0\u05D9\u05E9\u05D9\u05EA", (d, w) -> {
                    final boolean[] on = new boolean[AttendGuard.FLAGS.length];
                    for (int i = 0; i < on.length; i++) on[i] = curF.contains(AttendGuard.FLAGS[i]);
                    new AlertDialog.Builder(this).setTitle("\u2699\uFE0F " + name)
                            .setMultiChoiceItems(AttendGuard.FLAG_NAMES, on, (x, i, c) -> on[i] = c)
                            .setPositiveButton("\u05E9\u05DE\u05D5\u05E8", (x, y) -> {
                                List<String> f = new ArrayList<>();
                                for (int i = 0; i < on.length; i++) if (on[i]) f.add(AttendGuard.FLAGS[i]);
                                int lv = 0;
                                for (int k = 3; k >= 0; k--) if (f.containsAll(AttendGuard.preset(k))) { lv = k; break; }
                                savePolicy(uid, name, lv, f);
                            }).setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
                })
                .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
    }

    private void savePolicy(String uid, String name, int level, List<String> f) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("level", level); m.put("f", f); m.put("name", name); m.put("by", Cloud.user().getUid()); m.put("at", System.currentTimeMillis());
        Cloud.col("attendPolicy").document(uid).set(m).addOnCompleteListener(x -> Toast.makeText(this,
                x.isSuccessful() ? "\uD83D\uDEE1\uFE0F " + name + ": " + (f.isEmpty() ? "\u05D1\u05DC\u05D9 \u05D0\u05DB\u05D9\u05E4\u05D4" : f.size() + " \u05DB\u05DC\u05DC\u05D9\u05DD") + " \u2013 \u05D4\u05E2\u05D5\u05D1\u05D3 \u05E8\u05D5\u05D0\u05D4 \u05D0\u05EA \u05D6\u05D4 \u05D1\u05E9\u05E2\u05D5\u05DF \u05E9\u05DC\u05D5" : "\u05DC\u05D0 \u05E0\u05E9\u05DE\u05E8: " + x.getException(), Toast.LENGTH_LONG).show());
    }

    /** Known places of the organisation (office, warehouse\u2026): a clock-in there needs no reason. */
    private void places() {
        final org.json.JSONArray a = AttendGuard.places(this);
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) rows.add("\uD83D\uDCCD " + a.optJSONObject(i).optString("n") + " \u00B7 " + a.optJSONObject(i).optInt("r") + " \u05DE'  (\u05D4\u05E7\u05E9\u05D4 \u2013 \u05DE\u05D7\u05D9\u05E7\u05D4)");
        rows.add("\u2795 \u05D4\u05D5\u05E1\u05E3 \u05D0\u05EA \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D4\u05E0\u05D5\u05DB\u05D7\u05D9");
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCCD \u05DE\u05E7\u05D5\u05DE\u05D5\u05EA \u05DE\u05D5\u05DB\u05E8\u05D9\u05DD \u05DC\u05DB\u05E0\u05D9\u05E1\u05D4").setItems(rows.toArray(new String[0]), (d, w) -> {
            if (w < a.length()) {
                new AlertDialog.Builder(this).setMessage("\u05DC\u05D4\u05E1\u05D9\u05E8 \u05D0\u05EA \"" + a.optJSONObject(w).optString("n") + "\"?").setPositiveButton("\u05D4\u05E1\u05E8", (x, y) -> {
                    org.json.JSONArray b = new org.json.JSONArray();
                    for (int i = 0; i < a.length(); i++) if (i != w) b.put(a.optJSONObject(i));
                    savePlaces(b);
                }).setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
                return;
            }
            final EditText e = new EditText(this);
            e.setHint("\u05E9\u05DD: \u05DE\u05E9\u05E8\u05D3 / \u05DE\u05D7\u05E1\u05DF / \u05D7\u05D3\u05E8 \u05E9\u05E8\u05EA\u05D9\u05DD");
            new AlertDialog.Builder(this).setTitle("\u2795 \u05DE\u05E7\u05D5\u05DD \u05DE\u05D5\u05DB\u05E8").setView(e)
                    .setItems(new String[]{"\u05E8\u05D3\u05D9\u05D5\u05E1 100 \u05DE'", "\u05E8\u05D3\u05D9\u05D5\u05E1 200 \u05DE'", "\u05E8\u05D3\u05D9\u05D5\u05E1 500 \u05DE'"}, (x, r) -> Attend.where(this, l -> {
                        if (l == null) { Toast.makeText(this, "\u05DC\u05D0 \u05D4\u05EA\u05E7\u05D1\u05DC \u05DE\u05D9\u05E7\u05D5\u05DD", Toast.LENGTH_LONG).show(); return; }
                        try {
                            String n = e.getText().toString().trim();
                            a.put(new org.json.JSONObject().put("n", n.isEmpty() ? "\u05DE\u05E7\u05D5\u05DD " + (a.length() + 1) : n).put("lat", l.getLatitude()).put("lng", l.getLongitude())
                                    .put("r", r == 0 ? 100 : r == 1 ? 200 : 500));
                            savePlaces(a);
                        } catch (Exception ignored) { Err.log(ignored); }
                    })).setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
        }).setNegativeButton("\u05E1\u05D2\u05D5\u05E8", null).show();
    }

    private void savePlaces(org.json.JSONArray a) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            org.json.JSONObject o = a.optJSONObject(i);
            Map<String, Object> m = new java.util.HashMap<>();
            m.put("n", o.optString("n")); m.put("lat", o.optDouble("lat")); m.put("lng", o.optDouble("lng")); m.put("r", o.optInt("r", 200));
            list.add(m);
        }
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("list", list); m.put("by", Cloud.user().getUid()); m.put("at", System.currentTimeMillis());
        Cloud.col("attendPolicy").document("_places").set(m).addOnCompleteListener(x -> Toast.makeText(this, x.isSuccessful() ? "\uD83D\uDCCD \u05E0\u05E9\u05DE\u05E8" : "\u05DC\u05D0 \u05E0\u05E9\u05DE\u05E8", Toast.LENGTH_SHORT).show());
    }

    // ------------------------------------------------------------------ the worker signs the month

    /** A past month with unlocked shifts, when monthly sign-off is on: sign \u2192 the month is locked. */
    private void signOffer() {
        signT.setVisibility(View.GONE);
        if (!AttendGuard.on(this, AttendGuard.SIGN) || to() > System.currentTimeMillis()) return;
        final List<Shift> open = new ArrayList<>();
        long sum = 0;
        for (Shift s : shifts) if (!s.locked && !s.pending && s.out > 0) { open.add(s); sum += s.len(); }
        if (open.isEmpty()) return;
        final String what = MONTHS[month.get(Calendar.MONTH)] + " " + month.get(Calendar.YEAR) + " \u00B7 " + Attend.dur(sum) + " \u05E9\u05E2\u05D5\u05EA";
        signT.setText("\u270D\uFE0F \u05D0\u05E9\u05E8 \u05D5\u05D7\u05EA\u05D5\u05DD \u05E2\u05DC \u05D4\u05E9\u05E2\u05D5\u05EA \u05E9\u05DC " + what + " \u203A");
        signT.setVisibility(View.VISIBLE);
        signT.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("\u270D\uFE0F \u05D0\u05D9\u05E9\u05D5\u05E8 \u05E9\u05E2\u05D5\u05EA")
                .setMessage("\u05D0\u05E0\u05D9 \u05DE\u05D0\u05E9\u05E8 \u05E9\u05D4\u05E9\u05E2\u05D5\u05EA \u05E9\u05DC " + what + " \u05E0\u05DB\u05D5\u05E0\u05D5\u05EA.\n\u05D0\u05D7\u05E8\u05D9 \u05D4\u05D0\u05D9\u05E9\u05D5\u05E8 \u05D4\u05D7\u05D5\u05D3\u05E9 \u05E0\u05E0\u05E2\u05DC, \u05D5\u05EA\u05D9\u05E7\u05D5\u05DF \u05E8\u05E7 \u05D3\u05E8\u05DA \u05D4\u05DE\u05E0\u05D4\u05DC.")
                .setPositiveButton("\u05DE\u05D0\u05E9\u05E8", (d, w) -> AttendGuard.biometric(this, "\u05D0\u05D9\u05E9\u05D5\u05E8 \u05E9\u05E2\u05D5\u05EA " + what, () -> {
                    com.google.firebase.firestore.WriteBatch b = Cloud.db().batch();
                    for (Shift s : open) {
                        Map<String, Object> m = new java.util.HashMap<>();
                        m.put("locked", true); m.put("by", Cloud.user().getUid());
                        b.update(Cloud.col("attend").document(s.id), m);
                    }
                    Map<String, Object> sg = new java.util.HashMap<>();
                    sg.put("uid", Cloud.user().getUid()); sg.put("name", Sync.myName()); sg.put("month", String.format(java.util.Locale.ROOT, "%04d-%02d", month.get(Calendar.YEAR), month.get(Calendar.MONTH) + 1));
                    sg.put("text", what); sg.put("at", System.currentTimeMillis());
                    b.set(Cloud.col("attendSign").document(Cloud.user().getUid() + "_" + sg.get("month")), sg);
                    b.commit().addOnCompleteListener(x -> { Toast.makeText(this, x.isSuccessful() ? "\u270D\uFE0F \u05D4\u05D7\u05D5\u05D3\u05E9 \u05D0\u05D5\u05E9\u05E8 \u05D5\u05E0\u05E0\u05E2\u05DC" : "\u05DC\u05D0 \u05E0\u05E9\u05DE\u05E8", Toast.LENGTH_LONG).show(); load(); });
                }))
                .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show());
    }

    private void time(final long[] slot, long base, final Runnable after) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(slot[0] > 0 ? slot[0] : base);
        new android.app.TimePickerDialog(this, (tp, h, m) -> {
            Calendar o = Calendar.getInstance();
            o.setTimeInMillis(base);
            o.set(Calendar.HOUR_OF_DAY, h); o.set(Calendar.MINUTE, m); o.set(Calendar.SECOND, 0);
            slot[0] = o.getTimeInMillis();
            after.run();
        }, k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE), true).show();
    }

    private void addShift(long in, long out, String via) {
        if (!Attend.ready()) return;
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("uid", Cloud.user().getUid()); m.put("name", Sync.myName());
        m.put("inAt", in); m.put("outAt", out); m.put("via", via);
        m.put("inLat", 0.0); m.put("inLng", 0.0); m.put("note", ""); m.put("edited", true); m.put("at", System.currentTimeMillis());
        m.put("by", Cloud.user().getUid());
        if (!boss() && AttendGuard.on(this, AttendGuard.APPROVE)) { m.put("pending", true); m.put("flags", java.util.Collections.singletonList("retro:in")); }
        Cloud.col("attend").add(m).addOnCompleteListener(x -> load());
    }

    private void pickWho(final TextView whoT) {
        final List<String> ids = new ArrayList<>(), names = new ArrayList<>();
        ids.add("me"); names.add("\uD83D\uDC64 \u05D4\u05E0\u05D5\u05DB\u05D7\u05D5\u05EA \u05E9\u05DC\u05D9");
        ids.add("all"); names.add("\uD83D\uDC65 \u05DB\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA");
        for (Map.Entry<String, String> e : people.entrySet()) { ids.add(e.getKey()); names.add("   " + e.getValue()); }
        new AlertDialog.Builder(this).setItems(names.toArray(new String[0]), (d, w) -> {
            who = ids.get(w);
            whoT.setText(names.get(w).trim() + " \u25BE");
            load();
        }).show();
    }

    // ------------------------------------------------------------------ settings

    private void settings() {
        final String[] items = {
                (Attend.remind(this) ? "\uD83D\uDD14 \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA: \u05E4\u05D5\u05E2\u05DC\u05D5\u05EA" : "\uD83D\uDD15 \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA: \u05DB\u05D1\u05D5\u05D9\u05D5\u05EA"),
                "\u23F0 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DB\u05E0\u05D9\u05E1\u05D4: " + hm(Attend.remIn(this)),
                "\u23F0 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D9\u05E6\u05D9\u05D0\u05D4: " + hm(Attend.remOut(this)),
                "\uD83D\uDCC5 \u05D9\u05DE\u05D9 \u05E2\u05D1\u05D5\u05D3\u05D4",
                Attend.hasWork(this) ? "\uD83D\uDCCD \u05DE\u05E7\u05D5\u05DD \u05D4\u05E2\u05D1\u05D5\u05D3\u05D4: \u05DE\u05D5\u05D2\u05D3\u05E8 (" + Attend.p(this).getInt("w_r", 300) + " \u05DE') \u2013 \u05DC\u05E2\u05D3\u05DB\u05DF \u05DC\u05DE\u05D9\u05E7\u05D5\u05DD \u05D4\u05E0\u05D5\u05DB\u05D7\u05D9" : "\uD83D\uDCCD \u05E7\u05D1\u05E2 \u05D0\u05EA \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D4\u05E0\u05D5\u05DB\u05D7\u05D9 \u05DB\u05DE\u05E7\u05D5\u05DD \u05D4\u05E2\u05D1\u05D5\u05D3\u05D4",
                Attend.hasWork(this) ? "\u274C \u05D4\u05E1\u05E8 \u05D0\u05EA \u05DE\u05E7\u05D5\u05DD \u05D4\u05E2\u05D1\u05D5\u05D3\u05D4" : "",
                boss() ? "\uD83D\uDEE1\uFE0F \u05E8\u05DE\u05D5\u05EA \u05D0\u05DB\u05D9\u05E4\u05D4 \u05DC\u05E2\u05D5\u05D1\u05D3\u05D9\u05DD" : "", boss() ? "\uD83D\uDCCD \u05DE\u05E7\u05D5\u05DE\u05D5\u05EA \u05DE\u05D5\u05DB\u05E8\u05D9\u05DD \u05DC\u05DB\u05E0\u05D9\u05E1\u05D4" : ""};
        List<String> show = new ArrayList<>();
        for (String s : items) if (!s.isEmpty()) show.add(s);
        new AlertDialog.Builder(this).setTitle("\u2699\uFE0F \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA").setItems(show.toArray(new String[0]), (d, w) -> {
            if (w == 0) { Attend.p(this).edit().putBoolean("remind", !Attend.remind(this)).apply(); Attend.schedule(this); settings(); }
            else if (w == 1 || w == 2) {
                final String key = w == 1 ? "rem_in" : "rem_out";
                int cur = w == 1 ? Attend.remIn(this) : Attend.remOut(this);
                new android.app.TimePickerDialog(this, (tp, h, m) -> { Attend.p(this).edit().putInt(key, h * 60 + m).apply(); Attend.schedule(this); settings(); }, cur / 60, cur % 60, true).show();
            } else if (w == 3) days();
            else if (w == 4) {
                if (!Geo.fineGranted(this) || !Geo.backgroundGranted(this)) {
                    new AlertDialog.Builder(this).setTitle("\uD83D\uDCCD \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD")
                            .setMessage("\u05DB\u05D3\u05D9 \u05DC\u05E7\u05D1\u05DC \u05D4\u05E6\u05E2\u05D4 \u05DC\u05D3\u05D5\u05D5\u05D7 \u05DB\u05E9\u05DE\u05D2\u05D9\u05E2\u05D9\u05DD \u05DC\u05E2\u05D1\u05D5\u05D3\u05D4 \u05D5\u05D9\u05D5\u05E6\u05D0\u05D9\u05DD \u05DE\u05DE\u05E0\u05D4, \u05E6\u05E8\u05D9\u05DA \u05DC\u05D0\u05E9\u05E8 \u05DE\u05D9\u05E7\u05D5\u05DD \"\u05DB\u05DC \u05D4\u05D6\u05DE\u05DF\" (\u05D1\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u2190 \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u2190 \u05DE\u05D9\u05E7\u05D5\u05DD).\n\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05E0\u05E9\u05DE\u05E8 \u05E8\u05E7 \u05D1\u05D3\u05D9\u05D5\u05D5\u05D7 \u05D4\u05DB\u05E0\u05D9\u05E1\u05D4 \u05D5\u05D4\u05D9\u05E6\u05D9\u05D0\u05D4.")
                            .setPositiveButton("\u05E4\u05EA\u05D7 \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA", (x, y) -> startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))))
                            .setNeutralButton("\u05E9\u05DE\u05D5\u05E8 \u05D1\u05DB\u05DC \u05D6\u05D0\u05EA", (x, y) -> Attend.hereAsWork(this, 300, null))
                            .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
                    if (!Geo.fineGranted(this)) requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION}, Geo.REQ_FINE);
                    return;
                }
                Attend.hereAsWork(this, 300, null);
            } else if (show.get(w).startsWith("\u274C")) { Attend.clearWork(this); Toast.makeText(this, "\u05DE\u05E7\u05D5\u05DD \u05D4\u05E2\u05D1\u05D5\u05D3\u05D4 \u05D4\u05D5\u05E1\u05E8", Toast.LENGTH_SHORT).show(); }
            else if (show.get(w).startsWith("\uD83D\uDEE1\uFE0F")) policies();
            else if (show.get(w).startsWith("\uD83D\uDCCD \u05DE\u05E7\u05D5\u05DE\u05D5\u05EA")) places();
        }).setNegativeButton("\u05E1\u05D2\u05D5\u05E8", null).show();
    }

    private static String hm(int min) { return (min / 60 < 10 ? "0" : "") + (min / 60) + ":" + (min % 60 < 10 ? "0" : "") + (min % 60); }

    private void days() {
        final String[] names = {"\u05E8\u05D0\u05E9\u05D5\u05DF", "\u05E9\u05E0\u05D9", "\u05E9\u05DC\u05D9\u05E9\u05D9", "\u05E8\u05D1\u05D9\u05E2\u05D9", "\u05D7\u05DE\u05D9\u05E9\u05D9", "\u05E9\u05D9\u05E9\u05D9", "\u05E9\u05D1\u05EA"};
        String cur = Attend.p(this).getString("days", "12345");
        final boolean[] on = new boolean[7];
        for (int i = 0; i < 7; i++) on[i] = cur.indexOf(String.valueOf(i + 1)) >= 0;
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCC5 \u05D9\u05DE\u05D9 \u05E2\u05D1\u05D5\u05D3\u05D4 (\u05DC\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05DC\u05D4\u05E6\u05E2\u05D5\u05EA)").setMultiChoiceItems(names, on, (d, w, c) -> on[w] = c)
                .setPositiveButton("\u05E9\u05DE\u05D5\u05E8", (d, w) -> {
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < 7; i++) if (on[i]) b.append(i + 1);
                    Attend.p(this).edit().putString("days", b.toString()).apply();
                    Attend.schedule(this);
                }).setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
    }

    // ------------------------------------------------------------------ export

    private String title() {
        String w = "me".equals(who) ? Sync.myName() : "all".equals(who) ? "\u05DB\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA" : people.get(who);
        return "\u05D3\u05D5\u05D7 \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA \u00B7 " + MONTHS[month.get(Calendar.MONTH)] + " " + month.get(Calendar.YEAR) + " \u00B7 " + w;
    }

    private String file(String ext) {
        return "attendance-" + month.get(Calendar.YEAR) + "-" + (month.get(Calendar.MONTH) + 1) + "." + ext;
    }

    private void excel() {
        if (shifts.isEmpty()) { Toast.makeText(this, "\u05D0\u05D9\u05DF \u05D3\u05D9\u05D5\u05D5\u05D7\u05D9\u05DD \u05DC\u05D9\u05D9\u05E6\u05D0", Toast.LENGTH_SHORT).show(); return; }
        final ClientStore table = new ClientStore();
        for (String c : new String[]{"\u05E2\u05D5\u05D1\u05D3", "\u05EA\u05D0\u05E8\u05D9\u05DA", "\u05D9\u05D5\u05DD", "\u05DB\u05E0\u05D9\u05E1\u05D4", "\u05D9\u05E6\u05D9\u05D0\u05D4", "\u05E9\u05E2\u05D5\u05EA", "\u05E9\u05E2\u05D5\u05EA (\u05E2\u05E9\u05E8\u05D5\u05E0\u05D9)", "\u05D4\u05E2\u05E8\u05D4", "\u05EA\u05D5\u05E7\u05DF \u05D9\u05D3\u05E0\u05D9\u05EA", "\u05DE\u05D9\u05E7\u05D5\u05DD"}) table.headers.add(c);
        for (Shift s : shifts) {
            List<String> r = new ArrayList<>();
            Calendar k = Calendar.getInstance(); k.setTimeInMillis(s.in);
            r.add(s.name);
            r.add(k.get(Calendar.DAY_OF_MONTH) + "/" + (k.get(Calendar.MONTH) + 1) + "/" + k.get(Calendar.YEAR));
            r.add(DAYS[k.get(Calendar.DAY_OF_WEEK) - 1]);
            r.add(Attend.hm(s.in));
            r.add(s.out > 0 ? Attend.hm(s.out) : "");
            r.add(Attend.dur(s.len()));
            r.add(String.format(java.util.Locale.ROOT, "%.2f", s.len() / 3_600_000.0));
            r.add(s.note);
            r.add(s.edited ? "\u05DB\u05DF" : "");
            r.add(s.gps ? "\u05DB\u05DF" : "");
            table.rows.add(r);
        }
        new Thread(() -> {
            try {
                File dir = new File(getCacheDir(), "share"); dir.mkdirs();
                File f = new File(dir, file("xlsx"));
                try (FileOutputStream o = new FileOutputStream(f)) { table.writeXlsx(o, "\u05E0\u05D5\u05DB\u05D7\u05D5\u05EA"); }
                runOnUiThread(() -> send(f, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
            } catch (Exception e) { runOnUiThread(() -> Toast.makeText(this, "\u05D4\u05D9\u05D9\u05E6\u05D5\u05D0 \u05E0\u05DB\u05E9\u05DC: " + e.getMessage(), Toast.LENGTH_LONG).show()); }
        }).start();
    }

    private void send(File f, String type) {
        Uri u = FilesProvider.uriFor(f);
        Intent i = new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, u)
                .putExtra(Intent.EXTRA_SUBJECT, title()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri("", u));
        startActivity(Intent.createChooser(i, title()));
    }

    private void shareText() {
        StringBuilder b = new StringBuilder("\u23F1\uFE0F " + title() + "\n" + totals.getText() + "\n");
        String last = null;
        for (Shift s : shifts) {
            if (!"me".equals(who) && !s.name.equals(last)) { last = s.name; b.append("\n\uD83D\uDC64 ").append(s.name).append(" \u00B7 ").append(Attend.dur(total(s.uid))).append("\n"); }
            b.append(dayLabel(s.in)).append("  ").append(Attend.hm(s.in)).append("\u2013").append(s.out > 0 ? Attend.hm(s.out) : "\u2026")
                    .append("  ").append(Attend.dur(s.len())).append(s.note.isEmpty() ? "" : "  (" + s.note + ")").append("\n");
        }
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, b.toString()), title()));
    }

    /** A4 report: per worker a table of days, and totals. */
    private void pdf() {
        if (shifts.isEmpty()) { Toast.makeText(this, "\u05D0\u05D9\u05DF \u05D3\u05D9\u05D5\u05D5\u05D7\u05D9\u05DD \u05DC\u05D9\u05D9\u05E6\u05D0", Toast.LENGTH_SHORT).show(); return; }
        try {
            final int W = 595, H = 842, M = 40;
            PdfDocument doc = new PdfDocument();
            int[] pageNo = {1};
            PdfDocument.Page[] page = {doc.startPage(new PdfDocument.PageInfo.Builder(W, H, 1).create())};
            float[] y = {M};
            TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            Paint line = new Paint(); line.setColor(0xFFCCCCCC);
            java.util.function.BiConsumer<String, float[]> put = (s, st) -> {   // st = {size, bold, gap}
                if (y[0] + st[0] * 1.6f > H - M) {
                    doc.finishPage(page[0]);
                    page[0] = doc.startPage(new PdfDocument.PageInfo.Builder(W, H, ++pageNo[0]).create());
                    y[0] = M;
                }
                tp.setTextSize(st[0]); tp.setFakeBoldText(st[1] > 0); tp.setColor(st[1] > 1 ? 0xFF0B6E4F : Color.BLACK);
                StaticLayout l = StaticLayout.Builder.obtain(s, 0, s.length(), tp, W - 2 * M).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setTextDirection(android.text.TextDirectionHeuristics.RTL).build();
                android.graphics.Canvas cv = page[0].getCanvas();
                cv.save(); cv.translate(M, y[0]); l.draw(cv); cv.restore();
                y[0] += l.getHeight() + st[2];
            };
            put.accept(title(), new float[]{18, 2, 6});
            put.accept(totals.getText().toString(), new float[]{12, 0, 12});
            String last = null;
            for (Shift s : shifts) {
                if (!"me".equals(who) && !s.name.equals(last)) {
                    last = s.name;
                    put.accept("\uD83D\uDC64 " + s.name + "  \u00B7  " + Attend.dur(total(s.uid)) + " \u05E9\u05E2\u05D5\u05EA", new float[]{14, 2, 4});
                }
                put.accept(dayLabel(s.in) + "      " + Attend.hm(s.in) + " \u2013 " + (s.out > 0 ? Attend.hm(s.out) : "\u2026") + "      " + Attend.dur(s.len())
                        + (s.note.isEmpty() ? "" : "      " + s.note) + (s.edited ? "   \u270F\uFE0F" : ""), new float[]{11, 0, 3});
                page[0].getCanvas().drawLine(M, y[0], W - M, y[0], line);
                y[0] += 3;
            }
            put.accept("\u270F\uFE0F = \u05E9\u05E2\u05D4 \u05E9\u05EA\u05D5\u05E7\u05E0\u05D4 \u05D9\u05D3\u05E0\u05D9\u05EA \u00B7 \u05D4\u05D5\u05E4\u05E7 \u05D1-" + new java.text.SimpleDateFormat("d/M/yyyy HH:mm", java.util.Locale.ROOT).format(new java.util.Date()), new float[]{9, 0, 0});
            doc.finishPage(page[0]);
            File dir = new File(getCacheDir(), "share"); dir.mkdirs();
            File f = new File(dir, file("pdf"));
            try (FileOutputStream o = new FileOutputStream(f)) { doc.writeTo(o); }
            doc.close();
            send(f, "application/pdf");
        } catch (Exception e) { Toast.makeText(this, "\u05D9\u05E6\u05D9\u05E8\u05EA \u05D4-PDF \u05E0\u05DB\u05E9\u05DC\u05D4: " + e.getMessage(), Toast.LENGTH_LONG).show(); }
    }
}
