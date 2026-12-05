package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** "My route": the day's stops in driving order, planned by the road and the traffic; drag to reorder; late warnings. */
public class RouteActivity extends Activity {
    private static WeakReference<RouteActivity> shown;
    private LinearLayout page, list;
    private ScrollView sv;
    private JSONObject r;
    private long day;
    private View dragging;

    /** The watch marked a stop: show it if the screen is open. */
    static void refresh(Context c) {
        RouteActivity a = shown == null ? null : shown.get();
        if (a != null) a.runOnUiThread(() -> { a.r = RouteDay.load(a, a.day); a.show(); });
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.applyWindow(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 60));
        sv = new ScrollView(this);
        sv.addView(page);
        setContentView(sv);
        He.rtl(this);
        day = RouteDay.dayStart(System.currentTimeMillis());
        open(day);
    }

    @Override
    protected void onResume() {
        super.onResume();
        shown = new WeakReference<>(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        shown = null;
    }

    private void open(long d) {
        day = d;
        r = RouteDay.load(this, day);
        if (RouteDay.importMeetings(this, r) > 0) RouteDay.save(this, r);
        RouteDay.timeline(r);
        show();
    }

    private boolean today() { return day == RouteDay.dayStart(System.currentTimeMillis()); }

    // ------------------------------------------------------------------ the screen

    private void show() {
        page.removeAllViews();
        page.addView(Theme.header(this, "\uD83D\uDDFA\uFE0F " + T.t("\u05DE\u05E1\u05DC\u05D5\u05DC \u05D9\u05D5\u05DD \u05E2\u05D1\u05D5\u05D3\u05D4")));
        LinearLayout days = new LinearLayout(this);
        long t = RouteDay.dayStart(System.currentTimeMillis());
        dayButton(days, T.t("\u05D4\u05D9\u05D5\u05DD"), t);
        dayButton(days, T.t("\u05DE\u05D7\u05E8"), t + 24 * 3600_000L);
        dayButton(days, T.t("\u05DE\u05D7\u05E8\u05EA\u05D9\u05D9\u05DD"), t + 48 * 3600_000L);
        page.addView(days);

        JSONArray st = RouteDay.stops(r);
        RouteDay.timeline(r);
        long total = 0, lateN = 0;
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x == null) continue;
            total += x.optLong("drive");
            if (x.optLong("late") > 0 && !x.optBoolean("done")) lateN++;
        }
        LinearLayout sum = card(lateN > 0 ? Theme.WARNING : Theme.MINT);
        String start = r.optLong("startAt") > 0 ? RouteDay.hm(r.optLong("startAt")) : "--:--";
        String end = st.length() > 0 && st.optJSONObject(st.length() - 1) != null ? RouteDay.hm(st.optJSONObject(st.length() - 1).optLong("dep")) : "--:--";
        sum.addView(Ui.text(this, st.length() + T.t(" \u05EA\u05D7\u05E0\u05D5\u05EA") + "  \u00B7  " + T.t("\u05E0\u05E1\u05D9\u05E2\u05D4 \u05DB-") + total + T.t(" \u05D3\u05E7'") + "  \u00B7  " + start + " \u2013 " + end, 15, Theme.TEXT_PRIMARY, true));
        if (lateN > 0) sum.addView(Ui.text(this, "\u26A0\uFE0F " + lateN + T.t(" \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05E6\u05E4\u05D5\u05D9\u05D5\u05EA \u05D1\u05D0\u05D9\u05D7\u05D5\u05E8 \u05D1\u05E1\u05D3\u05E8 \u05D4\u05D6\u05D4 \u2013 \u05D2\u05E8\u05D5\u05E8 \u05D0\u05D5 \u05EA\u05DB\u05E0\u05DF \u05DE\u05D7\u05D3\u05E9"), 13, Theme.WARNING, false));
        String src = r.optString("src");
        if (r.optLong("planned") > 0) sum.addView(Ui.text(this, T.t("\u05EA\u05D5\u05DB\u05E0\u05DF \u05D1-") + RouteDay.hm(r.optLong("planned")) + "  \u00B7  "
                + ("google".equals(src) ? T.t("\u05D6\u05DE\u05E0\u05D9 \u05E0\u05E1\u05D9\u05E2\u05D4 \u05DC\u05E4\u05D9 \u05D4\u05EA\u05E0\u05D5\u05E2\u05D4 (Google)") : T.t("\u05D6\u05DE\u05E0\u05D9 \u05E0\u05E1\u05D9\u05E2\u05D4 \u05DE\u05E9\u05D5\u05E2\u05E8\u05D9\u05DD, \u05D1\u05DC\u05D9 \u05EA\u05E0\u05D5\u05E2\u05D4")), 11, Theme.TEXT_TERTIARY, false));
        page.addView(sum);

        LinearLayout acts = new LinearLayout(this);
        Button plan = Theme.primaryButton(this, "\uD83E\uDD16 " + T.t("\u05E1\u05D3\u05E8 \u05DC\u05E4\u05D9 \u05D4\u05EA\u05E0\u05D5\u05E2\u05D4"));
        plan.setOnClickListener(v -> plan());
        acts.addView(plan, weight());
        if (today()) {
            boolean on = r.optBoolean("active");
            Button go = on ? Theme.secondaryButton(this, "\u23F9 " + T.t("\u05E1\u05D9\u05D9\u05DD \u05DE\u05E2\u05E7\u05D1")) : Theme.primaryButton(this, "\u25B6\uFE0F " + T.t("\u05D4\u05EA\u05D7\u05DC \u05D9\u05D5\u05DD"));
            go.setOnClickListener(v -> toggle());
            acts.addView(go, weight());
        }
        page.addView(acts);
        if (today() && r.optBoolean("active"))
            page.addView(Ui.text(this, "\uD83D\uDCE1 " + T.t("\u05DE\u05E2\u05E7\u05D1 \u05E4\u05E2\u05D9\u05DC: \u05DB\u05DC ~10 \u05D3\u05E7' \u05E0\u05D1\u05D3\u05E7 \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD. \u05D4\u05D2\u05E2\u05D4 \u05D5\u05D9\u05E6\u05D9\u05D0\u05D4 \u05DE\u05E1\u05DE\u05E0\u05D5\u05EA \u05EA\u05D7\u05E0\u05D5\u05EA, \u05D5\u05DB\u05E9\u05E6\u05E4\u05D5\u05D9 \u05D0\u05D9\u05D7\u05D5\u05E8 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05E9\u05E0\u05E7\u05D1\u05E2\u05D4 \u05DC\u05D5 \u05E9\u05E2\u05D4 \u2013 \u05D4\u05EA\u05E8\u05D0\u05D4 \u05E2\u05DD \u05D4\u05D5\u05D3\u05E2\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DE\u05D5\u05DB\u05E0\u05D4."), 12, Theme.MINT, false));

        page.addView(Theme.sectionHeader(this, T.t("\u05D4\u05EA\u05D7\u05E0\u05D5\u05EA") + "  \u00B7  " + T.t("\u05D2\u05E8\u05D9\u05E8\u05D4 \u05D1-\u2630 \u05DE\u05E9\u05E0\u05D4 \u05D0\u05EA \u05D4\u05E1\u05D3\u05E8")));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setOnDragListener(this::onDrag);
        page.addView(list);
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x != null) list.addView(row(x, i));
        }
        if (st.length() == 0) list.addView(Ui.text(this, T.t("\u05D0\u05D9\u05DF \u05EA\u05D7\u05E0\u05D5\u05EA. \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05E9\u05DC \u05D4\u05D9\u05D5\u05DD \u05E2\u05DD \u05DE\u05E7\u05D5\u05DD \u05E0\u05DB\u05E0\u05E1\u05D5\u05EA \u05DC\u05D1\u05D3; \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05E7\u05E8\u05D9\u05D0\u05D4, \u05DC\u05E7\u05D5\u05D7 \u05D0\u05D5 \u05DB\u05EA\u05D5\u05D1\u05EA."), 14, Theme.TEXT_SECONDARY, false));

        LinearLayout add = new LinearLayout(this);
        Button tk = Theme.secondaryButton(this, "\uD83C\uDFAB " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4"));
        tk.setOnClickListener(v -> addTicket());
        Button cl = Theme.secondaryButton(this, "\uD83D\uDC64 " + T.t("\u05DC\u05E7\u05D5\u05D7"));
        cl.setOnClickListener(v -> addClient());
        Button ad = Theme.secondaryButton(this, "\uD83D\uDCCD " + T.t("\u05DB\u05EA\u05D5\u05D1\u05EA"));
        ad.setOnClickListener(v -> addAddress());
        add.addView(tk, weight());
        add.addView(cl, weight());
        add.addView(ad, weight());
        page.addView(Ui.text(this, "\u2795 " + T.t("\u05D4\u05D5\u05E1\u05E3 \u05EA\u05D7\u05E0\u05D4"), 13, Theme.TEXT_SECONDARY, true));
        page.addView(add);
        Button re = Theme.secondaryButton(this, "\uD83D\uDD04 " + T.t("\u05E8\u05E2\u05E0\u05DF \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05DE\u05D4\u05D9\u05D5\u05DE\u05DF"));
        re.setOnClickListener(v -> {
            int n = RouteDay.importMeetings(this, r);
            RouteDay.save(this, r);
            toast(n == 0 ? T.t("\u05D0\u05D9\u05DF \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D7\u05D3\u05E9\u05D5\u05EA") : n + T.t(" \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05E0\u05D5\u05E1\u05E4\u05D5"));
            show();
        });
        page.addView(re);
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            Button perm = Theme.secondaryButton(this, "\uD83D\uDCC5 " + T.t("\u05D4\u05E8\u05E9\u05D0\u05D4 \u05DC\u05E7\u05E8\u05D5\u05D0 \u05D0\u05EA \u05D9\u05D5\u05DE\u05DF \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF"));
            perm.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 81));
            page.addView(perm);
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] res) {
        super.onRequestPermissionsResult(req, p, res);
        if (req == 81) open(day);
    }

    private void dayButton(LinearLayout row, String label, long d) {
        Button b = d == day ? Theme.primaryButton(this, label) : Theme.secondaryButton(this, label);
        b.setOnClickListener(v -> open(d));
        row.addView(b, weight());
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMarginEnd(Ui.dp(this, 6));
        return lp;
    }

    private LinearLayout card(int stroke) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Theme.SURFACE_RAISED);
        g.setCornerRadius(Ui.dp(this, 12));
        if (stroke != 0) g.setStroke(Ui.dp(this, 1), stroke);
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 8);
        c.setLayoutParams(lp);
        return c;
    }

    private View row(final JSONObject x, int i) {
        boolean done = x.optBoolean("done"), here = x.optLong("here") > 0 && !done;
        long late = x.optLong("late");
        LinearLayout c = card(here ? Theme.MINT : late > 0 && !done ? Theme.WARNING : 0);
        c.setTag(x.optString("id"));
        c.setAlpha(done ? 0.55f : 1f);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView handle = Ui.text(this, "\u2630", 22, Theme.TEXT_SECONDARY, true);
        handle.setPadding(0, 0, Ui.dp(this, 10), 0);
        handle.setOnLongClickListener(v -> startDrag(c));
        handle.setOnTouchListener((v, e) -> {
            if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) { startDrag(c); return true; }
            return false;
        });
        top.addView(handle);
        String icon = "meet".equals(x.optString("kind")) || "cal".equals(x.optString("kind")) ? "\uD83D\uDCC5 " : "ticket".equals(x.optString("kind")) ? "\uD83C\uDFAB " : "\uD83D\uDC64 ";
        String name = x.optString("client").isEmpty() ? x.optString("title") : x.optString("client") + (x.optString("title").isEmpty() ? "" : " \u2013 " + x.optString("title"));
        TextView tt = Ui.text(this, (i + 1) + ". " + icon + name, 15, Theme.TEXT_PRIMARY, true);
        top.addView(tt, new LinearLayout.LayoutParams(0, -2, 1f));
        c.addView(top);
        StringBuilder sb = new StringBuilder();
        if (done) sb.append("\u2705 ").append(T.t("\u05D1\u05D5\u05E6\u05E2"));
        else if (here) sb.append("\uD83D\uDCCD ").append(T.t("\u05D0\u05E6\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7 \u05DE-")).append(RouteDay.hm(x.optLong("here")));
        else sb.append("\uD83D\uDE97 ").append(x.optLong("drive")).append(T.t(" \u05D3\u05E7' \u2192 \u05D4\u05D2\u05E2\u05D4 ")).append(RouteDay.hm(x.optLong("arr")));
        if (x.optLong("fix") > 0) sb.append("  \u00B7  \uD83D\uDD52 ").append(T.t("\u05E0\u05E7\u05D1\u05E2 ")).append(RouteDay.hm(x.optLong("fix")));
        else if (x.optLong("promised") > 0) sb.append("  \u00B7  \uD83D\uDCF2 ").append(T.t("\u05E0\u05DE\u05E1\u05E8 \u05DC\u05DC\u05E7\u05D5\u05D7 ")).append(RouteDay.hm(x.optLong("promised")));
        sb.append("  \u00B7  \u23F1 ").append(x.optInt("dur", RouteDay.DEFAULT_DUR)).append(T.t(" \u05D3\u05E7'"));
        c.addView(Ui.text(this, sb.toString(), 13, here ? Theme.MINT : Theme.TEXT_SECONDARY, false));
        if (late > 0 && !done) c.addView(Ui.text(this, "\u26A0\uFE0F " + T.t("\u05D0\u05D9\u05D7\u05D5\u05E8 \u05E6\u05E4\u05D5\u05D9 \u05E9\u05DC ") + late + T.t(" \u05D3\u05E7' \u05D1\u05E1\u05D3\u05E8 \u05D4\u05D6\u05D4"), 13, Theme.WARNING, true));
        if (x.optLong("delay") >= RouteDay.LATE_MIN && !done) c.addView(Ui.text(this, "\uD83D\uDEA6 " + T.t("\u05DC\u05E4\u05D9 \u05D4\u05EA\u05E0\u05D5\u05E2\u05D4 \u05E2\u05DB\u05E9\u05D9\u05D5: \u05D4\u05D2\u05E2\u05D4 ") + RouteDay.hm(x.optLong("expect")) + " (+" + x.optLong("delay") + T.t(" \u05D3\u05E7')"), 13, Theme.DANGER, true));
        String addr = x.optString("addr");
        if (x.optDouble("lat", 0) == 0 && x.optDouble("lng", 0) == 0) addr = "\u2753 " + T.t("\u05D0\u05D9\u05DF \u05DE\u05D9\u05E7\u05D5\u05DD \u2013 \u05E2\u05E8\u05D5\u05DA \u05DB\u05EA\u05D5\u05D1\u05EA") + (addr.isEmpty() ? "" : ": " + addr);
        if (!addr.isEmpty()) c.addView(Ui.text(this, addr, 12, Theme.TEXT_TERTIARY, false));
        LinearLayout a = new LinearLayout(this);
        chip(a, "\uD83E\uDDED", v -> nav(x));
        if (!x.optString("phone").isEmpty()) {
            chip(a, "\uD83D\uDCDE", v -> { try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + x.optString("phone")))); } catch (Exception ignored) { } });
            chip(a, "\uD83D\uDCF2 " + T.t("\u05E9\u05E2\u05EA \u05D4\u05D2\u05E2\u05D4"), v -> sendEta(x));
            if (late > 0 || x.optLong("delay") > 0) chip(a, "\uD83D\uDCAC " + T.t("\u05D0\u05D9\u05D7\u05D5\u05E8"), v -> sendLate(x));
        }
        chip(a, done ? "\u21A9" : "\u2714", v -> {
            try { x.put("done", !done); if (!done && x.optLong("here") == 0) x.put("here", System.currentTimeMillis()); } catch (Exception ignored) { }
            save();
        });
        chip(a, "\u270F\uFE0F", v -> edit(x));
        c.addView(a);
        return c;
    }

    private void chip(LinearLayout row, String text, View.OnClickListener l) {
        TextView t = Ui.text(this, text, 14, Theme.CALL_FG, true);
        t.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 4));
        t.setOnClickListener(l);
        row.addView(t);
    }

    private void save() {
        RouteDay.timeline(r);
        RouteDay.save(this, r);
        show();
    }

    // ------------------------------------------------------------------ drag to reorder

    private boolean startDrag(View v) {
        dragging = v;
        v.startDragAndDrop(ClipData.newPlainText("stop", String.valueOf(v.getTag())), new View.DragShadowBuilder(v), v, 0);
        v.setAlpha(0.3f);
        return true;
    }

    private boolean onDrag(View target, DragEvent e) {
        switch (e.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                return true;
            case DragEvent.ACTION_DRAG_LOCATION: {
                if (dragging == null) return true;
                float y = e.getY();
                int to = list.getChildCount() - 1;
                for (int i = 0; i < list.getChildCount(); i++) {
                    View ch = list.getChildAt(i);
                    if (y < ch.getTop() + ch.getHeight() / 2f) { to = i; break; }
                }
                int from = list.indexOfChild(dragging);
                if (from >= 0 && to != from) {
                    list.removeView(dragging);
                    list.addView(dragging, Math.min(to, list.getChildCount()));
                }
                // scroll near the screen edges
                int[] loc = new int[2];
                list.getLocationOnScreen(loc);
                int[] sl = new int[2];
                sv.getLocationOnScreen(sl);
                float onScreen = loc[1] + y - sl[1];
                if (onScreen < Ui.dp(this, 80)) sv.smoothScrollBy(0, -Ui.dp(this, 24));
                else if (onScreen > sv.getHeight() - Ui.dp(this, 80)) sv.smoothScrollBy(0, Ui.dp(this, 24));
                return true;
            }
            case DragEvent.ACTION_DROP:
            case DragEvent.ACTION_DRAG_ENDED: {
                if (dragging == null) return true;
                dragging.setAlpha(1f);
                dragging = null;
                JSONArray old = RouteDay.stops(r), out = new JSONArray();
                for (int i = 0; i < list.getChildCount(); i++) {
                    Object tag = list.getChildAt(i).getTag();
                    for (int k = 0; k < old.length(); k++) {
                        JSONObject x = old.optJSONObject(k);
                        if (x != null && x.optString("id").equals(tag)) { out.put(x); break; }
                    }
                }
                if (out.length() == old.length()) try { r.put("stops", out); } catch (Exception ignored) { }
                list.post(this::save);
                return true;
            }
            default:
                return true;
        }
    }

    // ------------------------------------------------------------------ planning and the watch

    private void plan() {
        if (!(Sync.on() && Cloud.user() != null)) { toast(T.t("\u05D4\u05EA\u05DB\u05E0\u05D5\u05DF \u05DC\u05E4\u05D9 \u05D4\u05EA\u05E0\u05D5\u05E2\u05D4 \u05E2\u05D5\u05D1\u05D3 \u05D3\u05E8\u05DA \u05E2\u05E0\u05DF \u05D4\u05E6\u05D5\u05D5\u05EA")); return; }
        final AlertDialog wait = new AlertDialog.Builder(this).setMessage("\uD83E\uDD16 " + T.t("\u05DE\u05D7\u05E9\u05D1 \u05D0\u05EA \u05D4\u05E1\u05D3\u05E8 \u05D4\u05D8\u05D5\u05D1 \u05DC\u05E4\u05D9 \u05D4\u05DB\u05D1\u05D9\u05E9\u05D9\u05DD \u05D5\u05D4\u05EA\u05E0\u05D5\u05E2\u05D4\u2026")).setCancelable(false).show();
        new Thread(() -> {
            Location me = LeaveAlert.where(this);
            int missing = RouteDay.locate(this, r);
            try {
                if (me != null) r.put("slat", me.getLatitude()).put("slng", me.getLongitude());
                long start = today() ? System.currentTimeMillis() : RouteDay.dayStart(day) + 8 * 3600_000L;
                if (!today() && r.optLong("startAt") > RouteDay.dayStart(day)) start = r.optLong("startAt");
                r.put("startAt", start);
            } catch (Exception ignored) { }
            String err = me == null && r.optDouble("slat", 0) == 0 ? "no_location" : RouteDay.plan(this, r);
            runOnUiThread(() -> {
                try { wait.dismiss(); } catch (Exception ignored) { }
                RouteDay.save(this, r);
                show();
                if (err != null) toast("no_location".equals(err) ? T.t("\u05D0\u05D9\u05DF \u05DE\u05D9\u05E7\u05D5\u05DD \u05E0\u05D5\u05DB\u05D7\u05D9 \u2013 \u05D4\u05E4\u05E2\u05DC \u05DE\u05D9\u05E7\u05D5\u05DD \u05D5\u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1") : "empty".equals(err) ? T.t("\u05D0\u05D9\u05DF \u05EA\u05D7\u05E0\u05D5\u05EA \u05E2\u05DD \u05DE\u05D9\u05E7\u05D5\u05DD") : T.t("\u05D4\u05EA\u05DB\u05E0\u05D5\u05DF \u05E0\u05DB\u05E9\u05DC: ") + err);
                else if (missing > 0) toast(missing + T.t(" \u05EA\u05D7\u05E0\u05D5\u05EA \u05D1\u05DC\u05D9 \u05DE\u05D9\u05E7\u05D5\u05DD \u05E0\u05E9\u05D0\u05E8\u05D5 \u05D1\u05E1\u05D5\u05E3 \u2013 \u05E2\u05E8\u05D5\u05DA \u05D0\u05EA \u05D4\u05DB\u05EA\u05D5\u05D1\u05EA"));
                else toast("\u2705 " + T.t("\u05D4\u05E1\u05D3\u05E8 \u05E2\u05D5\u05D3\u05DB\u05DF \u05DC\u05E4\u05D9 \u05D4\u05D3\u05E8\u05DA \u05D5\u05D4\u05EA\u05E0\u05D5\u05E2\u05D4"));
            });
        }).start();
    }

    private void toggle() {
        if (r.optBoolean("active")) {
            RouteDay.stopWatch(this, r);
            show();
            return;
        }
        if (!Geo.fineGranted(this)) { requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, Geo.REQ_FINE); return; }
        Geo.ensureBackground(this);
        RouteDay.startWatch(this, r);
        toast("\u25B6\uFE0F " + T.t("\u05D4\u05DE\u05E2\u05E7\u05D1 \u05D4\u05EA\u05D7\u05D9\u05DC \u2013 \u05D1\u05D4\u05E6\u05DC\u05D7\u05D4"));
        show();
    }

    // ------------------------------------------------------------------ messages / navigation

    private void nav(JSONObject x) {
        String u = x.optDouble("lat", 0) != 0 ? "https://waze.com/ul?ll=" + x.optDouble("lat") + "," + x.optDouble("lng") + "&navigate=yes"
                : "https://waze.com/ul?q=" + Uri.encode(x.optString("addr")) + "&navigate=yes";
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception e) { toast(String.valueOf(e.getMessage())); }
    }

    /** Tells the client the planned arrival time; from now on this is the time a delay is measured against. */
    private void sendEta(JSONObject x) {
        long arr = x.optLong("fix") > 0 ? x.optLong("fix") : x.optLong("arr");
        try { x.put("promised", arr).put("warned", 0); } catch (Exception ignored) { }
        RouteDay.save(this, r);
        try { startActivity(RouteDay.whatsApp(x.optString("phone"), RouteDay.etaText(x, arr))); } catch (Exception e) { toast(String.valueOf(e.getMessage())); }
        show();
    }

    private void sendLate(JSONObject x) {
        long delay = x.optLong("delay") > 0 ? x.optLong("delay") : x.optLong("late");
        long eta = x.optLong("expect") > 0 ? x.optLong("expect") : x.optLong("arr");
        try { startActivity(RouteDay.whatsApp(x.optString("phone"), RouteDay.lateText(x, delay, eta))); } catch (Exception e) { toast(String.valueOf(e.getMessage())); }
    }

    // ------------------------------------------------------------------ adding / editing stops

    private void addTicket() {
        final List<TicketDb.Ticket> open = new ArrayList<>();
        for (TicketDb.Ticket t : TicketDb.get(this).all()) if (t.isOpen()) open.add(t);
        if (open.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA")); return; }
        String[] names = new String[open.size()];
        for (int i = 0; i < open.size(); i++) names[i] = "#" + open.get(i).id + "  " + open.get(i).clientName + " \u2013 " + open.get(i).title;
        new AlertDialog.Builder(this).setTitle("\uD83C\uDFAB " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC\u05DE\u05E1\u05DC\u05D5\u05DC"))
                .setItems(names, (d, w) -> {
                    TicketDb.Ticket t = open.get(w);
                    if (RouteDay.has(RouteDay.stops(r), "ticket", String.valueOf(t.id))) { toast(T.t("\u05DB\u05D1\u05E8 \u05D1\u05DE\u05E1\u05DC\u05D5\u05DC")); return; }
                    String addr = Car.addressOf(this, t.clientName, t.clientPhone);
                    addStop(RouteDay.stop("ticket", String.valueOf(t.id), "#" + t.id + " " + t.title, t.clientName, t.clientPhone, addr));
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private void addClient() {
        final ClientStore s = Data.get(this);
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), 0);
        final EditText search = new EditText(this);
        search.setHint("\uD83D\uDD0D " + T.t("\u05D7\u05D9\u05E4\u05D5\u05E9"));
        lay.addView(search);
        final ListView lv = new ListView(this);
        final List<Integer> rows = new ArrayList<>();
        final ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        lv.setAdapter(ad);
        lay.addView(lv, new LinearLayout.LayoutParams(-1, Ui.dp(this, 340)));
        final Runnable f = () -> {
            rows.clear();
            ad.clear();
            for (int row : s.search(search.getText().toString())) {
                if (rows.size() >= 200) break;
                rows.add(row);
                ad.add(s.name(row) + "   " + s.firstPhone(row));
            }
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            @Override public void onTextChanged(CharSequence a, int b, int c, int d) { }
            @Override public void afterTextChanged(Editable e) { f.run(); }
        });
        f.run();
        final AlertDialog dlg = new AlertDialog.Builder(this).setTitle("\uD83D\uDC64 " + T.t("\u05DC\u05E7\u05D5\u05D7 \u05DC\u05DE\u05E1\u05DC\u05D5\u05DC")).setView(lay).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).create();
        lv.setOnItemClickListener((p, v, pos, id) -> {
            int row = rows.get(pos);
            addStop(RouteDay.stop("client", s.name(row), "", s.name(row), s.firstPhone(row), Nav.address(this, s, row)));
            dlg.dismiss();
        });
        dlg.show();
    }

    private void addAddress() {
        JSONObject x = RouteDay.stop("addr", "", "", "", "", "");
        edit(x, true);
    }

    private void addStop(JSONObject x) {
        RouteDay.stops(r).put(x);
        save();
        toast(T.t("\u05E0\u05D5\u05E1\u05E3 \u2013 \u05DC\u05D7\u05E5 \"\u05E1\u05D3\u05E8 \u05DC\u05E4\u05D9 \u05D4\u05EA\u05E0\u05D5\u05E2\u05D4\" \u05DC\u05E9\u05D9\u05D1\u05D5\u05E5 \u05D1\u05E1\u05D3\u05E8 \u05D4\u05E0\u05DB\u05D5\u05DF"));
    }

    private void edit(JSONObject x) { edit(x, false); }

    private void edit(final JSONObject x, final boolean isNew) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        final EditText title = field(f, T.t("\u05DE\u05D4 / \u05E9\u05DD"), x.optString("client").isEmpty() ? x.optString("title") : x.optString("client"), InputType.TYPE_CLASS_TEXT);
        final EditText phone = field(f, T.t("\u05D8\u05DC\u05E4\u05D5\u05DF (\u05DC\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA)"), x.optString("phone"), InputType.TYPE_CLASS_PHONE);
        final EditText addr = field(f, T.t("\u05DB\u05EA\u05D5\u05D1\u05EA"), x.optString("addr"), InputType.TYPE_CLASS_TEXT);
        final EditText dur = field(f, T.t("\u05D6\u05DE\u05DF \u05D0\u05E6\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7 (\u05D3\u05E7')"), String.valueOf(x.optInt("dur", RouteDay.DEFAULT_DUR)), InputType.TYPE_CLASS_NUMBER);
        final EditText fix = field(f, T.t("\u05E9\u05E2\u05D4 \u05E7\u05D1\u05D5\u05E2\u05D4 (\u05DC\u05DE\u05E9\u05DC 10:30, \u05E8\u05D9\u05E7 = \u05D2\u05DE\u05D9\u05E9)"), x.optLong("fix") > 0 ? RouteDay.hm(x.optLong("fix")) : "", InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(isNew ? "\uD83D\uDCCD " + T.t("\u05EA\u05D7\u05E0\u05D4 \u05D7\u05D3\u05E9\u05D4") : "\u270F\uFE0F " + T.t("\u05E2\u05E8\u05D9\u05DB\u05EA \u05EA\u05D7\u05E0\u05D4")).setView(f)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    try {
                        String nm = title.getText().toString().trim();
                        if (x.optString("client").isEmpty()) x.put("title", nm); else x.put("client", nm);
                        x.put("phone", phone.getText().toString().trim());
                        String a = addr.getText().toString().trim();
                        if (!a.equals(x.optString("addr"))) x.put("addr", a).put("lat", 0).put("lng", 0).remove("mi");
                        x.put("dur", Math.max(0, (int) QuoteActivity.parse(dur.getText().toString(), RouteDay.DEFAULT_DUR)));
                        long fx = time(fix.getText().toString().trim());
                        x.put("fix", fx);
                        if (fx > 0) x.put("promised", fx);
                    } catch (Exception ignored) { }
                    if (isNew) {
                        if (x.optString("title").isEmpty() && x.optString("addr").isEmpty()) return;
                        RouteDay.stops(r).put(x);
                    }
                    new Thread(() -> { RouteDay.locate(this, r); runOnUiThread(this::save); }).start();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null);
        if (!isNew) b.setNeutralButton("\uD83D\uDDD1 " + T.t("\u05D4\u05E1\u05E8"), (d, w) -> {
            JSONArray a = RouteDay.stops(r);
            for (int i = a.length() - 1; i >= 0; i--) if (a.optJSONObject(i) == x) a.remove(i);
            save();
        });
        b.show();
    }

    /** "10:30" on the route's day -> ms, else 0. */
    private long time(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{1,2})[:.]?(\\d{2})?$").matcher(s);
        if (!m.find()) return 0;
        int h = Integer.parseInt(m.group(1)), mi = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if (h > 23 || mi > 59) return 0;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(day);
        c.set(Calendar.HOUR_OF_DAY, h);
        c.set(Calendar.MINUTE, mi);
        return c.getTimeInMillis();
    }

    private EditText field(LinearLayout f, String label, String value, int type) {
        f.addView(Ui.text(this, label, 12, Theme.TEXT_SECONDARY, false));
        EditText e = new EditText(this);
        e.setInputType(type);
        e.setText(value);
        e.setTextColor(Theme.TEXT_PRIMARY);
        f.addView(e);
        return e;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
