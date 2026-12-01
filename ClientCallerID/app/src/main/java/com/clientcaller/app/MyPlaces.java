package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import android.widget.EditText;
import android.widget.Toast;

import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.firebase.firestore.SetOptions;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The user's fixed places \u2013 home, work and his own \u2013 for place reminders and meetings.
 * Kept on the phone and, with the team cloud, in users/{uid}.myPlaces (so the web app has them too).
 */
final class MyPlaces {
    private MyPlaces() { }

    static final class P {
        String name = "", address = "";
        double lat, lng;
        boolean has() { return lat != 0 || lng != 0; }
    }

    static final String HOME = "\uD83C\uDFE0 \u05D1\u05D9\u05EA", WORK = "\uD83D\uDCBC \u05E2\u05D1\u05D5\u05D3\u05D4";
    private static final String[] SUGGEST = {HOME, WORK, "\uD83C\uDFE2 \u05DE\u05E9\u05E8\u05D3", "\uD83D\uDCE6 \u05DE\u05D7\u05E1\u05DF", "\uD83C\uDFEB \u05D1\u05D9\u05EA \u05E1\u05E4\u05E8", "\uD83C\uDFCB\uFE0F \u05D7\u05D3\u05E8 \u05DB\u05D5\u05E9\u05E8", "\uD83D\uDC6A \u05D4\u05D5\u05E8\u05D9\u05DD"};

    static List<P> list(Context c) {
        List<P> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(CallLogger.prefs(c).getString("my_places", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                P p = new P();
                p.name = o.optString("n");
                p.address = o.optString("a");
                p.lat = o.optDouble("la");
                p.lng = o.optDouble("lo");
                if (!p.name.isEmpty() && p.has()) out.add(p);
            }
        } catch (Exception ignored) { }
        return out;
    }

    static JSONArray json(List<P> l) {
        JSONArray a = new JSONArray();
        try {
            for (P p : l) a.put(new JSONObject().put("n", p.name).put("a", p.address).put("la", p.lat).put("lo", p.lng));
        } catch (Exception ignored) { }
        return a;
    }

    static void save(Context c, List<P> l) {
        CallLogger.prefs(c).edit().putString("my_places", json(l).toString()).putLong("my_places_at", System.currentTimeMillis()).apply();
        try {
            if (Cloud.user() == null) return;
            List<Map<String, Object>> m = new ArrayList<>();
            for (P p : l) {
                Map<String, Object> x = new HashMap<>();
                x.put("n", p.name);
                x.put("a", p.address);
                x.put("la", p.lat);
                x.put("lo", p.lng);
                m.add(x);
            }
            Map<String, Object> doc = new HashMap<>();
            doc.put("myPlaces", m);
            doc.put("myPlacesAt", System.currentTimeMillis());
            Cloud.db().collection("users").document(Cloud.user().getUid()).set(doc, SetOptions.merge());
        } catch (Throwable ignored) { }
    }

    /** From the cloud (another phone / the web app) when newer than the phone's copy. */
    @SuppressWarnings("unchecked")
    static void fromCloud(Context c, Object places, Long at) {
        try {
            if (!(places instanceof List) || at == null || at <= CallLogger.prefs(c).getLong("my_places_at", 0)) return;
            JSONArray a = new JSONArray();
            for (Object o : (List<Object>) places) if (o instanceof Map) a.put(new JSONObject((Map<String, Object>) o));
            CallLogger.prefs(c).edit().putString("my_places", a.toString()).putLong("my_places_at", at).apply();
        } catch (Exception ignored) { }
    }

    /** Choose a fixed place; "home" / "work" not set yet are offered to set now. */
    static void pick(final Activity a, final Geo.PlaceCb cb) {
        final List<P> l = list(a);
        final List<String> opts = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        for (final P p : l) {
            opts.add(p.name + (p.address.isEmpty() ? "" : "  \u00B7  " + p.address));
            acts.add(() -> cb.on(p.name, p.address, p.lat, p.lng));
        }
        for (final String s : new String[]{HOME, WORK}) {
            boolean have = false;
            for (P p : l) if (p.name.equals(T.t(s)) || p.name.equals(s)) have = true;
            if (!have) { opts.add(T.t(s) + "  \u00B7  " + T.t("\u05DC\u05D4\u05D2\u05D3\u05D9\u05E8 \u05E2\u05DB\u05E9\u05D9\u05D5")); acts.add(() -> add(a, T.t(s), cb)); }
        }
        opts.add("\uFF0B " + T.t("\u05DE\u05E7\u05D5\u05DD \u05E7\u05D1\u05D5\u05E2 \u05D7\u05D3\u05E9")); acts.add(() -> add(a, "", cb));
        if (!l.isEmpty()) { opts.add("\u2699\uFE0F " + T.t("\u05E2\u05E8\u05D9\u05DB\u05D4 / \u05DE\u05D7\u05D9\u05E7\u05D4")); acts.add(() -> manage(a, null)); }
        new AlertDialog.Builder(a).setTitle("\u2B50 " + T.t("\u05DE\u05E7\u05D5\u05DE\u05D5\u05EA \u05E7\u05D1\u05D5\u05E2\u05D9\u05DD"))
                .setItems(opts.toArray(new String[0]), (d, w) -> acts.get(w).run()).show();
    }

    /** Edit / delete the fixed places. */
    static void manage(final Activity a, final Runnable after) {
        final List<P> l = list(a);
        final List<String> opts = new ArrayList<>();
        for (P p : l) opts.add(p.name + (p.address.isEmpty() ? "" : "  \u00B7  " + p.address));
        opts.add("\uFF0B " + T.t("\u05DE\u05E7\u05D5\u05DD \u05E7\u05D1\u05D5\u05E2 \u05D7\u05D3\u05E9"));
        new AlertDialog.Builder(a).setTitle("\u2B50 " + T.t("\u05DE\u05E7\u05D5\u05DE\u05D5\u05EA \u05E7\u05D1\u05D5\u05E2\u05D9\u05DD"))
                .setItems(opts.toArray(new String[0]), (d, w) -> {
                    if (w == l.size()) { add(a, "", (n, ad, la, lo) -> { if (after != null) after.run(); }); return; }
                    final P p = l.get(w);
                    new AlertDialog.Builder(a).setTitle(p.name)
                            .setItems(new String[]{"\uD83D\uDCCD " + T.t("\u05E2\u05D3\u05DB\u05DF \u05DE\u05D9\u05E7\u05D5\u05DD"), "\u270F\uFE0F " + T.t("\u05E9\u05E0\u05D4 \u05E9\u05DD"), "\uD83D\uDDD1 " + T.t("\u05DE\u05D7\u05E7")}, (d2, w2) -> {
                                if (w2 == 0) where(a, p.name, (n, ad, la, lo) -> { p.address = ad; p.lat = la; p.lng = lo; save(a, l); if (after != null) after.run(); });
                                else if (w2 == 1) {
                                    final EditText e = new EditText(a);
                                    e.setText(p.name);
                                    new AlertDialog.Builder(a).setView(e).setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d3, w3) -> {
                                        String n = e.getText().toString().trim();
                                        if (!n.isEmpty()) { p.name = n; save(a, l); if (after != null) after.run(); }
                                    }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
                                } else { l.remove(p); save(a, l); if (after != null) after.run(); }
                            }).show();
                })
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
    }

    /** A new fixed place: a name (or a suggestion), then where it is. */
    static void add(final Activity a, String name, final Geo.PlaceCb cb) {
        if (!name.isEmpty()) { addAt(a, name, cb); return; }
        final List<P> l = list(a);
        final List<String> sug = new ArrayList<>();
        for (String s : SUGGEST) {
            boolean have = false;
            for (P p : l) if (p.name.equals(T.t(s))) have = true;
            if (!have) sug.add(T.t(s));
        }
        sug.add("\u270D\uFE0F " + T.t("\u05E9\u05DD \u05D0\u05D7\u05E8\u2026"));
        new AlertDialog.Builder(a).setTitle("\uFF0B " + T.t("\u05DE\u05E7\u05D5\u05DD \u05E7\u05D1\u05D5\u05E2 \u05D7\u05D3\u05E9")).setItems(sug.toArray(new String[0]), (d, w) -> {
            if (w < sug.size() - 1) { addAt(a, sug.get(w), cb); return; }
            final EditText e = new EditText(a);
            e.setHint(T.t("\u05DC\u05DE\u05E9\u05DC: \u05D4\u05E7\u05D9\u05D1\u05D5\u05E5, \u05D4\u05DC\u05E7\u05D5\u05D7 \u05D4\u05E7\u05D1\u05D5\u05E2"));
            new AlertDialog.Builder(a).setTitle(T.t("\u05E9\u05DD \u05D4\u05DE\u05E7\u05D5\u05DD")).setView(e).setPositiveButton(T.t("\u05D4\u05DE\u05E9\u05DA"), (d2, w2) -> {
                String n = e.getText().toString().trim();
                if (!n.isEmpty()) addAt(a, "\uD83D\uDCCD " + n, cb);
            }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
        }).show();
    }

    private static void addAt(final Activity a, final String name, final Geo.PlaceCb cb) {
        where(a, name, (n, ad, la, lo) -> {
            List<P> l = list(a);
            P p = null;
            for (P x : l) if (x.name.equals(name)) p = x;
            if (p == null) { p = new P(); p.name = name; l.add(p); }
            p.address = ad;
            p.lat = la;
            p.lng = lo;
            save(a, l);
            Toast.makeText(a, "\u2B50 " + name + T.t(" \u05E0\u05E9\u05DE\u05E8"), Toast.LENGTH_SHORT).show();
            if (cb != null) cb.on(name, ad, la, lo);
        });
    }

    /** Where it is: here, a typed address, or a Google Maps link. */
    private static void where(final Activity a, final String name, final Geo.PlaceCb cb) {
        String[] opts = {"\uD83D\uDCCD " + T.t("\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D4\u05E0\u05D5\u05DB\u05D7\u05D9 \u05E9\u05DC\u05D9"), "\u2328\uFE0F " + T.t("\u05D4\u05E7\u05DC\u05D3 \u05DB\u05EA\u05D5\u05D1\u05EA"), "\uD83E\uDDED " + T.t("\u05D4\u05D3\u05D1\u05E7 \u05E7\u05D9\u05E9\u05D5\u05E8 \u05DE-Google Maps")};
        new AlertDialog.Builder(a).setTitle(name + " \u2013 " + T.t("\u05D0\u05D9\u05E4\u05D4?")).setItems(opts, (d, w) -> {
            if (w == 0) {
                try {
                    Toast.makeText(a, T.t("\u05DE\u05D0\u05EA\u05E8 \u05DE\u05D9\u05E7\u05D5\u05DD\u2026"), Toast.LENGTH_SHORT).show();
                    LocationServices.getFusedLocationProviderClient(a).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                            .addOnSuccessListener(loc -> {
                                if (loc == null) { Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05DE\u05D9\u05E7\u05D5\u05DD. \u05D5\u05D3\u05D0 \u05E9\u05D4-GPS \u05E4\u05D5\u05E2\u05DC"), Toast.LENGTH_LONG).show(); return; }
                                reverse(a, loc.getLatitude(), loc.getLongitude(), ad -> cb.on(name, ad, loc.getLatitude(), loc.getLongitude()));
                            });
                } catch (SecurityException e) {
                    a.requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION}, Geo.REQ_FINE);
                }
            } else {
                final EditText e = new EditText(a);
                e.setHint(w == 1 ? T.t("\u05E8\u05D7\u05D5\u05D1, \u05DE\u05E1\u05E4\u05E8, \u05E2\u05D9\u05E8") : "https://maps.app.goo.gl/\u2026");
                new AlertDialog.Builder(a).setTitle(name).setView(e).setPositiveButton(T.t("\u05D4\u05DE\u05E9\u05DA"), (d2, w2) -> {
                    final String t = e.getText().toString().trim();
                    if (t.isEmpty()) return;
                    if (w == 2 || Geo.isMapsText(t)) { Geo.resolve(a, t, (n2, ad, la, lo) -> cb.on(name, ad.isEmpty() ? n2 : ad, la, lo)); return; }
                    new Thread(() -> {
                        double[] ll = Geo.findCoords(t);
                        try {
                            if (ll == null) {
                                List<Address> r = new Geocoder(a, new Locale("he", "IL")).getFromLocationName(t, 1);
                                if (r != null && !r.isEmpty()) ll = new double[]{r.get(0).getLatitude(), r.get(0).getLongitude()};
                            }
                        } catch (Exception ignored) { }
                        final double[] f = ll;
                        a.runOnUiThread(() -> {
                            if (f == null) { Toast.makeText(a, T.t("\u05D4\u05DB\u05EA\u05D5\u05D1\u05EA \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u2013 \u05E0\u05E1\u05D4 \u05E7\u05D9\u05E9\u05D5\u05E8 \u05DE-Google Maps"), Toast.LENGTH_LONG).show(); return; }
                            cb.on(name, t, f[0], f[1]);
                        });
                    }).start();
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
            }
        }).show();
    }

    static final class Said {
        P place;
        String rest = "";
    }

    private static final String COMPOUND = "\u05E1\u05E4\u05E8|\u05D7\u05D5\u05DC\u05D9\u05DD|\u05DB\u05E0\u05E1\u05EA|\u05E7\u05E4\u05D4|\u05DE\u05E8\u05E7\u05D7\u05EA|\u05DE\u05E9\u05E4\u05D8|\u05D3\u05D9\u05DF|\u05DE\u05DC\u05D5\u05DF|\u05D7\u05E8\u05D5\u05E9\u05EA|\u05E2\u05DC\u05DE\u05D9\u05DF|\u05D0\u05D1\u05D5\u05EA|\u05E1\u05E4\u05D5\u05E8\u05D8|\u05D4\u05D0\u05E8\u05D7\u05D4";

    /** A fixed place said in the text \u2013 "\u05D4\u05D1\u05D9\u05EA\u05D4", "\u05D1\u05D1\u05D9\u05EA", "\u05D0\u05DC \u05D4\u05D1\u05D9\u05EA", "\u05DC\u05E2\u05D1\u05D5\u05D3\u05D4", "\u05DB\u05E9\u05D0\u05D2\u05D9\u05E2 \u05DC\u05DE\u05E9\u05E8\u05D3" \u2013 and the text without it. */
    static Said match(Context c, String text) {
        List<P> l = list(c);
        java.util.Collections.sort(l, (x, y) -> base(y.name).length() - base(x.name).length());
        String s = " " + (text == null ? "" : text) + " ";
        for (P p : l) {
            String b = base(p.name);
            if (b.length() < 2) continue;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\s(?:\u05DB\u05E9(?:\u05D0\u05D2\u05D9\u05E2|\u05D0\u05E0\u05D9 \u05DE\u05D2\u05D9\u05E2|\u05D0\u05E0\u05D9 \u05D0\u05D2\u05D9\u05E2|\u05D0\u05D4\u05D9\u05D4|\u05D0\u05E6\u05D0)\\s+|when (?:i )?(?:get|arrive|am)\\s+)?"
                    + "(?:(?:\u05D0\u05DC|\u05E2\u05D3|\u05DC\u05D9\u05D3|at|to|in|near)\\s+)?(?:the\\s+)?(?:[\u05D1\u05DC\u05DE]|\u05DB\u05E9|\u05E9)?\u05D4?" + java.util.regex.Pattern.quote(b) + "(?:\u05D4)?(?!\\s+(?:" + COMPOUND + "))(?=\\s)",
                    java.util.regex.Pattern.CASE_INSENSITIVE).matcher(s);
            if (m.find()) {
                Said r = new Said();
                r.place = p;
                r.rest = (s.substring(0, m.start()) + " " + s.substring(m.end())).replaceAll("\\s+", " ").trim();
                return r;
            }
        }
        return null;
    }

    private static String base(String name) {
        return name.replaceAll("^[^\\p{L}]+", "").trim();
    }

    interface Addr { void on(String address); }

    private static void reverse(final Activity a, final double lat, final double lng, final Addr cb) {
        new Thread(() -> {
            String out = "";
            try {
                List<Address> r = new Geocoder(a, new Locale(T.lang(), "IL")).getFromLocation(lat, lng, 1);
                if (r != null && !r.isEmpty()) {
                    Address ad = r.get(0);
                    String street = ad.getThoroughfare() == null ? "" : ad.getThoroughfare() + (ad.getSubThoroughfare() == null ? "" : " " + ad.getSubThoroughfare());
                    String town = ad.getLocality() == null ? "" : ad.getLocality();
                    out = (street + (street.isEmpty() || town.isEmpty() ? "" : ", ") + town).trim();
                }
            } catch (Exception ignored) { }
            final String f = out;
            a.runOnUiThread(() -> cb.on(f));
        }).start();
    }
}
