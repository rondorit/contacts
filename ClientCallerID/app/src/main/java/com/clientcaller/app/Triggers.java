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
        return "\uD83D\uDCF6 " + ("in".equals(p[1]) ? T.t("\u05D1\u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9 ") : T.t("\u05D1\u05E0\u05D9\u05EA\u05D5\u05E7 \u05DE\u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9 ")) + p[2];
    }

    // ------------------------------------------------------------------ choosing

    interface Done {
        void set(String trig);
    }

    static void choose(final Activity a, final Done done) {
        String[] items = {"\uD83D\uDD35 " + T.t("\u05D1\u05DC\u05D5\u05D8\u05D5\u05EA' \u2013 \u05DB\u05E9\u05DE\u05EA\u05D7\u05D1\u05E8 (\u05DC\u05DE\u05E9\u05DC: \u05D4\u05E8\u05DB\u05D1)"), "\uD83D\uDD35 " + T.t("\u05D1\u05DC\u05D5\u05D8\u05D5\u05EA' \u2013 \u05DB\u05E9\u05DE\u05EA\u05E0\u05EA\u05E7 (\u05DC\u05DE\u05E9\u05DC: \u05D9\u05E6\u05D9\u05D0\u05D4 \u05DE\u05D4\u05E8\u05DB\u05D1)"),
                "\uD83D\uDCF6 " + T.t("\u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9 \u2013 \u05DB\u05E9\u05DE\u05EA\u05D7\u05D1\u05E8 \u05DC\u05E8\u05E9\u05EA (\u05DC\u05DE\u05E9\u05DC: \u05D4\u05DE\u05E9\u05E8\u05D3)"), "\uD83D\uDCF6 " + T.t("\u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9 \u2013 \u05DB\u05E9\u05DE\u05EA\u05E0\u05EA\u05E7 \u05DE\u05D4\u05E8\u05E9\u05EA (\u05DC\u05DE\u05E9\u05DC: \u05D9\u05E6\u05D9\u05D0\u05D4 \u05DE\u05D4\u05DE\u05E9\u05E8\u05D3)"),
                "\u2716 " + T.t("\u05DC\u05DC\u05D0")};
        new AlertDialog.Builder(a).setTitle("\u26A1 " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DC\u05E4\u05D9 \u05D7\u05D9\u05D1\u05D5\u05E8")).setItems(items, (d, w) -> {
            if (w == 4) { done.set(""); return; }
            if (w <= 1) pickBluetooth(a, w == 0 ? "in" : "out", done);
            else pickWifi(a, w == 2 ? "in" : "out", done);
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
        } catch (SecurityException ignored) { }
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

    private static void pickWifi(final Activity a, final String dir, final Done done) {
        // Reading the Wi-Fi name needs location; in the background it needs "Allow all the time".
        if (a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_PERM);
            Toast.makeText(a, T.t("\u05D0\u05E9\u05E8 \u05DE\u05D9\u05E7\u05D5\u05DD (\u05E0\u05D3\u05E8\u05E9 \u05DB\u05D3\u05D9 \u05DC\u05D6\u05D4\u05D5\u05EA \u05D0\u05EA \u05E9\u05DD \u05E8\u05E9\u05EA \u05D4\u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9) \u05D5\u05D1\u05D7\u05E8 \u05E9\u05D5\u05D1"), Toast.LENGTH_LONG).show();
            return;
        }
        final String cur = currentSsid(a);
        List<String> items = new ArrayList<>();
        if (!cur.isEmpty()) items.add("\uD83D\uDCF6 " + T.t("\u05D4\u05E8\u05E9\u05EA \u05D4\u05E0\u05D5\u05DB\u05D7\u05D9\u05EA: ") + cur);
        items.add("\u270F\uFE0F " + T.t("\u05D4\u05E7\u05DC\u05D3 \u05E9\u05DD \u05E8\u05E9\u05EA\u2026"));
        new AlertDialog.Builder(a).setTitle("\uD83D\uDCF6 " + T.t("\u05D0\u05D9\u05D6\u05D5 \u05E8\u05E9\u05EA?"))
                .setItems(items.toArray(new String[0]), (d, w) -> {
                    if (!cur.isEmpty() && w == 0) set(a, "wifi|" + dir + "|" + cur, done);
                    else typeName(a, T.t("\u05E9\u05DD \u05D4\u05E8\u05E9\u05EA (SSID)"), n -> set(a, "wifi|" + dir + "|" + n, done));
                }).show();
    }

    private static void set(Activity a, String trig, Done done) {
        done.set(trig);
        String now = connectedSsid(a);
        if (now != null) CallLogger.prefs(a).edit().putString("trig_wifi_was", now).apply();
        if (Build.VERSION.SDK_INT >= 29 && a.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            new AlertDialog.Builder(a)
                    .setTitle("\uD83D\uDCF6 " + T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05E8\u05E9\u05EA \u05D2\u05DD \u05DB\u05E9\u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E1\u05D2\u05D5\u05E8\u05D4"))
                    .setMessage(T.t("\u05DB\u05D3\u05D9 \u05DC\u05D6\u05D4\u05D5\u05EA \u05D0\u05EA \u05E9\u05DD \u05D4\u05E8\u05E9\u05EA \u05D1\u05E8\u05E7\u05E2, \u05D0\u05E0\u05D3\u05E8\u05D5\u05D0\u05D9\u05D3 \u05D3\u05D5\u05E8\u05E9 \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD \"\u05D0\u05E4\u05E9\u05E8 \u05DB\u05DC \u05D4\u05D6\u05DE\u05DF\". \u05D1\u05DE\u05E1\u05DA \u05D4\u05D1\u05D0: \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u2190 \u05DE\u05D9\u05E7\u05D5\u05DD \u2190 \"\u05D0\u05E4\u05E9\u05E8 \u05DB\u05DC \u05D4\u05D6\u05DE\u05DF\"."))
                    .setPositiveButton(T.t("\u05E4\u05EA\u05D7 \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA"), (d, w) -> {
                        try {
                            a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.fromParts("package", a.getPackageName(), null)));
                        } catch (Exception ignored) { }
                    })
                    .setNegativeButton(T.t("\u05D0\u05D7\u05E8 \u05DB\u05DA"), null)
                    .show();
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

    /** Keeps the Wi-Fi watch on while some open task waits for a network (survives the app being closed). */
    static void ensure(Context c) {
        boolean wifi = false, out = false;
        for (Tasks.Task t : Tasks.all(c)) {
            if (t.isDone()) continue;
            if (t.trig.startsWith("wifi|")) wifi = true;
            if (t.trig.startsWith("wifi|out|")) out = true;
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
        } catch (Exception ignored) { }
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            PendingIntent pi = PendingIntent.getBroadcast(c, 7701, new Intent(c, FollowupReceiver.class).setAction(ACTION_WIFI),
                    PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
            try { cm.unregisterNetworkCallback(pi); } catch (Exception ignored) { }
            if (wifi) cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), pi);
        } catch (Exception ignored) { }
    }

    /** Bluetooth connected / disconnected, or a Wi-Fi network came up. */
    static void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (ACTION_WIFI.equals(a) || ACTION_WIFI_CHECK.equals(a)) {
            checkWifi(c);
            if (ACTION_WIFI_CHECK.equals(a)) ensure(c);   // next check
            return;
        }
        boolean in = BluetoothDevice.ACTION_ACL_CONNECTED.equals(a);
        if (!in && !BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(a)) return;
        String name = "";
        try {
            BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (d != null && d.getName() != null) name = d.getName().trim();
        } catch (SecurityException ignored) { }
        if (!name.isEmpty()) fire(c, in ? "bt|in|" : "bt|out|", name);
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
        if (any && kind.startsWith("wifi")) ensure(c);
    }
}
