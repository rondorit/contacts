package com.clientcaller.app;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.net.Uri;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import org.json.JSONObject;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * "Time to leave": something at a place and a time (a reminder "\u05DC\u05D0\u05E1\u05D5\u05E3 \u05D0\u05EA \u05D9\u05D5\u05E1\u05D9 \u05DE\u05D1\u05D9\u05EA \u05D4\u05E1\u05E4\u05E8 \u05D1-16:00", a meeting).
 * Before it the app checks the driving time from where the phone is (Google with traffic through the server,
 * else OSRM, else the distance) and notifies when to leave \u2013 with a margin \u2013 and checks again closer to it.
 */
final class LeaveAlert {
    private LeaveAlert() { }

    static final String CHECK = "com.clientcaller.app.LEAVE_CHECK", FIRE = "com.clientcaller.app.LEAVE_FIRE";
    static final long MARGIN = 10 * 60_000L;          // arrive ~10 minutes early (the default; the user can change it)
    static final String KEY_MARGIN = "leave_margin";

    /** Minutes to arrive before: the meeting's own choice (>= 0), else the phone's default (10). */
    static int marginMin(Context c, int own) {
        return pickMargin(own, own >= 0 ? 0 : sp(c).getInt(KEY_MARGIN, (int) (MARGIN / 60_000L)));
    }

    /** Pure (unit-tested): the meeting's own minutes when set (>= 0), else the default; 0..180. */
    static int pickMargin(int own, int def) {
        return Math.max(0, Math.min(180, own >= 0 ? own : def));
    }

    static void setDefaultMargin(Context c, int min) {
        sp(c).edit().putInt(KEY_MARGIN, Math.max(0, Math.min(180, min))).apply();
    }
    private static final long FIRST = 3 * 3600_000L;  // the first check: 3 hours before

    private static SharedPreferences sp(Context c) { return CallLogger.prefs(c); }

    private static PendingIntent pi(Context c, String key, String action) {
        Intent i = new Intent(c, Receiver.class).setAction(action).putExtra("key", key);
        return PendingIntent.getBroadcast(c, (action + key).hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** key "rem_<id>" / "meet_<id>"; at = when to be there; lat/lng or address; title = what. at <= 0 cancels. */
    static void set(Context c, String key, long at, double lat, double lng, String place, String address, String title) {
        set(c, key, at, lat, lng, place, address, title, -1);
    }

    /** marginMin: minutes to arrive before for this one (-1 = the default). */
    static void set(Context c, String key, long at, double lat, double lng, String place, String address, String title, int marginMin) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        am.cancel(pi(c, key, CHECK));
        am.cancel(pi(c, key, FIRE));
        if (at <= System.currentTimeMillis() + 5 * 60_000L || ((lat == 0 && lng == 0) && (address == null || address.trim().isEmpty()))) {
            sp(c).edit().remove("lv_" + key).apply();
            return;
        }
        try {
            JSONObject o = new JSONObject().put("at", at).put("lat", lat).put("lng", lng).put("place", place == null ? "" : place)
                    .put("addr", address == null ? "" : address).put("title", title == null ? "" : title).put("margin", marginMin);
            JSONObject old = null;
            try { old = new JSONObject(sp(c).getString("lv_" + key, "")); } catch (Exception ignored) { Err.log(ignored); }
            if (old != null && old.optLong("at") == at && old.optDouble("lat") == lat && old.optDouble("lng") == lng && old.has("eta")) {
                o.put("eta", old.optLong("eta")).put("src", old.optString("src"));   // same trip: keep the last estimate
            }
            sp(c).edit().putString("lv_" + key, o.toString()).apply();
        } catch (Exception ignored) { Err.log(ignored); }
        long check = Math.max(System.currentTimeMillis() + 15_000L, at - FIRST);
        alarm(c, check, pi(c, key, CHECK));
    }

    static void cancel(Context c, String key) { set(c, key, 0, 0, 0, "", "", ""); }

    private static void alarm(Context c, long when, PendingIntent p) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
    }

    // ------------------------------------------------------------------ the check

    private static void check(Context c, String key) {
        JSONObject o;
        try { o = new JSONObject(sp(c).getString("lv_" + key, "")); } catch (Exception e) { return; }
        long at = o.optLong("at");
        if (at <= System.currentTimeMillis()) return;
        double tl = o.optDouble("lat", 0), tg = o.optDouble("lng", 0);
        if (tl == 0 && tg == 0) {
            double[] ll = Geo.findCoords(o.optString("addr"));
            if (ll == null) ll = geocode(c, o.optString("addr"));
            if (ll == null) return;
            tl = ll[0]; tg = ll[1];
            try { o.put("lat", tl).put("lng", tg); } catch (Exception ignored) { Err.log(ignored); }
        }
        Location me = where(c);
        if (me == null) {
            // no location now: close to the time, warn with the last estimate (or half an hour)
            if (at - System.currentTimeMillis() <= 45 * 60_000L) {
                try { if (!o.has("eta")) o.put("eta", 30 * 60).put("src", "est"); } catch (Exception ignored) { Err.log(ignored); }
                sp(c).edit().putString("lv_" + key, o.toString()).apply();
                fire(c, key);
            } else alarm(c, System.currentTimeMillis() + 15 * 60_000L, pi(c, key, CHECK));
            return;
        }
        float[] d = new float[1];
        Location.distanceBetween(me.getLatitude(), me.getLongitude(), tl, tg, d);
        if (d[0] < 400) { sp(c).edit().remove("lv_" + key).apply(); return; }   // already there
        long[] eta = eta(c, me.getLatitude(), me.getLongitude(), tl, tg, d[0]);
        long leave = at - eta[0] * 1000 - marginMin(c, o.optInt("margin", -1)) * 60_000L;
        try { o.put("eta", eta[0]).put("src", eta[1] == 2 ? "google" : eta[1] == 1 ? "osrm" : "est").put("km", d[0] / 1000.0).put("leave", leave); } catch (Exception ignored) { Err.log(ignored); }
        sp(c).edit().putString("lv_" + key, o.toString()).apply();
        long now = System.currentTimeMillis();
        if (leave - now > 50 * 60_000L) alarm(c, leave - 40 * 60_000L, pi(c, key, CHECK));       // far: check again closer, with the traffic then
        else if (leave - now > 20 * 60_000L) alarm(c, leave - 12 * 60_000L, pi(c, key, CHECK));
        else alarm(c, Math.max(now + 5_000L, leave), pi(c, key, FIRE));
    }

    /** {seconds, source 2 = Google with traffic / 1 = OSRM / 0 = distance} */
    static long[] eta(Context c, double la, double lo, double tl, double tg, float meters) {
        return eta(c, la, lo, tl, tg, meters, true);
    }

    /** Free estimate only (OSRM +25%, else the distance) - no paid Google call. */
    static long[] etaFree(Context c, double la, double lo, double tl, double tg, float meters) {
        return eta(c, la, lo, tl, tg, meters, false);
    }

    static long[] eta(Context c, double la, double lo, double tl, double tg, float meters, boolean google) {
        if (google && Sync.on() && Cloud.user() != null) {
            try {
                Map<String, Object> m = new HashMap<>();
                m.put("kind", "eta");
                m.put("text", "");
                m.put("lat", la); m.put("lng", lo); m.put("tlat", tl); m.put("tlng", tg);
                m.put("by", Cloud.user().getUid());
                m.put("at", System.currentTimeMillis());
                DocumentReference ref = Tasks.await(Cloud.col("aiReq").add(m), 8, TimeUnit.SECONDS);
                for (int i = 0; i < 8; i++) {
                    Thread.sleep(1500);
                    DocumentSnapshot d = Tasks.await(ref.get(), 4, TimeUnit.SECONDS);
                    if ("done".equals(d.getString("status"))) {
                        Number s = (Number) d.get("sec");
                        if (s != null && s.longValue() > 0) return new long[]{s.longValue(), "google".equals(d.getString("source")) ? 2 : 1};
                        break;
                    }
                    if ("error".equals(d.getString("status"))) break;
                }
            } catch (Exception ignored) { Err.log(ignored); }
        }
        try {
            HttpURLConnection h = (HttpURLConnection) new URL("https://router.project-osrm.org/route/v1/driving/" + lo + "," + la + ";" + tg + "," + tl + "?overview=false").openConnection();
            h.setRequestProperty("User-Agent", "OnIT/1.0 (Android)");
            h.setConnectTimeout(10000);
            h.setReadTimeout(15000);
            StringBuilder sb = new StringBuilder();
            try (InputStream in = h.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n, "UTF-8"));
            }
            JSONObject r = new JSONObject(sb.toString()).getJSONArray("routes").getJSONObject(0);
            return new long[]{Math.round(r.getDouble("duration") * 1.25), 1};   // no traffic: +25%
        } catch (Exception ignored) { Err.log(ignored); }
        double km = meters / 1000.0 * 1.35;
        return new long[]{Math.round(km / 45 * 3600) + 180, 0};
    }

    static Location where(Context c) {
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null;
        try {
            Location l = Tasks.await(LocationServices.getFusedLocationProviderClient(c).getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null), 15, TimeUnit.SECONDS);
            if (l != null) return l;
        } catch (Exception ignored) { Err.log(ignored); }
        try {
            return Tasks.await(LocationServices.getFusedLocationProviderClient(c).getLastLocation(), 5, TimeUnit.SECONDS);
        } catch (Exception e) { return null; }
    }

    static double[] geocode(Context c, String a) {
        if (a == null || a.trim().isEmpty()) return null;
        try {
            java.util.List<android.location.Address> r = new android.location.Geocoder(c, new java.util.Locale("he", "IL")).getFromLocationName(a, 1);
            if (r != null && !r.isEmpty()) return new double[]{r.get(0).getLatitude(), r.get(0).getLongitude()};
        } catch (Exception ignored) { Err.log(ignored); }
        return null;
    }

    // ------------------------------------------------------------------ the notification

    private static void fire(Context c, String key) {
        JSONObject o;
        try { o = new JSONObject(sp(c).getString("lv_" + key, "")); } catch (Exception e) { return; }
        sp(c).edit().remove("lv_" + key).apply();
        long at = o.optLong("at");
        if (at <= System.currentTimeMillis()) return;
        long min = Math.max(1, o.optLong("eta") / 60);
        String place = o.optString("place").isEmpty() ? o.optString("addr") : o.optString("place");
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("leave_now", T.t("\u05D6\u05DE\u05DF \u05DC\u05E6\u05D0\u05EA"), NotificationManager.IMPORTANCE_HIGH));
        int nid = 860000 + Math.abs(key.hashCode() % 10000);
        int fl = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        double tl = o.optDouble("lat"), tg = o.optDouble("lng");
        Intent nav = new Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?ll=" + tl + "," + tg + "&navigate=yes")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent goNav = PendingIntent.getActivity(c, nid, nav, fl);
        Intent open = key.startsWith("meet_") ? MeetLeave.open(c, key.substring(5))
                : new Intent(c, RemindersActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent goOpen = PendingIntent.getActivity(c, nid + 1, open, fl);
        String late = System.currentTimeMillis() + o.optLong("eta") * 1000 > at ? " \u26A0\uFE0F " + T.t("\u05DB\u05D1\u05E8 \u05DE\u05D0\u05D7\u05E8\u05D9\u05DD") : "";
        String title = "\uD83D\uDE97 " + T.t("\u05D6\u05DE\u05DF \u05DC\u05E6\u05D0\u05EA") + late + " \u2013 " + o.optString("title");
        String text = "\uD83D\uDCCD " + place + "\n" + T.t("\u05E6\u05E8\u05D9\u05DA \u05DC\u05D4\u05D2\u05D9\u05E2 \u05D1-") + new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(new java.util.Date(at)) + " \u00B7 " + T.t("\u05E0\u05E1\u05D9\u05E2\u05D4 \u05DB-") + min + T.t(" \u05D3\u05E7'")
                + (marginMin(c, o.optInt("margin", -1)) > 0 ? " \u00B7 " + T.t("\u05DE\u05E8\u05D5\u05D5\u05D7 ") + marginMin(c, o.optInt("margin", -1)) + T.t(" \u05D3\u05E7'") : "")
                + ("google".equals(o.optString("src")) ? " (" + T.t("\u05DC\u05E4\u05D9 \u05D4\u05EA\u05E0\u05D5\u05E2\u05D4 \u05E2\u05DB\u05E9\u05D9\u05D5") + ")" : " (" + T.t("\u05D4\u05E2\u05E8\u05DB\u05D4") + ")");
        Notification.Builder b = new Notification.Builder(c, "leave_now")
                .setSmallIcon(android.R.drawable.ic_menu_directions)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(goOpen)
                .setAutoCancel(true)
                .addAction(new Notification.Action.Builder(null, "\uD83E\uDDED Waze", goNav).build());
        if (key.startsWith("meet_"))
            b.addAction(new Notification.Action.Builder(null, "\uD83D\uDCF2 " + T.t("\u05D9\u05E6\u05D0\u05EA\u05D9 \u2013 \u05E9\u05DC\u05D7 \u05E9\u05E2\u05EA \u05D4\u05D2\u05E2\u05D4"), goOpen).build());
        nm.notify(nid, b.build());
    }

    public static class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            final String key = i.getStringExtra("key");
            if (key == null) return;
            final Context ac = c.getApplicationContext();
            if (FIRE.equals(i.getAction())) { fire(ac, key); return; }
            final PendingResult pr = goAsync();
            new Thread(() -> { try { check(ac, key); } catch (Throwable ignored) { Err.log(ignored); } finally { pr.finish(); } }).start();
        }
    }
}
