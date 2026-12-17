package com.clientcaller.app;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.location.Location;
import android.os.Build;
import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingEvent;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;

/**
 * Attendance clock (\u05E9\u05E2\u05D5\u05DF \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA) for the whole cloud team.
 * A shift = orgs/{org}/attend/{id}: uid, name, inAt, outAt (0 = still in), GPS of the punches, via, note, edited.
 * Punch from the home button, from a reminder notification, or when arriving at / leaving the workplace (geofence).
 */
final class Attend {
    static final String ACTION_IN = "com.clientcaller.app.ATT_IN", ACTION_OUT = "com.clientcaller.app.ATT_OUT",
            ACTION_CHECK = "com.clientcaller.app.ATT_CHECK", ACTION_GEO = "com.clientcaller.app.ATT_GEO";
    private static final String CH = "attend";
    private static final int N_ID = 77310;

    private Attend() { }

    static SharedPreferences p(Context c) { return c.getSharedPreferences("attend", 0); }

    static boolean ready() { return Sync.on() && Cloud.user() != null; }

    static boolean isIn(Context c) { return !p(c).getString("open", "").isEmpty(); }

    static long inAt(Context c) { return p(c).getLong("open_at", 0); }

    interface Done { void done(boolean ok, String msg); }

    static String hm(long t) { return new java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(new java.util.Date(t)); }

    static String dur(long ms) {
        long m = Math.max(0, ms) / 60000;
        return (m / 60) + ":" + (m % 60 < 10 ? "0" : "") + (m % 60);
    }

    static long dayStart(long t) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(t);
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }

    // ------------------------------------------------------------------ punching

    interface Loc { void got(Location l); }

    /** The current position when location is allowed (max ~8 s), else null. */
    static void where(Context c, final Loc cb) {
        if (!Geo.fineGranted(c)) { cb.got(null); return; }
        final boolean[] once = {false};
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable give = () -> { if (!once[0]) { once[0] = true; cb.got(null); } };
        h.postDelayed(give, 8000);
        try {
            LocationServices.getFusedLocationProviderClient(c).getCurrentLocation(
                            AttendGuard.level(c) > 0 ? Priority.PRIORITY_HIGH_ACCURACY : Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                    .addOnSuccessListener(l -> { if (!once[0]) { once[0] = true; h.removeCallbacks(give); cb.got(l); } })
                    .addOnFailureListener(e -> h.post(give));
        } catch (SecurityException e) { h.post(give); }
    }

    static void punchIn(final Context c0, final long at, final String via, final Done d) {
        punchIn(c0, at, via, null, false, "", d);
    }

    /** A punch-in; with the position already taken (pre, when have) and the reason for a place outside the known ones. */
    static void punchIn(final Context c0, final long at, final String via, final Location pre, final boolean have, final String reason, final Done d) {
        final Context c = c0.getApplicationContext();
        if (!ready()) { d.done(false, "\u05E0\u05D5\u05DB\u05D7\u05D5\u05EA \u05E2\u05D5\u05D1\u05D3\u05EA \u05D3\u05E8\u05DA \u05D4\u05E2\u05E0\u05DF \u2013 \u05D9\u05E9 \u05DC\u05D4\u05EA\u05D7\u05D1\u05E8: \u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u2601\uFE0F \u05E2\u05E0\u05DF"); return; }
        if (isIn(c)) { d.done(false, "\u05DB\u05D1\u05E8 \u05D3\u05D9\u05D5\u05D5\u05D7\u05EA \u05DB\u05E0\u05D9\u05E1\u05D4 \u05D1-" + hm(inAt(c))); return; }
        final long t = at > 0 ? at : System.currentTimeMillis();
        // mark at once (offline-safe: Firestore queues the write)
        final com.google.firebase.firestore.DocumentReference ref = Cloud.col("attend").document();
        p(c).edit().putString("open", ref.getId()).putLong("open_at", t).apply();
        final boolean retro = at > 0 && Math.abs(System.currentTimeMillis() - at) > 5 * 60000;
        final boolean pend = retro && AttendGuard.on(c, AttendGuard.APPROVE);
        Loc go = l -> {
            Map<String, Object> m = new HashMap<>();
            java.util.List<String> marks = AttendGuard.marks(c, l, true);
            if (retro && AttendGuard.level(c) > 0) marks.add("retro:in");
            String place = AttendGuard.knownPlace(c, l);
            if (!marks.isEmpty()) m.put("flags", marks);
            if (pend) m.put("pending", true);
            if (l != null) { m.put("inAcc", (double) l.getAccuracy()); if (AttendGuard.mock(l)) m.put("inMock", true); }
            if (place != null) m.put("inPlace", place.length() > 60 ? place.substring(0, 60) : place);
            m.put("by", Cloud.user().getUid());
            m.put("uid", Cloud.user().getUid());
            m.put("name", Sync.myName());
            m.put("inAt", t);
            m.put("outAt", 0L);
            m.put("via", via);
            m.put("inLat", l == null ? 0.0 : l.getLatitude());
            m.put("inLng", l == null ? 0.0 : l.getLongitude());
            m.put("note", reason == null ? "" : (reason.length() > 290 ? reason.substring(0, 290) : reason));
            m.put("edited", retro);
            m.put("at", System.currentTimeMillis());
            ref.set(m);
            cancelNote(c);
            d.done(true, "\u2705 \u05DB\u05E0\u05D9\u05E1\u05D4 \u05D1-" + hm(t) + (l == null ? "" : " \u00B7 \uD83D\uDCCD") + (pend ? " \u00B7 \u23F3 \u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8 \u05DE\u05E0\u05D4\u05DC" : ""));
        };
        if (have) go.got(pre); else where(c, go);
    }

    static void punchOut(final Context c0, final long at, final String via, final Done d) {
        final Context c = c0.getApplicationContext();
        if (!ready()) { d.done(false, "\u05E0\u05D5\u05DB\u05D7\u05D5\u05EA \u05E2\u05D5\u05D1\u05D3\u05EA \u05D3\u05E8\u05DA \u05D4\u05E2\u05E0\u05DF \u2013 \u05D9\u05E9 \u05DC\u05D4\u05EA\u05D7\u05D1\u05E8: \u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u2601\uFE0F \u05E2\u05E0\u05DF"); return; }
        final String id = p(c).getString("open", "");
        if (id.isEmpty()) { d.done(false, "\u05DC\u05D0 \u05D3\u05D5\u05D5\u05D7\u05D4 \u05DB\u05E0\u05D9\u05E1\u05D4"); return; }
        final long in = inAt(c), t = at > 0 ? at : System.currentTimeMillis();
        p(c).edit().remove("open").remove("open_at").apply();
        final boolean retro = at > 0 && Math.abs(System.currentTimeMillis() - at) > 5 * 60000;
        final boolean pend = retro && AttendGuard.on(c, AttendGuard.APPROVE);
        where(c, l -> {
            Map<String, Object> m = new HashMap<>();
            java.util.List<String> marks = AttendGuard.marks(c, l, false);
            if (retro && AttendGuard.level(c) > 0) marks.add("retro:out");
            marks.addAll(AttendGuard.review(c, in, t));
            if (!marks.isEmpty()) m.put("flags", com.google.firebase.firestore.FieldValue.arrayUnion(marks.toArray()));
            if (pend) m.put("pending", true);
            if (l != null) { m.put("outAcc", (double) l.getAccuracy()); if (AttendGuard.mock(l)) m.put("outMock", true); }
            m.put("by", Cloud.user().getUid());
            m.put("outAt", t);
            m.put("outVia", via);
            m.put("outLat", l == null ? 0.0 : l.getLatitude());
            m.put("outLng", l == null ? 0.0 : l.getLongitude());
            if (at > 0 && Math.abs(System.currentTimeMillis() - at) > 5 * 60000) m.put("edited", true);
            m.put("at", System.currentTimeMillis());
            Cloud.col("attend").document(id).update(m);
            cancelNote(c);
            d.done(true, "\uD83D\uDC4B \u05D9\u05E6\u05D9\u05D0\u05D4 \u05D1-" + hm(t) + " \u00B7 " + dur(t - in) + " \u05E9\u05E2\u05D5\u05EA" + (pend ? " \u00B7 \u23F3 \u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8 \u05DE\u05E0\u05D4\u05DC" : ""));
        });
    }

    /** The open shift may have been started on another phone / before a reinstall: read it from the cloud. */
    static void refresh(final Context c0, final Runnable after) {
        final Context c = c0.getApplicationContext();
        if (!ready()) return;
        Cloud.col("attend").whereEqualTo("uid", Cloud.user().getUid()).whereEqualTo("outAt", 0L).get().addOnSuccessListener(q -> {
            String id = ""; long at = 0;
            for (com.google.firebase.firestore.DocumentSnapshot d : q.getDocuments()) {
                Long v = d.getLong("inAt");
                if (v != null && v > at) { at = v; id = d.getId(); }
            }
            String was = p(c).getString("open", "");
            if (!was.equals(id)) {
                if (id.isEmpty()) p(c).edit().remove("open").remove("open_at").apply();
                else p(c).edit().putString("open", id).putLong("open_at", at).apply();
                if (after != null) after.run();
            }
        });
    }

    /**
     * One tap on the home button: in or out. Asks only when it matters:
     * - clocking in after ticket work already started today -> "from 08:12 or from now?"
     * - a shift left open from an earlier day -> "when did you leave?"
     */
    static void toggle(final Activity a, final Runnable after) {
        if (AttendGuard.on(a, AttendGuard.BIO)) {
            AttendGuard.biometric(a, isIn(a) ? "\u05D3\u05D9\u05D5\u05D5\u05D7 \u05D9\u05E6\u05D9\u05D0\u05D4" : "\u05D3\u05D9\u05D5\u05D5\u05D7 \u05DB\u05E0\u05D9\u05E1\u05D4", () -> toggleNow(a, after));
            return;
        }
        toggleNow(a, after);
    }

    /** Clock in now / from a time: when only known places count, a place outside them needs a reason. */
    private static void inChecked(final Activity a, final long at, final String via, final Done show) {
        if (!AttendGuard.on(a, AttendGuard.PLACE)) { punchIn(a, at, via, show); return; }
        where(a, l -> {
            if (l == null || AttendGuard.knownPlace(a, l) != null) { punchIn(a, at, via, l, true, "", show); return; }
            final android.widget.EditText e = new android.widget.EditText(a);
            e.setHint("\u05DC\u05DE\u05E9\u05DC: \u05D9\u05E9\u05E8 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05DC\u05D9 \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D1\u05DE\u05E2\u05E8\u05DB\u05EA");
            new AlertDialog.Builder(a).setTitle("\uD83D\uDCCD \u05DC\u05D0 \u05D1\u05DE\u05E7\u05D5\u05DD \u05DE\u05D5\u05DB\u05E8")
                    .setMessage("\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D4\u05E0\u05D5\u05DB\u05D7\u05D9 \u05D0\u05D9\u05E0\u05D5 \u05D4\u05DE\u05E9\u05E8\u05D3 / \u05D4\u05DE\u05D7\u05E1\u05DF \u05D0\u05D5 \u05DB\u05EA\u05D5\u05D1\u05EA \u05E9\u05DC \u05E7\u05E8\u05D9\u05D0\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4 \u05E9\u05DC\u05DA.\n\u05DC\u05DE\u05D4 \u05D4\u05DB\u05E0\u05D9\u05E1\u05D4 \u05DE\u05DB\u05D0\u05DF? (\u05D4\u05DE\u05E0\u05D4\u05DC \u05D9\u05E8\u05D0\u05D4)")
                    .setView(e)
                    .setPositiveButton("\u05D3\u05D5\u05D5\u05D7 \u05DB\u05E0\u05D9\u05E1\u05D4", (x, y) -> {
                        String r = e.getText().toString().trim();
                        if (r.length() < 3) { android.widget.Toast.makeText(a, "\u05E6\u05E8\u05D9\u05DA \u05DC\u05DB\u05EA\u05D5\u05D1 \u05E1\u05D9\u05D1\u05D4", android.widget.Toast.LENGTH_LONG).show(); return; }
                        punchIn(a, at, via, l, true, "\uD83D\uDCCD \u05DE\u05D7\u05D5\u05E5 \u05DC\u05DE\u05E7\u05D5\u05DD \u05DE\u05D5\u05DB\u05E8: " + r, show);
                    })
                    .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
        });
    }

    private static void toggleNow(final Activity a, final Runnable after) {
        final Done show = (ok, msg) -> { android.widget.Toast.makeText(a, msg, android.widget.Toast.LENGTH_LONG).show(); if (after != null) after.run(); };
        if (!isIn(a)) {
            long now = System.currentTimeMillis();
            long[] act = TicketDb.get(a).activity(dayStart(now), now);
            if (act != null && now - act[0] > 20 * 60000) {
                final long from = act[0];
                new AlertDialog.Builder(a).setTitle("\u23F1\uFE0F \u05DB\u05E0\u05D9\u05E1\u05D4")
                        .setMessage("\u05D4\u05E4\u05E2\u05D9\u05DC\u05D5\u05EA \u05D4\u05E8\u05D0\u05E9\u05D5\u05E0\u05D4 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD \u05D4\u05D9\u05D9\u05EA\u05D4 \u05D1-" + hm(from) + ".\n\u05DE\u05D0\u05D9\u05D6\u05D5 \u05E9\u05E2\u05D4 \u05DC\u05D3\u05D5\u05D5\u05D7 \u05DB\u05E0\u05D9\u05E1\u05D4?")
                        .setPositiveButton("\u05DE-" + hm(from) + (AttendGuard.on(a, AttendGuard.APPROVE) ? " (\u05D1\u05D0\u05D9\u05E9\u05D5\u05E8 \u05DE\u05E0\u05D4\u05DC)" : ""), (x, y) -> inChecked(a, from, "tickets", show))
                        .setNegativeButton("\u05DE\u05E2\u05DB\u05E9\u05D9\u05D5 (" + hm(now) + ")", (x, y) -> inChecked(a, 0, "btn", show))
                        .show();
                return;
            }
            inChecked(a, 0, "btn", show);
            return;
        }
        long in = inAt(a);
        if (dayStart(in) < dayStart(System.currentTimeMillis())) {   // forgot to clock out on an earlier day
            Calendar k = Calendar.getInstance();
            k.setTimeInMillis(in);
            k.add(Calendar.HOUR_OF_DAY, 9);
            new android.app.TimePickerDialog(a, (tp, hh, mm) -> {
                Calendar o = Calendar.getInstance();
                o.setTimeInMillis(in);
                o.set(Calendar.HOUR_OF_DAY, hh); o.set(Calendar.MINUTE, mm);
                punchOut(a, Math.max(o.getTimeInMillis(), in + 60000), "fix", show);
            }, k.get(Calendar.HOUR_OF_DAY), 0, true) {{
                setTitle("\u05E0\u05E9\u05D0\u05E8\u05D4 \u05DE\u05E9\u05DE\u05E8\u05EA \u05E4\u05EA\u05D5\u05D7\u05D4 \u05DE-" + new java.text.SimpleDateFormat("d/M HH:mm", java.util.Locale.ROOT).format(new java.util.Date(in)) + " \u2013 \u05DE\u05EA\u05D9 \u05D9\u05E6\u05D0\u05EA?");
            }}.show();
            return;
        }
        punchOut(a, 0, "btn", show);
    }

    // ------------------------------------------------------------------ reminders (time of day)

    static boolean remind(Context c) { return p(c).getBoolean("remind", true); }
    static int remIn(Context c) { return p(c).getInt("rem_in", 8 * 60 + 30); }
    static int remOut(Context c) { return p(c).getInt("rem_out", 17 * 60 + 30); }

    /** Work days: Sunday-Thursday unless changed. */
    static boolean workDay(Context c, Calendar k) {
        String days = p(c).getString("days", "12345");
        return days.indexOf(String.valueOf(k.get(Calendar.DAY_OF_WEEK))) >= 0;
    }

    private static PendingIntent checkPi(Context c) {
        return PendingIntent.getBroadcast(c, 77301, new Intent(c, Receiver.class).setAction(ACTION_CHECK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** The next reminder check: today's / tomorrow's clock-in or clock-out time. */
    static void schedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.cancel(checkPi(c));
        if (!remind(c) || !ready() || !Modules.on(c, Modules.ATTEND)) return;
        long now = System.currentTimeMillis(), best = Long.MAX_VALUE;
        int[] times = AttendGuard.on(c, AttendGuard.ALERTS) ? new int[]{remIn(c), remIn(c) + 45, remOut(c), remOut(c) + 90} : new int[]{remIn(c), remOut(c)};
        for (int d = 0; d < 8; d++) for (int min : times) {
            Calendar k = Calendar.getInstance();
            k.add(Calendar.DAY_OF_YEAR, d);
            k.set(Calendar.HOUR_OF_DAY, min / 60); k.set(Calendar.MINUTE, min % 60); k.set(Calendar.SECOND, 0);
            if (k.getTimeInMillis() > now + 30000 && k.getTimeInMillis() < best) best = k.getTimeInMillis();
        }
        if (best == Long.MAX_VALUE) return;
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, best, checkPi(c));
    }

    private static void check(Context c) {
        Calendar k = Calendar.getInstance();
        int min = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        if (workDay(c, k) && AttendGuard.on(c, AttendGuard.ALERTS)) {
            if (Math.abs(min - (remIn(c) + 45)) <= 10 && !isIn(c)) {
                long now = System.currentTimeMillis();
                long[] act = TicketDb.get(c).activity(dayStart(now), now);
                if (act != null) AttendGuard.alert(c, "noIn", "\u05E4\u05E2\u05D9\u05DC \u05D1\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05DE-" + hm(act[0]) + " \u05D5\u05DC\u05D0 \u05D3\u05D9\u05D5\u05D5\u05D7 \u05DB\u05E0\u05D9\u05E1\u05D4");
            } else if (Math.abs(min - (remOut(c) + 90)) <= 10 && isIn(c)) {
                AttendGuard.alert(c, "noOut", "\u05E2\u05D3\u05D9\u05D9\u05DF \u05D1\u05DE\u05E9\u05DE\u05E8\u05EA \u05DE-" + hm(inAt(c)) + " (" + dur(System.currentTimeMillis() - inAt(c)) + " \u05E9\u05E2\u05D5\u05EA) \u2013 \u05D0\u05D5\u05DC\u05D9 \u05E9\u05DB\u05D7 \u05DC\u05D3\u05D5\u05D5\u05D7 \u05D9\u05E6\u05D9\u05D0\u05D4");
            }
        }
        if (workDay(c, k)) {
            if (Math.abs(min - remIn(c)) <= 10 && !isIn(c)) {
                long now = System.currentTimeMillis();
                long[] act = TicketDb.get(c).activity(dayStart(now), now);
                note(c, "\u23F1\uFE0F \u05DC\u05D0 \u05D3\u05D5\u05D5\u05D7\u05D4 \u05DB\u05E0\u05D9\u05E1\u05D4 \u05D4\u05D9\u05D5\u05DD", act == null ? "\u05E0\u05D2\u05D9\u05E2\u05D4 \u05D0\u05D7\u05EA \u2013 \u05DB\u05E0\u05D9\u05E1\u05D4 \u05DE\u05E2\u05DB\u05E9\u05D9\u05D5" : "\u05D4\u05E4\u05E2\u05D9\u05DC\u05D5\u05EA \u05D4\u05E8\u05D0\u05E9\u05D5\u05E0\u05D4 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD \u05D1-" + hm(act[0]),
                        true, act == null ? 0 : act[0]);
            } else if (Math.abs(min - remOut(c)) <= 10 && isIn(c)) {
                note(c, "\u23F1\uFE0F \u05E2\u05D3\u05D9\u05D9\u05DF \u05D1\u05E2\u05D1\u05D5\u05D3\u05D4?", "\u05E0\u05DB\u05E0\u05E1\u05EA \u05D1-" + hm(inAt(c)) + " \u00B7 " + dur(System.currentTimeMillis() - inAt(c)) + " \u05E9\u05E2\u05D5\u05EA", false, 0);
            }
        }
        schedule(c);
    }

    // ------------------------------------------------------------------ workplace (geofence)

    static boolean hasWork(Context c) { return p(c).contains("w_lat"); }

    private static PendingIntent geoPi(Context c) {
        return PendingIntent.getBroadcast(c, 77302, new Intent(c, Receiver.class).setAction(ACTION_GEO),
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Arriving at / leaving the workplace suggests a punch. Needs location "all the time". */
    static void geofence(Context c) {
        try { LocationServices.getGeofencingClient(c).removeGeofences(geoPi(c)); } catch (Exception ignored) { Err.log(ignored); }
        if (!hasWork(c) || !ready() || !Modules.on(c, Modules.ATTEND) || !Geo.fineGranted(c) || !Geo.backgroundGranted(c)) return;
        Geofence g = new Geofence.Builder().setRequestId("attend_work")
                .setCircularRegion(Double.longBitsToDouble(p(c).getLong("w_lat", 0)), Double.longBitsToDouble(p(c).getLong("w_lng", 0)), p(c).getInt("w_r", 300))
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER | Geofence.GEOFENCE_TRANSITION_EXIT)
                .setLoiteringDelay(60000).build();
        try {
            LocationServices.getGeofencingClient(c).addGeofences(new GeofencingRequest.Builder().setInitialTrigger(0).addGeofence(g).build(), geoPi(c));
        } catch (SecurityException ignored) { Err.log(ignored); }
    }

    static void setWork(Context c, double lat, double lng, int r) {
        p(c).edit().putLong("w_lat", Double.doubleToLongBits(lat)).putLong("w_lng", Double.doubleToLongBits(lng)).putInt("w_r", r).apply();
        geofence(c);
    }

    static void clearWork(Context c) {
        p(c).edit().remove("w_lat").remove("w_lng").remove("w_r").apply();
        geofence(c);
    }

    static void hereAsWork(final Activity a, final int r, final Runnable after) {
        where(a, l -> {
            if (l == null) { android.widget.Toast.makeText(a, "\u05DC\u05D0 \u05D4\u05EA\u05E7\u05D1\u05DC \u05DE\u05D9\u05E7\u05D5\u05DD \u2013 \u05D9\u05E9 \u05DC\u05D0\u05E9\u05E8 \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD \u05D5\u05DC\u05E0\u05E1\u05D5\u05EA \u05E9\u05D5\u05D1", android.widget.Toast.LENGTH_LONG).show(); return; }
            setWork(a, l.getLatitude(), l.getLongitude(), r);
            android.widget.Toast.makeText(a, "\uD83D\uDCCD \u05DE\u05E7\u05D5\u05DD \u05D4\u05E2\u05D1\u05D5\u05D3\u05D4 \u05E0\u05E9\u05DE\u05E8 (\u05E8\u05D3\u05D9\u05D5\u05E1 " + r + " \u05DE')", android.widget.Toast.LENGTH_LONG).show();
            if (after != null) after.run();
        });
    }

    // ------------------------------------------------------------------ notification with a punch button

    private static void note(Context c, String title, String text, boolean in, long from) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CH, "\u05E9\u05E2\u05D5\u05DF \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA", NotificationManager.IMPORTANCE_HIGH));
        Intent act = new Intent(c, Receiver.class).setAction(in ? ACTION_IN : ACTION_OUT).putExtra("from", from);
        boolean viaApp = AttendGuard.on(c, AttendGuard.BIO) || AttendGuard.on(c, AttendGuard.PLACE);   // fingerprint / place: in the app
        PendingIntent pa = viaApp
                ? PendingIntent.getActivity(c, in ? 77307 : 77308, new Intent(c, AttendActivity.class).putExtra("punch", true),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)
                : PendingIntent.getBroadcast(c, in ? 77303 : 77304, act, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent open = PendingIntent.getActivity(c, 77305, new Intent(c, AttendActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        android.app.Notification.Builder b = (Build.VERSION.SDK_INT >= 26 ? new android.app.Notification.Builder(c, CH) : new android.app.Notification.Builder(c))
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(title).setContentText(text)
                .setContentIntent(open).setAutoCancel(true)
                .addAction(0, in ? (from > 0 ? "\u2705 \u05DB\u05E0\u05D9\u05E1\u05D4 \u05DE-" + hm(from) : "\u2705 \u05E0\u05DB\u05E0\u05E1\u05EA\u05D9") : "\uD83D\uDC4B \u05D9\u05E6\u05D0\u05EA\u05D9", pa);
        if (in && from > 0 && !viaApp) {
            PendingIntent now = PendingIntent.getBroadcast(c, 77306, new Intent(c, Receiver.class).setAction(ACTION_IN), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            b.addAction(0, "\u05DE\u05E2\u05DB\u05E9\u05D9\u05D5", now);
        }
        try { nm.notify(N_ID, b.build()); } catch (SecurityException ignored) { Err.log(ignored); }
    }

    private static void cancelNote(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(N_ID);
    }

    public static class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (ACTION_CHECK.equals(a)) { check(c); return; }
            if (ACTION_GEO.equals(a)) {
                GeofencingEvent e = GeofencingEvent.fromIntent(i);
                if (e == null || e.hasError()) return;
                if (e.getGeofenceTransition() == Geofence.GEOFENCE_TRANSITION_ENTER && !isIn(c))
                    note(c, "\uD83D\uDCCD \u05D4\u05D2\u05E2\u05EA \u05DC\u05E2\u05D1\u05D5\u05D3\u05D4", "\u05DC\u05D3\u05D5\u05D5\u05D7 \u05DB\u05E0\u05D9\u05E1\u05D4?", true, 0);
                else if (e.getGeofenceTransition() == Geofence.GEOFENCE_TRANSITION_EXIT && isIn(c))
                    note(c, "\uD83D\uDCCD \u05D9\u05E6\u05D0\u05EA \u05DE\u05DE\u05E7\u05D5\u05DD \u05D4\u05E2\u05D1\u05D5\u05D3\u05D4", "\u05DC\u05D3\u05D5\u05D5\u05D7 \u05D9\u05E6\u05D9\u05D0\u05D4? (\u05E0\u05DB\u05E0\u05E1\u05EA \u05D1-" + hm(inAt(c)) + ")", false, 0);
                return;
            }
            if ((ACTION_IN.equals(a) || ACTION_OUT.equals(a)) && (AttendGuard.on(c, AttendGuard.BIO) || AttendGuard.on(c, AttendGuard.PLACE))) {
                c.startActivity(new Intent(c, AttendActivity.class).putExtra("punch", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
            if (ACTION_IN.equals(a) || ACTION_OUT.equals(a)) {
                final PendingResult pr = goAsync();
                final Context ac = c.getApplicationContext();
                Done d = (ok, msg) -> {
                    android.widget.Toast.makeText(ac, msg, android.widget.Toast.LENGTH_LONG).show();
                    pr.finish();
                };
                if (ACTION_IN.equals(a)) punchIn(ac, i.getLongExtra("from", 0), "notif", d);
                else punchOut(ac, 0, "notif", d);
            }
        }
    }
}
