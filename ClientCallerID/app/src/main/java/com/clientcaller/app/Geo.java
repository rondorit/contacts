package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.os.Build;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingClient;
import com.google.android.gms.location.GeofencingEvent;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Location reminders for tasks (geofences): a notification when you arrive at the place. */
final class Geo {
    static final int REQ_FINE = 91, REQ_BACKGROUND = 92;
    static final int[] RADII = {100, 200, 500, 1000};

    private Geo() { }

    static boolean fineGranted(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean backgroundGranted(Context c) {
        return Build.VERSION.SDK_INT < 29
                || c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    static PendingIntent pendingIntent(Context c) { return intent(c); }

    private static PendingIntent intent(Context c) {
        Intent i = new Intent(c, Receiver.class);
        return PendingIntent.getBroadcast(c, 900000, i, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static final int MAX_SPOTS = 20;

    /** A place of a task (the task's own place is the first; more are kept in Task.places). */
    static final class Spot {
        String name = "";
        double lat, lng;
        int r = 200;
    }

    static List<Spot> spots(String json) {
        List<Spot> out = new java.util.ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            org.json.JSONArray a = new org.json.JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                Spot s = new Spot();
                s.name = o.optString("n");
                s.lat = o.optDouble("la");
                s.lng = o.optDouble("lo");
                s.r = o.optInt("r", 200);
                out.add(s);
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return out;
    }

    static String json(List<Spot> ss) {
        org.json.JSONArray a = new org.json.JSONArray();
        try {
            for (Spot s : ss) a.put(new org.json.JSONObject().put("n", s.name).put("la", s.lat).put("lo", s.lng).put("r", s.r));
        } catch (Exception ignored) { Err.log(ignored); }
        return ss.isEmpty() ? "" : a.toString();
    }

    private static List<String> ids(long taskId) {
        List<String> l = new java.util.ArrayList<>();
        l.add("task_" + taskId);
        for (int i = 0; i < MAX_SPOTS; i++) l.add("task_" + taskId + "_" + i);
        return l;
    }

    /** Adds, refreshes or removes the geofences of a task (its place and the extra places).
     *  The old ones are removed first and the new ones added only when that is done (both are asynchronous). */
    static void sync(final Context c0, final Tasks.Task t) {
        final Context c = c0.getApplicationContext();
        try {
            final GeofencingClient gc = LocationServices.getGeofencingClient(c);
            gc.removeGeofences(ids(t.id)).addOnCompleteListener(done -> add(c, gc, t));
        } catch (Throwable e) {
            status(c, "remove: " + e.getMessage());
        }
    }

    private static void add(final Context c, GeofencingClient gc, Tasks.Task t) {
        try {
            watch(c);
            if (t.isDone() || !t.hasPlace()) return;
            if (!fineGranted(c)) { status(c, "no_fine"); return; }
            if (!backgroundGranted(c)) { status(c, "no_background"); return; }
            GeofencingRequest.Builder rb = new GeofencingRequest.Builder().setInitialTrigger(0);
            rb.addGeofence(fence("task_" + t.id, t.lat, t.lng, t.radius, t.placeOut));
            List<Spot> more = spots(t.places);
            for (int i = 0; i < more.size() && i < MAX_SPOTS; i++) {
                Spot s = more.get(i);
                if (s.lat != 0 || s.lng != 0) rb.addGeofence(fence("task_" + t.id + "_" + i, s.lat, s.lng, s.r, t.placeOut));
            }
            gc.addGeofences(rb.build(), intent(c))
                    .addOnSuccessListener(x -> status(c, "ok"))
                    .addOnFailureListener(e -> status(c, e instanceof com.google.android.gms.common.api.ApiException
                            ? "error_" + ((com.google.android.gms.common.api.ApiException) e).getStatusCode() : "error: " + e.getMessage()));
        } catch (SecurityException e) {
            status(c, "no_permission");
        } catch (Throwable e) {
            status(c, "error: " + e.getMessage());
        }
    }

    /** The last registration result (for the check screen). */
    static void status(Context c, String s) {
        CallLogger.prefs(c).edit().putString("geo_status", s).putLong("geo_status_at", System.currentTimeMillis()).apply();
    }

    static void syncAll(final Context c) {
        new Thread(() -> { try { for (Tasks.Task t : Tasks.all(c)) if (!t.isDone() && t.hasPlace()) sync(c, t); } catch (Throwable ignored) { Err.log(ignored); } watch(c); }).start();
    }

    // ------------------------------------------------------------------ check: why a place reminder does not come

    static void diagnose(final Activity a) {
        int places = targets(a).size();
        long checked = CallLogger.prefs(a).getLong("geo_check_at", 0);
        String near = CallLogger.prefs(a).getString("geo_check_near", "");
        android.location.LocationManager lm = a.getSystemService(android.location.LocationManager.class);
        boolean locOn = lm != null && (Build.VERSION.SDK_INT >= 28 ? lm.isLocationEnabled()
                : lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER));
        android.os.PowerManager pm = a.getSystemService(android.os.PowerManager.class);
        boolean battery = pm != null && pm.isIgnoringBatteryOptimizations(a.getPackageName());
        String st = CallLogger.prefs(a).getString("geo_status", "");
        long at = CallLogger.prefs(a).getLong("geo_status_at", 0);
        long fired = CallLogger.prefs(a).getLong("geo_fired_at", 0);
        StringBuilder m = new StringBuilder();
        m.append(fineGranted(a) ? "\u2705 " : "\u274C ").append(T.t("\u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD")).append("\n");
        m.append(backgroundGranted(a) ? "\u2705 " : "\u274C ").append(T.t("\u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05E8\u05E7\u05E2 \u2013 \"\u05D0\u05E4\u05E9\u05E8 \u05DB\u05DC \u05D4\u05D6\u05DE\u05DF\"")).append("\n");
        m.append(locOn ? "\u2705 " : "\u274C ").append(T.t("\u05E9\u05D9\u05E8\u05D5\u05EA\u05D9 \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05E4\u05D5\u05E2\u05DC\u05D9\u05DD")).append("\n");
        m.append(battery ? "\u2705 " : "\u26A0\uFE0F ").append(T.t("\u05DC\u05DC\u05D0 \u05D4\u05D2\u05D1\u05DC\u05EA \u05E1\u05D5\u05DC\u05DC\u05D4 \u05DC\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4")).append("\n");
        m.append("\uD83D\uDCCD ").append(places).append(T.t(" \u05DE\u05E7\u05D5\u05DE\u05D5\u05EA \u05E4\u05E2\u05D9\u05DC\u05D9\u05DD (\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05D5\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA)")).append("\n");
        m.append(st.equals("ok") ? "\u2705 " : st.isEmpty() ? "\u2022 " : "\u274C ").append(T.t("\u05E8\u05D9\u05E9\u05D5\u05DD \u05D0\u05D7\u05E8\u05D5\u05DF: ")).append(statusText(st))
                .append(at > 0 ? " (" + TicketDb.fmt(at) + ")" : "").append("\n");
        m.append(checked > 0 && System.currentTimeMillis() - checked < 30 * 60_000L ? "\u2705 " : "\u26A0\uFE0F ").append(T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4: "))
                .append(checked > 0 ? TicketDb.fmt(checked) : T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0")).append(near.isEmpty() ? "" : "\n   " + T.t("\u05D4\u05DB\u05D9 \u05E7\u05E8\u05D5\u05D1: ") + near).append("\n");
        if (fired > 0) m.append("\uD83D\uDD14 ").append(T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 \u05E9\u05E7\u05E4\u05E6\u05D4: ")).append(TicketDb.fmt(fired)).append("\n");
        m.append("\n").append(T.t("\u05D8\u05D9\u05E4\u05D9\u05DD: \u05D4\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05E7\u05D5\u05E4\u05E6\u05EA \u05D1\u05DB\u05E0\u05D9\u05E1\u05D4 \u05DC\u05D0\u05D6\u05D5\u05E8 (\u05DC\u05D0 \u05DB\u05E9\u05DB\u05D1\u05E8 \u05E0\u05DE\u05E6\u05D0\u05D9\u05DD \u05D1\u05D5 \u05D1\u05D6\u05DE\u05DF \u05D4\u05E9\u05DE\u05D9\u05E8\u05D4). \u05D1\u05E1\u05DE\u05E1\u05D5\u05E0\u05D2: \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u2190 \u05DE\u05D9\u05E7\u05D5\u05DD \u2190 \u05E9\u05D9\u05E8\u05D5\u05EA\u05D9 \u05DE\u05D9\u05E7\u05D5\u05DD \u2190 \"\u05D3\u05D9\u05D5\u05E7 \u05DE\u05D9\u05E7\u05D5\u05DD \u05E9\u05DC Google\" \u2013 \u05DC\u05D4\u05E4\u05E2\u05D9\u05DC."));
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(a).setTitle("\uD83D\uDCCD " + T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD")).setMessage(m.toString())
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null)
                .setNeutralButton(T.t("\uD83D\uDD14 \u05E0\u05E1\u05D4 \u05D4\u05EA\u05E8\u05D0\u05D4"), (d, w) -> {
                    Tasks.Task test = new Tasks.Task();
                    test.title = T.t("\u05D1\u05D3\u05D9\u05E7\u05D4 \u2013 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD");
                    test.notes = T.t("\uD83D\uDCCD \u05D4\u05D2\u05E2\u05EA \u05DC") + T.t("\u05DE\u05E7\u05D5\u05DD \u05DC\u05D3\u05D5\u05D2\u05DE\u05D4");
                    Tasks.notify(a, test);
                });
        if (!fineGranted(a)) b.setPositiveButton(T.t("\u05D0\u05E9\u05E8 \u05DE\u05D9\u05E7\u05D5\u05DD"), (d, w) -> a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_FINE));
        else if (!backgroundGranted(a)) b.setPositiveButton(T.t("\u05D0\u05E4\u05E9\u05E8 \u05DB\u05DC \u05D4\u05D6\u05DE\u05DF"), (d, w) -> ensureBackground(a));
        else if (!locOn) b.setPositiveButton(T.t("\u05D4\u05E4\u05E2\u05DC \u05DE\u05D9\u05E7\u05D5\u05DD"), (d, w) -> a.startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        else if (!battery) b.setPositiveButton(T.t("\u05D1\u05D8\u05DC \u05D4\u05D2\u05D1\u05DC\u05EA \u05E1\u05D5\u05DC\u05DC\u05D4"), (d, w) -> {
            try {
                a.startActivity(NotifCheck.batteryIntent(a));
            } catch (Exception e) {
                a.startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            }
        });
        else b.setPositiveButton(T.t("\u05E8\u05E9\u05D5\u05DD \u05DE\u05D7\u05D3\u05E9"), (d, w) -> { syncAll(a); Toast.makeText(a, T.t("\u05E0\u05E8\u05E9\u05DD \u05DE\u05D7\u05D3\u05E9"), Toast.LENGTH_SHORT).show(); });
        b.show();
    }

    private static String statusText(String s) {
        if (s.isEmpty()) return T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05E8\u05E9\u05DD");
        switch (s) {
            case "ok": return T.t("\u05EA\u05E7\u05D9\u05DF");
            case "no_fine": return T.t("\u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD");
            case "no_background": return T.t("\u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05E8\u05E7\u05E2");
            case "no_permission": return T.t("\u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05D4");
            case "error_1000": return T.t("\u05E9\u05D9\u05E8\u05D5\u05EA \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05E9\u05DC Google \u05DB\u05D1\u05D5\u05D9 (\u05D3\u05D9\u05D5\u05E7 \u05DE\u05D9\u05E7\u05D5\u05DD \u05E9\u05DC Google)");
            case "error_1001": return T.t("\u05D9\u05D5\u05EA\u05E8 \u05DE\u05D3\u05D9 \u05DE\u05E7\u05D5\u05DE\u05D5\u05EA \u05E8\u05E9\u05D5\u05DE\u05D9\u05DD");
            case "error_1004": return T.t("\u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05E8\u05E7\u05E2");
            default: return s;
        }
    }

    /** {@code out}: fires on leaving the place instead of on arriving. */
    static Geofence fence(String id, double lat, double lng, int r, boolean out) {
        return new Geofence.Builder()
                .setRequestId(id)
                .setCircularRegion(lat, lng, Math.max(100, r))
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(out ? Geofence.GEOFENCE_TRANSITION_EXIT : Geofence.GEOFENCE_TRANSITION_ENTER)
                .setNotificationResponsiveness(60_000)
                .build();
    }

    static void remove(Context c, long taskId) {
        try {
            LocationServices.getGeofencingClient(c).removeGeofences(ids(taskId));
        } catch (Throwable ignored) { Err.log(ignored); }
    }

    // ------------------------------------------------------------------ second path: periodic location check
    // Geofences alone are unreliable on some phones (Samsung battery limits, the fence registered while already
    // inside, location toggled off and on). So while there are open place reminders the app also gets the phone's
    // location every few minutes and checks the distance itself: outside -> inside = arrived.

    private static final String LOC = "com.clientcaller.app.GEO_LOC";

    private static PendingIntent locIntent(Context c) {
        Intent i = new Intent(c, Receiver.class).setAction(LOC);
        return PendingIntent.getBroadcast(c, 900001, i, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static final class Target {
        String id, name;
        double lat, lng;
        int r;
        boolean out;   // on leaving the place
    }

    static List<Target> targets(Context c) {
        List<Target> out = new java.util.ArrayList<>();
        try {
            for (Tasks.Task t : Tasks.all(c)) {
                if (t.isDone() || !t.hasPlace()) continue;
                out.add(target("task_" + t.id, t.place, t.lat, t.lng, t.radius, t.placeOut));
                List<Spot> more = spots(t.places);
                for (int i = 0; i < more.size() && i < MAX_SPOTS; i++) {
                    Spot s = more.get(i);
                    if (s.lat != 0 || s.lng != 0) out.add(target("task_" + t.id + "_" + i, s.name, s.lat, s.lng, s.r, t.placeOut));
                }
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        try {
            org.json.JSONArray a = Reminders.all(c);
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject r = a.getJSONObject(i);
                org.json.JSONObject p = r.optJSONObject("place");
                if (p == null || r.optBoolean("done") || !Reminders.mine(r) || (p.optDouble("lat") == 0 && p.optDouble("lng") == 0)) continue;
                out.add(target("rem_" + r.optString("id"), p.optString("name"), p.optDouble("lat"), p.optDouble("lng"), p.optInt("r", 200), "out".equals(p.optString("dir"))));
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        return out;
    }

    private static Target target(String id, String name, double lat, double lng, int r, boolean out) {
        Target t = new Target();
        t.id = id; t.name = name; t.lat = lat; t.lng = lng; t.r = Math.max(100, r); t.out = out;
        return t;
    }

    /** Starts the periodic location check while there are open place reminders, and stops it when there are none. */
    static void watch(Context c0) {
        final Context c = c0.getApplicationContext();
        try {
            com.google.android.gms.location.FusedLocationProviderClient f = LocationServices.getFusedLocationProviderClient(c);
            if (!fineGranted(c) || !backgroundGranted(c) || targets(c).isEmpty()) { f.removeLocationUpdates(locIntent(c)); return; }
            com.google.android.gms.location.LocationRequest lr = new com.google.android.gms.location.LocationRequest.Builder(
                    Priority.PRIORITY_BALANCED_POWER_ACCURACY, 3 * 60_000L)
                    .setMinUpdateIntervalMillis(30_000L)
                    .setMaxUpdateDelayMillis(5 * 60_000L)
                    .build();
            f.requestLocationUpdates(lr, locIntent(c));
        } catch (SecurityException e) {
            status(c, "no_permission");
        } catch (Throwable ignored) { Err.log(ignored); }
    }

    /** A new location: fire the places entered since the last check. */
    private static void check(Context c, android.location.Location loc) {
        android.content.SharedPreferences sp = CallLogger.prefs(c);
        java.util.Set<String> in = new java.util.HashSet<>(sp.getStringSet("geo_in", new java.util.HashSet<>()));
        java.util.Set<String> known = new java.util.HashSet<>(sp.getStringSet("geo_known", new java.util.HashSet<>()));
        java.util.Set<String> nowIn = new java.util.HashSet<>(), nowKnown = new java.util.HashSet<>();
        float acc = loc.hasAccuracy() ? Math.min(loc.getAccuracy(), 300) : 100;
        String near = "";
        float best = Float.MAX_VALUE;
        for (Target t : targets(c)) {
            float[] d = new float[1];
            android.location.Location.distanceBetween(loc.getLatitude(), loc.getLongitude(), t.lat, t.lng, d);
            if (d[0] < best) { best = d[0]; near = t.name; }
            boolean inside = d[0] <= t.r + acc / 2;
            nowKnown.add(t.id);
            if (inside) nowIn.add(t.id);
            // a place seen for the first time (just saved - maybe while standing in it) does not fire
            if (inside && known.contains(t.id) && !in.contains(t.id) && !t.out) fire(c, t.id);
            // leaving: was inside at the last check and is now clearly outside (the accuracy margin keeps GPS jitter out)
            if (t.out && known.contains(t.id) && in.contains(t.id) && d[0] > t.r + acc) fire(c, t.id);
            if (t.out && in.contains(t.id) && !inside && d[0] <= t.r + acc) nowIn.add(t.id);   // in the margin: not left yet
        }
        sp.edit().putStringSet("geo_in", nowIn).putStringSet("geo_known", nowKnown)
                .putLong("geo_check_at", System.currentTimeMillis())
                .putString("geo_check_near", best == Float.MAX_VALUE ? "" : near + " \u2013 " + Math.round(best) + " m").apply();
    }

    /** Shows the reminder of a place (once per arrival - the fence and the location check may both report it). */
    private static void fire(Context c, String rid) {
        android.content.SharedPreferences sp = CallLogger.prefs(c);
        long last = sp.getLong("geo_last_" + rid, 0);
        if (System.currentTimeMillis() - last < 20 * 60_000L) return;
        sp.edit().putLong("geo_last_" + rid, System.currentTimeMillis()).apply();
        if (rid.startsWith("rem_")) { Reminders.arrived(c, rid.substring(4)); sp.edit().putLong("geo_fired_at", System.currentTimeMillis()).apply(); return; }
        fireTask(c, rid);
    }

    /** Fires when entering (or, for a "leaving" reminder, leaving) a place. */
    public static class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent intent) {
            if (LOC.equals(intent.getAction())) {
                com.google.android.gms.location.LocationResult lr = com.google.android.gms.location.LocationResult.extractResult(intent);
                if (lr != null && lr.getLastLocation() != null) check(c, lr.getLastLocation());
                return;
            }
            GeofencingEvent ev = GeofencingEvent.fromIntent(intent);
            if (ev == null) return;
            if (ev.hasError()) {
                status(c, "error_" + ev.getErrorCode());
                if (ev.getErrorCode() == 1000) return; // location off: re-registered when the app starts again
                return;
            }
            int tr = ev.getGeofenceTransition();
            if (tr != Geofence.GEOFENCE_TRANSITION_ENTER && tr != Geofence.GEOFENCE_TRANSITION_EXIT) return;   // each fence asks for one of them
            List<Geofence> list = ev.getTriggeringGeofences();
            if (list == null) return;
            for (Geofence g : list) fire(c, g.getRequestId());
        }
    }

    private static void fireTask(Context c, String rid) {
                try {
                    // "task_<id>" = the task's place, "task_<id>_<n>" = an extra place
                    String[] p = rid.split("_");
                    long id = Long.parseLong(p[1]);
                    Tasks.Task t = Tasks.load(c, id);
                    if (t == null || t.isDone()) return;
                    String where = t.place;
                    if (p.length > 2) {
                        List<Spot> more = spots(t.places);
                        int i = Integer.parseInt(p[2]);
                        if (i < more.size()) where = more.get(i).name;
                    }
                    Tasks.Task shown = t;
                    shown.notes = (t.placeOut ? T.t("\uD83D\uDEAA \u05D9\u05E6\u05D0\u05EA \u05DE") : T.t("\uD83D\uDCCD \u05D4\u05D2\u05E2\u05EA \u05DC")) + where + (t.notes.isEmpty() ? "" : "\n" + t.notes);
                    Tasks.notify(c, shown);
                    CallLogger.prefs(c).edit().putLong("geo_fired_at", System.currentTimeMillis()).apply();
                } catch (Exception ignored) { Err.log(ignored); }
    }

    // ------------------------------------------------------------------ picking a place

    interface Picked { void on(String place, double lat, double lng, int radius); }

    /** Asks for the place: current location, the client's address or a typed address. */
    static void pick(final Activity a, final String client, final Picked cb) {
        if (!fineGranted(a)) {
            new AlertDialog.Builder(a)
                    .setMessage(T.t("\u05DB\u05D3\u05D9 \u05DC\u05D4\u05D6\u05DB\u05D9\u05E8 \u05D1\u05D4\u05D2\u05E2\u05D4 \u05DC\u05DE\u05E7\u05D5\u05DD, \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E6\u05E8\u05D9\u05DB\u05D4 \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD. \u05DC\u05D0\u05E9\u05E8 \u05E2\u05DB\u05E9\u05D9\u05D5?"))
                    .setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), (d, w) -> a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_FINE))
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                    .show();
            return;
        }
        final String addr = client == null || client.isEmpty() ? "" : clientAddress(a, client);
        String[] opts = addr.isEmpty()
                ? new String[]{T.t("\uD83D\uDCCD \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D4\u05E0\u05D5\u05DB\u05D7\u05D9 \u05E9\u05DC\u05D9"), T.t("\u2328\uFE0F \u05D4\u05E7\u05DC\u05D3 \u05DB\u05EA\u05D5\u05D1\u05EA"), T.t("\u2716 \u05DC\u05DC\u05D0 \u05DE\u05D9\u05E7\u05D5\u05DD")}
                : new String[]{T.t("\uD83D\uDCCD \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D4\u05E0\u05D5\u05DB\u05D7\u05D9 \u05E9\u05DC\u05D9"), T.t("\u2328\uFE0F \u05D4\u05E7\u05DC\u05D3 \u05DB\u05EA\u05D5\u05D1\u05EA"), T.t("\u2716 \u05DC\u05DC\u05D0 \u05DE\u05D9\u05E7\u05D5\u05DD"), (findCoords(addr) != null ? "\uD83D\uDCCD " + T.t("\u05DE\u05D9\u05E7\u05D5\u05DD \u05D4\u05DC\u05E7\u05D5\u05D7 (\u05E0\u05E7\u05D5\u05D3\u05EA GPS)") : T.t("\uD83C\uDFE0 \u05DB\u05EA\u05D5\u05D1\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7: ") + addr)};
        final String[] all = new String[opts.length + 4];
        all[0] = "\u2B50 " + T.t("\u05DE\u05E7\u05D5\u05DD \u05E7\u05D1\u05D5\u05E2 (\u05D1\u05D9\u05EA, \u05E2\u05D1\u05D5\u05D3\u05D4\u2026)");
        all[1] = "\uD83D\uDDFA\uFE0F " + T.t("\u05D1\u05D7\u05D9\u05E8\u05D4 \u05E2\u05DC \u05DE\u05E4\u05D4 (\u05DE\u05E7\u05D5\u05DD \u05D0\u05D7\u05D3 \u05D0\u05D5 \u05DB\u05DE\u05D4)");
        all[2] = "\uD83E\uDDED " + T.t("\u05DE\u05EA\u05D5\u05DA Google Maps");
        all[3] = "\uD83D\uDD0D " + T.t("\u05D7\u05D9\u05E4\u05D5\u05E9 \u05DE\u05E7\u05D5\u05DD (\u05E9\u05DD, \u05E1\u05D5\u05D2 \u05D0\u05D5 \u05DB\u05EA\u05D5\u05D1\u05EA)");
        System.arraycopy(opts, 0, all, 4, opts.length);
        new AlertDialog.Builder(a).setTitle(T.t("\uD83D\uDCCD \u05D1\u05D7\u05D9\u05E8\u05EA \u05D4\u05DE\u05E7\u05D5\u05DD (\u05DC\u05D4\u05D2\u05E2\u05D4 \u05D0\u05D5 \u05DC\u05D9\u05E6\u05D9\u05D0\u05D4)")).setItems(all, (d, w0) -> {
            if (w0 == 0) { MyPlaces.pick(a, (n, ad, la, lo) -> nameAndRadius(a, n, la, lo, cb)); return; }
            if (w0 == 1) { map(a, cb); return; }
            if (w0 == 2) { gmaps(a, cb); return; }
            if (w0 == 3) { search(a, cb); return; }
            int w = w0 - 4;
            if (w == 0) current(a, cb);
            else if (w == 1) typed(a, cb);
            else if (w == 2) cb.on("", 0, 0, 0);
            else geocode(a, addr, client, cb);
        }).show();
    }

    /** "\u05E9\u05D5\u05E4\u05E8\u05E1\u05DC \u05E8\u05E2\u05E0\u05E0\u05D4" / "\u05E1\u05D5\u05E4\u05E8" / a street: the matches around me as a list, nearest first - without leaving the app. */
    private static void search(final Activity a, final Picked cb) {
        final EditText e = new EditText(a);
        e.setSingleLine(true);
        e.setHint(T.t("\u05DC\u05DE\u05E9\u05DC: \u05E1\u05D5\u05E4\u05E8, \u05E9\u05D5\u05E4\u05E8\u05E1\u05DC \u05E8\u05E2\u05E0\u05E0\u05D4, \u05D4\u05E8\u05E6\u05DC 5 \u05E0\u05EA\u05E0\u05D9\u05D4"));
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        android.widget.LinearLayout lay = new android.widget.LinearLayout(a);
        lay.setPadding(Ui.dp(a, 18), Ui.dp(a, 8), Ui.dp(a, 18), 0);
        lay.addView(e, new android.widget.LinearLayout.LayoutParams(-1, -2));
        final AlertDialog dlg = new AlertDialog.Builder(a).setTitle("\uD83D\uDD0D " + T.t("\u05D7\u05D9\u05E4\u05D5\u05E9 \u05DE\u05E7\u05D5\u05DD")).setView(lay)
                .setPositiveButton(T.t("\u05D7\u05E4\u05E9"), null)
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).create();
        final Runnable go = () -> {
            final String q = e.getText().toString().trim();
            if (q.isEmpty()) return;
            dlg.dismiss();
            Toast.makeText(a, T.t("\u05DE\u05D7\u05E4\u05E9\u2026"), Toast.LENGTH_SHORT).show();
            PlaceFind.list(a, q, ps -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (ps.length() == 0) { Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05DE\u05E7\u05D5\u05DD \u05DB\u05D6\u05D4"), Toast.LENGTH_LONG).show(); search(a, cb); return; }
                String[] rows = new String[ps.length() + 1];
                for (int i = 0; i < ps.length(); i++) {
                    org.json.JSONObject p = ps.optJSONObject(i);
                    int d = p.optInt("dist", -1);
                    String far = d < 0 ? "" : d < 1000 ? " \u00B7 " + d + T.t(" \u05DE\u05D8\u05E8") : " \u00B7 " + String.format(Locale.US, "%.1f", d / 1000f) + T.t(" \u05E7\"\u05DE");
                    String ad = p.optString("address");
                    rows[i] = p.optString("name") + far + (ad.isEmpty() || ad.equals(p.optString("name")) ? "" : "\n" + ad);
                }
                rows[ps.length()] = "\uD83D\uDD0D " + T.t("\u05D7\u05D9\u05E4\u05D5\u05E9 \u05D0\u05D7\u05E8\u2026");
                new AlertDialog.Builder(a).setTitle("\uD83D\uDCCD " + q).setItems(rows, (d2, w) -> {
                    if (w >= ps.length()) { search(a, cb); return; }
                    org.json.JSONObject p = ps.optJSONObject(w);
                    String n = p.optString("name");
                    nameAndRadius(a, n.isEmpty() ? q : n, p.optDouble("lat"), p.optDouble("lng"), cb);
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
            });
        };
        e.setOnEditorActionListener((v, act, ev) -> { go.run(); return true; });
        dlg.setOnShowListener(d -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> go.run()));
        if (dlg.getWindow() != null) dlg.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dlg.show();
        e.requestFocus();
    }

    private static void current(final Activity a, final Picked cb) {
        Toast.makeText(a, T.t("\u05DE\u05D0\u05EA\u05E8 \u05DE\u05D9\u05E7\u05D5\u05DD\u2026"), Toast.LENGTH_SHORT).show();
        try {
            LocationServices.getFusedLocationProviderClient(a).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                    .addOnSuccessListener(loc -> {
                        if (loc == null) {
                            Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05DE\u05D9\u05E7\u05D5\u05DD. \u05D5\u05D3\u05D0 \u05E9\u05D4-GPS \u05E4\u05D5\u05E2\u05DC"), Toast.LENGTH_LONG).show();
                            return;
                        }
                        nameAndRadius(a, T.t("\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05E9\u05E0\u05E9\u05DE\u05E8"), loc.getLatitude(), loc.getLongitude(), cb);
                    })
                    .addOnFailureListener(e -> Toast.makeText(a, T.t("\u05D0\u05D9\u05EA\u05D5\u05E8 \u05E0\u05DB\u05E9\u05DC: ") + e.getMessage(), Toast.LENGTH_LONG).show());
        } catch (SecurityException e) {
            Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD"), Toast.LENGTH_SHORT).show();
        }
    }

    private static void typed(final Activity a, final Picked cb) {
        final EditText e = new EditText(a);
        e.setHint(T.t("\u05E8\u05D7\u05D5\u05D1, \u05DE\u05E1\u05E4\u05E8, \u05E2\u05D9\u05E8"));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS);
        new AlertDialog.Builder(a).setTitle(T.t("\u05DB\u05EA\u05D5\u05D1\u05EA")).setView(e)
                .setPositiveButton(T.t("\u05D7\u05E4\u05E9"), (d, w) -> {
                    String s = e.getText().toString().trim();
                    if (!s.isEmpty()) geocode(a, s, cb);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    /** "lat,lng" anywhere in the text (a GPS pin, a maps link, "32.43,34.92 near the pool"), else null. */
    static double[] findCoords(String s) {
        if (s == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(-?\\d{1,2}\\.\\d{3,})\\s*,\\s*(-?\\d{1,3}\\.\\d{3,})").matcher(s);
        if (!m.find()) return null;
        try {
            double lat = Double.parseDouble(m.group(1)), lng = Double.parseDouble(m.group(2));
            if (Math.abs(lat) > 90 || Math.abs(lng) > 180) return null;
            return new double[]{lat, lng};
        } catch (Exception e) {
            return null;
        }
    }

    private static void geocode(final Activity a, final String address, final Picked cb) {
        geocode(a, address, "", cb);
    }

    private static void geocode(final Activity a, final String address, final String label, final Picked cb) {
        // Coordinates (the client sent their location): no address lookup needed.
        double[] ll = findCoords(address);
        if (ll != null) {
            nameAndRadius(a, label.isEmpty() ? String.format(java.util.Locale.US, "%.5f,%.5f", ll[0], ll[1]) : label, ll[0], ll[1], cb);
            return;
        }
        Toast.makeText(a, T.t("\u05DE\u05D7\u05E4\u05E9 \u05D0\u05EA \u05D4\u05DB\u05EA\u05D5\u05D1\u05EA\u2026"), Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Address found = null;
            String err = null;
            try {
                List<Address> r = new Geocoder(a, new Locale("he", "IL")).getFromLocationName(address, 1);
                if (r != null && !r.isEmpty()) found = r.get(0);
            } catch (Exception e) {
                err = e.getMessage();
            }
            final Address f = found;
            final String er = err;
            a.runOnUiThread(() -> {
                if (f == null) {
                    Toast.makeText(a, T.t("\u05D4\u05DB\u05EA\u05D5\u05D1\u05EA \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4") + (er == null ? "" : ": " + er), Toast.LENGTH_LONG).show();
                    return;
                }
                nameAndRadius(a, address, f.getLatitude(), f.getLongitude(), cb);
            });
        }).start();
    }

    private static void nameAndRadius(final Activity a, final String name, final double lat, final double lng, final Picked cb) {
        String[] r = new String[RADII.length];
        for (int i = 0; i < RADII.length; i++) r[i] = T.t("\u05D1\u05E8\u05D3\u05D9\u05D5\u05E1 ") + (RADII[i] >= 1000 ? RADII[i] / 1000 + T.t(" \u05E7\"\u05DE") : RADII[i] + T.t(" \u05DE\u05D8\u05E8"));
        new AlertDialog.Builder(a).setTitle("\uD83D\uDCCD " + name).setItems(r, (d, w) -> {
            cb.on(name, lat, lng, RADII[w]);
            ensureBackground(a);
        }).show();
    }

    // ------------------------------------------------------------------ several places on a map

    static final int REQ_MAP = 93;
    private static Picked pendingMap;

    static void map(Activity a, Picked cb) {
        pendingMap = cb;
        a.startActivityForResult(new Intent(a, PlacePickerActivity.class).putExtra("multi", true)
                .putExtra("client", T.t("\u05DE\u05E7\u05D5\u05DE\u05D5\u05EA \u05DC\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA")), REQ_MAP);
    }

    /** From the activity's onActivityResult: one name (numbered when several) and one radius for the points. */
    static boolean onMapResult(final Activity a, int req, int res, Intent data) {
        if (req != REQ_MAP) return false;
        final Picked cb = pendingMap;
        pendingMap = null;
        if (res != Activity.RESULT_OK || data == null || cb == null) return true;
        final double[] la = data.getDoubleArrayExtra("lats"), lo = data.getDoubleArrayExtra("lngs");
        if (la == null || lo == null || la.length == 0) return true;
        final EditText name = new EditText(a);
        name.setSingleLine(true);
        name.setText(la.length == 1 ? "" : T.t("\u05E0\u05E7\u05D5\u05D3\u05D4"));
        name.setHint(T.t("\u05E9\u05DD \u05D4\u05DE\u05E7\u05D5\u05DD (\u05DC\u05DE\u05E9\u05DC: \u05DE\u05D7\u05E1\u05DF, \u05D7\u05D3\u05E8 \u05E9\u05E8\u05EA\u05D9\u05DD)"));
        android.widget.LinearLayout lay = new android.widget.LinearLayout(a);
        lay.setPadding(Ui.dp(a, 18), Ui.dp(a, 8), Ui.dp(a, 18), 0);
        lay.addView(name, new android.widget.LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(a)
                .setTitle("\uD83D\uDCCD " + (la.length == 1 ? T.t("\u05E9\u05DD \u05D4\u05DE\u05E7\u05D5\u05DD") : la.length + T.t(" \u05DE\u05E7\u05D5\u05DE\u05D5\u05EA \u2013 \u05E9\u05DD (\u05D9\u05DE\u05D5\u05E1\u05E4\u05E8)")))
                .setView(lay)
                .setPositiveButton(T.t("\u05D4\u05DE\u05E9\u05DA"), (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) n = T.t("\u05E0\u05E7\u05D5\u05D3\u05D4 \u05D1\u05DE\u05E4\u05D4");
                    final String base = n;
                    String[] r = new String[RADII.length];
                    for (int i = 0; i < RADII.length; i++) r[i] = T.t("\u05D1\u05E8\u05D3\u05D9\u05D5\u05E1 ") + (RADII[i] >= 1000 ? RADII[i] / 1000 + T.t(" \u05E7\"\u05DE") : RADII[i] + T.t(" \u05DE\u05D8\u05E8"));
                    new AlertDialog.Builder(a).setTitle("\uD83D\uDCCD " + base).setItems(r, (d2, w2) -> {
                        for (int i = 0; i < la.length; i++) cb.on(la.length == 1 ? base : base + " " + (i + 1), la[i], lo[i], RADII[w2]);
                        ensureBackground(a);
                    }).show();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
        return true;
    }

    // ------------------------------------------------------------------ a place from Google Maps

    static Picked pendingG;
    static String sharedG;
    /** A place (name, address, point) for the calendar: from Google Maps without a reminder radius. */
    interface PlaceCb { void on(String name, String address, double lat, double lng); }
    static PlaceCb pendingPlace;
    /** The screen that waits for the place (Share -> On IT brings it back to the front). */
    static Class<?> returnTo;

    /** Opens Google Maps; the place comes back by "Share \u2192 On IT" or a copied link (see resume). */
    static void gmaps(final Activity a, final Picked cb) {
        openMaps(a, () -> { pendingG = cb; pendingPlace = null; });
    }

    static void gmapsPlace(final Activity a, final PlaceCb cb) {
        openMaps(a, () -> { pendingPlace = cb; pendingG = null; });
    }

    private static void openMaps(final Activity a, final Runnable arm) {
        new AlertDialog.Builder(a)
                .setTitle("\uD83E\uDDED " + T.t("\u05DE\u05E7\u05D5\u05DD \u05DE\u05EA\u05D5\u05DA Google Maps"))
                .setMessage(T.t("\u05D1-Google Maps: \u05D7\u05E4\u05E9 \u05D0\u05D5 \u05D1\u05D7\u05E8 \u05D0\u05EA \u05D4\u05DE\u05E7\u05D5\u05DD \u2190 \"\u05E9\u05D9\u05EA\u05D5\u05E3\" \u2190 On IT.\n\u05D0\u05E4\u05E9\u05E8 \u05D2\u05DD \"\u05D4\u05E2\u05EA\u05E7\u05EA \u05E7\u05D9\u05E9\u05D5\u05E8\" \u05D5\u05DC\u05D7\u05D6\u05D5\u05E8 \u05DC\u05DB\u05D0\u05DF \u2013 \u05D4\u05E7\u05D9\u05E9\u05D5\u05E8 \u05D9\u05D5\u05D3\u05D1\u05E7 \u05DC\u05D1\u05D3.\n\n\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D7\u05D6\u05D5\u05E8 \u05E2\u05DC \u05D6\u05D4 \u05DB\u05D3\u05D9 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05E2\u05D5\u05D3 \u05DE\u05E7\u05D5\u05DE\u05D5\u05EA."))
                .setPositiveButton(T.t("\u05E4\u05EA\u05D7 \u05D0\u05EA Google Maps"), (d, w) -> {
                    arm.run();
                    sharedG = null;
                    clipBefore = clipText(a);   // an older copied link is not the place chosen now
                    returnTo = a.getClass();
                    Intent i = a.getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps");
                    if (i == null) i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/maps"));
                    try { a.startActivity(i); } catch (Exception e) { pendingG = null; pendingPlace = null; Toast.makeText(a, T.t("Google Maps \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0"), Toast.LENGTH_SHORT).show(); }
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    /** First lines Google Maps puts before a pin that are not the place's name. */
    private static final java.util.regex.Pattern GENERIC = java.util.regex.Pattern.compile(
            "(?i)shared location|dropped pin|my location|your location|location|google maps|\u05DE\u05D9\u05E7\u05D5\u05DD \u05DE\u05E9\u05D5\u05EA\u05E3|\u05DE\u05D9\u05E7\u05D5\u05DD \u05E9\u05E9\u05D5\u05EA\u05E3|\u05DE\u05D9\u05E7\u05D5\u05DD \u05E9\u05D9\u05EA\u05D5\u05E3|\u05E1\u05D9\u05DB\u05D4 \u05E9\u05D4\u05D5\u05E6\u05D1\u05D4|\u05E1\u05D9\u05DB\u05D4|\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05E9\u05DC\u05D9|\u05DE\u05D9\u05E7\u05D5\u05DD");

    static boolean waiting() { return pendingG != null || pendingPlace != null; }

    static boolean isMapsText(String s) {
        if (s == null) return false;
        String l = s.toLowerCase(Locale.ROOT);
        return l.contains("maps.app.goo.gl") || l.contains("goo.gl/maps") || l.contains("google.com/maps") || l.contains("maps.google.") || l.contains("g.co/kgs")
                || l.contains("google.co.il/maps") || l.contains("goo.gl/");
    }

    /** From onResume, after Google Maps: the shared text, else the copied link (or a field to paste it). */
    static void resume(final Activity a) {
        if (!waiting()) return;
        final Picked cb = pendingG;
        final PlaceCb pc = pendingPlace;
        pendingG = null;
        pendingPlace = null;
        if (sharedG != null) {
            String s = sharedG;
            sharedG = null;
            deliver(a, s, cb, pc);
            return;
        }
        fromClip(a, cb, pc, 0);
    }

    private static String clipBefore = "";

    private static String clipText(Activity a) {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(a);
                if (t != null) return t.toString();
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return "";
    }

    /** The copied link. Android gives the clipboard only once the app's window has the focus - right at onResume
     *  it still reads empty - so it is read again a moment later before asking to paste the link by hand. */
    private static void fromClip(final Activity a, final Picked cb, final PlaceCb pc, final int tryNo) {
        if (a.isFinishing() || a.isDestroyed()) return;
        final String clip = clipText(a);
        if (isMapsText(clip) && !clip.equals(clipBefore)) { deliver(a, clip, cb, pc); return; }
        if (tryNo < 2) {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> fromClip(a, cb, pc, tryNo + 1), 350);
            return;
        }
        final EditText e = new EditText(a);
        e.setHint(T.t("\u05D4\u05D3\u05D1\u05E7 \u05DB\u05D0\u05DF \u05D0\u05EA \u05D4\u05E7\u05D9\u05E9\u05D5\u05E8 \u05DE-Google Maps"));
        if (isMapsText(clip)) e.setText(clip);   // the link copied before Google Maps was opened: one tap to use it
        new AlertDialog.Builder(a).setTitle("\uD83E\uDDED " + T.t("\u05E7\u05D9\u05E9\u05D5\u05E8 \u05DE-Google Maps")).setView(e)
                .setPositiveButton(T.t("\u05D4\u05D5\u05E1\u05E3"), (d, w) -> {
                    String s = e.getText().toString().trim();
                    if (!s.isEmpty()) deliver(a, s, cb, pc);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private static void deliver(Activity a, String text, Picked cb, PlaceCb pc) {
        if (pc != null) resolve(a, text, pc);
        else if (cb != null) fromMaps(a, text, cb);
    }

    /** "Name\nAddress\nhttps://maps.app.goo.gl/\u2026": coordinates from the link, else the name/address is looked up. */
    static void fromMaps(final Activity a, final String text, final Picked cb) {
        resolve(a, text, (name, address, lat, lng) ->
                nameAndRadius(a, !name.isEmpty() ? name : !address.isEmpty() ? address : T.t("\u05DE\u05E7\u05D5\u05DD \u05DE-Google Maps"), lat, lng, cb));
    }

    /** The place in a Google Maps link / shared text: on the phone first (link + geocoder), then the team server
     *  (follows the short link, reads the page, Google Places / OpenStreetMap). */
    static void resolve(final Activity a, final String text, final PlaceCb cb) {
        final List<String> lines = new java.util.ArrayList<>();
        for (String line : text.split("\n")) {
            String l = line.replaceAll("https?://\\S+", "").trim();
            if (!l.isEmpty() && !GENERIC.matcher(l).matches()) lines.add(l);
        }
        final String name = lines.isEmpty() ? "" : lines.get(0);
        final String address = lines.size() > 1 ? android.text.TextUtils.join(", ", lines.subList(1, lines.size())) : "";
        Toast.makeText(a, T.t("\u05E7\u05D5\u05E8\u05D0 \u05D0\u05EA \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD\u2026"), Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            double[] ll = Place.parse(text);
            if (ll == null && !lines.isEmpty() && !Sync.on()) {
                try {
                    List<Address> r = new Geocoder(a, new Locale("he", "IL")).getFromLocationName(android.text.TextUtils.join(", ", lines), 1);
                    if (r != null && !r.isEmpty()) ll = new double[]{r.get(0).getLatitude(), r.get(0).getLongitude()};
                } catch (Exception ignored) { Err.log(ignored); }
            }
            final double[] f = ll;
            a.runOnUiThread(() -> {
                // a real name in the shared text: done here; a bare pin ("Shared location"): the server finds the name
                if (f != null && (!name.isEmpty() || !Sync.on())) { cb.on(name, address, f[0], f[1]); return; }
                if (!Sync.on()) { Toast.makeText(a, T.t("\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9 \u05DC\u05E7\u05E8\u05D5\u05D0 \u05DE\u05D9\u05E7\u05D5\u05DD \u05DE\u05D4\u05E7\u05D9\u05E9\u05D5\u05E8"), Toast.LENGTH_LONG).show(); return; }
                server(a, text, cb, f, name, address);
            });
        }).start();
    }

    private static void server(final Activity a, String text, final PlaceCb cb, final double[] had, final String hadName, final String hadAddr) {
        final boolean[] over = {false};   // answered, failed or timed out: only once
        final Runnable fail = () -> {
            if (over[0]) return;
            over[0] = true;
            if (had != null) cb.on(hadName, hadAddr, had[0], had[1]);   // the server could not help: keep what the phone read
            else Toast.makeText(a, T.t("\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9 \u05DC\u05E7\u05E8\u05D5\u05D0 \u05DE\u05D9\u05E7\u05D5\u05DD \u05DE\u05D4\u05E7\u05D9\u05E9\u05D5\u05E8"), Toast.LENGTH_LONG).show();
        };
        try {
            java.util.Map<String, Object> m = new java.util.HashMap<>();
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(fail, 15000);   // no answer (no network / server busy)
            m.put("kind", "maplink");
            m.put("text", text.length() > 900 ? text.substring(0, 900) : text);
            m.put("lang", T.lang());
            m.put("by", Cloud.user().getUid());
            m.put("at", System.currentTimeMillis());
            Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
                final com.google.firebase.firestore.ListenerRegistration[] l = new com.google.firebase.firestore.ListenerRegistration[1];
                l[0] = ref.addSnapshotListener((d, e) -> {
                    if (d == null || d.getString("status") == null) return;
                    if (l[0] != null) l[0].remove();
                    if (over[0]) return;
                    Object p = d.get("place");
                    if (!"done".equals(d.getString("status")) || !(p instanceof java.util.Map)) { fail.run(); return; }
                    over[0] = true;
                    java.util.Map<?, ?> x = (java.util.Map<?, ?>) p;
                    double la = ((Number) x.get("lat")).doubleValue(), lo = ((Number) x.get("lng")).doubleValue();
                    cb.on(String.valueOf(x.get("name") == null ? "" : x.get("name")), String.valueOf(x.get("address") == null ? "" : x.get("address")), la, lo);
                });
            }).addOnFailureListener(e -> fail.run());
        } catch (Exception e) {
            fail.run();
        }
    }

    /** Android needs "Allow all the time" for reminders while the app is closed. */
    static void ensureBackground(final Activity a) {
        if (backgroundGranted(a)) return;
        if (BuildConfig.PLAY) {   // background location is not in the Google Play edition yet: say so instead of asking
            new AlertDialog.Builder(a).setTitle("\uD83D\uDCCD").setMessage(T.t("\u05D1\u05D2\u05E8\u05E1\u05EA Google Play \u05D0\u05D9\u05DF \u05E2\u05D3\u05D9\u05D9\u05DF \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05E8\u05E7\u05E2: \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DC\u05E4\u05D9 \u05DE\u05E7\u05D5\u05DD \u05DC\u05D0 \u05EA\u05E7\u05E4\u05D5\u05E5 \u05DB\u05E9\u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E1\u05D2\u05D5\u05E8\u05D4. \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05D2\u05DD \u05E9\u05E2\u05D4."))
                    .setPositiveButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
            return;
        }
        new AlertDialog.Builder(a)
                .setTitle(T.t("\u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05E8\u05E7\u05E2"))
                .setMessage(T.t("\u05DB\u05D3\u05D9 \u05E9\u05D4\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05EA\u05E2\u05D1\u05D5\u05D3 \u05D2\u05DD \u05DB\u05E9\u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E1\u05D2\u05D5\u05E8\u05D4, \u05D1\u05D7\u05E8 \u05D1\u05DE\u05E1\u05DA \u05D4\u05D1\u05D0 \"\u05D0\u05E4\u05E9\u05E8 \u05DB\u05DC \u05D4\u05D6\u05DE\u05DF\" (Allow all the time)."))
                .setPositiveButton(T.t("\u05D4\u05DE\u05E9\u05DA"), (d, w) -> a.requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, REQ_BACKGROUND))
                .setNegativeButton(T.t("\u05DC\u05D0 \u05E2\u05DB\u05E9\u05D9\u05D5"), null)
                .show();
    }

    static String clientAddress(Context c, String client) {
        try {
            ClientStore s = Data.get(c);
            for (int r = 0; r < s.rows.size(); r++) if (s.name(r).equalsIgnoreCase(client)) return Nav.address(c, s, r);
        } catch (Exception ignored) { Err.log(ignored); }
        return "";
    }
}
