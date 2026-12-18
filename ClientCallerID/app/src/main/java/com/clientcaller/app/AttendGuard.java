package com.clientcaller.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Enforcement of the attendance clock, by a level the manager sets for each worker (the owner \u2013 for the managers too):
 * orgs/{org}/attendPolicy/{uid} = { level, f: [flags], by, at }; orgs/{org}/attendPolicy/_places = { list: [{n, lat, lng, r}] }.
 * Location is taken only at the punches and at a reported arrival \u2013 never tracked in between.
 */
final class AttendGuard {
    private AttendGuard() { }

    static final String MOCK = "mock", APPROVE = "approve", WORK = "work", BIO = "bio", PLACE = "place", ARRIVE = "arrive",
            ALERTS = "alerts", SIGN = "sign";
    static final String[] FLAGS = {MOCK, APPROVE, WORK, BIO, PLACE, ARRIVE, ALERTS, SIGN};
    static final String[] FLAG_NAMES = {
            "\uD83D\uDCE1 \u05D6\u05D9\u05D4\u05D5\u05D9 \u05DE\u05D9\u05E7\u05D5\u05DD \u05DE\u05D6\u05D5\u05D9\u05E3 / GPS \u05D7\u05DC\u05E9",
            "\u270B \u05EA\u05D9\u05E7\u05D5\u05DF \u05E9\u05E2\u05D5\u05EA \u05E8\u05E7 \u05D1\u05D0\u05D9\u05E9\u05D5\u05E8 \u05DE\u05E0\u05D4\u05DC",
            "\uD83D\uDD0E \u05D4\u05E9\u05D5\u05D5\u05D0\u05EA \u05D4\u05E9\u05E2\u05D5\u05EA \u05DC\u05E2\u05D1\u05D5\u05D3\u05D4 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA (\u05E4\u05E2\u05E8\u05D9\u05DD, \u05E4\u05E2\u05D9\u05DC\u05D5\u05EA \u05DC\u05E4\u05E0\u05D9 \u05DB\u05E0\u05D9\u05E1\u05D4 / \u05D0\u05D7\u05E8\u05D9 \u05D9\u05E6\u05D9\u05D0\u05D4)",
            "\uD83D\uDC46 \u05D4\u05D7\u05EA\u05DE\u05D4 \u05D1\u05D8\u05D1\u05D9\u05E2\u05EA \u05D0\u05E6\u05D1\u05E2 / \u05E0\u05E2\u05D9\u05DC\u05EA \u05DE\u05E1\u05DA",
            "\uD83D\uDCCD \u05DB\u05E0\u05D9\u05E1\u05D4 \u05E8\u05E7 \u05D1\u05DE\u05E7\u05D5\u05DD \u05DE\u05D5\u05DB\u05E8 (\u05DE\u05E9\u05E8\u05D3 / \u05DE\u05D7\u05E1\u05DF / \u05DB\u05EA\u05D5\u05D1\u05EA \u05E9\u05DC \u05E7\u05E8\u05D9\u05D0\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4) \u2013 \u05D0\u05D7\u05E8\u05EA \u05D7\u05D5\u05D1\u05D4 \u05DC\u05E0\u05DE\u05E7",
            "\uD83D\uDE97 \u05D1\u05D3\u05D9\u05E7\u05EA \"\u05D4\u05D2\u05E2\u05EA\u05D9\" \u05DE\u05D5\u05DC \u05DB\u05EA\u05D5\u05D1\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7",
            "\uD83D\uDD14 \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05DE\u05D9\u05D9\u05D3\u05D9\u05D5\u05EA \u05DC\u05DE\u05E0\u05D4\u05DC (\u05DC\u05D0 \u05D4\u05D7\u05EA\u05D9\u05DD, \u05E9\u05DB\u05D7 \u05DC\u05E6\u05D0\u05EA, \u05DE\u05D9\u05E7\u05D5\u05DD \u05D7\u05E9\u05D5\u05D3)",
            "\u270D\uFE0F \u05D0\u05D9\u05E9\u05D5\u05E8 \u05E9\u05E2\u05D5\u05EA \u05D7\u05D5\u05D3\u05E9\u05D9 \u05E9\u05DC \u05D4\u05E2\u05D5\u05D1\u05D3 \u2013 \u05D5\u05D0\u05D6 \u05E0\u05E2\u05D9\u05DC\u05D4"};
    static final String[] LEVELS = {"0 \u00B7 \u05D1\u05E1\u05D9\u05E1\u05D9", "1 \u00B7 \u05E8\u05D2\u05D9\u05DC", "2 \u00B7 \u05DE\u05D5\u05D2\u05D1\u05E8", "3 \u00B7 \u05DE\u05D7\u05DE\u05D9\u05E8"};
    static final String[] LEVEL_INFO = {
            "\u05D1\u05DC\u05D9 \u05D0\u05DB\u05D9\u05E4\u05D4 \u2013 \u05D3\u05D9\u05D5\u05D5\u05D7 \u05D7\u05D5\u05E4\u05E9\u05D9.",
            "\u05D6\u05D9\u05D4\u05D5\u05D9 \u05DE\u05D9\u05E7\u05D5\u05DD \u05DE\u05D6\u05D5\u05D9\u05E3, \u05EA\u05D9\u05E7\u05D5\u05DF \u05E9\u05E2\u05D5\u05EA \u05D1\u05D0\u05D9\u05E9\u05D5\u05E8 \u05DE\u05E0\u05D4\u05DC, \u05D4\u05E9\u05D5\u05D5\u05D0\u05D4 \u05DC\u05E2\u05D1\u05D5\u05D3\u05D4 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA.",
            "\u05E8\u05D2\u05D9\u05DC + \u05D8\u05D1\u05D9\u05E2\u05EA \u05D0\u05E6\u05D1\u05E2, \u05DB\u05E0\u05D9\u05E1\u05D4 \u05D1\u05DE\u05E7\u05D5\u05DD \u05DE\u05D5\u05DB\u05E8, \u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05D2\u05E2\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7.",
            "\u05DE\u05D5\u05D2\u05D1\u05E8 + \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05DE\u05D9\u05D9\u05D3\u05D9\u05D5\u05EA \u05DC\u05DE\u05E0\u05D4\u05DC \u05D5\u05D0\u05D9\u05E9\u05D5\u05E8 \u05E9\u05E2\u05D5\u05EA \u05D7\u05D5\u05D3\u05E9\u05D9 \u05E2\u05DD \u05E0\u05E2\u05D9\u05DC\u05D4."};

    static List<String> preset(int level) {
        switch (level) {
            case 1: return new ArrayList<>(Arrays.asList(MOCK, APPROVE, WORK));
            case 2: return new ArrayList<>(Arrays.asList(MOCK, APPROVE, WORK, BIO, PLACE, ARRIVE));
            case 3: return new ArrayList<>(Arrays.asList(FLAGS));
            default: return new ArrayList<>();
        }
    }

    static String flagName(String f) {
        int i = Arrays.asList(FLAGS).indexOf(f);
        return i < 0 ? f : FLAG_NAMES[i];
    }

    // ------------------------------------------------------------------ my policy (cached; kept fresh by a cloud listener)

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("attend_guard", 0); }

    static int level(Context c) { return p(c).getInt("level", 0); }

    static boolean on(Context c, String flag) { return ("," + p(c).getString("f", "") + ",").contains("," + flag + ","); }

    static List<String> myFlags(Context c) {
        List<String> out = new ArrayList<>();
        for (String f : p(c).getString("f", "").split(",")) if (!f.isEmpty()) out.add(f);
        return out;
    }

    /** From the listener on orgs/{org}/attendPolicy/{me}. */
    static void cachePolicy(Context c, com.google.firebase.firestore.DocumentSnapshot d) {
        int lv = 0;
        StringBuilder f = new StringBuilder();
        if (d != null && d.exists()) {
            Long l = d.getLong("level");
            lv = l == null ? 0 : l.intValue();
            Object o = d.get("f");
            if (o instanceof List) for (Object x : (List<?>) o) f.append(f.length() > 0 ? "," : "").append(x);
        }
        p(c).edit().putInt("level", lv).putString("f", f.toString()).apply();
        Attend.schedule(c);
    }

    /** From the listener on orgs/{org}/attendPolicy/_places. */
    static void cachePlaces(Context c, com.google.firebase.firestore.DocumentSnapshot d) {
        JSONArray a = new JSONArray();
        if (d != null && d.exists() && d.get("list") instanceof List) {
            for (Object o : (List<?>) d.get("list")) {
                if (!(o instanceof Map)) continue;
                Map<?, ?> m = (Map<?, ?>) o;
                try {
                    a.put(new JSONObject().put("n", String.valueOf(m.get("n"))).put("lat", num(m.get("lat"))).put("lng", num(m.get("lng")))
                            .put("r", num(m.get("r")) > 0 ? num(m.get("r")) : 200));
                } catch (Exception ignored) { Err.log(ignored); }
            }
        }
        p(c).edit().putString("places", a.toString()).apply();
    }

    private static double num(Object o) { return o instanceof Number ? ((Number) o).doubleValue() : 0; }

    static JSONArray places(Context c) {
        try { return new JSONArray(p(c).getString("places", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    // ------------------------------------------------------------------ checking a punch

    /** Is the position fake (mock provider)? */
    static boolean mock(Location l) {
        if (l == null) return false;
        if (Build.VERSION.SDK_INT >= 31) return l.isMock();
        return l.isFromMockProvider();
    }

    /** The known place we are at: an organisation place (office, warehouse\u2026) or the address of one of my open tickets; else null. */
    static String knownPlace(Context c, Location l) {
        if (l == null) return null;
        JSONArray a = places(c);
        float[] d = new float[1];
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Location.distanceBetween(l.getLatitude(), l.getLongitude(), o.optDouble("lat"), o.optDouble("lng"), d);
            if (d[0] <= o.optDouble("r", 200) + Math.min(100, l.getAccuracy())) return o.optString("n");
        }
        try {
            for (TicketDb.Ticket t : TicketDb.get(c).all()) {
                if (!t.isOpen()) continue;
                double[] pin = ticketPlace(c, t);
                if (pin == null) continue;
                Location.distanceBetween(l.getLatitude(), l.getLongitude(), pin[0], pin[1], d);
                if (d[0] <= 300) return "\u05E7\u05E8\u05D9\u05D0\u05D4 #" + t.id + (t.clientName.isEmpty() ? "" : " \u2013 " + t.clientName);
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return null;
    }

    /** A ticket's address on the map: a pin in the address, or the one found for it before (the team map / arrival). */
    static double[] ticketPlace(Context c, TicketDb.Ticket t) {
        double[] pin = Place.coords(Sync.address(t));
        if (pin != null) return pin;
        String v = CallLogger.prefs(c).getString("tgeo_" + t.id, null);
        if (v == null || v.isEmpty()) return null;
        try {
            String[] a = v.split(",");
            return new double[]{Double.parseDouble(a[0]), Double.parseDouble(a[1])};
        } catch (Exception e) { return null; }
    }

    /** The marks for a punch at this position: mock, no GPS, weak GPS, outside a known place. */
    static List<String> marks(Context c, Location l, boolean in) {
        List<String> m = new ArrayList<>();
        String side = in ? "in" : "out";
        if (on(c, MOCK)) {
            if (l == null) m.add(side + ":noGps");
            else if (mock(l)) m.add(side + ":mock");
            else if (l.getAccuracy() > 150) m.add(side + ":weak");
        }
        if (in && on(c, PLACE) && l != null && knownPlace(c, l) == null) m.add("in:outside");
        return m;
    }

    // ------------------------------------------------------------------ fingerprint

    private static android.os.CancellationSignal pending;

    /** Fingerprint / face / screen lock before a punch. No way around it: a failure means no punch. */
    static void biometric(final Activity a, final String what, final Runnable ok) {
        if (Build.VERSION.SDK_INT < 28) {   // old phones: the screen lock
            android.app.KeyguardManager km = (android.app.KeyguardManager) a.getSystemService(Context.KEYGUARD_SERVICE);
            if (km == null || !km.isDeviceSecure()) { ok.run(); return; }
            ok.run();
            return;
        }
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            try {
                android.hardware.biometrics.BiometricPrompt.Builder b = new android.hardware.biometrics.BiometricPrompt.Builder(a)
                        .setTitle("\uD83D\uDC46 \u05D0\u05D9\u05DE\u05D5\u05EA \u05DC\u05E9\u05E2\u05D5\u05DF \u05D4\u05E0\u05D5\u05DB\u05D7\u05D5\u05EA").setSubtitle(what);
                if (Build.VERSION.SDK_INT >= 30) {
                    b.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
                            | android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
                            | android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL);
                } else if (Build.VERSION.SDK_INT >= 29) {
                    b.setDeviceCredentialAllowed(true);
                } else {
                    b.setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", a.getMainExecutor(), (d, w) -> { });
                }
                pending = new android.os.CancellationSignal();
                b.build().authenticate(pending, a.getMainExecutor(), new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult r) { ok.run(); }
                    @Override public void onAuthenticationError(int code, CharSequence msg) {
                        if (code == 11 || code == 14) { ok.run(); return; }   // no fingerprint / no screen lock on this phone at all
                        android.widget.Toast.makeText(a, "\u26D4 \u05DC\u05D0 \u05D0\u05D5\u05DE\u05EA \u2013 \u05DC\u05D0 \u05D3\u05D5\u05D5\u05D7. " + msg, android.widget.Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Exception e) {
                android.widget.Toast.makeText(a, "\u26D4 \u05D4\u05D0\u05D9\u05DE\u05D5\u05EA \u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7 \u2013 \u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1", android.widget.Toast.LENGTH_LONG).show();
            }
        }, 200);
    }

    // ------------------------------------------------------------------ the work in the tickets vs. the hours

    /** Marks for a finished shift from the ticket activity on this phone: work before the clock-in / after the clock-out, long gaps. */
    static List<String> review(Context c, long in, long out) {
        List<String> m = new ArrayList<>();
        if (!on(c, WORK) || out <= in) return m;
        List<Long> t = TicketDb.get(c).times(Attend.dayStart(in), Attend.dayStart(in) + 86_400_000L);
        if (t.isEmpty()) {
            if (out - in > 3 * 3600_000L) m.add("work:none");
            return m;
        }
        if (t.get(0) < in - 30 * 60000) m.add("work:before " + Attend.hm(t.get(0)));
        if (t.get(t.size() - 1) > out + 30 * 60000) m.add("work:after " + Attend.hm(t.get(t.size() - 1)));
        long prev = in, gap = 0, gapAt = 0;
        for (long x : t) {
            if (x < in || x > out) continue;
            if (x - prev > gap) { gap = x - prev; gapAt = prev; }
            prev = x;
        }
        if (out - prev > gap) { gap = out - prev; gapAt = prev; }
        if (gap > 150 * 60000L) m.add("work:gap " + Attend.hm(gapAt) + " " + Attend.dur(gap));
        return m;
    }

    /** A mark in words, for the list and the report. */
    static String say(String m) {
        String k = m.contains(" ") ? m.substring(0, m.indexOf(' ')) : m, v = m.contains(" ") ? m.substring(m.indexOf(' ') + 1) : "";
        switch (k) {
            case "in:mock": return "\uD83D\uDCE1 \u05DE\u05D9\u05E7\u05D5\u05DD \u05DE\u05D6\u05D5\u05D9\u05E3 \u05D1\u05DB\u05E0\u05D9\u05E1\u05D4";
            case "out:mock": return "\uD83D\uDCE1 \u05DE\u05D9\u05E7\u05D5\u05DD \u05DE\u05D6\u05D5\u05D9\u05E3 \u05D1\u05D9\u05E6\u05D9\u05D0\u05D4";
            case "in:noGps": return "\uD83D\uDCE1 \u05DB\u05E0\u05D9\u05E1\u05D4 \u05D1\u05DC\u05D9 \u05DE\u05D9\u05E7\u05D5\u05DD";
            case "out:noGps": return "\uD83D\uDCE1 \u05D9\u05E6\u05D9\u05D0\u05D4 \u05D1\u05DC\u05D9 \u05DE\u05D9\u05E7\u05D5\u05DD";
            case "in:weak": case "out:weak": return "\uD83D\uDCE1 GPS \u05D7\u05DC\u05E9";
            case "in:outside": return "\uD83D\uDCCD \u05DB\u05E0\u05D9\u05E1\u05D4 \u05DE\u05D7\u05D5\u05E5 \u05DC\u05DE\u05E7\u05D5\u05DD \u05DE\u05D5\u05DB\u05E8";
            case "work:none": return "\uD83D\uDD0E \u05D0\u05D9\u05DF \u05E4\u05E2\u05D9\u05DC\u05D5\u05EA \u05D1\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05DB\u05DC \u05D4\u05DE\u05E9\u05DE\u05E8\u05EA";
            case "work:before": return "\uD83D\uDD0E \u05E2\u05D1\u05D3 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05DC\u05E4\u05E0\u05D9 \u05D4\u05DB\u05E0\u05D9\u05E1\u05D4 (" + v + ")";
            case "work:after": return "\uD83D\uDD0E \u05E2\u05D1\u05D3 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D0\u05D7\u05E8\u05D9 \u05D4\u05D9\u05E6\u05D9\u05D0\u05D4 (" + v + ")";
            case "work:gap": return "\uD83D\uDD0E \u05E4\u05E2\u05E8 \u05D1\u05DC\u05D9 \u05E4\u05E2\u05D9\u05DC\u05D5\u05EA \u05DE-" + v.replace(" ", " \u00B7 ");
            case "arrive:far": return "\uD83D\uDE97 \"\u05D4\u05D2\u05E2\u05EA\u05D9\" \u05E8\u05D7\u05D5\u05E7 \u05DE\u05D4\u05DC\u05E7\u05D5\u05D7" + (v.isEmpty() ? "" : " (" + v + ")");
            case "retro:in": return "\u23EA \u05DB\u05E0\u05D9\u05E1\u05D4 \u05D1\u05E9\u05E2\u05D4 \u05E9\u05E2\u05D1\u05E8\u05D4";
            case "retro:out": return "\u23EA \u05D9\u05E6\u05D9\u05D0\u05D4 \u05D1\u05E9\u05E2\u05D4 \u05E9\u05E2\u05D1\u05E8\u05D4";
            case "late:sync": return "\uD83D\uDCF6 \u05E0\u05E9\u05DC\u05D7 \u05D1\u05D0\u05D9\u05D7\u05D5\u05E8 (\u05D1\u05DC\u05D9 \u05E7\u05DC\u05D9\u05D8\u05D4?)";
            default: return m;
        }
    }

    // ------------------------------------------------------------------ alerts to the managers

    /** An immediate alert (the server pushes it to the managers \u2013 or to the owner when the worker is a manager). */
    static void alert(Context c, String kind, String text) {
        if (!on(c, ALERTS) || !Attend.ready()) return;
        Map<String, Object> m = new HashMap<>();
        m.put("uid", Cloud.user().getUid());
        m.put("name", Sync.myName());
        m.put("kind", kind);
        m.put("text", text.length() > 200 ? text.substring(0, 200) : text);
        m.put("at", System.currentTimeMillis());
        Cloud.col("attendAlerts").add(m);
    }

    /** Adds marks to my open shift (e.g. a far "arrived"). */
    static void markOpen(Context c, String mark) {
        String id = Attend.p(c).getString("open", "");
        if (id.isEmpty() || !Attend.ready()) return;
        Map<String, Object> m = new HashMap<>();
        m.put("flags", com.google.firebase.firestore.FieldValue.arrayUnion(mark));
        m.put("by", Cloud.user().getUid());
        Cloud.col("attend").document(id).update(m);
    }

    // ------------------------------------------------------------------ "I arrived" vs. the client's address

    /** The technician reports "arrived" in a ticket: where is he, compared with the client's address. */
    static void arrived(final Activity a, final TicketDb.Ticket t) {
        if (!on(a, ARRIVE) || t == null) return;
        Attend.where(a, l -> {
            if (l == null) { TicketDb.get(a).addNote(t.id, "\uD83D\uDCCD \"\u05D4\u05D2\u05E2\u05EA\u05D9\" \u2013 \u05D1\u05DC\u05D9 \u05DE\u05D9\u05E7\u05D5\u05DD"); return; }
            double[] pin = ticketPlace(a, t);
            if (pin == null) return;   // no address to compare with
            float[] d = new float[1];
            Location.distanceBetween(l.getLatitude(), l.getLongitude(), pin[0], pin[1], d);
            if (d[0] <= 500 + Math.min(300, l.getAccuracy())) return;
            String km = d[0] >= 1000 ? String.format(java.util.Locale.ROOT, "%.1f \u05E7\"\u05DE", d[0] / 1000f) : Math.round(d[0]) + " \u05DE'";
            TicketDb.get(a).addNote(t.id, "\u26A0\uFE0F \"\u05D4\u05D2\u05E2\u05EA\u05D9\" \u05D3\u05D5\u05D5\u05D7 \u05D1\u05DE\u05E8\u05D7\u05E7 " + km + " \u05DE\u05DB\u05EA\u05D5\u05D1\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7" + (mock(l) ? " \u00B7 \u05DE\u05D9\u05E7\u05D5\u05DD \u05DE\u05D6\u05D5\u05D9\u05E3" : ""));
            markOpen(a, "arrive:far #" + t.id + " " + km);   // the server alerts the manager (when "alerts" is on)
        });
    }
}
