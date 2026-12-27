package com.clientcaller.app;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.firebase.firestore.ListenerRegistration;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A place said by name or kind ("\u05E1\u05D5\u05E4\u05E8", "\u05E9\u05D5\u05E4\u05E8\u05E1\u05DC \u05E8\u05E2\u05E0\u05E0\u05D4", "\u05D1\u05D9\u05EA \u05D7\u05D5\u05DC\u05D9\u05DD \u05DE\u05D0\u05D9\u05E8") -> the nearest match to where I am. */
final class PlaceFind {
    private PlaceFind() { }

    interface Cb { void on(JSONObject place); }   // {name, address, lat, lng} or null

    static void find(final Context c0, final String q, final Cb cb) {
        final Context c = c0.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final Cb done = p -> main.post(() -> cb.on(p));
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            search(c, q, null, done);
            return;
        }
        try {
            LocationServices.getFusedLocationProviderClient(c).getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                    .addOnSuccessListener(l -> search(c, q, l, done))
                    .addOnFailureListener(e -> search(c, q, null, done));
        } catch (SecurityException e) {
            search(c, q, null, done);
        }
    }

    private static void search(final Context c, final String q, final Location me, final Cb done) {
        if (me != null && Sync.on() && Cloud.user() != null) {
            // Google Places (or OpenStreetMap) through the server, around me
            try {
                Map<String, Object> m = new HashMap<>();
                m.put("kind", "places");
                m.put("text", q);
                m.put("q", q);
                m.put("type", "");
                m.put("lat", me.getLatitude());
                m.put("lng", me.getLongitude());
                m.put("radius", 15000);
                m.put("lang", T.lang());
                m.put("by", Cloud.user().getUid());
                m.put("at", System.currentTimeMillis());
                Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
                    final ListenerRegistration[] l = new ListenerRegistration[1];
                    l[0] = ref.addSnapshotListener((d, e) -> {
                        if (d == null || d.getString("status") == null) return;
                        if (l[0] != null) l[0].remove();
                        JSONObject best = null;
                        try {
                            Object ps = JSONObject.wrap(d.get("places"));
                            if (ps instanceof JSONArray) best = nearest((JSONArray) ps, me);
                        } catch (Exception ignored) { Err.log(ignored); }
                        if (best != null) done.on(best);
                        else new Thread(() -> done.on(local(c, q, me))).start();
                    });
                }).addOnFailureListener(e -> new Thread(() -> done.on(local(c, q, me))).start());
                return;
            } catch (Exception ignored) { Err.log(ignored); }
        }
        new Thread(() -> done.on(local(c, q, me))).start();
    }

    interface ListCb { void on(JSONArray places); }   // [{name, address, lat, lng, dist (metres, -1 = unknown)}], nearest first

    /** All the matches (up to 8), nearest first - for a list to choose from. */
    static void list(final Context c0, final String q, final ListCb cb) {
        final Context c = c0.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final boolean[] over = {false};
        final ListCb done = a -> main.post(() -> { if (over[0]) return; over[0] = true; cb.on(a == null ? new JSONArray() : a); });
        final Location[] at = {null};
        final Runnable go = () -> {
            final Location me = at[0];
            final Runnable phone = () -> new Thread(() -> done.on(localAll(c, q, me))).start();
            if (me != null && Sync.on() && Cloud.user() != null) {
                try {
                    Map<String, Object> m = new HashMap<>();
                    m.put("kind", "places");
                    m.put("text", q);
                    m.put("q", q);
                    m.put("type", "");
                    m.put("lat", me.getLatitude());
                    m.put("lng", me.getLongitude());
                    m.put("radius", 15000);
                    m.put("lang", T.lang());
                    m.put("by", Cloud.user().getUid());
                    m.put("at", System.currentTimeMillis());
                    final boolean[] answered = {false};
                    main.postDelayed(() -> { if (!answered[0]) { answered[0] = true; phone.run(); } }, 12000);   // the server is silent: the phone's own search
                    Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
                        final ListenerRegistration[] l = new ListenerRegistration[1];
                        l[0] = ref.addSnapshotListener((d, e) -> {
                            if (d == null || d.getString("status") == null) return;
                            if (l[0] != null) l[0].remove();
                            if (answered[0]) return;
                            answered[0] = true;
                            JSONArray got = null;
                            try {
                                Object ps = JSONObject.wrap(d.get("places"));
                                if (ps instanceof JSONArray) got = sorted((JSONArray) ps, me);
                            } catch (Exception ignored) { Err.log(ignored); }
                            if (got != null && got.length() > 0) done.on(got);
                            else phone.run();
                        });
                    }).addOnFailureListener(e -> { if (!answered[0]) { answered[0] = true; phone.run(); } });
                    return;
                } catch (Exception ignored) { Err.log(ignored); }
            }
            phone.run();
        };
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) { go.run(); return; }
        try {
            LocationServices.getFusedLocationProviderClient(c).getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                    .addOnSuccessListener(l -> { at[0] = l; go.run(); })
                    .addOnFailureListener(e -> go.run());
        } catch (SecurityException e) {
            go.run();
        }
    }

    /** Up to 8 places with a point, nearest to me first, each with "dist" in metres (-1 without my location). */
    private static JSONArray sorted(JSONArray a, Location me) {
        java.util.List<JSONObject> l = new java.util.ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject p = a.optJSONObject(i);
            if (p == null || (p.optDouble("lat", 0) == 0 && p.optDouble("lng", 0) == 0)) continue;
            try {
                float[] d = {-1};
                if (me != null) Location.distanceBetween(me.getLatitude(), me.getLongitude(), p.optDouble("lat"), p.optDouble("lng"), d);
                l.add(new JSONObject().put("name", p.optString("name")).put("address", p.optString("address"))
                        .put("lat", p.optDouble("lat")).put("lng", p.optDouble("lng")).put("dist", (int) d[0]));
            } catch (Exception ignored) { Err.log(ignored); }
        }
        if (me != null) java.util.Collections.sort(l, (x, y) -> Integer.compare(x.optInt("dist"), y.optInt("dist")));
        JSONArray out = new JSONArray();
        for (int i = 0; i < l.size() && i < 8; i++) out.put(l.get(i));
        return out;
    }

    /** Without the team cloud: the phone's geocoder around me, then OpenStreetMap. */
    private static JSONArray localAll(Context c, String q, Location me) {
        try {
            Geocoder g = new Geocoder(c, new Locale(T.lang(), "IL"));
            List<Address> r = me != null
                    ? g.getFromLocationName(q, 8, me.getLatitude() - 0.3, me.getLongitude() - 0.3, me.getLatitude() + 0.3, me.getLongitude() + 0.3)
                    : null;
            if (r == null || r.isEmpty()) r = g.getFromLocationName(q, 8);
            if (r != null && !r.isEmpty()) {
                JSONArray a = new JSONArray();
                for (Address x : r) {
                    String line = x.getMaxAddressLineIndex() >= 0 ? x.getAddressLine(0) : q;
                    String name = x.getFeatureName() != null && !x.getFeatureName().matches("\\d+") ? x.getFeatureName() : q;
                    a.put(new JSONObject().put("name", name).put("address", line).put("lat", x.getLatitude()).put("lng", x.getLongitude()));
                }
                JSONArray s = sorted(a, me);
                if (s.length() > 0) return s;
            }
        } catch (Exception ignored) { Err.log(ignored); }
        try {
            String box = me == null ? "" : "&viewbox=" + (me.getLongitude() - 0.3) + "," + (me.getLatitude() + 0.3) + "," + (me.getLongitude() + 0.3) + "," + (me.getLatitude() - 0.3) + "&bounded=1";
            HttpURLConnection h = (HttpURLConnection) new URL("https://nominatim.openstreetmap.org/search?format=json&limit=8&countrycodes=il&accept-language=" + T.lang()
                    + box + "&q=" + URLEncoder.encode(q, "UTF-8")).openConnection();
            h.setRequestProperty("User-Agent", "OnIT/1.0 (Android)");
            h.setConnectTimeout(15000);
            h.setReadTimeout(20000);
            StringBuilder sb = new StringBuilder();
            try (InputStream in = h.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n, "UTF-8"));
            }
            JSONArray j = new JSONArray(sb.toString()), a = new JSONArray();
            for (int i = 0; i < j.length(); i++) {
                JSONObject x = j.getJSONObject(i);
                String dn = x.optString("display_name");
                String name = x.optString("name", "");
                if (name.isEmpty()) name = dn.contains(",") ? dn.substring(0, dn.indexOf(',')) : q;
                a.put(new JSONObject().put("name", name).put("address", dn).put("lat", x.optDouble("lat")).put("lng", x.optDouble("lon")));
            }
            return sorted(a, me);
        } catch (Exception e) {
            Err.log(e);
            return new JSONArray();
        }
    }

    private static JSONObject nearest(JSONArray a, Location me) {
        JSONObject best = null;
        float bd = Float.MAX_VALUE;
        for (int i = 0; i < a.length(); i++) {
            JSONObject p = a.optJSONObject(i);
            if (p == null || (p.optDouble("lat", 0) == 0 && p.optDouble("lng", 0) == 0)) continue;
            float[] d = new float[1];
            if (me != null) Location.distanceBetween(me.getLatitude(), me.getLongitude(), p.optDouble("lat"), p.optDouble("lng"), d);
            if (best == null || d[0] < bd) { best = p; bd = d[0]; }
            if (me == null) break;
        }
        if (best == null) return null;
        try {
            return new JSONObject().put("name", best.optString("name")).put("address", best.optString("address"))
                    .put("lat", best.optDouble("lat")).put("lng", best.optDouble("lng"));
        } catch (Exception e) { return null; }
    }

    /** Without the team cloud: the phone's geocoder around me, then OpenStreetMap. */
    private static JSONObject local(Context c, String q, Location me) {
        try {
            Geocoder g = new Geocoder(c, new Locale(T.lang(), "IL"));
            List<Address> r = me != null
                    ? g.getFromLocationName(q, 8, me.getLatitude() - 0.3, me.getLongitude() - 0.3, me.getLatitude() + 0.3, me.getLongitude() + 0.3)
                    : null;
            if (r == null || r.isEmpty()) r = g.getFromLocationName(q, 8);
            if (r != null && !r.isEmpty()) {
                JSONArray a = new JSONArray();
                for (Address x : r) {
                    String line = x.getMaxAddressLineIndex() >= 0 ? x.getAddressLine(0) : q;
                    String name = x.getFeatureName() != null && !x.getFeatureName().matches("\\d+") ? x.getFeatureName() : q;
                    a.put(new JSONObject().put("name", name).put("address", line).put("lat", x.getLatitude()).put("lng", x.getLongitude()));
                }
                JSONObject b = nearest(a, me);
                if (b != null) return b;
            }
        } catch (Exception ignored) { Err.log(ignored); }
        try {
            String box = me == null ? "" : "&viewbox=" + (me.getLongitude() - 0.3) + "," + (me.getLatitude() + 0.3) + "," + (me.getLongitude() + 0.3) + "," + (me.getLatitude() - 0.3) + "&bounded=1";
            HttpURLConnection h = (HttpURLConnection) new URL("https://nominatim.openstreetmap.org/search?format=json&limit=8&countrycodes=il&accept-language=" + T.lang()
                    + box + "&q=" + URLEncoder.encode(q, "UTF-8")).openConnection();
            h.setRequestProperty("User-Agent", "OnIT/1.0 (Android)");
            h.setConnectTimeout(15000);
            h.setReadTimeout(20000);
            StringBuilder sb = new StringBuilder();
            try (InputStream in = h.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n, "UTF-8"));
            }
            JSONArray j = new JSONArray(sb.toString()), a = new JSONArray();
            for (int i = 0; i < j.length(); i++) {
                JSONObject x = j.getJSONObject(i);
                String dn = x.optString("display_name");
                String name = x.optString("name", "");
                if (name.isEmpty()) name = dn.contains(",") ? dn.substring(0, dn.indexOf(',')) : q;
                a.put(new JSONObject().put("name", name).put("address", dn).put("lat", x.optDouble("lat")).put("lng", x.optDouble("lon")));
            }
            return nearest(a, me);
        } catch (Exception e) {
            return null;
        }
    }
}
