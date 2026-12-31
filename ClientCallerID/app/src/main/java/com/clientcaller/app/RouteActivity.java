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
    /** Went to a stop's source (calendar / task...): read again on return. */
    private boolean back;
    /** \uD83D\uDDFA\uFE0F Full-screen map mode: the same route, the stops on a real map (OpenStreetMap). */
    private boolean mapMode, webReady;
    private android.webkit.WebView web;
    private TextView mapHead;
    /** Google Maps (the app's key, free on the phone); OpenStreetMap only when Google is not available. */
    private com.google.android.gms.maps.MapView gmv;
    private com.google.android.gms.maps.GoogleMap gm;
    private final java.util.List<com.google.android.gms.maps.model.LatLng> gBounds = new ArrayList<>();
    private boolean gFirst = true;
    /** The driving route along the roads (OpenStreetMap routing, free): for which points, and its line. */
    private String roadKey = "", roadBusy = "";
    private java.util.List<double[]> road;

    /** The watch marked a stop: show it if the screen is open. */
    static void refresh(Context c) {
        RouteActivity a = shown == null ? null : shown.get();
        if (a != null) a.runOnUiThread(() -> { a.r = RouteDay.load(a, a.day); a.show(); });
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.applyWindow(this);
        if (!Modules.gate(this, Modules.ROUTE)) return;
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 60));
        mapMode = getIntent().getBooleanExtra("map", false);
        if (mapMode) buildMap();
        else {
            sv = new ScrollView(this);
            sv.addView(page);
            setContentView(sv);
        }
        He.rtl(this);
        day = RouteDay.dayStart(getIntent().getLongExtra("day", System.currentTimeMillis()));
        open(day);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (gmv != null) gmv.onResume();
        shown = new WeakReference<>(this);
        Geo.resume(this);   // back from Google Maps with a place
        if (back) { back = false; reimport(false); }
    }

    @Override
    protected void onPause() {
        if (gmv != null) gmv.onPause();
        super.onPause();
        shown = null;
    }

    private void open(long d) {
        day = d;
        r = RouteDay.load(this, day);
        RouteDay.timeline(r);
        show();
        reimport(false);
    }

    /** Meetings from the chosen calendars (Outlook goes over the network, so in the background). */
    private void reimport(final boolean say) {
        final long d = day;
        new Thread(() -> {
            final JSONObject copy = RouteDay.load(this, d);
            // today: the day starts from where I am now (unless a place was chosen by hand)
            if (d == RouteDay.dayStart(System.currentTimeMillis()) && (!copy.optBoolean("sfixed") || copy.optBoolean("sdef"))) {
                Location me = LeaveAlert.where(this);
                if (me != null) try {
                    copy.put("slat", me.getLatitude()).put("slng", me.getLongitude()).put("sfixed", false).remove("sdef");
                    copy.put("sname", "\uD83D\uDCCD \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05E9\u05DC\u05D9 \u05E2\u05DB\u05E9\u05D9\u05D5 (" + RouteDay.hm(System.currentTimeMillis()) + ")");
                } catch (Exception ignored) { Err.log(ignored); }
            }
            final int n = RouteDay.importMeetings(this, copy);
            RouteDay.save(this, copy);
            runOnUiThread(() -> {
                if (d != day || isFinishing()) return;
                r = copy;
                show();
                if (say) toast(n == 0 ? T.t("\u05D0\u05D9\u05DF \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D7\u05D3\u05E9\u05D5\u05EA") : n + T.t(" \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05E0\u05D5\u05E1\u05E4\u05D5"));
            });
        }).start();
    }

    private boolean today() { return day == RouteDay.dayStart(System.currentTimeMillis()); }

    // ------------------------------------------------------------------ the screen

    private void show() {
        if (mapMode) { mapRefresh(); return; }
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
        LinearLayout startRow = card(0);
        String sname = r.optString("sname");
        if (sname.isEmpty()) sname = r.optDouble("slat", 0) != 0 ? T.t("\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05D6\u05DE\u05DF \u05D4\u05EA\u05DB\u05E0\u05D5\u05DF") : T.t("\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D4\u05E0\u05D5\u05DB\u05D7\u05D9 (\u05D1\u05EA\u05DB\u05E0\u05D5\u05DF)");
        else if (r.optBoolean("sdef")) sname = sname + " (" + T.t("\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC") + ")";
        startRow.addView(Ui.text(this, "\uD83D\uDEA9 " + T.t("\u05D9\u05E6\u05D9\u05D0\u05D4: ") + (r.optLong("startAt") > 0 ? RouteDay.hm(r.optLong("startAt")) : today() ? T.t("\u05E2\u05DB\u05E9\u05D9\u05D5") : "08:00") + "  \u00B7  " + sname + "   \u270F\uFE0F", 14, Theme.CALL_FG, true));
        if (!r.optBoolean("tfixed")) startRow.addView(Ui.text(this, T.t("\u05E9\u05E2\u05EA \u05D4\u05D9\u05E6\u05D9\u05D0\u05D4 \u05DE\u05D7\u05D5\u05E9\u05D1\u05EA: \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4 \u05D4\u05E8\u05D0\u05E9\u05D5\u05E0\u05D4 \u05E4\u05D7\u05D5\u05EA \u05D4\u05E0\u05E1\u05D9\u05E2\u05D4 \u05D5-10 \u05D3\u05E7' \u05DE\u05E8\u05D5\u05D5\u05D7. \u05DB\u05DC \u05EA\u05D7\u05E0\u05D4 \u05D9\u05D5\u05E6\u05D0\u05EA \u05DE\u05D4\u05EA\u05D7\u05E0\u05D4 \u05E9\u05DC\u05E4\u05E0\u05D9\u05D4. \u05DC\u05E7\u05D1\u05D9\u05E2\u05D4 \u05D9\u05D3\u05E0\u05D9\u05EA \u2013 \u270F\uFE0F"), 11, Theme.TEXT_TERTIARY, false));
        startRow.setOnClickListener(v -> editStart());
        page.addView(startRow);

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
        Button fullMap = Theme.secondaryButton(this, "\uD83D\uDDFA\uFE0F " + T.t("\u05D4\u05EA\u05D7\u05E0\u05D5\u05EA \u05E2\u05DC \u05DE\u05E4\u05D4 \u2013 \u05DE\u05E1\u05DA \u05DE\u05DC\u05D0"));
        fullMap.setOnClickListener(v -> startActivity(new Intent(this, RouteActivity.class).putExtra("map", true).putExtra("day", day)));
        page.addView(fullMap);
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

        page.addView(Ui.text(this, "\u2795 " + T.t("\u05D4\u05D5\u05E1\u05E3 \u05EA\u05D7\u05E0\u05D4"), 13, Theme.TEXT_SECONDARY, true));
        LinearLayout r1 = new LinearLayout(this), r2 = new LinearLayout(this);
        gridButton(r1, "\uD83C\uDFAB " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4"), v -> addTicket());
        gridButton(r1, "\uD83D\uDC64 " + T.t("\u05DC\u05E7\u05D5\u05D7"), v -> addClient());
        gridButton(r1, "\u2705 " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D4"), v -> addTask());
        gridButton(r2, "\uD83D\uDCCD " + T.t("\u05DB\u05EA\u05D5\u05D1\u05EA"), v -> addAddress());
        gridButton(r2, "\uD83D\uDCC5 " + T.t("\u05D9\u05D5\u05DE\u05E0\u05D9\u05DD"), v -> calendars());
        gridButton(r2, "\uD83D\uDD04 " + T.t("\u05E8\u05E2\u05E0\u05DF"), v -> reimport(true));
        page.addView(r1);
        page.addView(r2);
        String olErr = CallLogger.prefs(this).getString("route_ol_err", "");
        if (!olErr.isEmpty() && OutlookMail.calendarOn(this) && RouteDay.src(this, RouteDay.SRC_OUTLOOK, true)) {
            page.addView(Ui.text(this, "\u26A0\uFE0F " + T.t("\u05D9\u05D5\u05DE\u05DF Outlook \u05DC\u05D0 \u05E0\u05E7\u05E8\u05D0: ") + olErr, 12, Theme.WARNING, false));
            // \uD83D\uDD11 sign in to Microsoft again right here (the same sign-in as in \u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \uD83D\uDCE7 \u05D7\u05D9\u05D1\u05D5\u05E8 Outlook)
            Button again = Theme.primaryButton(this, "\uD83D\uDD11 " + T.t("\u05D4\u05EA\u05D7\u05D1\u05E8 \u05E9\u05D5\u05D1 \u05DC-Outlook"));
            again.setOnClickListener(v -> OutlookMail.connectCalendar(this, () -> {
                CallLogger.prefs(this).edit().remove("route_ol_err").apply();
                reimport(true);
            }));
            page.addView(again);
        }
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            Button perm = Theme.secondaryButton(this, "\uD83D\uDCC5 " + T.t("\u05D4\u05E8\u05E9\u05D0\u05D4 \u05DC\u05E7\u05E8\u05D5\u05D0 \u05D0\u05EA \u05D9\u05D5\u05DE\u05DF \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF"));
            perm.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 81));
            page.addView(perm);
        }
    }

    // ------------------------------------------------------------------ \uD83D\uDDFA\uFE0F full-screen map

    /** The JS bridge: a tap on a stop's marker. */
    public class Bridge {
        @android.webkit.JavascriptInterface
        public void stop(final String id) { runOnUiThread(() -> stopMenu(id)); }
    }

    private void buildMap() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.CANVAS);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        mapHead = Ui.text(this, "", 14, Theme.TEXT_PRIMARY, true);
        mapHead.setMaxLines(2);
        bar.addView(mapHead, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView fit = Ui.text(this, "\u2922", 20, Theme.CALL_FG, true);
        fit.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        fit.setContentDescription(T.t("\u05DB\u05DC \u05D4\u05EA\u05D7\u05E0\u05D5\u05EA"));
        fit.setOnClickListener(v -> { if (gm != null) gFit(true); else if (webReady) web.evaluateJavascript("fit()", null); });
        bar.addView(fit);
        TextView rel = Ui.text(this, "\uD83D\uDD04", 18, Theme.CALL_FG, true);
        rel.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        rel.setOnClickListener(v -> reimport(true));
        bar.addView(rel);
        TextView lst = Ui.text(this, "\uD83D\uDCCB " + T.t("\u05E8\u05E9\u05D9\u05DE\u05D4"), 15, Theme.CALL_FG, true);
        lst.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        lst.setOnClickListener(v -> { startActivity(new Intent(this, RouteActivity.class).putExtra("day", day)); finish(); });
        bar.addView(lst);
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        if (PlacePickerActivity.googleOk(this)) {
            // \uD83D\uDEF0\uFE0F map \u2194 satellite; a long press \u2013 back to OpenStreetMap (if the Google map does not load)
            final TextView sat = Ui.text(this, "\uD83D\uDEF0\uFE0F", 18, Theme.CALL_FG, true);
            sat.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
            sat.setContentDescription(T.t("\u05DE\u05E4\u05D4 / \u05EA\u05E6\u05DC\u05D5\u05DD \u05D0\u05D5\u05D5\u05D9\u05E8"));
            sat.setOnClickListener(v -> {
                if (gm == null) return;
                boolean on = gm.getMapType() == com.google.android.gms.maps.GoogleMap.MAP_TYPE_HYBRID;
                gm.setMapType(on ? com.google.android.gms.maps.GoogleMap.MAP_TYPE_NORMAL : com.google.android.gms.maps.GoogleMap.MAP_TYPE_HYBRID);
                sat.setText(on ? "\uD83D\uDEF0\uFE0F" : "\uD83D\uDDFA\uFE0F");
            });
            sat.setOnLongClickListener(v -> { CallLogger.prefs(this).edit().putBoolean("gmap_off", true).apply(); recreate(); return true; });
            bar.addView(sat, 1);
            gmv = new com.google.android.gms.maps.MapView(this, new com.google.android.gms.maps.GoogleMapOptions().mapType(com.google.android.gms.maps.GoogleMap.MAP_TYPE_NORMAL));
            gmv.onCreate(null);
            root.addView(gmv, new LinearLayout.LayoutParams(-1, 0, 1f));
            setContentView(root);
            gmv.getMapAsync(m -> {
                gm = m;
                m.getUiSettings().setZoomControlsEnabled(true);
                m.getUiSettings().setMapToolbarEnabled(false);
                m.getUiSettings().setCompassEnabled(true);
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    try { m.setMyLocationEnabled(true); } catch (SecurityException ignored) { Err.log(ignored); }
                }
                m.moveCamera(com.google.android.gms.maps.CameraUpdateFactory.newLatLngZoom(new com.google.android.gms.maps.model.LatLng(32.25, 34.95), 9f));
                m.setOnMarkerClickListener(mk -> {
                    Object tag = mk.getTag();
                    if (tag instanceof String && !((String) tag).isEmpty()) stopMenu((String) tag);
                    return true;
                });
                mapRefresh();
            });
            return;
        }
        web = new android.webkit.WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.addJavascriptInterface(new Bridge(), "App");
        web.setWebViewClient(new android.webkit.WebViewClient() {
            @Override public void onPageFinished(android.webkit.WebView v, String url) { webReady = true; mapRefresh(); }
        });
        String pg = "<!DOCTYPE html><html dir='" + (T.rtl() ? "rtl" : "ltr") + "'><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<link rel='stylesheet' href='https://unpkg.com/leaflet@1.9.4/dist/leaflet.css'>"
                + "<script src='https://unpkg.com/leaflet@1.9.4/dist/leaflet.js'></script>"
                + "<style>html,body,#m{height:100%;margin:0;font-family:sans-serif}"
                + ".tt{font:bold 12px sans-serif;padding:2px 6px;border-radius:8px;max-width:180px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}"
                + ".pin{color:#fff;border:2px solid #fff;border-radius:50%;width:34px;height:34px;line-height:34px;text-align:center;font:bold 16px sans-serif;box-shadow:0 1px 5px #0009}"
                + "#e{position:absolute;top:40%;width:100%;text-align:center;z-index:999;color:#444;font-size:15px}</style></head>"
                + "<body><div id='m'></div><div id='e'></div><script>"
                + "var map=L.map('m',{zoomControl:false}).setView([32.25,34.95],9);"
                + "L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,attribution:'&copy; OpenStreetMap'}).addTo(map);"
                + "L.control.zoom({position:'bottomleft'}).addTo(map);"
                + "var lay=L.layerGroup().addTo(map),first=true,bb=[];"
                + "function ic(n,c){return L.divIcon({className:'',html:\"<div class='pin' style='background:\"+c+\"'>\"+n+\"</div>\",iconSize:[34,34],iconAnchor:[17,17]});}"
                + "function fit(){if(bb.length)map.fitBounds(bb,{padding:[50,50],maxZoom:15});}"
                + "function show(d){lay.clearLayers();bb=[];var line=[];"
                + "if(d.s){var s=[d.s.lat,d.s.lng];L.marker(s,{icon:ic('\uD83D\uDEA9','#546E7A')}).addTo(lay).bindTooltip(d.s.n,{className:'tt',direction:'top',offset:[0,-16]});bb.push(s);line.push(s);}"
                + "d.p.forEach(function(p){var ll=[p.lat,p.lng];var c={done:'#9E9E9E',here:'#2E7D32',late:'#EF6C00',next:'#1E88E5'}[p.st]||'#3949AB';"
                + "var m=L.marker(ll,{icon:ic(p.n,c),zIndexOffset:p.st=='next'?1000:0}).addTo(lay);"
                + "m.bindTooltip(p.t,{permanent:true,direction:'top',offset:[0,-16],className:'tt'});m.on('click',function(){App.stop(p.id);});bb.push(ll);line.push(ll);});"
                + "if(d.road){L.polyline(d.road,{color:'#0D47A1',weight:8,opacity:.9}).addTo(lay);L.polyline(d.road,{color:'#2196F3',weight:5}).addTo(lay);}"
                + "else if(line.length>1)L.polyline(line,{color:'#1E88E5',weight:3,opacity:.4,dashArray:'8 8'}).addTo(lay);"
                + "document.getElementById('e').textContent=d.p.length?'':d.empty;"
                + "if(first&&bb.length){first=false;fit();}}"
                + "</script></body></html>";
        web.loadDataWithBaseURL("https://rondorit.github.io/contacts/", pg, "text/html", "utf-8", null);
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
    }

    private static String html(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    private static String stopName(JSONObject x) {
        return x.optString("client").isEmpty() ? x.optString("title") : x.optString("client") + (x.optString("title").isEmpty() ? "" : " \u2013 " + x.optString("title"));
    }

    /** Puts the route on the map: the start, the stops (numbered, coloured by state) and the order line. */
    private void mapRefresh() {
        if (mapHead == null || r == null) return;
        JSONArray st = RouteDay.stops(r);
        RouteDay.timeline(r);
        long total = 0;
        int noLoc = 0;
        boolean nextSet = false;
        JSONArray pts = new JSONArray();
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x == null) continue;
            total += x.optLong("drive");
            boolean done = x.optBoolean("done");
            String state = done ? "done" : x.optLong("here") > 0 ? "here" : (x.optLong("late") > 0 || x.optLong("delay") >= RouteDay.LATE_MIN) ? "late" : "";
            if (!done && !nextSet) { nextSet = true; if (state.isEmpty()) state = "next"; }
            if (x.optDouble("lat", 0) == 0 && x.optDouble("lng", 0) == 0) { noLoc++; continue; }
            long tm = x.optLong("fix") > 0 ? x.optLong("fix") : x.optLong("arr");
            try {
                pts.put(new JSONObject().put("id", x.optString("id")).put("n", i + 1).put("st", state)
                        .put("lat", x.optDouble("lat")).put("lng", x.optDouble("lng"))
                        .put("t", html((tm > 0 && !done ? RouteDay.hm(tm) + " \u00B7 " : done ? "\u2714 " : "") + stopName(x))));
            } catch (Exception ignored) { Err.log(ignored); }
        }
        mapHead.setText("\uD83D\uDDFA\uFE0F " + (today() ? T.t("\u05DE\u05E1\u05DC\u05D5\u05DC \u05D4\u05D9\u05D5\u05DD") : T.t("\u05DE\u05E1\u05DC\u05D5\u05DC") + " " + new java.text.SimpleDateFormat("d/M", java.util.Locale.ROOT).format(new java.util.Date(day))) + "  \u00B7  " + st.length() + T.t(" \u05EA\u05D7\u05E0\u05D5\u05EA")
                + "  \u00B7  \uD83D\uDE97 " + total + T.t(" \u05D3\u05E7'") + (noLoc > 0 ? "\n\u26A0\uFE0F " + noLoc + T.t(" \u05DC\u05DC\u05D0 \u05DE\u05D9\u05E7\u05D5\u05DD \u2013 \u05D1\u05E8\u05E9\u05D9\u05DE\u05D4 \u270F\uFE0F") : ""));
        if (gm != null) { gDraw(pts); return; }
        if (!webReady) return;
        try {
            JSONArray rdj = null;
            {
                java.util.List<double[]> pl = new ArrayList<>();
                if (r.optDouble("slat", 0) != 0 || r.optDouble("slng", 0) != 0) pl.add(new double[]{r.optDouble("slat"), r.optDouble("slng")});
                for (int i = 0; i < pts.length(); i++) { JSONObject q = pts.optJSONObject(i); if (q != null) pl.add(new double[]{q.optDouble("lat"), q.optDouble("lng")}); }
                java.util.List<double[]> rd = pl.size() > 1 ? roadFor(pl) : null;
                if (rd != null) { rdj = new JSONArray(); for (double[] q : rd) rdj.put(new JSONArray().put(q[0]).put(q[1])); }
            }
            JSONObject d = new JSONObject().put("p", pts).put("road", rdj == null ? JSONObject.NULL : rdj).put("empty", T.t("\u05D0\u05D9\u05DF \u05EA\u05D7\u05E0\u05D5\u05EA \u05E2\u05DD \u05DE\u05D9\u05E7\u05D5\u05DD \u05DC\u05D4\u05D9\u05D5\u05DD"));
            if (r.optDouble("slat", 0) != 0 || r.optDouble("slng", 0) != 0) {
                String sn = r.optString("sname");
                d.put("s", new JSONObject().put("lat", r.optDouble("slat")).put("lng", r.optDouble("slng")).put("n", html(T.t("\u05D9\u05E6\u05D9\u05D0\u05D4") + (sn.isEmpty() ? "" : ": " + sn))));
            }
            web.evaluateJavascript("show(" + d + ")", null);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** The route on the Google map: \uD83D\uDEA9 the start, numbered pins with the time and the name, the order line. */
    private void gDraw(JSONArray pts) {
        gm.clear();
        gBounds.clear();
        java.util.List<com.google.android.gms.maps.model.LatLng> line = new ArrayList<>();
        if (r.optDouble("slat", 0) != 0 || r.optDouble("slng", 0) != 0) {
            com.google.android.gms.maps.model.LatLng s = new com.google.android.gms.maps.model.LatLng(r.optDouble("slat"), r.optDouble("slng"));
            String sn = r.optString("sname");
            com.google.android.gms.maps.model.BitmapDescriptor si = pin("\uD83D\uDEA9", T.t("\u05D9\u05E6\u05D9\u05D0\u05D4"), 0xFF546E7A);
            gm.addMarker(new com.google.android.gms.maps.model.MarkerOptions().position(s).anchor(0.5f, pinAnchorY).icon(si).title(sn));
            gBounds.add(s);
            line.add(s);
        }
        for (int i = 0; i < pts.length(); i++) {
            JSONObject p = pts.optJSONObject(i);
            if (p == null) continue;
            String st = p.optString("st");
            int c = "done".equals(st) ? 0xFF9E9E9E : "here".equals(st) ? 0xFF2E7D32 : "late".equals(st) ? 0xFFEF6C00 : "next".equals(st) ? 0xFF1E88E5 : 0xFF3949AB;
            com.google.android.gms.maps.model.LatLng ll = new com.google.android.gms.maps.model.LatLng(p.optDouble("lat"), p.optDouble("lng"));
            com.google.android.gms.maps.model.BitmapDescriptor ic = pin(String.valueOf(p.optInt("n")), android.text.Html.fromHtml(p.optString("t")).toString(), c);
            com.google.android.gms.maps.model.Marker mk = gm.addMarker(new com.google.android.gms.maps.model.MarkerOptions().position(ll)
                    .anchor(0.5f, pinAnchorY).zIndex("next".equals(st) ? 2f : 1f).icon(ic));
            if (mk != null) mk.setTag(p.optString("id"));
            gBounds.add(ll);
            line.add(ll);
        }
        if (line.size() > 1) {
            java.util.List<double[]> pl = new ArrayList<>();
            for (com.google.android.gms.maps.model.LatLng l : line) pl.add(new double[]{l.latitude, l.longitude});
            java.util.List<double[]> rd = roadFor(pl);
            if (rd != null) {
                java.util.List<com.google.android.gms.maps.model.LatLng> rl = new ArrayList<>();
                for (double[] q : rd) rl.add(new com.google.android.gms.maps.model.LatLng(q[0], q[1]));
                gm.addPolyline(new com.google.android.gms.maps.model.PolylineOptions().addAll(rl).color(0xFF0D47A1).width(Ui.dp(this, 8)).zIndex(0f));
                gm.addPolyline(new com.google.android.gms.maps.model.PolylineOptions().addAll(rl).color(0xFF2196F3).width(Ui.dp(this, 5)).zIndex(0.5f));
            } else   // until the road route arrives (or without internet): a light straight line in the order
                gm.addPolyline(new com.google.android.gms.maps.model.PolylineOptions().addAll(line).color(0x661E88E5).width(Ui.dp(this, 3))
                        .pattern(java.util.Arrays.asList(new com.google.android.gms.maps.model.Dash(Ui.dp(this, 10)), new com.google.android.gms.maps.model.Gap(Ui.dp(this, 8)))));
        }
        if (pts.length() == 0) toast(T.t("\u05D0\u05D9\u05DF \u05EA\u05D7\u05E0\u05D5\u05EA \u05E2\u05DD \u05DE\u05D9\u05E7\u05D5\u05DD \u05DC\u05D4\u05D9\u05D5\u05DD"));
        if (gFirst && !gBounds.isEmpty()) { gFirst = false; gmv.post(() -> gFit(false)); }
    }

    /** The road route through these points in order, or null (then it is fetched in the background and the map redrawn).
     *  OpenStreetMap routing (OSRM) \u2013 no Google cost; kept on the phone until the stops or their order change. */
    private java.util.List<double[]> roadFor(final java.util.List<double[]> pts) {
        final String key = roadKeyOf(pts);
        if (key.equals(roadKey) && road != null) return road;
        String saved = CallLogger.prefs(this).getString("route_road_key", "");
        if (key.equals(saved)) {
            java.util.List<double[]> d = decode(CallLogger.prefs(this).getString("route_road_line", ""));
            if (!d.isEmpty()) { roadKey = key; road = d; return d; }
        }
        if (key.equals(roadBusy)) return null;
        roadBusy = key;
        new Thread(() -> {
            String enc = null;
            try {
                java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("https://router.project-osrm.org/route/v1/driving/" + key
                        + "?overview=full&geometries=polyline").openConnection();
                h.setRequestProperty("User-Agent", "OnIT/1.0 (Android)");
                h.setConnectTimeout(10000);
                h.setReadTimeout(20000);
                StringBuilder sb = new StringBuilder();
                try (java.io.InputStream in = h.getInputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n, "UTF-8"));
                }
                enc = new JSONObject(sb.toString()).getJSONArray("routes").getJSONObject(0).getString("geometry");
            } catch (Exception ignored) { Err.log(ignored); }
            final String e = enc;
            runOnUiThread(() -> {
                if (!key.equals(roadBusy)) return;
                roadBusy = "";
                if (e == null || isFinishing()) return;
                CallLogger.prefs(this).edit().putString("route_road_key", key).putString("route_road_line", e).apply();
                roadKey = key;
                road = decode(e);
                mapRefresh();
            });
        }).start();
        return null;
    }

    static String roadKeyOf(java.util.List<double[]> pts) {
        StringBuilder k = new StringBuilder();
        for (double[] q : pts) k.append(String.format(java.util.Locale.ROOT, "%.5f,%.5f;", q[1], q[0]));
        return k.length() > 0 ? k.substring(0, k.length() - 1) : "";
    }

    /** The road route last fetched for exactly these points (kept on the phone), or null. */
    static java.util.List<double[]> cachedRoad(android.content.Context c, java.util.List<double[]> pts) {
        if (pts.size() < 2 || !roadKeyOf(pts).equals(CallLogger.prefs(c).getString("route_road_key", ""))) return null;
        java.util.List<double[]> d = decode(CallLogger.prefs(c).getString("route_road_line", ""));
        return d.isEmpty() ? null : d;
    }

    /** Google's encoded polyline (precision 5, as OSRM returns it) -> [lat, lng] points. */
    static java.util.List<double[]> decode(String s) {
        java.util.List<double[]> out = new ArrayList<>();
        int i = 0, lat = 0, lng = 0;
        try {
            while (i < s.length()) {
                int b, sh = 0, res = 0;
                do { b = s.charAt(i++) - 63; res |= (b & 0x1f) << sh; sh += 5; } while (b >= 0x20);
                lat += (res & 1) != 0 ? ~(res >> 1) : (res >> 1);
                sh = 0; res = 0;
                do { b = s.charAt(i++) - 63; res |= (b & 0x1f) << sh; sh += 5; } while (b >= 0x20);
                lng += (res & 1) != 0 ? ~(res >> 1) : (res >> 1);
                out.add(new double[]{lat / 1e5, lng / 1e5});
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return out;
    }

    private void gFit(boolean animate) {
        if (gm == null || gBounds.isEmpty()) return;
        com.google.android.gms.maps.CameraUpdate u;
        if (gBounds.size() == 1) u = com.google.android.gms.maps.CameraUpdateFactory.newLatLngZoom(gBounds.get(0), 15f);
        else {
            com.google.android.gms.maps.model.LatLngBounds.Builder b = new com.google.android.gms.maps.model.LatLngBounds.Builder();
            for (com.google.android.gms.maps.model.LatLng l : gBounds) b.include(l);
            u = com.google.android.gms.maps.CameraUpdateFactory.newLatLngBounds(b.build(), Ui.dp(this, 60));
        }
        try { if (animate) gm.animateCamera(u); else gm.moveCamera(u); } catch (Exception ignored) { Err.log(ignored); }
    }

    private float pinAnchorY = 0.5f;

    /** A pin: a coloured circle with the number, the time and name on a label above it (always visible, like the list). */
    private com.google.android.gms.maps.model.BitmapDescriptor pin(String num, String label, int color) {
        float[] ay = new float[1];
        com.google.android.gms.maps.model.BitmapDescriptor b = pin(this, num, label, color, ay);
        pinAnchorY = ay[0];
        return b;
    }

    /** The same pin for any screen (the board's map panel too); label "" \u2013 the circle only. ay[0] = the vertical anchor. */
    static com.google.android.gms.maps.model.BitmapDescriptor pin(android.content.Context ctx, String num, String label, int color, float[] ay) {
        float d = ctx.getResources().getDisplayMetrics().density;
        int cs = (int) (34 * d);
        android.graphics.Paint tp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        tp.setTextSize(12 * d);
        tp.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        if (label.length() > 28) label = label.substring(0, 27) + "\u2026";
        boolean lab = !label.isEmpty();
        int lw = lab ? (int) (tp.measureText(label) + 14 * d) : 0, lh = lab ? (int) (20 * d) : 0, gap = lab ? (int) (3 * d) : 0;
        int w = Math.max(cs, lw), h = lh + gap + cs;
        android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(bm);
        android.graphics.Paint bg = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        bg.setColor(0xF2FFFFFF);
        bg.setShadowLayer(2 * d, 0, d, 0x66000000);
        if (lab) cv.drawRoundRect(new android.graphics.RectF((w - lw) / 2f, 0, (w + lw) / 2f, lh), 8 * d, 8 * d, bg);
        tp.setColor(0xFF202124);
        tp.setTextAlign(android.graphics.Paint.Align.CENTER);
        if (lab) cv.drawText(label, w / 2f, lh / 2f - (tp.descent() + tp.ascent()) / 2f, tp);
        float cx = w / 2f, cy = lh + gap + cs / 2f;
        android.graphics.Paint c = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        c.setColor(0xFFFFFFFF);
        c.setShadowLayer(3 * d, 0, d, 0x88000000);
        cv.drawCircle(cx, cy, cs / 2f - d, c);
        c.clearShadowLayer();
        c.setColor(color);
        cv.drawCircle(cx, cy, cs / 2f - 3 * d, c);
        android.graphics.Paint np = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        np.setColor(0xFFFFFFFF);
        np.setTextSize(15 * d);
        np.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        np.setTextAlign(android.graphics.Paint.Align.CENTER);
        cv.drawText(num, cx, cy - (np.descent() + np.ascent()) / 2f, np);
        ay[0] = cy / h;   // the point on the map is the circle's centre
        return com.google.android.gms.maps.model.BitmapDescriptorFactory.fromBitmap(bm);
    }

    @Override protected void onStart() { super.onStart(); if (gmv != null) gmv.onStart(); }
    @Override protected void onStop() { if (gmv != null) gmv.onStop(); super.onStop(); }
    @Override protected void onDestroy() { if (gmv != null) gmv.onDestroy(); super.onDestroy(); }
    @Override public void onLowMemory() { super.onLowMemory(); if (gmv != null) gmv.onLowMemory(); }

    /** Editing a stop on the map follows the permissions: the stop's module (tickets / tasks / calendar / reminders) must be allowed. */
    private boolean canEdit(JSONObject x) {
        String k = x.optString("kind");
        String m = "ticket".equals(k) || "tk".equals(k) ? Modules.TICKETS : "task".equals(k) ? Modules.TASKS
                : "meet".equals(k) || "cal".equals(k) || "ol".equals(k) ? Modules.CALENDAR : "rem".equals(k) ? Modules.REMINDERS : null;
        return m == null || Modules.allowed(this, m);
    }

    /** A tap on a stop: its details and what can be done with it. */
    private void stopMenu(String id) {
        JSONArray st = RouteDay.stops(r);
        JSONObject f = null;
        int idx = 0;
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x != null && id.equals(x.optString("id"))) { f = x; idx = i; break; }
        }
        if (f == null) return;
        final JSONObject x = f;
        final int n = idx;
        final boolean done = x.optBoolean("done"), can = canEdit(x);
        final String k = x.optString("kind");
        StringBuilder msg = new StringBuilder();
        long tm = x.optLong("fix") > 0 ? x.optLong("fix") : x.optLong("arr");
        if (done) msg.append("\u2705 ").append(T.t("\u05D1\u05D5\u05E6\u05E2"));
        else if (tm > 0) msg.append("\uD83D\uDD52 ").append(x.optLong("fix") > 0 ? T.t("\u05E9\u05E2\u05D4 \u05E9\u05E0\u05E7\u05D1\u05E2\u05D4: ") : T.t("\u05D4\u05D2\u05E2\u05D4 \u05DE\u05E9\u05D5\u05E2\u05E8\u05EA: ")).append(RouteDay.hm(tm))
                .append("  \u00B7  \uD83D\uDE97 ").append(x.optLong("drive")).append(T.t(" \u05D3\u05E7'"));
        if (!done && x.optLong("late") > 0) msg.append("\n\u26A0\uFE0F ").append(T.t("\u05D0\u05D9\u05D7\u05D5\u05E8 \u05E6\u05E4\u05D5\u05D9 \u05E9\u05DC ")).append(x.optLong("late")).append(T.t(" \u05D3\u05E7'"));
        if (!x.optString("addr").isEmpty()) msg.append("\n\uD83D\uDCCD ").append(x.optString("addr"));
        if (!x.optString("phone").isEmpty()) msg.append("\n\uD83D\uDCDE ").append(x.optString("phone"));
        if (!can) msg.append("\n\n\uD83D\uDD12 ").append(T.t("\u05E6\u05E4\u05D9\u05D9\u05D4 \u05D1\u05DC\u05D1\u05D3 \u2013 \u05D0\u05D9\u05DF \u05DC\u05DA \u05D4\u05E8\u05E9\u05D0\u05D4 \u05DC\u05E2\u05E8\u05D5\u05DA \u05D0\u05EA \u05D4\u05EA\u05D7\u05E0\u05D4 \u05D4\u05D6\u05D0\u05EA"));
        final List<String> labels = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        labels.add("\uD83E\uDDED " + T.t("\u05E0\u05D5\u05D5\u05D8")); acts.add(() -> nav(x));
        if (!x.optString("phone").isEmpty()) {
            labels.add("\uD83D\uDCDE " + T.t("\u05D4\u05EA\u05E7\u05E9\u05E8"));
            acts.add(() -> { try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + x.optString("phone")))); } catch (Exception ignored) { Err.log(ignored); } });
            labels.add("\uD83D\uDCF2 " + T.t("\u05E9\u05DC\u05D7 \u05E9\u05E2\u05EA \u05D4\u05D2\u05E2\u05D4")); acts.add(() -> sendEta(x));
            if (x.optLong("late") > 0 || x.optLong("delay") > 0) { labels.add("\uD83D\uDCAC " + T.t("\u05D4\u05D5\u05D3\u05E2\u05EA \u05D0\u05D9\u05D7\u05D5\u05E8")); acts.add(() -> sendLate(x)); }
        }
        if (can) {
            labels.add(done ? "\u21A9 " + T.t("\u05D1\u05D8\u05DC \u05E1\u05D9\u05DE\u05D5\u05DF \u05D1\u05D5\u05E6\u05E2") : "\u2714 " + T.t("\u05E1\u05DE\u05DF \u05D1\u05D5\u05E6\u05E2"));
            acts.add(() -> {
                try { x.put("done", !done); if (!done && x.optLong("here") == 0) x.put("here", System.currentTimeMillis()); } catch (Exception ignored) { Err.log(ignored); }
                RouteDay.markSource(this, x, !done);
                save();
            });
            labels.add("\u270F\uFE0F " + T.t("\u05E2\u05E8\u05D5\u05DA \u05EA\u05D7\u05E0\u05D4")); acts.add(() -> edit(x));
        }
        if (!"addr".equals(k)) { labels.add("\uD83D\uDDC2\uFE0F " + T.t("\u05E4\u05EA\u05D7 \u05D1\u05DE\u05E7\u05D5\u05E8")); acts.add(() -> openSource(x)); }
        // one sheet: the details on top, a big button per action (one hand, one tap)
        LinearLayout sh = new LinearLayout(this);
        sh.setOrientation(LinearLayout.VERTICAL);
        sh.setPadding(Ui.dp(this, 18), Ui.dp(this, 4), Ui.dp(this, 18), Ui.dp(this, 4));
        sh.addView(Ui.text(this, msg.toString(), 14, Theme.TEXT_SECONDARY, false));
        final AlertDialog[] dlg = new AlertDialog[1];
        for (int i = 0; i < labels.size(); i++) {
            final Runnable act = acts.get(i);
            Button bt = i == 0 ? Theme.primaryButton(this, labels.get(i)) : Theme.secondaryButton(this, labels.get(i));
            bt.setOnClickListener(v -> { if (dlg[0] != null) dlg[0].dismiss(); act.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(this, 6);
            sh.addView(bt, lp);
        }
        ScrollView ss = new ScrollView(this);
        ss.addView(sh);
        dlg[0] = new AlertDialog.Builder(this)
                .setTitle((n + 1) + ". " + stopName(x))
                .setView(ss)
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null)
                .show();
    }

    // ------------------------------------------------------------------ choosing a place (stop address / start point)

    private static final int REQ_MAP = 82;
    private Geo.PlaceCb mapCb;

    /** \u2B50 a fixed place, \uD83D\uDCCD where I am now, \uD83D\uDDFA\uFE0F a point on the map. */
    private void placeButtons(LinearLayout f, double lat, double lng, final Geo.PlaceCb cb) {
        LinearLayout row = new LinearLayout(this);
        smallBtn(row, "\uD83E\uDDED Google Maps", v -> Geo.gmapsPlace(this, cb));   // pick in Google Maps itself, share back to On IT
        smallBtn(row, "\u2B50 " + T.t("\u05DE\u05E7\u05D5\u05DD \u05E7\u05D1\u05D5\u05E2"), v -> MyPlaces.pick(this, cb));
        smallBtn(row, "\uD83D\uDCCD " + T.t("\u05D0\u05D9\u05E4\u05D4 \u05E9\u05D0\u05E0\u05D9"), v -> here(cb));
        smallBtn(row, "\uD83D\uDDFA\uFE0F " + T.t("\u05DE\u05E4\u05D4"), v -> map(lat, lng, cb));
        f.addView(row);
    }

    private void smallBtn(LinearLayout row, String text, View.OnClickListener l) {
        Button b = Theme.secondaryButton(this, text);
        b.setSingleLine(true);
        b.setTextSize(12);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f);
        lp.setMargins(Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 4));
        row.addView(b, lp);
    }

    private void here(final Geo.PlaceCb cb) {
        if (!Geo.fineGranted(this)) { requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, Geo.REQ_FINE); return; }
        toast(T.t("\u05DE\u05D0\u05EA\u05E8 \u05DE\u05D9\u05E7\u05D5\u05DD\u2026"));
        new Thread(() -> {
            Location l = LeaveAlert.where(this);
            final String a = l == null ? "" : reverse(l.getLatitude(), l.getLongitude());
            runOnUiThread(() -> {
                if (l == null) toast(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05DE\u05D9\u05E7\u05D5\u05DD \u2013 \u05D5\u05D3\u05D0 \u05E9\u05D4-GPS \u05E4\u05D5\u05E2\u05DC"));
                else cb.on(T.t("\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05E9\u05DC\u05D9"), a, l.getLatitude(), l.getLongitude());
            });
        }).start();
    }

    private void map(double lat, double lng, Geo.PlaceCb cb) {
        mapCb = cb;
        try {
            startActivityForResult(new Intent(this, PlacePickerActivity.class).putExtra("lat", lat).putExtra("lng", lng)
                    .putExtra("client", T.t("\u05E0\u05E7\u05D5\u05D3\u05D4 \u05D1\u05DE\u05E1\u05DC\u05D5\u05DC")), REQ_MAP);
        } catch (Exception e) { toast(String.valueOf(e.getMessage())); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_MAP) return;
        final Geo.PlaceCb cb = mapCb;
        mapCb = null;
        if (res != RESULT_OK || data == null || cb == null) return;
        final double la = data.getDoubleExtra("lat", 0), lo = data.getDoubleExtra("lng", 0);
        if (la == 0 && lo == 0) return;
        new Thread(() -> {
            final String a = reverse(la, lo);
            runOnUiThread(() -> cb.on(T.t("\u05E0\u05E7\u05D5\u05D3\u05D4 \u05D1\u05DE\u05E4\u05D4"), a, la, lo));
        }).start();
    }

    /** "Street 5, City" for a point (the phone's geocoder), else the coordinates. */
    private String reverse(double la, double lo) {
        try {
            java.util.List<android.location.Address> r0 = new android.location.Geocoder(this, new java.util.Locale("he", "IL")).getFromLocation(la, lo, 1);
            if (r0 != null && !r0.isEmpty()) {
                android.location.Address ad = r0.get(0);
                String s0 = ad.getAddressLine(0);
                if (s0 != null && !s0.isEmpty()) return s0.replace(", \u05D9\u05E9\u05E8\u05D0\u05DC", "").replace(", Israel", "");
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return String.format(java.util.Locale.US, "%.5f,%.5f", la, lo);
    }

    /** Where and when the day starts: a time, and the current location / a fixed place / a point on the map. */
    private void editStart() {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(Ui.dp(this, 18), Ui.dp(this, 6), Ui.dp(this, 18), 0);
        final EditText time = field(f, T.t("\u05E9\u05E2\u05EA \u05D9\u05E6\u05D9\u05D0\u05D4 (\u05DC\u05DE\u05E9\u05DC 07:45; \u05E8\u05D9\u05E7 = \u05E2\u05DB\u05E9\u05D9\u05D5 / 08:00)"), r.optBoolean("tfixed") && r.optLong("startAt") > 0 ? RouteDay.hm(r.optLong("startAt")) : "",
                InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
        f.addView(Ui.text(this, T.t("\u05E0\u05E7\u05D5\u05D3\u05EA \u05D9\u05E6\u05D9\u05D0\u05D4"), 12, Theme.TEXT_SECONDARY, false));
        final TextView where = Ui.text(this, r.optBoolean("sfixed") ? r.optString("sname") : T.t("\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D4\u05E0\u05D5\u05DB\u05D7\u05D9 \u05D1\u05D6\u05DE\u05DF \u05D4\u05EA\u05DB\u05E0\u05D5\u05DF"), 15, Theme.TEXT_PRIMARY, true);
        f.addView(where);
        final Object[] chosen = {null};   // {name, lat, lng}, or "now"
        // \uD83C\uDFE0 the default start of every day (home, unless set otherwise)
        final JSONObject def = RouteDay.defaultStart(this);
        Button home = Theme.secondaryButton(this, def != null ? "\uD83C\uDFE0 " + def.optString("n") + " \u2013 " + T.t("\u05E0\u05E7\u05D5\u05D3\u05EA \u05D4\u05D9\u05E6\u05D9\u05D0\u05D4 \u05D4\u05E7\u05D1\u05D5\u05E2\u05D4") : "\uD83C\uDFE0 " + T.t("\u05D4\u05D2\u05D3\u05E8 \u05D0\u05EA \u05D4\u05D1\u05D9\u05EA \u05DB\u05E0\u05E7\u05D5\u05D3\u05EA \u05D4\u05D9\u05E6\u05D9\u05D0\u05D4"));
        home.setOnClickListener(v -> {
            if (def != null) { chosen[0] = new Object[]{def.optString("n"), def.optDouble("la"), def.optDouble("lo")}; where.setText(def.optString("n")); return; }
            MyPlaces.add(this, MyPlaces.HOME, (name, address, la, lo) -> {
                if (la == 0 && lo == 0) return;
                RouteDay.setDefaultStart(this, MyPlaces.HOME, la, lo);
                chosen[0] = new Object[]{MyPlaces.HOME, la, lo};
                where.setText(MyPlaces.HOME);
            });
        });
        f.addView(home);
        final android.widget.CheckBox keep = new android.widget.CheckBox(this);
        keep.setText(T.t("\u2B50 \u05E7\u05D1\u05E2 \u05D0\u05EA \u05D4\u05DE\u05E7\u05D5\u05DD \u05E9\u05D1\u05D7\u05E8\u05EA\u05D9 \u05DB\u05E0\u05E7\u05D5\u05D3\u05EA \u05D4\u05D9\u05E6\u05D9\u05D0\u05D4 \u05D4\u05E7\u05D1\u05D5\u05E2\u05D4 \u05DC\u05DB\u05DC \u05D9\u05D5\u05DD"));
        keep.setTextColor(Theme.TEXT_PRIMARY);
        placeButtons(f, r.optDouble("slat", 0), r.optDouble("slng", 0), (name, address, la, lo) -> {
            String n = name == null || name.isEmpty() ? address : name + (address == null || address.isEmpty() || address.equals(name) ? "" : " \u00B7 " + address);
            chosen[0] = new Object[]{n, la, lo};
            where.setText(n);
        });
        Button now = Theme.secondaryButton(this, "\uD83D\uDD04 " + T.t("\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D4\u05E0\u05D5\u05DB\u05D7\u05D9 \u05D1\u05D6\u05DE\u05DF \u05D4\u05EA\u05DB\u05E0\u05D5\u05DF"));
        now.setOnClickListener(v -> { chosen[0] = "now"; where.setText(T.t("\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D4\u05E0\u05D5\u05DB\u05D7\u05D9 \u05D1\u05D6\u05DE\u05DF \u05D4\u05EA\u05DB\u05E0\u05D5\u05DF")); });
        f.addView(now);
        f.addView(keep);
        f.addView(Ui.text(this, T.t("\u05DB\u05DC \u05EA\u05D7\u05E0\u05D4 \u05D9\u05D5\u05E6\u05D0\u05EA \u05DE\u05D4\u05EA\u05D7\u05E0\u05D4 \u05E9\u05DC\u05E4\u05E0\u05D9\u05D4 (\u05DE\u05E7\u05D5\u05DD \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4 \u05D4\u05E7\u05D5\u05D3\u05DE\u05EA)."), 12, Theme.TEXT_TERTIARY, false));
        new AlertDialog.Builder(this).setTitle("\uD83D\uDEA9 " + T.t("\u05D9\u05E6\u05D9\u05D0\u05D4")).setView(f)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    try {
                        long t = time(time.getText().toString().trim());
                        r.put("tfixed", t > 0);
                        if (t > 0) r.put("startAt", t);
                        if ("now".equals(chosen[0])) r.put("sfixed", false).put("sname", "").remove("sdef");
                        else if (chosen[0] instanceof Object[]) {
                            Object[] o = (Object[]) chosen[0];
                            r.put("sfixed", true).put("sname", o[0]).put("slat", o[1]).put("slng", o[2]).remove("sdef");
                            if (keep.isChecked()) {
                                RouteDay.setDefaultStart(this, String.valueOf(o[0]), ((Number) o[1]).doubleValue(), ((Number) o[2]).doubleValue());
                                toast(T.t("\u05E0\u05E9\u05DE\u05E8: \u05DB\u05DC \u05D9\u05D5\u05DD \u05D9\u05D5\u05E6\u05D0 \u05DE") + o[0]);
                            }
                        }
                        r.remove("planned");
                    } catch (Exception ignored) { Err.log(ignored); }
                    save();
                    toast(T.t("\u05DC\u05D7\u05E5 \"\u05E1\u05D3\u05E8 \u05DC\u05E4\u05D9 \u05D4\u05EA\u05E0\u05D5\u05E2\u05D4\" \u05DB\u05D3\u05D9 \u05DC\u05EA\u05DB\u05E0\u05DF \u05DE\u05D7\u05D3\u05E9 \u05DE\u05E0\u05E7\u05D5\u05D3\u05EA \u05D4\u05D9\u05E6\u05D9\u05D0\u05D4"));
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] res) {
        super.onRequestPermissionsResult(req, p, res);
        if (req == 81) open(day);
    }

    // ------------------------------------------------------------------ which calendars

    /** On IT (mine / the team's), every calendar on the phone by account, and Outlook directly. */
    private void calendars() {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(Ui.dp(this, 18), Ui.dp(this, 6), Ui.dp(this, 18), 0);
        final android.content.SharedPreferences sp = CallLogger.prefs(this);
        f.addView(Ui.text(this, "On IT", 13, Theme.TEXT_SECONDARY, true));
        final android.widget.CheckBox onit = check(f, "\uD83D\uDCC5 " + T.t("\u05D4\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05E9\u05DC\u05D9 \u05D1\u05D9\u05D5\u05DE\u05DF On IT"), RouteDay.src(this, RouteDay.SRC_ONIT, true));
        final android.widget.CheckBox team = check(f, "\uD83D\uDC65 " + T.t("\u05D2\u05DD \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05E9\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA \u05E9\u05D0\u05E0\u05D9 \u05DC\u05D0 \u05DE\u05E9\u05EA\u05EA\u05E3 \u05D1\u05D4\u05DF"), RouteDay.src(this, RouteDay.SRC_TEAM, false));
        f.addView(Ui.text(this, T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05D5\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"), 13, Theme.TEXT_SECONDARY, true));
        final android.widget.CheckBox tasks = check(f, "\u2705 " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05E9\u05DC \u05D0\u05D5\u05EA\u05D5 \u05D9\u05D5\u05DD \u05E2\u05DD \u05DE\u05E7\u05D5\u05DD \u05D0\u05D5 \u05DC\u05E7\u05D5\u05D7"), RouteDay.src(this, RouteDay.SRC_TASKS, true));
        final android.widget.CheckBox rems = check(f, "\uD83D\uDD14 " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05E9\u05DC \u05D0\u05D5\u05EA\u05D5 \u05D9\u05D5\u05DD \u05E2\u05DD \u05DE\u05E7\u05D5\u05DD"), RouteDay.src(this, RouteDay.SRC_REM, true));

        f.addView(Ui.text(this, T.t("\u05D9\u05D5\u05DE\u05E0\u05D9\u05DD \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"), 13, Theme.TEXT_SECONDARY, true));
        final List<String> ids = new ArrayList<>();
        final List<android.widget.CheckBox> boxes = new ArrayList<>();
        final java.util.Set<String> off = RouteDay.offCalendars(this);
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            Button perm = Theme.secondaryButton(this, "\uD83D\uDD13 " + T.t("\u05D4\u05E8\u05E9\u05D0\u05D4 \u05DC\u05E7\u05E8\u05D5\u05D0 \u05D0\u05EA \u05D9\u05D5\u05DE\u05E0\u05D9 \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF"));
            perm.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 81));
            f.addView(perm);
        } else {
            String[] cols = {android.provider.CalendarContract.Calendars._ID, android.provider.CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                    android.provider.CalendarContract.Calendars.ACCOUNT_NAME, android.provider.CalendarContract.Calendars.ACCOUNT_TYPE};
            try (android.database.Cursor cu = getContentResolver().query(android.provider.CalendarContract.Calendars.CONTENT_URI, cols,
                    android.provider.CalendarContract.Calendars.VISIBLE + "=1", null, android.provider.CalendarContract.Calendars.ACCOUNT_NAME)) {
                String lastAcc = null;
                while (cu != null && cu.moveToNext()) {
                    String id = String.valueOf(cu.getLong(0)), name = cu.getString(1) == null ? "" : cu.getString(1);
                    String acc = cu.getString(2) == null ? "" : cu.getString(2), type = cu.getString(3) == null ? "" : cu.getString(3);
                    String head = accountLabel(type) + (acc.isEmpty() || acc.equals(name) && !acc.contains("@") ? "" : " \u00B7 " + acc);
                    if (!head.equals(lastAcc)) {
                        TextView h = Ui.text(this, head, 12, Theme.CALL_FG, true);
                        h.setPadding(0, Ui.dp(this, 6), 0, 0);
                        f.addView(h);
                        lastAcc = head;
                    }
                    ids.add(id);
                    boxes.add(check(f, name.isEmpty() ? acc : name, !off.contains(id)));
                }
            } catch (Exception e) {
                f.addView(Ui.text(this, String.valueOf(e.getMessage()), 12, Theme.WARNING, false));
            }
            if (ids.isEmpty()) f.addView(Ui.text(this, T.t("\u05D0\u05D9\u05DF \u05D9\u05D5\u05DE\u05E0\u05D9\u05DD \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"), 12, Theme.TEXT_TERTIARY, false));
        }

        f.addView(Ui.text(this, "Outlook / Microsoft 365", 13, Theme.TEXT_SECONDARY, true));
        android.widget.CheckBox olBox = null;
        if (OutlookMail.calendarOn(this)) {
            olBox = check(f, "\uD83D\uDCE7 " + T.t("\u05D9\u05D5\u05DE\u05DF Outlook \u05D9\u05E9\u05D9\u05E8\u05D5\u05EA") + " \u00B7 " + sp.getString("ol_user", ""), RouteDay.src(this, RouteDay.SRC_OUTLOOK, true));
            f.addView(Ui.text(this, T.t("\u05D0\u05DD Outlook \u05DB\u05D1\u05E8 \u05DE\u05E1\u05D5\u05E0\u05DB\u05E8\u05DF \u05DC\u05D9\u05D5\u05DE\u05DF \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u2013 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05E9\u05D0\u05D9\u05E8 \u05D0\u05D7\u05D3 \u05DE\u05D4\u05DD; \u05E4\u05D2\u05D9\u05E9\u05D4 \u05DB\u05E4\u05D5\u05DC\u05D4 (\u05D0\u05D5\u05EA\u05D4 \u05E9\u05E2\u05D4 \u05D5\u05E0\u05D5\u05E9\u05D0) \u05E0\u05DB\u05E0\u05E1\u05EA \u05E4\u05E2\u05DD \u05D0\u05D7\u05EA."), 11, Theme.TEXT_TERTIARY, false));
        } else {
            Button ol = Theme.secondaryButton(this, "\uD83D\uDCE7 " + (OutlookMail.on(this) ? T.t("\u05D4\u05D5\u05E1\u05E3 \u05D4\u05E8\u05E9\u05D0\u05EA \u05D9\u05D5\u05DE\u05DF \u05DC-Outlook (\u05D4\u05EA\u05D7\u05D1\u05E8\u05D5\u05EA \u05DE\u05D7\u05D3\u05E9)") : T.t("\u05D7\u05D1\u05E8 \u05D9\u05D5\u05DE\u05DF Outlook")));
            f.addView(ol);
            f.addView(Ui.text(this, OutlookMail.on(this) ? T.t("\u05D4\u05D7\u05D9\u05D1\u05D5\u05E8 \u05D4\u05E7\u05D9\u05D9\u05DD \u05E7\u05D5\u05E8\u05D0 \u05E8\u05E7 \u05DE\u05D9\u05D9\u05DC\u05D9\u05DD. \u05D4\u05EA\u05D7\u05D1\u05E8\u05D5\u05EA \u05DE\u05D7\u05D3\u05E9 \u05DE\u05D5\u05E1\u05D9\u05E4\u05D4 \u05E7\u05E8\u05D9\u05D0\u05EA \u05D9\u05D5\u05DE\u05DF; \u05D4\u05DE\u05D9\u05D9\u05DC\u05D9\u05DD \u05DE\u05DE\u05E9\u05D9\u05DB\u05D9\u05DD \u05DB\u05E8\u05D2\u05D9\u05DC.")
                    : T.t("\u05D3\u05E8\u05DA \u05E8\u05D9\u05E9\u05D5\u05DD \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05D1-Azure (\u05DB\u05DE\u05D5 \u05D7\u05D9\u05D1\u05D5\u05E8 \u05D4\u05DE\u05D9\u05D9\u05DC\u05D9\u05DD) \u2013 \u05D4\u05E1\u05D1\u05E8 \u05D1\u05DE\u05D3\u05E8\u05D9\u05DA."), 11, Theme.TEXT_TERTIARY, false));
            ol.setOnClickListener(v -> OutlookMail.connectCalendar(this, () -> reimport(true)));
        }
        final android.widget.CheckBox olF = olBox;
        ScrollView s = new ScrollView(this);
        s.addView(f);
        s.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCC5 " + T.t("\u05D9\u05D5\u05DE\u05E0\u05D9\u05DD \u05DC\u05DE\u05E1\u05DC\u05D5\u05DC")).setView(s)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    StringBuilder offs = new StringBuilder();
                    for (int i = 0; i < ids.size(); i++) if (!boxes.get(i).isChecked()) offs.append(offs.length() > 0 ? "," : "").append(ids.get(i));
                    android.content.SharedPreferences.Editor e = sp.edit().putBoolean(RouteDay.SRC_ONIT, onit.isChecked()).putBoolean(RouteDay.SRC_TEAM, team.isChecked())
                            .putBoolean(RouteDay.SRC_TASKS, tasks.isChecked()).putBoolean(RouteDay.SRC_REM, rems.isChecked());
                    if (!ids.isEmpty()) e.putString(RouteDay.OFF_CALS, offs.toString());
                    if (olF != null) e.putBoolean(RouteDay.SRC_OUTLOOK, olF.isChecked());
                    e.apply();
                    reimport(true);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private android.widget.CheckBox check(LinearLayout f, String text, boolean on) {
        android.widget.CheckBox b = new android.widget.CheckBox(this);
        b.setText(text);
        b.setTextColor(Theme.TEXT_PRIMARY);
        b.setChecked(on);
        f.addView(b);
        return b;
    }

    private static String accountLabel(String type) {
        String t = type == null ? "" : type.toLowerCase(java.util.Locale.ROOT);
        if (t.contains("google")) return "Google";
        if (t.contains("outlook") || t.contains("microsoft")) return "Outlook (" + T.t("\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4") + ")";
        if (t.contains("exchange") || t.contains("eas")) return "Exchange";
        if (t.contains("samsung") || t.contains("osp")) return "Samsung";
        if (t.contains("local")) return T.t("\u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D1\u05DC\u05D1\u05D3");
        return type == null || type.isEmpty() ? T.t("\u05D0\u05D7\u05E8") : type;
    }

    /** A button of the bottom grid: same height and width, one line, room around it. */
    private void gridButton(LinearLayout row, String text, View.OnClickListener l) {
        Button b = Theme.secondaryButton(this, text);
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setTextSize(14);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f);
        lp.setMargins(Ui.dp(this, 3), Ui.dp(this, 4), Ui.dp(this, 3), Ui.dp(this, 4));
        row.addView(b, lp);
    }

    private void info(LinearLayout c, String s, int color) {
        TextView t = Ui.text(this, s, 13, color, false);
        t.setPadding(0, Ui.dp(this, 3), 0, Ui.dp(this, 3));
        c.addView(t);
    }

    /** Opens the stop where it came from, to change it there (the route refreshes when coming back). */
    private void openSource(JSONObject x) {
        String k = x.optString("kind"), ref = x.optString("ref");
        Intent i = null;
        try {
            switch (k) {
                case "meet":
                    i = new Intent(this, MeetingsActivity.class).putExtra("show", ref);
                    break;
                case "cal": {
                    String[] p = ref.split("@");
                    long ev = Long.parseLong(p[0]), begin = p.length > 1 ? Long.parseLong(p[1]) : x.optLong("fix");
                    i = new Intent(Intent.ACTION_VIEW, android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, ev))
                            .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                            .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, begin + x.optInt("dur", RouteDay.DEFAULT_DUR) * 60_000L);
                    break;
                }
                case "ol":
                    if (!x.optString("link").isEmpty()) i = new Intent(Intent.ACTION_VIEW, Uri.parse(x.optString("link")));
                    else {
                        i = getPackageManager().getLaunchIntentForPackage("com.microsoft.office.outlook");
                        if (i == null) i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://outlook.office.com/calendar/"));
                    }
                    break;
                case "task":
                    i = new Intent(this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, Long.parseLong(ref));
                    break;
                case "rem":
                    i = new Intent(this, RemindersActivity.class).putExtra("open_rem", ref);
                    break;
                case "ticket":
                    i = new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, Long.parseLong(ref));
                    break;
                case "client": {
                    ClientStore s = Data.get(this);
                    for (int row = 0; row < s.rows.size(); row++) if (s.name(row).equalsIgnoreCase(x.optString("client"))) { i = new Intent(this, DetailActivity.class).putExtra(DetailActivity.EXTRA_ROW, row); break; }
                    break;
                }
                default:
                    break;
            }
        } catch (Exception ignored) { Err.log(ignored); }
        if (i == null) { edit(x); return; }
        try { startActivity(i); back = true; } catch (Exception e) { toast(T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E4\u05EA\u05D5\u05D7: ") + e.getMessage()); }
    }

    private void dayButton(LinearLayout row, String label, long d) {
        label = label + "\n" + new java.text.SimpleDateFormat("EEE dd/MM", java.util.Locale.getDefault()).format(new java.util.Date(d));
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
        String k = x.optString("kind");
        String icon = "meet".equals(k) || "cal".equals(k) || "ol".equals(k) ? "\uD83D\uDCC5 " : "ticket".equals(k) ? "\uD83C\uDFAB " : "task".equals(k) ? "\u2705 " : "rem".equals(k) ? "\uD83D\uDD14 " : "addr".equals(k) ? "\uD83D\uDCCD " : "\uD83D\uDC64 ";
        String name = x.optString("client").isEmpty() ? x.optString("title") : x.optString("client") + (x.optString("title").isEmpty() ? "" : " \u2013 " + x.optString("title"));
        TextView tt = Ui.text(this, (i + 1) + ". " + icon + name, 15, Theme.TEXT_PRIMARY, true);
        top.addView(tt, new LinearLayout.LayoutParams(0, -2, 1f));
        c.addView(top);
        // where it came from
        String src = x.optString("src");
        if (src.isEmpty()) src = "ticket".equals(k) ? T.t("\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA") : "client".equals(k) ? T.t("\u05DC\u05E7\u05D5\u05D7") : "addr".equals(k) ? T.t("\u05DB\u05EA\u05D5\u05D1\u05EA")
                : "meet".equals(k) ? "On IT" : "cal".equals(k) ? T.t("\u05D9\u05D5\u05DE\u05DF \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF") : "ol".equals(k) ? "Outlook" : "task".equals(k) ? T.t("\u05DE\u05E9\u05D9\u05DE\u05D4") : "rem".equals(k) ? T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA") : "";
        if (!"addr".equals(k)) src = "\uD83D\uDDC2\uFE0F " + src + "  \u2197";
        if (!src.isEmpty()) {
            TextView s = Ui.text(this, src, 11, Theme.CALL_FG, false);
            s.setPadding(Ui.dp(this, 8), Ui.dp(this, 2), Ui.dp(this, 8), Ui.dp(this, 2));
            GradientDrawable g = new GradientDrawable();
            g.setColor(Theme.CALL_BG);
            g.setCornerRadius(Ui.dp(this, 10));
            s.setBackground(g);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
            sl.topMargin = Ui.dp(this, 4);
            sl.bottomMargin = Ui.dp(this, 4);
            if (!"addr".equals(k)) s.setOnClickListener(v -> openSource(x));
            c.addView(s, sl);
        }
        // the times: each on its own line, with room between them
        if (done) info(c, "\u2705 " + T.t("\u05D1\u05D5\u05E6\u05E2"), Theme.MINT);
        else if (here) info(c, "\uD83D\uDCCD " + T.t("\u05D0\u05E6\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7 \u05DE-") + RouteDay.hm(x.optLong("here")), Theme.MINT);
        else if (x.optBoolean("unknown")) info(c, "\uD83D\uDE97 " + T.t("\u05D6\u05DE\u05DF \u05E0\u05E1\u05D9\u05E2\u05D4 \u05DC\u05D0 \u05D9\u05D3\u05D5\u05E2 \u2013 \u05D7\u05E1\u05E8 \u05DE\u05D9\u05E7\u05D5\u05DD (\u05DB\u05D0\u05DF \u05D0\u05D5 \u05D1\u05E0\u05E7\u05D5\u05D3\u05EA \u05D4\u05D9\u05E6\u05D9\u05D0\u05D4)"), Theme.WARNING);
        else if (x.optLong("fix") > 0 && x.optLong("arr") < x.optLong("fix"))
            info(c, "\uD83D\uDE97 " + T.t("\u05E0\u05E1\u05D9\u05E2\u05D4 ") + x.optLong("drive") + T.t(" \u05D3\u05E7'") + "     \u2192     " + T.t("\u05E6\u05D0 \u05E2\u05D3 ") + RouteDay.hm(x.optLong("fix") - x.optLong("drive") * 60_000L - 5 * 60_000L), Theme.TEXT_PRIMARY);
        else info(c, "\uD83D\uDE97 " + T.t("\u05E0\u05E1\u05D9\u05E2\u05D4 ") + x.optLong("drive") + T.t(" \u05D3\u05E7'") + "     \u2192     " + T.t("\u05D4\u05D2\u05E2\u05D4 ") + RouteDay.hm(x.optLong("arr")), Theme.TEXT_PRIMARY);
        if (x.optLong("fix") > 0) info(c, "\uD83D\uDD52 " + T.t("\u05E9\u05E2\u05D4 \u05E9\u05E0\u05E7\u05D1\u05E2\u05D4: ") + RouteDay.hm(x.optLong("fix")), Theme.TEXT_SECONDARY);
        else if (x.optLong("promised") > 0) info(c, "\uD83D\uDCF2 " + T.t("\u05E0\u05DE\u05E1\u05E8 \u05DC\u05DC\u05E7\u05D5\u05D7: ") + RouteDay.hm(x.optLong("promised")), Theme.TEXT_SECONDARY);
        if (x.optDouble("fla", 0) != 0 || x.optDouble("flo", 0) != 0) info(c, "\uD83D\uDEA9 " + T.t("\u05D9\u05D5\u05E6\u05D0\u05D9\u05DD \u05D0\u05DC\u05D9\u05D4 \u05DE") + x.optString("fname"), Theme.CALL_FG);
        info(c, "\u23F1 " + T.t("\u05D6\u05DE\u05DF \u05D0\u05E6\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7: ") + x.optInt("dur", RouteDay.DEFAULT_DUR) + T.t(" \u05D3\u05E7'") + (done ? "" : "     \u00B7     " + T.t("\u05D9\u05E6\u05D9\u05D0\u05D4 ") + RouteDay.hm(x.optLong("dep"))), Theme.TEXT_SECONDARY);
        if (late > 0 && !done) c.addView(Ui.text(this, "\u26A0\uFE0F " + T.t("\u05D0\u05D9\u05D7\u05D5\u05E8 \u05E6\u05E4\u05D5\u05D9 \u05E9\u05DC ") + late + T.t(" \u05D3\u05E7' \u05D1\u05E1\u05D3\u05E8 \u05D4\u05D6\u05D4"), 13, Theme.WARNING, true));
        if (x.optLong("delay") >= RouteDay.LATE_MIN && !done) c.addView(Ui.text(this, "\uD83D\uDEA6 " + T.t("\u05DC\u05E4\u05D9 \u05D4\u05EA\u05E0\u05D5\u05E2\u05D4 \u05E2\u05DB\u05E9\u05D9\u05D5: \u05D4\u05D2\u05E2\u05D4 ") + RouteDay.hm(x.optLong("expect")) + " (+" + x.optLong("delay") + T.t(" \u05D3\u05E7')"), 13, Theme.DANGER, true));
        String addr = x.optString("addr");
        if (x.optDouble("lat", 0) == 0 && x.optDouble("lng", 0) == 0) addr = "\u2753 " + T.t("\u05D0\u05D9\u05DF \u05DE\u05D9\u05E7\u05D5\u05DD \u2013 \u05E2\u05E8\u05D5\u05DA \u05DB\u05EA\u05D5\u05D1\u05EA") + (addr.isEmpty() ? "" : ": " + addr);
        if (!addr.isEmpty()) c.addView(Ui.text(this, addr, 12, Theme.TEXT_TERTIARY, false));
        LinearLayout a = new LinearLayout(this);
        chip(a, "\uD83E\uDDED", v -> nav(x));
        if (!x.optString("phone").isEmpty()) {
            chip(a, "\uD83D\uDCDE", v -> { try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + x.optString("phone")))); } catch (Exception ignored) { Err.log(ignored); } });
            chip(a, "\uD83D\uDCF2 " + T.t("\u05E9\u05E2\u05EA \u05D4\u05D2\u05E2\u05D4"), v -> sendEta(x));
            if (late > 0 || x.optLong("delay") > 0) chip(a, "\uD83D\uDCAC " + T.t("\u05D0\u05D9\u05D7\u05D5\u05E8"), v -> sendLate(x));
        }
        chip(a, done ? "\u21A9" : "\u2714", v -> {
            try { x.put("done", !done); if (!done && x.optLong("here") == 0) x.put("here", System.currentTimeMillis()); } catch (Exception ignored) { Err.log(ignored); }
            RouteDay.markSource(this, x, !done);
            save();
        });
        chip(a, "\u270F\uFE0F", v -> edit(x));
        chip(a, "\uD83D\uDDD1", v -> new AlertDialog.Builder(this)
                .setMessage(T.t("\u05DC\u05D4\u05E1\u05D9\u05E8 \u05D0\u05EA \u05D4\u05EA\u05D7\u05E0\u05D4 \u05DE\u05D4\u05DE\u05E1\u05DC\u05D5\u05DC \u05E9\u05DC \u05D4\u05D9\u05D5\u05DD?") + "\n\n" + x.optString("title")
                        + ("ticket".equals(k) || "tk".equals(k) || "task".equals(k) ? "\n\n" + T.t("(\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 / \u05D4\u05DE\u05E9\u05D9\u05DE\u05D4 \u05E2\u05E6\u05DE\u05D4 \u05DC\u05D0 \u05E0\u05DE\u05D7\u05E7\u05EA)") : ""))
                .setPositiveButton("\uD83D\uDDD1 " + T.t("\u05D4\u05E1\u05E8"), (d, w) -> { RouteDay.removeStop(r, x); save(); toast(T.t("\u05D4\u05EA\u05D7\u05E0\u05D4 \u05D4\u05D5\u05E1\u05E8\u05D4 \u05DE\u05D4\u05DE\u05E1\u05DC\u05D5\u05DC")); })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show());
        if (!"addr".equals(k)) chip(a, "\uD83D\uDDC2\uFE0F " + T.t("\u05E4\u05EA\u05D7 \u05D1\u05DE\u05E7\u05D5\u05E8"), v -> openSource(x));
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(a);
        c.addView(hs);
        return c;
    }

    private void chip(LinearLayout row, String text, View.OnClickListener l) {
        TextView t = Ui.text(this, text, 14, Theme.CALL_FG, true);
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 4));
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
                if (out.length() == old.length()) try { r.put("stops", out); } catch (Exception ignored) { Err.log(ignored); }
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
                if (me != null && !r.optBoolean("sfixed")) r.put("slat", me.getLatitude()).put("slng", me.getLongitude());
                long start = today() ? System.currentTimeMillis() : RouteDay.dayStart(day) + 8 * 3600_000L;
                if (r.optBoolean("tfixed") && r.optLong("startAt") > RouteDay.dayStart(day)) start = today() ? Math.max(System.currentTimeMillis(), r.optLong("startAt")) : r.optLong("startAt");
                else if (!today() && r.optLong("startAt") > RouteDay.dayStart(day)) start = r.optLong("startAt");
                r.put("startAt", start);
            } catch (Exception ignored) { Err.log(ignored); }
            String err = me == null && r.optDouble("slat", 0) == 0 ? "no_location" : RouteDay.plan(this, r);
            runOnUiThread(() -> {
                try { wait.dismiss(); } catch (Exception ignored) { Err.log(ignored); }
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
        try { x.put("promised", arr).put("warned", 0); } catch (Exception ignored) { Err.log(ignored); }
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

    /** An open task (any date) into the route; done in the route closes it. */
    private void addTask() {
        final List<Tasks.Task> open = new ArrayList<>();
        for (Tasks.Task t : Tasks.all(this)) if (!t.isDone() && !RouteDay.has(RouteDay.stops(r), "task", String.valueOf(t.id))) open.add(t);
        if (open.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA")); return; }
        String[] names = new String[open.size()];
        for (int i = 0; i < open.size(); i++) {
            Tasks.Task t = open.get(i);
            names[i] = t.title + (t.client.isEmpty() ? "" : "  \u00B7 " + t.client) + (t.dueAt > 0 ? "  \u00B7 " + new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(new java.util.Date(t.dueAt)) : "");
        }
        new AlertDialog.Builder(this).setTitle("\u2705 " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05DC\u05DE\u05E1\u05DC\u05D5\u05DC"))
                .setItems(names, (d, w) -> {
                    Tasks.Task t = open.get(w);
                    JSONArray st = RouteDay.stops(r);
                    RouteDay.addTask(st, t);
                    JSONObject x = st.optJSONObject(st.length() - 1);
                    try {
                        x.put("manual", true);
                        if (RouteDay.dayStart(x.optLong("fix")) != day) x.put("fix", 0).put("promised", 0);   // another day's time does not bind today
                    } catch (Exception ignored) { Err.log(ignored); }
                    new Thread(() -> { RouteDay.locate(this, r); runOnUiThread(this::save); }).start();
                    toast(T.t("\u05E0\u05D5\u05E1\u05E3 \u2013 \u05DC\u05D7\u05E5 \"\u05E1\u05D3\u05E8 \u05DC\u05E4\u05D9 \u05D4\u05EA\u05E0\u05D5\u05E2\u05D4\" \u05DC\u05E9\u05D9\u05D1\u05D5\u05E5 \u05D1\u05E1\u05D3\u05E8 \u05D4\u05E0\u05DB\u05D5\u05DF"));
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private void addAddress() {
        JSONObject x = RouteDay.stop("addr", "", "", "", "", "");
        edit(x, true);
    }

    private void addStop(JSONObject x) {
        try { x.put("manual", true); } catch (Exception ignored) { Err.log(ignored); }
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
        // a meeting from a calendar: the address is kept in On IT (Outlook is not changed)
        final boolean fromCal = !isNew && !x.optBoolean("manual") && !x.optString("ref").isEmpty() && !"task".equals(x.optString("kind")) && !"rem".equals(x.optString("kind"));
        final android.widget.CheckBox series = new android.widget.CheckBox(this);
        if (fromCal) {
            f.addView(Ui.text(this, "\uD83D\uDCBE " + T.t("\u05D4\u05DB\u05EA\u05D5\u05D1\u05EA \u05E0\u05E9\u05DE\u05E8\u05EA \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4 \u05D4\u05D6\u05D0\u05EA \u05D1-On IT \u2013 \u05DC\u05D0 \u05DE\u05E9\u05E0\u05D4 \u05D0\u05EA \u05D4\u05D9\u05D5\u05DE\u05DF"), 11, Theme.TEXT_TERTIARY, false));
            series.setText(T.t("\u05D2\u05DD \u05DC\u05DB\u05DC \u05D4\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D1\u05E9\u05DD \u05D4\u05D6\u05D4 (\u05E4\u05D2\u05D9\u05E9\u05D4 \u05D7\u05D5\u05D6\u05E8\u05EA)"));
            series.setChecked(RouteDay.remembersSeries(this, x) || x.optString("addr").isEmpty());
            f.addView(series);
        }
        final double[] picked = {0, 0};
        final String[] pickedText = {null};
        placeButtons(f, x.optDouble("lat", 0), x.optDouble("lng", 0), (name, address, la, lo) -> {
            String t = address == null || address.isEmpty() ? name : (name == null || name.isEmpty() || address.contains(name) ? address : name + ", " + address);
            addr.setText(t);
            picked[0] = la;
            picked[1] = lo;
            pickedText[0] = t;
        });
        // \uD83D\uDEA9 where this stop is driven from: the stop before it (default), or another place
        f.addView(Ui.text(this, "\uD83D\uDEA9 " + T.t("\u05D9\u05E6\u05D9\u05D0\u05D4 \u05DC\u05EA\u05D7\u05E0\u05D4 \u05D4\u05D6\u05D0\u05EA \u05DE:"), 12, Theme.TEXT_SECONDARY, false));
        final Object[] from = {x.optDouble("fla", 0) != 0 || x.optDouble("flo", 0) != 0 ? new Object[]{x.optString("fname"), x.optDouble("fla"), x.optDouble("flo")} : null};
        final TextView fromTv = Ui.text(this, from[0] == null ? T.t("\u2B06\uFE0F \u05D4\u05EA\u05D7\u05E0\u05D4 \u05D4\u05E7\u05D5\u05D3\u05DE\u05EA (\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC)") : x.optString("fname"), 15, Theme.TEXT_PRIMARY, true);
        f.addView(fromTv);
        final Geo.PlaceCb fromCb = (name, address, la, lo) -> {
            String n = name == null || name.isEmpty() ? address : name;
            from[0] = new Object[]{n, la, lo};
            fromTv.setText(n);
        };
        LinearLayout fr = new LinearLayout(this);
        final JSONObject home = RouteDay.defaultStart(this);
        if (home != null) smallBtn(fr, "\uD83C\uDFE0 " + T.t("\u05D4\u05D1\u05D9\u05EA"), v -> fromCb.on(home.optString("n"), "", home.optDouble("la"), home.optDouble("lo")));
        smallBtn(fr, "\u2B50 " + T.t("\u05DE\u05E7\u05D5\u05DD \u05E7\u05D1\u05D5\u05E2"), v -> MyPlaces.pick(this, fromCb));
        smallBtn(fr, "\uD83D\uDDFA\uFE0F " + T.t("\u05DE\u05E4\u05D4"), v -> map(x.optDouble("lat", 0), x.optDouble("lng", 0), fromCb));
        smallBtn(fr, "\u2B06\uFE0F " + T.t("\u05D4\u05E7\u05D5\u05D3\u05DE\u05EA"), v -> { from[0] = null; fromTv.setText(T.t("\u2B06\uFE0F \u05D4\u05EA\u05D7\u05E0\u05D4 \u05D4\u05E7\u05D5\u05D3\u05DE\u05EA (\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC)")); });
        f.addView(fr);
        final EditText dur = field(f, T.t("\u05D6\u05DE\u05DF \u05D0\u05E6\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7 (\u05D3\u05E7')"), String.valueOf(x.optInt("dur", RouteDay.DEFAULT_DUR)), InputType.TYPE_CLASS_NUMBER);
        final EditText fix = field(f, T.t("\u05E9\u05E2\u05D4 \u05E7\u05D1\u05D5\u05E2\u05D4 (\u05DC\u05DE\u05E9\u05DC 10:30, \u05E8\u05D9\u05E7 = \u05D2\u05DE\u05D9\u05E9)"), x.optLong("fix") > 0 ? RouteDay.hm(x.optLong("fix")) : "", InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(isNew ? "\uD83D\uDCCD " + T.t("\u05EA\u05D7\u05E0\u05D4 \u05D7\u05D3\u05E9\u05D4") : "\u270F\uFE0F " + T.t("\u05E2\u05E8\u05D9\u05DB\u05EA \u05EA\u05D7\u05E0\u05D4")).setView(f)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    try {
                        String nm = title.getText().toString().trim();
                        if (x.optString("client").isEmpty()) x.put("title", nm); else x.put("client", nm);
                        x.put("phone", phone.getText().toString().trim());
                        String a = addr.getText().toString().trim();
                        if (pickedText[0] != null && pickedText[0].equals(a) && (picked[0] != 0 || picked[1] != 0))
                            x.put("addr", a).put("lat", picked[0]).put("lng", picked[1]).remove("mi");
                        else if (!a.equals(x.optString("addr"))) x.put("addr", a).put("lat", 0).put("lng", 0).remove("mi");
                        if (fromCal) { x.put("addrUser", !a.isEmpty()); x.remove("leg"); }
                        x.put("dur", Math.max(0, (int) QuoteActivity.parse(dur.getText().toString(), RouteDay.DEFAULT_DUR)));
                        if (from[0] == null) { x.remove("fla"); x.remove("flo"); x.remove("fname"); }
                        else { Object[] o = (Object[]) from[0]; x.put("fname", o[0]).put("fla", o[1]).put("flo", o[2]); }
                        long fx = time(fix.getText().toString().trim());
                        x.put("fix", fx);
                        if (fx > 0) x.put("promised", fx);
                    } catch (Exception ignored) { Err.log(ignored); }
                    if (isNew) {
                        if (x.optString("title").isEmpty() && x.optString("addr").isEmpty()) return;
                        RouteDay.stops(r).put(x);
                    }
                    final boolean ser = fromCal && series.isChecked();
                    new Thread(() -> {
                        RouteDay.locate(this, r);
                        if (fromCal) RouteDay.rememberPlace(this, x, ser);
                        runOnUiThread(this::save);
                    }).start();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null);
        if (!isNew) b.setNeutralButton("\uD83D\uDDD1 " + T.t("\u05D4\u05E1\u05E8"), (d, w) -> { RouteDay.removeStop(r, x); save(); });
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
