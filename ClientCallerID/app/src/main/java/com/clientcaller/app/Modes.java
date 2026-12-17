package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * The four working modes: \uD83D\uDEE0\uFE0F field (one hand / voice), \uD83D\uDE97 driving (no touch), \uD83C\uDFE2 office (managers: reports, technicians,
 * calendars) and \u2699\uFE0F system (the owner: bots, users, cloud, costs). Switched by hand (home screen, tiles) or by itself:
 * the car's Bluetooth \u2192 driving (and back when it disconnects), the office Wi-Fi \u2192 office.
 */
final class Modes {
    private Modes() { }

    static final String FIELD = "field", DRIVE = "drive", OFFICE = "office", SYSTEM = "system";
    static final String[] ALL = {FIELD, DRIVE, OFFICE, SYSTEM};
    private static final String CH = "modes";
    private static final int NID = 889300;

    private static SharedPreferences sp(Context c) { return CallLogger.prefs(c); }

    static String name(String m) {
        switch (m) {
            case FIELD: return "\uD83D\uDEE0\uFE0F \u05E9\u05D8\u05D7";
            case DRIVE: return "\uD83D\uDE97 \u05E0\u05D4\u05D9\u05D2\u05D4";
            case OFFICE: return "\uD83C\uDFE2 \u05DE\u05E0\u05D4\u05DC\u05D4";
            default: return "\u2699\uFE0F \u05DE\u05E2\u05E8\u05DB\u05EA";
        }
    }

    static String current(Context c) { return sp(c).getString("mode_cur", ""); }

    static void set(Context c, String m) { sp(c).edit().putString("mode_cur", m).putLong("mode_at", System.currentTimeMillis()).apply(); }

    static boolean driving(Context c) { return DRIVE.equals(current(c)); }

    static boolean auto(Context c) { return sp(c).getBoolean("mode_auto", true); }

    /** Office: the managers (and anyone when there is no team in the cloud); system: the owner only. */
    static boolean allowed(Context c, String m) {
        boolean team = Sync.on() && Cloud.user() != null;
        if (OFFICE.equals(m)) return !team || Sync.admin() || Cloud.isOwner();
        if (SYSTEM.equals(m)) return !team || Cloud.isOwner();
        return true;
    }

    /**
     * Whether the home screen shows the mode at all. A technician whose role already came from the cloud does not see
     * office / system (they are role screens, not module permissions - nothing to unlock). Locked + shown only while the
     * role / owner may not have arrived yet (a new device), so a tap can re-check.
     */
    static boolean shown(Context c, String m) {
        if (allowed(c, m)) return true;
        boolean roleKnown = !sp(c).getString("cloud_role", "").isEmpty() && !sp(c).getString("org_owner", "").isEmpty();
        return !roleKnown;
    }

    static Intent intent(Context c, String m) {
        Class<?> k = DRIVE.equals(m) ? DriveActivity.class : OFFICE.equals(m) ? OfficeActivity.class : SYSTEM.equals(m) ? SystemActivity.class : WorkModeActivity.class;
        return new Intent(c, k).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    /** Opens a mode's screen (and makes it the current mode). */
    static void open(Context c, String m) {
        if (!allowed(c, m)) {
            android.widget.Toast.makeText(c, OFFICE.equals(m) ? "\uD83C\uDFE2 \u05DE\u05E1\u05DA \u05D4\u05DE\u05E0\u05D4\u05DC\u05D4 \u2013 \u05DC\u05DE\u05E0\u05D4\u05DC\u05D9\u05DD \u05D1\u05DC\u05D1\u05D3" : "\u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u05D4\u05DE\u05E2\u05E8\u05DB\u05EA \u2013 \u05DC\u05D1\u05E2\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF \u05D1\u05DC\u05D1\u05D3", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        set(c, m);
        if (FIELD.equals(m)) { WorkModeActivity.start(c); return; }
        try { c.startActivity(intent(c, m)); } catch (Exception ignored) { Err.log(ignored); }
    }

    /**
     * From the home screen: a locked mode first re-reads the owner and my role from the cloud (they may not have arrived yet
     * on a new device / tablet); still locked \u2192 explains why (account, role) instead of hiding the button.
     */
    static void openOrExplain(final Activity a, final String m, final Runnable changed) {
        if (allowed(a, m)) { open(a, m); return; }
        final com.google.firebase.auth.FirebaseUser u = Cloud.user();
        if (u == null || Cloud.org().isEmpty()) { explain(a, m); return; }
        android.widget.Toast.makeText(a, "\u05D1\u05D5\u05D3\u05E7 \u05D4\u05E8\u05E9\u05D0\u05D4 \u05D1\u05E2\u05E0\u05DF\u2026", android.widget.Toast.LENGTH_SHORT).show();
        Cloud.db().collection("orgs").document(Cloud.org()).get().addOnCompleteListener(t1 -> {
            if (t1.isSuccessful() && t1.getResult() != null && t1.getResult().exists()) {
                String o = t1.getResult().getString("owner");
                sp(a).edit().putString("org_owner", o == null ? "" : o).apply();
            }
            Cloud.col("members").document(u.getUid()).get().addOnCompleteListener(t2 -> {
                if (t2.isSuccessful() && t2.getResult() != null && t2.getResult().exists()) {
                    String r = t2.getResult().getString("role");
                    if (r != null && !r.isEmpty()) sp(a).edit().putString("cloud_role", r).apply();
                }
                if (a.isFinishing()) return;
                if (changed != null) changed.run();
                if (allowed(a, m)) open(a, m); else explain(a, m);
            });
        });
    }

    private static void explain(Activity a, String m) {
        if (a.isFinishing()) return;
        String role = sp(a).getString("cloud_role", "");
        String who = Cloud.user() == null ? "" : Cloud.email();
        String msg = (OFFICE.equals(m) ? "\u05DE\u05E1\u05DA \u05D4\u05DE\u05E0\u05D4\u05DC\u05D4 \u05E4\u05EA\u05D5\u05D7 \u05DC\u05DE\u05E0\u05D4\u05DC\u05D9\u05DD \u05D5\u05DC\u05D1\u05E2\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF." : "\u05E0\u05D9\u05D4\u05D5\u05DC \u05D4\u05DE\u05E2\u05E8\u05DB\u05EA \u05E4\u05EA\u05D5\u05D7 \u05E8\u05E7 \u05DC\u05D1\u05E2\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF.")
                + "\n\n\u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC\u05E2\u05E0\u05DF \u05DB: " + (who.isEmpty() ? "\u2013" : who)
                + "\n\u05EA\u05E4\u05E7\u05D9\u05D3 \u05D1\u05D0\u05E8\u05D2\u05D5\u05DF: " + (Cloud.isOwner() ? "\u05D1\u05E2\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF" : role.isEmpty() ? "\u2013" : Cloud.roleHe(role))
                + "\n\n\u05D0\u05DD \u05D6\u05D4 \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 \u05E9\u05DC\u05DA \u2013 \u05D4\u05EA\u05D7\u05D1\u05E8 \u05D1\u05E2\u05E0\u05DF (\u2601\uFE0F) \u05E2\u05DD \u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05E9\u05DC \u05D1\u05E2\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF. \u05D0\u05D7\u05E8\u05EA, \u05D1\u05E2\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF \u05D9\u05DB\u05D5\u05DC \u05DC\u05D4\u05D2\u05D3\u05D9\u05E8 \u05D0\u05D5\u05EA\u05DA \u05DB\u05DE\u05E0\u05D4\u05DC \u05D1\u05DE\u05E1\u05DA \u05D4\u05E6\u05D5\u05D5\u05EA.";
        new AlertDialog.Builder(a).setTitle(name(m) + " \uD83D\uDD12").setMessage(msg).setPositiveButton("\u05D4\u05D1\u05E0\u05EA\u05D9", null).show();
    }

    // ------------------------------------------------------------------ by itself

    private static List<String> list(Context c, String key) {
        List<String> l = new ArrayList<>();
        for (String s : sp(c).getString(key, "").split("\\|")) if (!s.trim().isEmpty()) l.add(s.trim());
        return l;
    }

    static List<String> carDevices(Context c) { return list(c, "mode_car_bt"); }

    static List<String> officeNets(Context c) { return list(c, "mode_office_wifi"); }

    private static boolean has(List<String> l, String s) {
        for (String x : l) if (x.equalsIgnoreCase(s)) return true;
        return false;
    }

    /** A Bluetooth device connected / disconnected (from Triggers). */
    static void onBluetooth(Context c, boolean in, String name) {
        if (!auto(c) || name == null || !has(carDevices(c), name)) return;
        if (in) {
            if (!driving(c)) sp(c).edit().putString("mode_before_drive", current(c)).apply();
            set(c, DRIVE);
            sp(c).edit().putString("drive_replied", "").putString("drive_missed", "").putLong("drive_from", System.currentTimeMillis()).apply();
            show(c, DRIVE, "\uD83D\uDE97 \u05DE\u05E6\u05D1 \u05E0\u05D4\u05D9\u05D2\u05D4", "\u05D4\u05EA\u05D7\u05D1\u05E8\u05EA \u05DC" + name + " \u2013 \u05DE\u05E1\u05DA \u05D4\u05E0\u05D4\u05D9\u05D2\u05D4 \u05E4\u05EA\u05D5\u05D7: \u05D4\u05DB\u05D5\u05DC \u05D1\u05E7\u05D5\u05DC, \u05D1\u05DC\u05D9 \u05DC\u05D2\u05E2\u05EA");
        } else if (driving(c)) {
            String back = sp(c).getString("mode_before_drive", "");
            set(c, back.isEmpty() || DRIVE.equals(back) ? FIELD : back);
            DriveActivity.closeAll();
            Drive.ended(c);
        }
    }

    /** The phone joined a Wi-Fi network (from Triggers). */
    static void onWifi(Context c, String ssid) {
        if (!auto(c) || ssid == null || ssid.isEmpty() || driving(c) || !has(officeNets(c), ssid)) return;
        if (OFFICE.equals(current(c)) && System.currentTimeMillis() - sp(c).getLong("mode_at", 0) < 3 * 3600_000L) return;
        if (!allowed(c, OFFICE)) return;
        set(c, OFFICE);
        show(c, OFFICE, "\uD83C\uDFE2 \u05D4\u05D2\u05E2\u05EA \u05DC\u05DE\u05E9\u05E8\u05D3", "\u05DE\u05E6\u05D1 \u05DE\u05E0\u05D4\u05DC\u05D4: \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA, \u05D8\u05DB\u05E0\u05D0\u05D9\u05DD, \u05D9\u05D5\u05DE\u05DF \u05D5\u05D3\u05D5\u05D7\u05D5\u05EA \u2013 \u05E0\u05D2\u05D9\u05E2\u05D4 \u05DC\u05E4\u05EA\u05D9\u05D7\u05D4");
    }

    /** Opens the screen right away (driving), or offers it (a notification). */
    private static void show(Context c, String m, String title, String text) {
        Intent i = intent(c, m);
        if (DRIVE.equals(m)) try { c.startActivity(i); } catch (Exception ignored) { Err.log(ignored); }
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CH, "\u05DE\u05E6\u05D1\u05D9 \u05E2\u05D1\u05D5\u05D3\u05D4 (\u05E0\u05D4\u05D9\u05D2\u05D4 / \u05DE\u05E9\u05E8\u05D3)", NotificationManager.IMPORTANCE_HIGH));
            PendingIntent pi = PendingIntent.getActivity(c, NID + m.hashCode() % 50, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b = new Notification.Builder(c, CH).setSmallIcon(android.R.drawable.ic_menu_directions)
                    .setContentTitle(title).setContentText(text).setContentIntent(pi).setAutoCancel(true)
                    .setTimeoutAfter(30 * 60_000L);
            if (DRIVE.equals(m)) b.setFullScreenIntent(pi, true).setCategory(Notification.CATEGORY_NAVIGATION);
            nm.notify(NID + (DRIVE.equals(m) ? 1 : 2), b.build());
        } catch (Exception ignored) { Err.log(ignored); }
    }

    // ------------------------------------------------------------------ settings

    static void settings(final Activity a, final Runnable after) {
        String[] items = {
                (auto(a) ? "\u2705" : "\u2B1C") + " \u05DE\u05E2\u05D1\u05E8 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9 \u05D1\u05D9\u05DF \u05D4\u05DE\u05E6\u05D1\u05D9\u05DD",
                "\uD83D\uDE97 \u05D4\u05D1\u05DC\u05D5\u05D8\u05D5\u05EA' \u05E9\u05DC \u05D4\u05E8\u05DB\u05D1: " + (carDevices(a).isEmpty() ? "\u05DC\u05D0 \u05E0\u05D1\u05D7\u05E8" : String.join(", ", carDevices(a))),
                "\uD83C\uDFE2 \u05D4\u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9 \u05E9\u05DC \u05D4\u05DE\u05E9\u05E8\u05D3: " + (officeNets(a).isEmpty() ? "\u05DC\u05D0 \u05E0\u05D1\u05D7\u05E8" : String.join(", ", officeNets(a))),
                "\uD83D\uDCAC \u05EA\u05E9\u05D5\u05D1\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u05D1\u05E0\u05D4\u05D9\u05D2\u05D4: " + (Drive.replyOn(a) ? "\u05E4\u05D5\u05E2\u05DC\u05EA" : "\u05DB\u05D1\u05D5\u05D9\u05D4"),
                "\u270F\uFE0F \u05E0\u05D5\u05E1\u05D7 \u05D4\u05EA\u05E9\u05D5\u05D1\u05D4 \u05D1\u05E0\u05D4\u05D9\u05D2\u05D4",
                "\uD83D\uDC42 \"\u05D4\u05D9\u05D9 On IT\" (\u05D4\u05D0\u05D6\u05E0\u05D4 \u05E8\u05E6\u05D9\u05E4\u05D4 \u05D1\u05E9\u05D8\u05D7 \u05D5\u05D1\u05E0\u05D4\u05D9\u05D2\u05D4): " + (HandsFree.wakeOn(a) ? "\u05E4\u05D5\u05E2\u05DC" : "\u05DB\u05D1\u05D5\u05D9")};
        new AlertDialog.Builder(a).setTitle("\u2699\uFE0F \u05DE\u05E6\u05D1\u05D9 \u05E2\u05D1\u05D5\u05D3\u05D4").setItems(items, (d, w) -> {
            if (w == 0) { sp(a).edit().putBoolean("mode_auto", !auto(a)).apply(); after.run(); }
            else if (w == 1) pickCar(a, after);
            else if (w == 2) pickOffice(a, after);
            else if (w == 3) { sp(a).edit().putBoolean("drive_reply_on", !Drive.replyOn(a)).apply(); after.run(); }
            else if (w == 4) Drive.editText(a, after);
            else { sp(a).edit().putBoolean("hf_wake2", !HandsFree.wakeOn(a)).apply(); after.run(); }
        }).show();
    }

    private static void pickCar(final Activity a, final Runnable after) {
        if (android.os.Build.VERSION.SDK_INT >= 31 && a.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT}, Triggers.REQ_PERM);
            android.widget.Toast.makeText(a, "\u05D0\u05E9\u05E8 \u05D2\u05D9\u05E9\u05D4 \u05DC\u05D1\u05DC\u05D5\u05D8\u05D5\u05EA' \u05D5\u05D1\u05D7\u05E8 \u05E9\u05D5\u05D1", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        final List<String> names = new ArrayList<>();
        try {
            android.bluetooth.BluetoothAdapter ad = a.getSystemService(android.bluetooth.BluetoothManager.class).getAdapter();
            if (ad != null) for (android.bluetooth.BluetoothDevice dv : ad.getBondedDevices())
                if (dv.getName() != null && !dv.getName().trim().isEmpty() && !names.contains(dv.getName().trim())) names.add(dv.getName().trim());
        } catch (SecurityException ignored) { Err.log(ignored); }
        if (names.isEmpty()) { android.widget.Toast.makeText(a, "\u05D0\u05D9\u05DF \u05DE\u05DB\u05E9\u05D9\u05E8\u05D9 \u05D1\u05DC\u05D5\u05D8\u05D5\u05EA' \u05DE\u05E6\u05D5\u05DE\u05D3\u05D9\u05DD \u2013 \u05E6\u05DE\u05D3 \u05E7\u05D5\u05D3\u05DD \u05D0\u05EA \u05D4\u05E8\u05DB\u05D1", android.widget.Toast.LENGTH_LONG).show(); return; }
        final List<String> cur = carDevices(a);
        final boolean[] on = new boolean[names.size()];
        for (int i = 0; i < on.length; i++) on[i] = has(cur, names.get(i));
        new AlertDialog.Builder(a).setTitle("\uD83D\uDE97 \u05D0\u05D9\u05D6\u05D4 \u05DE\u05DB\u05E9\u05D9\u05E8 \u05D4\u05D5\u05D0 \u05D4\u05E8\u05DB\u05D1?")
                .setMultiChoiceItems(names.toArray(new String[0]), on, (d, w, ch) -> on[w] = ch)
                .setPositiveButton("\u05E9\u05DE\u05D5\u05E8", (d, w) -> {
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < on.length; i++) if (on[i]) b.append(names.get(i)).append('|');
                    sp(a).edit().putString("mode_car_bt", b.toString()).apply();
                    after.run();
                }).setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
    }

    private static void pickOffice(final Activity a, final Runnable after) {
        final String now = Triggers.connectedSsid(a);
        final List<String> cur = officeNets(a);
        List<String> items = new ArrayList<>();
        if (now != null && !now.isEmpty() && !has(cur, now)) items.add("\u2795 \u05D4\u05E8\u05E9\u05EA \u05E9\u05D0\u05E0\u05D9 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05D0\u05DC\u05D9\u05D4 \u05E2\u05DB\u05E9\u05D9\u05D5: " + now);
        if (now == null) items.add("\uD83D\uDCCD \u05DB\u05D3\u05D9 \u05DC\u05D6\u05D4\u05D5\u05EA \u05D0\u05EA \u05D4\u05E8\u05E9\u05EA \u2013 \u05D0\u05E9\u05E8 \u05DE\u05D9\u05E7\u05D5\u05DD \u05DC\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4");
        for (String s : cur) items.add("\u2716 \u05D4\u05E1\u05E8: " + s);
        items.add("\u270F\uFE0F \u05D4\u05E7\u05DC\u05D3 \u05E9\u05DD \u05E8\u05E9\u05EA\u2026");
        new AlertDialog.Builder(a).setTitle("\uD83C\uDFE2 \u05D4\u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9 \u05E9\u05DC \u05D4\u05DE\u05E9\u05E8\u05D3").setItems(items.toArray(new String[0]), (d, w) -> {
            String it = items.get(w);
            if (it.startsWith("\u2795")) save(a, cur, now, true);
            else if (it.startsWith("\uD83D\uDCCD")) a.requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION}, Triggers.REQ_PERM);
            else if (it.startsWith("\u2716")) save(a, cur, it.substring(it.indexOf(':') + 1).trim(), false);
            else {
                final android.widget.EditText e = new android.widget.EditText(a);
                new AlertDialog.Builder(a).setTitle("\u05E9\u05DD \u05D4\u05E8\u05E9\u05EA (SSID)").setView(e)
                        .setPositiveButton("\u05E9\u05DE\u05D5\u05E8", (d2, w2) -> { save(a, cur, e.getText().toString().trim(), true); after.run(); }).show();
                return;
            }
            after.run();
        }).show();
    }

    private static void save(Context c, List<String> cur, String s, boolean add) {
        if (s == null || s.isEmpty()) return;
        List<String> l = new ArrayList<>();
        for (String x : cur) if (!x.equalsIgnoreCase(s)) l.add(x);
        if (add) l.add(s);
        sp(c).edit().putString("mode_office_wifi", String.join("|", l)).apply();
        Triggers.ensure(c);
    }
}
