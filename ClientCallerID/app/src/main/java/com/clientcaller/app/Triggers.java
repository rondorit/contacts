package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.widget.EditText;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Task reminders by connection: a Bluetooth device connects / disconnects (the car, earphones),
 * or the phone connects to a Wi-Fi network (the office, a client's site).
 * Stored on the task as "bt|in|name", "bt|out|name" or "wifi|in|ssid". Fires once, then is cleared.
 * Reminders carry the same condition in their "trig" field.
 */
final class Triggers {
    static final String ACTION_WIFI = "com.clientcaller.app.TRIGGER_WIFI";
    static final String ACTION_WIFI_CHECK = "com.clientcaller.app.TRIGGER_WIFI_CHECK";
    private static final long CHECK_MS = 15 * 60 * 1000L;
    static final int REQ_PERM = 77;
    private Triggers() { }

    static String describe(String trig) {
        if (trig == null || trig.isEmpty()) return "";
        String[] p = trig.split("\\|", 3);
        if (p.length < 3) return "";
        if ("bt".equals(p[0])) return ("in".equals(p[1]) ? "\uD83D\uDD35 " + T.t("\u05D1\u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC") : "\uD83D\uDD35 " + T.t("\u05D1\u05E0\u05D9\u05EA\u05D5\u05E7 \u05DE")) + p[2];
        if ("wscan".equals(p[0])) return "\uD83D\uDCE1 " + ("in".equals(p[1]) ? T.t("\u05DB\u05E9\u05D1\u05D8\u05D5\u05D5\u05D7: ") : T.t("\u05DB\u05E9\u05D9\u05D5\u05E6\u05D0 \u05DE\u05D8\u05D5\u05D5\u05D7: ")) + p[2];
        return "\uD83D\uDCF6 " + ("in".equals(p[1]) ? T.t("\u05D1\u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9 ") : T.t("\u05D1\u05E0\u05D9\u05EA\u05D5\u05E7 \u05DE\u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9 ")) + p[2];
    }

    // ------------------------------------------------------------------ choosing

    interface Done {
        void set(String trig);
    }

    static void choose(final Activity a, final Done done) {
        choose(a, "", "", done);
    }

    /** {@code client} / {@code phone}: the task's client \u2013 its networks come first when picking from the client data. */
    static void choose(final Activity a, final String client, final String phone, final Done done) {
        String[] items = {"\uD83D\uDD35 " + T.t("\u05D1\u05DC\u05D5\u05D8\u05D5\u05EA' \u2013 \u05DB\u05E9\u05DE\u05EA\u05D7\u05D1\u05E8 (\u05DC\u05DE\u05E9\u05DC: \u05D4\u05E8\u05DB\u05D1)"), "\uD83D\uDD35 " + T.t("\u05D1\u05DC\u05D5\u05D8\u05D5\u05EA' \u2013 \u05DB\u05E9\u05DE\u05EA\u05E0\u05EA\u05E7 (\u05DC\u05DE\u05E9\u05DC: \u05D9\u05E6\u05D9\u05D0\u05D4 \u05DE\u05D4\u05E8\u05DB\u05D1)"),
                "\uD83D\uDCF6 " + T.t("\u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9 \u2013 \u05DB\u05E9\u05DE\u05EA\u05D7\u05D1\u05E8 \u05DC\u05E8\u05E9\u05EA (\u05DC\u05DE\u05E9\u05DC: \u05D4\u05DE\u05E9\u05E8\u05D3)"), "\uD83D\uDCF6 " + T.t("\u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9 \u2013 \u05DB\u05E9\u05DE\u05EA\u05E0\u05EA\u05E7 \u05DE\u05D4\u05E8\u05E9\u05EA (\u05DC\u05DE\u05E9\u05DC: \u05D9\u05E6\u05D9\u05D0\u05D4 \u05DE\u05D4\u05DE\u05E9\u05E8\u05D3)"),
                "\uD83D\uDCE1 " + T.t("\u05E8\u05E9\u05EA \u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9 \u05D1\u05D8\u05D5\u05D5\u05D7 \u2013 \u05D2\u05DD \u05D1\u05DC\u05D9 \u05DC\u05D4\u05EA\u05D7\u05D1\u05E8 (\u05D4\u05D2\u05E2\u05D4)"), "\uD83D\uDCE1 " + T.t("\u05E8\u05E9\u05EA \u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9 \u05D9\u05E6\u05D0\u05D4 \u05DE\u05D4\u05D8\u05D5\u05D5\u05D7 (\u05D9\u05E6\u05D9\u05D0\u05D4)"),
                "\u2716 " + T.t("\u05DC\u05DC\u05D0")};
        new AlertDialog.Builder(a).setTitle("\u26A1 " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DC\u05E4\u05D9 \u05D7\u05D9\u05D1\u05D5\u05E8")).setItems(items, (d, w) -> {
            if (w == 6) { done.set(""); return; }
            if (w <= 1) pickBluetooth(a, w == 0 ? "in" : "out", done);
            else if (w <= 3) pickWifi(a, "wifi", w == 2 ? "in" : "out", client, phone, done);
            else pickWifi(a, "wscan", w == 4 ? "in" : "out", client, phone, done);
        }).show();
    }

    private static void pickBluetooth(final Activity a, final String dir, final Done done) {
        if (Build.VERSION.SDK_INT >= 31 && a.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_PERM);
            Toast.makeText(a, T.t("\u05D0\u05E9\u05E8 \u05D2\u05D9\u05E9\u05D4 \u05DC\u05D1\u05DC\u05D5\u05D8\u05D5\u05EA' \u05D5\u05D1\u05D7\u05E8 \u05E9\u05D5\u05D1"), Toast.LENGTH_LONG).show();
            return;
        }
        final List<String> names = new ArrayList<>();
        try {
            BluetoothAdapter ad = a.getSystemService(BluetoothManager.class).getAdapter();
            if (ad != null) for (BluetoothDevice dv : ad.getBondedDevices()) {
                String n = dv.getName();
                if (n != null && !n.trim().isEmpty() && !names.contains(n.trim())) names.add(n.trim());
            }
        } catch (SecurityException ignored) { Err.log(ignored); }
        if (names.isEmpty()) {
            typeName(a, T.t("\u05E9\u05DD \u05DE\u05DB\u05E9\u05D9\u05E8 \u05D4\u05D1\u05DC\u05D5\u05D8\u05D5\u05EA'"), n -> done.set("bt|" + dir + "|" + n));
            return;
        }
        names.add("\u270F\uFE0F " + T.t("\u05D4\u05E7\u05DC\u05D3 \u05E9\u05DD \u05D0\u05D7\u05E8\u2026"));
        new AlertDialog.Builder(a).setTitle("\uD83D\uDD35 " + T.t("\u05D0\u05D9\u05D6\u05D4 \u05DE\u05DB\u05E9\u05D9\u05E8?"))
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    if (w == names.size() - 1) typeName(a, T.t("\u05E9\u05DD \u05DE\u05DB\u05E9\u05D9\u05E8 \u05D4\u05D1\u05DC\u05D5\u05D8\u05D5\u05EA'"), n -> done.set("bt|" + dir + "|" + n));
                    else done.set("bt|" + dir + "|" + names.get(w));
                }).show();
    }

    private static void pickWifi(final Activity a, final String kind, final String dir, final String client, final String phone, final Done done) {
        // Reading the Wi-Fi name needs location; in the background it needs "Allow all the time".
        if (a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_PERM);
            Toast.makeText(a, T.t("\u05D0\u05E9\u05E8 \u05DE\u05D9\u05E7\u05D5\u05DD (\u05E0\u05D3\u05E8\u05E9 \u05DB\u05D3\u05D9 \u05DC\u05D6\u05D4\u05D5\u05EA \u05D0\u05EA \u05E9\u05DD \u05E8\u05E9\u05EA \u05D4\u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9) \u05D5\u05D1\u05D7\u05E8 \u05E9\u05D5\u05D1"), Toast.LENGTH_LONG).show();
            return;
        }
        final String cur = currentSsid(a);
        final List<String> nets = new ArrayList<>();      // the network names offered
        List<String> items = new ArrayList<>();
        if (!cur.isEmpty()) { nets.add(cur); items.add("\uD83D\uDCF6 " + T.t("\u05D4\u05E8\u05E9\u05EA \u05D4\u05E0\u05D5\u05DB\u05D7\u05D9\u05EA: ") + cur); }
        // The task client's network(s) from the client data, right at the top.
        for (String n : clientNets(a, client, phone)) if (!nets.contains(n)) { nets.add(n); items.add("\uD83D\uDCCB " + n + "  \u00B7  " + T.t("\u05DE\u05E0\u05EA\u05D5\u05E0\u05D9 \u05D4\u05DC\u05E7\u05D5\u05D7")); }
        if ("wscan".equals(kind)) {
            // Networks around now (from the phone's last Wi-Fi scan)
            for (String n : visibleSsids(a)) if (!nets.contains(n)) { nets.add(n); items.add("\uD83D\uDCE1 " + n); }
        }
        items.add("\uD83D\uDCCB " + T.t("\u05DE\u05E0\u05EA\u05D5\u05E0\u05D9 \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA (\u05E2\u05DE\u05D5\u05D3\u05D4 \u05D1\u05D0\u05E7\u05E1\u05DC)\u2026"));
        items.add("\u270F\uFE0F " + T.t("\u05D4\u05E7\u05DC\u05D3 \u05E9\u05DD \u05E8\u05E9\u05EA\u2026"));
        new AlertDialog.Builder(a).setTitle("\uD83D\uDCF6 " + T.t("\u05D0\u05D9\u05D6\u05D5 \u05E8\u05E9\u05EA?"))
                .setItems(items.toArray(new String[0]), (d, w) -> {
                    if (w < nets.size()) set(a, kind + "|" + dir + "|" + nets.get(w), done);
                    else if (w == nets.size()) fromData(a, false, client, phone, false, n -> set(a, kind + "|" + dir + "|" + n, done));
                    else typeName(a, T.t("\u05E9\u05DD \u05D4\u05E8\u05E9\u05EA (SSID)"), n -> set(a, kind + "|" + dir + "|" + n, done));
                }).show();
    }

    private static void set(Activity a, String trig, Done done) {
        done.set(trig);
        if (trig.startsWith("wscan|")) {
            // Start from what is around now, so only a change reminds.
            String ssid = trig.substring(trig.indexOf('|', 6) + 1);
            boolean vis = containsIgnoreCase(visibleSsids(a), ssid);
            CallLogger.prefs(a).edit().putString("trig_scan_" + ssid.toLowerCase(java.util.Locale.ROOT), vis ? "1" : "0")
                    .putInt("trig_scan_miss_" + ssid.toLowerCase(java.util.Locale.ROOT), 0).apply();
            ensure(a);
        }
        String now = connectedSsid(a);
        if (now != null) CallLogger.prefs(a).edit().putString("trig_wifi_was", now).apply();
        if (!BuildConfig.PLAY && Build.VERSION.SDK_INT >= 29 && a.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            new AlertDialog.Builder(a)
                    .setTitle("\uD83D\uDCF6 " + T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05E8\u05E9\u05EA \u05D2\u05DD \u05DB\u05E9\u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E1\u05D2\u05D5\u05E8\u05D4"))
                    .setMessage(T.t("\u05DB\u05D3\u05D9 \u05DC\u05D6\u05D4\u05D5\u05EA \u05D0\u05EA \u05E9\u05DD \u05D4\u05E8\u05E9\u05EA \u05D1\u05E8\u05E7\u05E2, \u05D0\u05E0\u05D3\u05E8\u05D5\u05D0\u05D9\u05D3 \u05D3\u05D5\u05E8\u05E9 \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD \"\u05D0\u05E4\u05E9\u05E8 \u05DB\u05DC \u05D4\u05D6\u05DE\u05DF\". \u05D1\u05DE\u05E1\u05DA \u05D4\u05D1\u05D0: \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u2190 \u05DE\u05D9\u05E7\u05D5\u05DD \u2190 \"\u05D0\u05E4\u05E9\u05E8 \u05DB\u05DC \u05D4\u05D6\u05DE\u05DF\"."))
                    .setPositiveButton(T.t("\u05E4\u05EA\u05D7 \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA"), (d, w) -> {
                        try {
                            a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.fromParts("package", a.getPackageName(), null)));
                        } catch (Exception ignored) { Err.log(ignored); }
                    })
                    .setNegativeButton(T.t("\u05D0\u05D7\u05E8 \u05DB\u05DA"), null)
                    .show();
        }
    }

    // ------------------------------------------------------------------ network name from the client data (Excel column)

    private static final String K_COL = "trig_ssid_col";

    /** Network names from a column of the client list (the column is chosen once and remembered). */
    private static void fromData(final Activity a, boolean change, final String client, final String phone, final boolean all, final Typed got) {
        final ClientStore st = Data.get(a);
        if (st.headers.isEmpty() || st.rows.isEmpty()) {
            Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05E0\u05EA\u05D5\u05E0\u05D9 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), Toast.LENGTH_SHORT).show();
            return;
        }
        int ci = netColumn(a, st);
        final String col = ci >= 0 ? st.headers.get(ci) : "";
        if (change || ci < 0) {
            chooseColumn(a, st, () -> fromData(a, false, client, phone, all, got));
            return;
        }
        // The task's client: its row(s) only, unless "show all".
        java.util.Set<Integer> mine = all ? new java.util.HashSet<>() : clientRows(a, st, client, phone);
        boolean hasClient = client != null && !client.trim().isEmpty();
        if (!all && hasClient && mine.isEmpty())
            Toast.makeText(a, T.t("\u05D4\u05DC\u05E7\u05D5\u05D7 \"") + client.trim() + T.t("\" \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D1\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u2013 \u05DE\u05D5\u05E6\u05D2\u05D5\u05EA \u05DB\u05DC \u05D4\u05E8\u05E9\u05EA\u05D5\u05EA"), Toast.LENGTH_LONG).show();
        final boolean filtered = !mine.isEmpty();
        // value(s) in the column \u2192 "network  \u2022  client"
        final List<String> ssids = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        for (int r = 0; r < st.rows.size(); r++) {
            if (filtered && !mine.contains(r)) continue;
            List<String> row = st.rows.get(r);
            String v = ci < row.size() && row.get(ci) != null ? row.get(ci).trim() : "";
            if (v.isEmpty()) continue;
            String who = st.name(r) == null ? "" : st.name(r).trim();
            for (String one : v.split("\\s*[,;/\\n]\\s*")) {
                if (one.isEmpty()) continue;
                ssids.add(one);
                labels.add(one + (who.isEmpty() ? "" : "   \u2022  " + who));
            }
        }
        LinearLayoutHolder h = new LinearLayoutHolder(a);
        final android.widget.ArrayAdapter<String> ad = new android.widget.ArrayAdapter<>(a, android.R.layout.simple_list_item_1, new ArrayList<>(labels));
        h.list.setAdapter(ad);
        h.search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence x, int s1, int b, int c) { }
            public void onTextChanged(CharSequence x, int s1, int b, int c) { }
            public void afterTextChanged(android.text.Editable e) {
                String q = e.toString().trim().toLowerCase(java.util.Locale.ROOT);
                ad.clear();
                for (String l : labels) if (q.isEmpty() || l.toLowerCase(java.util.Locale.ROOT).contains(q)) ad.add(l);
            }
        });
        AlertDialog.Builder db = new AlertDialog.Builder(a)
                .setTitle("\uD83D\uDCCB " + (filtered ? T.t("\u05D4\u05E8\u05E9\u05EA\u05D5\u05EA \u05E9\u05DC ") + st.name(mine.iterator().next()) : T.t("\u05E8\u05E9\u05EA \u05DE\u05D4\u05E2\u05DE\u05D5\u05D3\u05D4: ") + col))
                .setView(h.root)
                .setNeutralButton("\uD83D\uDD04 " + T.t("\u05D4\u05D7\u05DC\u05E3 \u05E2\u05DE\u05D5\u05D3\u05D4"), (d, w) -> fromData(a, true, client, phone, all, got))
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null);
        if (filtered) db.setPositiveButton("\uD83D\uDCCB " + T.t("\u05DB\u05DC \u05D4\u05E8\u05E9\u05EA\u05D5\u05EA"), (d, w) -> fromData(a, false, client, phone, true, got));
        final AlertDialog dlg = db.create();
        h.list.setOnItemClickListener((p, v, pos, id) -> {
            String l = ad.getItem(pos);
            int i = labels.indexOf(l);
            if (i >= 0) got.got(ssids.get(i));
            dlg.dismiss();
        });
        if (labels.isEmpty() && filtered) {
            // the client has no network in this column: show everyone's
            Toast.makeText(a, T.t("\u05DC\u05DC\u05E7\u05D5\u05D7 \u05D0\u05D9\u05DF \u05E2\u05E8\u05DA \u05D1\u05E2\u05DE\u05D5\u05D3\u05D4 \"") + col + T.t("\" \u2013 \u05DE\u05D5\u05E6\u05D2\u05D5\u05EA \u05DB\u05DC \u05D4\u05E8\u05E9\u05EA\u05D5\u05EA. \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05D7\u05DC\u05D9\u05E3 \u05E2\u05DE\u05D5\u05D3\u05D4."), Toast.LENGTH_LONG).show();
            fromData(a, false, client, phone, true, got);
            return;
        }
        if (labels.isEmpty()) Toast.makeText(a, T.t("\u05D4\u05E2\u05DE\u05D5\u05D3\u05D4 \"") + col + T.t("\" \u05E8\u05D9\u05E7\u05D4 \u05D1\u05DB\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u2013 \u05D1\u05D7\u05E8 \u05E2\u05DE\u05D5\u05D3\u05D4 \u05D0\u05D7\u05E8\u05EA"), Toast.LENGTH_LONG).show();
        dlg.show();
    }

    /** The column with network names: the one chosen, else a header that looks like Wi-Fi / SSID; -1 if none. */
    static int netColumn(Context c, ClientStore st) {
        int ci = st.headers.indexOf(CallLogger.prefs(c).getString(K_COL, ""));
        if (ci >= 0) return ci;
        for (int i = 0; i < st.headers.size(); i++) {
            String x = st.headers.get(i).toLowerCase(java.util.Locale.ROOT);
            if (x.contains("wifi") || x.contains("wi-fi") || x.contains("ssid") || x.contains("\u05D5\u05D5\u05D9") || x.contains("\u05D0\u05DC\u05D7\u05D5\u05D8")) return i;
        }
        return -1;
    }

    /** The client's row(s): by phone, then by name; all rows with the same name. */
    static java.util.Set<Integer> clientRows(Context c, ClientStore st, String client, String phone) {
        java.util.Set<Integer> mine = new java.util.LinkedHashSet<>();
        int r0 = -1;
        if (phone != null && !phone.trim().isEmpty()) r0 = st.find(phone.trim());
        if (r0 < 0 && client != null && !client.trim().isEmpty()) r0 = CallPopup.findClientRow(c, client.trim());
        if (r0 < 0) return mine;
        mine.add(r0);
        String nm = st.name(r0) == null ? "" : st.name(r0).trim();
        if (!nm.isEmpty()) for (int r = 0; r < st.rows.size(); r++) if (st.name(r) != null && st.name(r).trim().equalsIgnoreCase(nm)) mine.add(r);
        return mine;
    }

    static List<String> clientNets(Context c, String client, String phone) {
        List<String> out = new ArrayList<>();
        try {
            ClientStore st = Data.get(c);
            int ci = netColumn(c, st);
            if (ci < 0) return out;
            for (int r : clientRows(c, st, client, phone)) {
                List<String> row = st.rows.get(r);
                String v = ci < row.size() && row.get(ci) != null ? row.get(ci).trim() : "";
                for (String one : v.split("\\s*[,;/\\n]\\s*")) if (!one.isEmpty() && !out.contains(one)) out.add(one);
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return out;
    }

    private static void chooseColumn(final Activity a, final ClientStore st, final Runnable then) {
        final String[] hs = st.headers.toArray(new String[0]);
        int guess = -1;
        for (int i = 0; i < hs.length && guess < 0; i++) {
            String x = hs[i].toLowerCase(java.util.Locale.ROOT);
            if (x.contains("wifi") || x.contains("wi-fi") || x.contains("ssid") || x.contains("\u05D5\u05D5\u05D9") || x.contains("\u05E8\u05E9\u05EA")) guess = i;
        }
        new AlertDialog.Builder(a)
                .setTitle("\uD83D\uDCCB " + T.t("\u05D1\u05D0\u05D9\u05D6\u05D5 \u05E2\u05DE\u05D5\u05D3\u05D4 \u05E9\u05DE\u05D5\u05EA \u05D4\u05E8\u05E9\u05EA\u05D5\u05EA?"))
                .setSingleChoiceItems(hs, guess, (d, w) -> {
                    CallLogger.prefs(a).edit().putString(K_COL, hs[w]).apply();
                    d.dismiss();
                    then.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    /** A search box above a list, for the dialog. */
    private static final class LinearLayoutHolder {
        final android.widget.LinearLayout root;
        final EditText search;
        final android.widget.ListView list;

        LinearLayoutHolder(Activity a) {
            root = new android.widget.LinearLayout(a);
            root.setOrientation(android.widget.LinearLayout.VERTICAL);
            root.setPadding(Ui.dp(a, 16), Ui.dp(a, 6), Ui.dp(a, 16), 0);
            search = new EditText(a);
            search.setHint("\uD83D\uDD0D " + T.t("\u05D7\u05D9\u05E4\u05D5\u05E9 \u05E8\u05E9\u05EA \u05D0\u05D5 \u05DC\u05E7\u05D5\u05D7"));
            search.setSingleLine(true);
            root.addView(search, new android.widget.LinearLayout.LayoutParams(-1, -2));
            list = new android.widget.ListView(a);
            root.addView(list, new android.widget.LinearLayout.LayoutParams(-1, Ui.dp(a, 360)));
        }
    }

    private interface Typed {
        void got(String s);
    }

    private static void typeName(Activity a, String hint, Typed t) {
        final EditText e = new EditText(a);
        e.setHint(hint);
        e.setSingleLine(true);
        android.widget.LinearLayout lay = new android.widget.LinearLayout(a);
        lay.setPadding(Ui.dp(a, 18), Ui.dp(a, 8), Ui.dp(a, 18), 0);
        lay.addView(e, new android.widget.LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(a).setTitle(hint).setView(lay)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    String n = e.getText().toString().trim();
                    if (!n.isEmpty()) t.got(n);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    static String currentSsid(Context c) {
        try {
            WifiManager wm = c.getApplicationContext().getSystemService(WifiManager.class);
            WifiInfo wi = wm == null ? null : wm.getConnectionInfo();
            String s = wi == null ? "" : wi.getSSID();
            if (s == null || s.equals(WifiManager.UNKNOWN_SSID) || s.equals("<unknown ssid>")) return "";
            return s.replaceAll("^\"|\"$", "").trim();
        } catch (Exception e) {
            return "";
        }
    }

    // ------------------------------------------------------------------ watching

    /** Open reminders (mine) that wait for a connection. */
    static List<org.json.JSONObject> remTrigs(Context c) {
        List<org.json.JSONObject> out = new ArrayList<>();
        try {
            org.json.JSONArray a = Reminders.all(c);
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject r = a.getJSONObject(i);
                if (r.optBoolean("done") || r.optBoolean("deleted") || !Reminders.mine(r) || r.optString("trig").isEmpty()) continue;
                out.add(r);
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return out;
    }

    private static List<String> waitingTrigs(Context c) {
        List<String> l = new ArrayList<>();
        for (Tasks.Task t : Tasks.all(c)) if (!t.isDone() && !t.trig.isEmpty()) l.add(t.trig);
        for (org.json.JSONObject r : remTrigs(c)) l.add(r.optString("trig"));
        return l;
    }

    /** Keeps the Wi-Fi watch on while some open task waits for a network (survives the app being closed). */
    static void ensure(Context c) {
        boolean wifi = !Modes.officeNets(c).isEmpty(), out = false;
        for (String tg : waitingTrigs(c)) {
            if (tg.startsWith("wifi|")) wifi = true;
            if (tg.startsWith("wifi|out|") || tg.startsWith("wscan|")) out = true;
        }
        // Remember the network we are on now, so leaving it can be noticed.
        String now = connectedSsid(c);
        // (only the first time \u2013 afterwards checkWifi() keeps it, so a restart does not hide a change)
        if (now != null && !CallLogger.prefs(c).contains("trig_wifi_was")) CallLogger.prefs(c).edit().putString("trig_wifi_was", now).apply();
        // Leaving a network is not announced to apps in the background: check every ~15 minutes while needed.
        try {
            android.app.AlarmManager am = c.getSystemService(android.app.AlarmManager.class);
            PendingIntent chk = PendingIntent.getBroadcast(c, 7702, new Intent(c, FollowupReceiver.class).setAction(ACTION_WIFI_CHECK),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.cancel(chk);
            if (out) am.setAndAllowWhileIdle(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    android.os.SystemClock.elapsedRealtime() + CHECK_MS, chk);
        } catch (Exception ignored) { Err.log(ignored); }
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            PendingIntent pi = PendingIntent.getBroadcast(c, 7701, new Intent(c, FollowupReceiver.class).setAction(ACTION_WIFI),
                    PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
            try { cm.unregisterNetworkCallback(pi); } catch (Exception ignored) { Err.log(ignored); }
            if (wifi) cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), pi);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** Bluetooth connected / disconnected, or a Wi-Fi network came up. */
    static void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (ACTION_WIFI.equals(a) || ACTION_WIFI_CHECK.equals(a)) {
            checkWifi(c);
            checkScan(c);
            if (ACTION_WIFI_CHECK.equals(a)) ensure(c);   // next check
            return;
        }
        boolean in = BluetoothDevice.ACTION_ACL_CONNECTED.equals(a);
        if (!in && !BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(a)) return;
        String name = "";
        try {
            BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (d != null && d.getName() != null) name = d.getName().trim();
        } catch (SecurityException ignored) { Err.log(ignored); }
        if (!name.isEmpty()) fire(c, in ? "bt|in|" : "bt|out|", name);
        if (!name.isEmpty()) Modes.onBluetooth(c, in, name);   // the car: driving mode
    }

    /**
     * The network now (SSID), "" when not on Wi-Fi, null when on Wi-Fi but the name cannot be read
     * (no location permission / location off) \u2013 then nothing is decided.
     */
    static String connectedSsid(Context c) {
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            boolean onWifi = nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            if (!onWifi) return "";
            String s = currentSsid(c);
            return s.isEmpty() ? null : s;
        } catch (Exception e) {
            return null;
        }
    }

    /** Compares with the last network seen: left one \u2192 "out" reminders; joined one \u2192 "in" reminders. */
    static void checkWifi(Context c) {
        String cur = connectedSsid(c);
        if (cur == null) return;
        android.content.SharedPreferences sp = CallLogger.prefs(c);
        String was = sp.getString("trig_wifi_was", "");
        sp.edit().putString("trig_wifi_was", cur).apply();
        if (!was.isEmpty() && !was.equalsIgnoreCase(cur)) fire(c, "wifi|out|", was);
        if (!cur.isEmpty()) {
            // The same network can report several times in a row.
            long now = System.currentTimeMillis();
            if (cur.equals(sp.getString("trig_last_ssid", "")) && now - sp.getLong("trig_last_ssid_at", 0) < 10 * 60 * 1000L) return;
            sp.edit().putString("trig_last_ssid", cur).putLong("trig_last_ssid_at", now).apply();
            fire(c, "wifi|in|", cur);
            Modes.onWifi(c, cur);   // the office: office mode
        }
    }

    // ------------------------------------------------------------------ networks in range (without connecting)

    static boolean containsIgnoreCase(List<String> l, String s) {
        for (String x : l) if (x.equalsIgnoreCase(s)) return true;
        return false;
    }

    /** Wi-Fi networks seen in the phone's recent scans (last ~20 minutes), plus the connected one. Asks for a new scan. */
    static List<String> visibleSsids(Context c) {
        List<String> out = new ArrayList<>();
        try {
            WifiManager wm = c.getApplicationContext().getSystemService(WifiManager.class);
            if (wm == null) return out;
            try { wm.startScan(); } catch (Exception ignored) { Err.log(ignored); }   // limited by Android; results come from the last scan
            long nowUs = android.os.SystemClock.elapsedRealtime() * 1000L;
            for (android.net.wifi.ScanResult r : wm.getScanResults()) {
                String n = r.SSID == null ? "" : r.SSID.trim();
                if (n.isEmpty() || out.contains(n)) continue;
                if (r.timestamp > 0 && nowUs - r.timestamp > 20L * 60 * 1000 * 1000) continue;
                out.add(n);
            }
        } catch (SecurityException ignored) {
        } catch (Exception ignored) { Err.log(ignored); }
        String cur = currentSsid(c);
        if (!cur.isEmpty() && !out.contains(cur)) out.add(0, cur);
        return out;
    }

    /** "In range" fires when the network appears; "out of range" after it is missing in two checks in a row. */
    static void checkScan(Context c) {
        List<String> waiting = new ArrayList<>();
        for (String tg : waitingTrigs(c)) if (tg.startsWith("wscan|")) waiting.add(tg);
        if (waiting.isEmpty()) return;
        List<String> vis = visibleSsids(c);
        if (vis.isEmpty() && currentSsid(c).isEmpty()) {
            // No scan results at all (Wi-Fi / location off): decide nothing.
            WifiManager wm = c.getApplicationContext().getSystemService(WifiManager.class);
            if (wm == null || !wm.isWifiEnabled()) return;
        }
        android.content.SharedPreferences sp = CallLogger.prefs(c);
        java.util.Set<String> done = new java.util.HashSet<>();
        for (String tg : waiting) {
            String ssid = tg.substring(tg.indexOf('|', 6) + 1);
            String k = ssid.toLowerCase(java.util.Locale.ROOT);
            if (done.contains(k)) continue;
            done.add(k);
            boolean now = containsIgnoreCase(vis, ssid);
            String prev = sp.getString("trig_scan_" + k, "");
            int miss = sp.getInt("trig_scan_miss_" + k, 0);
            if (now) {
                sp.edit().putString("trig_scan_" + k, "1").putInt("trig_scan_miss_" + k, 0).apply();
                if (!"1".equals(prev)) fire(c, "wscan|in|", ssid);
            } else {
                miss++;
                sp.edit().putInt("trig_scan_miss_" + k, miss).apply();
                if ("1".equals(prev) && miss >= 2) {
                    sp.edit().putString("trig_scan_" + k, "0").apply();
                    fire(c, "wscan|out|", ssid);
                } else if (prev.isEmpty()) {
                    sp.edit().putString("trig_scan_" + k, "0").apply();
                }
            }
        }
    }

    private static void fire(Context c, String kind, String name) {
        boolean any = false;
        for (Tasks.Task t : Tasks.all(c)) {
            if (t.isDone() || !t.trig.startsWith(kind)) continue;
            if (!t.trig.substring(kind.length()).equalsIgnoreCase(name)) continue;
            String why = describe(t.trig);
            t.trig = "";                       // once
            Tasks.save(c, t);
            Tasks.Task shown = t;
            shown.notes = why + (t.notes.isEmpty() ? "" : "\n" + t.notes);
            Tasks.notify(c, shown);
            any = true;
        }
        // reminders with the same condition
        for (org.json.JSONObject r : remTrigs(c)) {
            String tg = r.optString("trig");
            if (!tg.startsWith(kind) || !tg.substring(kind.length()).equalsIgnoreCase(name)) continue;
            try {
                org.json.JSONObject x = new org.json.JSONObject(r.toString());
                x.put("trig", "");                 // once, like a task
                x.put("updated", System.currentTimeMillis());
                Reminders.put(c, x, true);
                Reminders.show(c, r, "\u26A1 " + describe(tg));
                any = true;
            } catch (Exception ignored) { Err.log(ignored); }
        }
        if (any && kind.startsWith("wifi")) ensure(c);
    }
}
