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
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.location.Location;
import android.net.Uri;
import android.provider.CalendarContract;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * A technician's day: the stops (meetings, phone-calendar events, tickets, clients, addresses) in driving order.
 * Kept on the phone per date (prefs "route_yyyy-MM-dd"). Planning: server kind "route" (order by the road, fixed
 * meeting times kept; Google traffic for the legs). While the day runs, {@link Watch} checks every ~10 minutes where
 * the phone is: arrival / leaving marks stops, and an expected delay to a client with a set time raises a
 * notification with a ready WhatsApp message.
 */
final class RouteDay {
    private RouteDay() { }

    static final long LATE_MIN = 10;          // minutes late before warning
    static final long AGAIN_MIN = 15;         // warn again when the delay grew by this much
    static final long SLACK_MIN = 20;         // free estimate leaves less spare time than this -> ask Google (traffic)
    static final int DEFAULT_DUR = 45;        // minutes at a client
    static final String ACTION = "com.clientcaller.app.ROUTE_WATCH";

    static String key(long day) {
        return "route_" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(day));
    }

    static long dayStart(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static JSONObject load(Context c, long day) {
        JSONObject r;
        try { r = new JSONObject(CallLogger.prefs(c).getString(key(day), "")); } catch (Exception e) {
            try { r = new JSONObject().put("day", dayStart(day)).put("stops", new JSONArray()); } catch (Exception x) { return new JSONObject(); }
        }
        applyDefaultStart(c, r);
        return r;
    }

    // ------------------------------------------------------------------ where the day starts: home, unless set otherwise

    static final String DEF_START = "route_def_start";   // {"n","la","lo"}; "" = home from my places

    /** The fixed start point: the one set in the route, else "\uD83C\uDFE0 \u05D1\u05D9\u05EA" from my places; null = none known. */
    static JSONObject defaultStart(Context c) {
        try {
            String s = CallLogger.prefs(c).getString(DEF_START, "");
            if (!s.isEmpty()) {
                JSONObject o = new JSONObject(s);
                if (o.optDouble("la", 0) != 0 || o.optDouble("lo", 0) != 0) return o;
            }
            for (MyPlaces.P p : MyPlaces.list(c))
                if (p.name.equals(MyPlaces.HOME) || p.name.replaceAll("[^\\p{L} ]", "").trim().equals("\u05D1\u05D9\u05EA"))
                    return new JSONObject().put("n", p.name).put("la", p.lat).put("lo", p.lng);
        } catch (Exception ignored) { Err.log(ignored); }
        return null;
    }

    static void setDefaultStart(Context c, String name, double lat, double lng) {
        try {
            CallLogger.prefs(c).edit().putString(DEF_START, name == null ? "" : new JSONObject().put("n", name).put("la", lat).put("lo", lng).toString()).apply();
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** A day whose start was never chosen starts from the default (home). Each next stop starts from the stop before it. */
    static void applyDefaultStart(Context c, JSONObject r) {
        if (r.has("sfixed")) return;   // chosen for this day (a place, or "my location now")
        JSONObject d = defaultStart(c);
        if (d == null) return;
        try { r.put("sfixed", true).put("sdef", true).put("sname", d.optString("n")).put("slat", d.optDouble("la")).put("slng", d.optDouble("lo")); } catch (Exception ignored) { Err.log(ignored); }
    }

    static void save(Context c, JSONObject r) {
        CallLogger.prefs(c).edit().putString(key(r.optLong("day")), r.toString()).apply();
        MyList.fromRoute(c, r);   // "My list" keeps the same order as today's stops
    }

    /** Stops removed by hand from this day ("kind|ref"): a refresh from the calendars / tasks does not bring them back. */
    static java.util.Set<String> hidden(JSONObject r) {
        java.util.Set<String> s = new java.util.HashSet<>();
        JSONArray a = r.optJSONArray("hidden");
        if (a != null) for (int i = 0; i < a.length(); i++) s.add(a.optString(i));
        return s;
    }

    /** Removes a stop from the day and remembers it, so it stays out. */
    static void removeStop(JSONObject r, JSONObject x) {
        JSONArray a = stops(r);
        for (int i = a.length() - 1; i >= 0; i--) {
            JSONObject o = a.optJSONObject(i);
            if (o == x || (o != null && !x.optString("ref").isEmpty() && x.optString("kind").equals(o.optString("kind")) && x.optString("ref").equals(o.optString("ref")))) a.remove(i);
        }
        if (x.optString("ref").isEmpty()) return;
        try {
            JSONArray h = r.optJSONArray("hidden");
            if (h == null) { h = new JSONArray(); r.put("hidden", h); }
            String k = x.optString("kind") + "|" + x.optString("ref");
            if (!hidden(r).contains(k)) h.put(k);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    static JSONArray stops(JSONObject r) {
        JSONArray a = r.optJSONArray("stops");
        if (a == null) {
            a = new JSONArray();
            try { r.put("stops", a); } catch (Exception ignored) { Err.log(ignored); }
        }
        return a;
    }

    static String hm(long t) {
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(t));
    }

    // ------------------------------------------------------------------ gathering the day's stops

    /**
     * Today's meetings read into today's route without opening the route screen: the entry screen and the day screen call
     * it, so a meeting with a place is on the route (and "next on the route") by itself. True when the route changed.
     */
    static boolean syncToday(Context c) {
        try {
            JSONObject r = load(c, dayStart(System.currentTimeMillis()));
            String before = stops(r).toString();
            importMeetings(c, r);
            if (stops(r).toString().equals(before)) return false;
            save(c, r);
            return true;
        } catch (Throwable e) { Err.log(e); return false; }
    }

    /** Adds the day's meetings (On IT) and phone-calendar events that have a place; skips what is there already. */
    static int importMeetings(Context c, JSONObject r) {
        long d0 = dayStart(r.optLong("day")), d1 = d0 + 24 * 3600_000L;
        prune(c, r);
        JSONArray st = stops(r);
        int n = 0;
        java.util.Set<String> seen = new java.util.HashSet<>(), read = new java.util.HashSet<>();
        String uid = Cloud.user() != null ? Cloud.user().getUid() : "";
        boolean team = src(c, SRC_TEAM, false);
        if (src(c, SRC_ONIT, true)) {
            read.add("meet");
            JSONArray all = MeetingsActivity.Store.all(c);
            for (int i = 0; i < all.length(); i++) {
                JSONObject m = all.optJSONObject(i);
                if (m == null || m.optBoolean("deleted")) continue;
                long s = m.optLong("start");
                if (s < d0 || s >= d1) continue;
                if (!team && !uid.isEmpty() && !uid.equals(m.optString("by")) && !isGuest(m, uid)) continue;
                String addr = m.optString("address").isEmpty() ? m.optString("place") : m.optString("address");
                if (m.optDouble("lat", 0) == 0 && (addr.isEmpty() || online(addr))) continue;
                long e = m.optLong("end");
                JSONObject x = stop("meet", m.optString("id"), m.optString("title"), m.optString("client"), m.optString("phone"), addr);
                try {
                    x.put("src", m.optString("from").isEmpty() ? "On IT" : "On IT \u00B7 " + m.optString("from"));
                    x.put("lat", m.optDouble("lat", 0)).put("lng", m.optDouble("lng", 0)).put("fix", s).put("promised", s)
                            .put("dur", e > s ? (int) ((e - s) / 60_000L) : DEFAULT_DUR);
                } catch (Exception ignored) { Err.log(ignored); }
                if (upsert(st, x, seen)) n++;
            }
        }
        if (c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
            Uri.Builder b = CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(b, d0);
            android.content.ContentUris.appendId(b, d1);
            String[] cols = {CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END, CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.DESCRIPTION, CalendarContract.Instances.ALL_DAY,
                    CalendarContract.Instances.CALENDAR_ID};
            java.util.Map<String, String> labels = calendarLabels(c);
            java.util.Set<String> off = offCalendars(c);
            try (Cursor cu = c.getContentResolver().query(b.build(), cols, null, null, CalendarContract.Instances.BEGIN)) {
                read.add("cal");
                while (cu != null && cu.moveToNext()) {
                    String loc = cu.getString(4) == null ? "" : cu.getString(4).trim();
                    String desc = cu.getString(5) == null ? "" : cu.getString(5);
                    if (loc.isEmpty() || online(loc) || cu.getInt(6) == 1 || desc.trim().endsWith("On IT")) continue;   // On IT's own copies come from the meetings
                    String cal = String.valueOf(cu.getLong(7));
                    if (off.contains(cal)) continue;
                    long s = cu.getLong(2), e = cu.getLong(3);
                    JSONObject x = stop("cal", cu.getLong(0) + "@" + s, cu.getString(1) == null ? "" : cu.getString(1), "", "", loc);
                    try {
                        x.put("fix", s).put("promised", s).put("dur", e > s ? (int) ((e - s) / 60_000L) : DEFAULT_DUR).put("calId", cal)
                                .put("src", labels.containsKey(cal) ? labels.get(cal) : "\u05D9\u05D5\u05DE\u05DF");
                    } catch (Exception ignored) { Err.log(ignored); }
                    if (upsert(st, x, seen)) n++;
                }
            } catch (Exception ignored) { Err.log(ignored); }
        }
        // Outlook directly (Microsoft account connected with calendar permission) - network, so off the UI thread
        if (src(c, SRC_OUTLOOK, true) && OutlookMail.calendarOn(c) && android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            try {
                JSONArray ev = OutlookMail.events(c, d0, d1);
                read.add("ol");
                for (int i = 0; i < ev.length(); i++) {
                    JSONObject o = ev.getJSONObject(i);
                    long s = o.optLong("start"), e = o.optLong("end");
                    if (o.optDouble("lat", 0) == 0 && (o.optString("loc").isEmpty() || online(o.optString("loc")))) continue;
                    JSONObject x = stop("ol", o.optString("id"), o.optString("title"), "", "", o.optString("loc"));
                    x.put("src", "Outlook \u00B7 " + CallLogger.prefs(c).getString("ol_user", "")).put("link", o.optString("link"));
                    x.put("lat", o.optDouble("lat", 0)).put("lng", o.optDouble("lng", 0)).put("fix", s).put("promised", s)
                            .put("dur", e > s ? (int) ((e - s) / 60_000L) : DEFAULT_DUR);
                    if (upsert(st, x, seen)) n++;
                }
                CallLogger.prefs(c).edit().remove("route_ol_err").apply();
            } catch (Exception ex) {
                CallLogger.prefs(c).edit().putString("route_ol_err", String.valueOf(ex.getMessage())).apply();
            }
        }
        // tasks due that day with a place or a client
        if (src(c, SRC_TASKS, true)) {
            read.add("task");
            for (com.clientcaller.app.Tasks.Task t : com.clientcaller.app.Tasks.all(c)) {
                if (t.isDone() || t.dueAt < d0 || t.dueAt >= d1) continue;
                boolean placed = t.lat != 0 || t.lng != 0 || !t.place.trim().isEmpty();
                if (!placed && t.client.trim().isEmpty()) continue;
                if (upsert(st, taskStop(t), seen)) n++;
            }
        }
        // reminders that day with a place
        if (src(c, SRC_REM, true)) {
            read.add("rem");
            JSONArray rems = Reminders.all(c);
            for (int i = 0; i < rems.length(); i++) {
                JSONObject m = rems.optJSONObject(i);
                if (m == null || m.optBoolean("done") || m.optBoolean("deleted") || !Reminders.mine(m)) continue;
                long w = m.optLong("when");
                if (w < d0 || w >= d1) continue;
                JSONObject pl = m.optJSONObject("place");
                String addr = pl == null ? "" : (pl.optString("address").isEmpty() ? pl.optString("name") : pl.optString("address"));
                if (addr.isEmpty() && (pl == null || pl.optDouble("lat", 0) == 0)) continue;
                String title = m.optString("text").isEmpty() ? m.optString("title") : m.optString("text");
                JSONObject x = stop("rem", m.optString("id"), title, m.optString("client"), m.optString("phone"), addr);
                try {
                    x.put("lat", pl == null ? 0 : pl.optDouble("lat", 0)).put("lng", pl == null ? 0 : pl.optDouble("lng", 0))
                            .put("fix", w).put("promised", w).put("dur", 15).put("src", "\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA");
                } catch (Exception ignored) { Err.log(ignored); }
                if (upsert(st, x, seen)) n++;
            }
        }
        // what was removed from its source (or moved to another day / went online) leaves the route, if not done yet
        JSONArray out = new JSONArray();
        java.util.Set<String> hid = hidden(r);
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x == null) continue;
            String k = x.optString("kind");
            if (hid.contains(k + "|" + x.optString("ref")) && !x.optBoolean("done")) continue;   // removed by hand: stays out
            boolean gone = read.contains(k) && !x.optBoolean("done") && !x.optBoolean("manual") && !seen.contains(k + "|" + x.optString("ref"));
            if (gone) continue;
            applyPlace(c, x);   // an address I entered for this meeting (kept in On IT, not in Outlook)
            out.put(x);
        }
        // until the route is planned: in time order (fixed times first, by time)
        if (r.optLong("planned") == 0) {
            java.util.List<JSONObject> l = new java.util.ArrayList<>();
            for (int i = 0; i < out.length(); i++) l.add(out.optJSONObject(i));
            java.util.Collections.sort(l, (a, b2) -> Long.compare(a.optLong("fix") == 0 ? Long.MAX_VALUE : a.optLong("fix"), b2.optLong("fix") == 0 ? Long.MAX_VALUE : b2.optLong("fix")));
            out = new JSONArray();
            for (JSONObject x : l) out.put(x);
        }
        try { r.put("stops", out); } catch (Exception ignored) { Err.log(ignored); }
        return n;
    }

    // ------------------------------------------------------------------ addresses I entered for calendar meetings

    static final String PLACES = "route_mplace";   // {"r:<kind|ref>": {a,la,lo}, "t:<title>": {a,la,lo}}

    private static String titleKey(JSONObject x) {
        return "t:" + norm(x.optString("title")).replaceAll("\\d+", "").trim();
    }

    /** Keeps the address I gave a meeting: for this meeting, and (series) for every meeting with the same name. */
    static void rememberPlace(Context c, JSONObject x, boolean series) {
        try {
            JSONObject m = new JSONObject(CallLogger.prefs(c).getString(PLACES, "{}"));
            String a = x.optString("addr");
            String rk = "r:" + x.optString("kind") + "|" + x.optString("ref");
            if (a.isEmpty()) { m.remove(rk); m.remove(titleKey(x)); }
            else {
                JSONObject v = new JSONObject().put("a", a).put("la", x.optDouble("lat", 0)).put("lo", x.optDouble("lng", 0));
                if (!x.optString("ref").isEmpty()) m.put(rk, v);
                if (series && !x.optString("title").trim().isEmpty()) m.put(titleKey(x), v); else m.remove(titleKey(x));
            }
            CallLogger.prefs(c).edit().putString(PLACES, m.toString()).apply();
        } catch (Exception ignored) { Err.log(ignored); }
    }

    static boolean remembersSeries(Context c, JSONObject x) {
        try { return new JSONObject(CallLogger.prefs(c).getString(PLACES, "{}")).has(titleKey(x)); } catch (Exception e) { return false; }
    }

    /** A meeting from a calendar gets the address I entered for it (or for its series). */
    static void applyPlace(Context c, JSONObject x) {
        if (x.optBoolean("addrUser") || x.optBoolean("manual")) return;
        try {
            JSONObject m = new JSONObject(CallLogger.prefs(c).getString(PLACES, "{}"));
            JSONObject v = m.optJSONObject("r:" + x.optString("kind") + "|" + x.optString("ref"));
            if (v == null) v = m.optJSONObject(titleKey(x));
            if (v == null) return;
            x.put("addr", v.optString("a")).put("lat", v.optDouble("la", 0)).put("lng", v.optDouble("lo", 0)).put("addrUser", true).remove("mi");
            x.remove("leg");
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** Online meetings (Teams / Zoom / a link) are not a place to drive to. */
    static boolean online(String loc) {
        return loc != null && loc.toLowerCase(Locale.ROOT).matches("(?s).*(teams|zoom|meet\\.google|google meet|webex|skype|https?:|www\\.|\u05DE\u05E7\u05D5\u05D5\u05E0|\u05D0\u05D5\u05E0\u05DC\u05D9\u05D9\u05DF|online|\u05D5\u05D9\u05E8\u05D8\u05D5\u05D0\u05DC|\u05E9\u05D9\u05D7\u05EA \u05D5\u05D9\u05D3\u05D0\u05D5).*");
    }

    /** New stop -> added (true); a stop already there from the same source -> brought up to date (title, time, place, label). */
    static boolean upsert(JSONArray st, JSONObject x, java.util.Set<String> seen) {
        String kind = x.optString("kind"), ref = x.optString("ref");
        seen.add(kind + "|" + ref);
        for (int i = 0; i < st.length(); i++) {
            JSONObject o = st.optJSONObject(i);
            if (o == null || !kind.equals(o.optString("kind")) || !ref.equals(o.optString("ref"))) continue;
            try {
                long oldFix = o.optLong("fix");
                o.put("title", x.optString("title")).put("src", x.optString("src"));
                if (!x.optString("client").isEmpty()) o.put("client", x.optString("client"));
                if (!x.optString("phone").isEmpty()) o.put("phone", x.optString("phone"));
                for (String f : new String[]{"calId", "link"}) if (x.has(f)) o.put(f, x.opt(f));
                if (x.optLong("fix") != oldFix) {
                    o.put("fix", x.optLong("fix"));
                    if (o.optLong("promised") == oldFix) o.put("promised", x.optLong("fix"));
                    o.put("dur", x.optInt("dur", DEFAULT_DUR));
                }
                if (o.optBoolean("addrUser")) { /* the address I entered wins over the calendar's */ }
                else if (!x.optString("addr").isEmpty() && !x.optString("addr").equals(o.optString("addr"))) {
                    o.put("addr", x.optString("addr")).put("lat", x.optDouble("lat", 0)).put("lng", x.optDouble("lng", 0)).remove("mi");
                    o.remove("leg");
                } else if (x.optDouble("lat", 0) != 0) o.put("lat", x.optDouble("lat")).put("lng", x.optDouble("lng"));
            } catch (Exception ignored) { Err.log(ignored); }
            return false;
        }
        if (same(st, x.optString("title"), x.optLong("fix"))) return false;   // the same meeting from another calendar
        st.put(x);
        return true;
    }

    /** A task as a stop: its place (or the client's address), its time when it has one (not 00:00). */
    static boolean addTask(JSONArray st, com.clientcaller.app.Tasks.Task t) {
        st.put(taskStop(t));
        return true;
    }

    static JSONObject taskStop(com.clientcaller.app.Tasks.Task t) {
        JSONObject x = stop("task", String.valueOf(t.id), t.title, t.client, t.phone, t.place);
        try {
            x.put("lat", t.lat).put("lng", t.lng).put("src", "\u05DE\u05E9\u05D9\u05DE\u05D4");
            Calendar k = Calendar.getInstance();
            k.setTimeInMillis(t.dueAt);
            if (t.dueAt > 0 && (k.get(Calendar.HOUR_OF_DAY) != 0 || k.get(Calendar.MINUTE) != 0)) x.put("fix", t.dueAt).put("promised", t.dueAt);
        } catch (Exception ignored) { Err.log(ignored); }
        return x;
    }

    // ------------------------------------------------------------------ "add to the schedule" from a ticket / task

    /** Asks for the day and how long it takes, then puts the stop into that day's schedule where it adds the least driving. */
    static void addDialog(final android.app.Activity a, final JSONObject x) {
        final long today = dayStart(System.currentTimeMillis());
        final String[] dayNames = {T.t("\u05D4\u05D9\u05D5\u05DD"), T.t("\u05DE\u05D7\u05E8"), T.t("\u05DE\u05D7\u05E8\u05EA\u05D9\u05D9\u05DD"), T.t("\u05D1\u05D7\u05E8 \u05EA\u05D0\u05E8\u05D9\u05DA\u2026")};
        final int[] durs = {15, 30, 45, 60, 90, 120, 180, 240, 480};
        final String[] durNames = new String[durs.length];
        for (int i = 0; i < durs.length; i++) durNames[i] = durs[i] < 60 ? durs[i] + " " + T.t("\u05D3\u05E7'") : durs[i] == 480 ? T.t("\u05D9\u05D5\u05DD \u05E9\u05DC\u05DD") : (durs[i] / 60.0 + "").replace(".0", "").replace(".5", "½") + " " + T.t("\u05E9\u05E2\u05D5\u05EA");
        new android.app.AlertDialog.Builder(a).setTitle("🗓️ " + T.t("\u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05DC\u05DC\u05D5\"\u05D6 \u05E9\u05DC \u05D0\u05D9\u05D6\u05D4 \u05D9\u05D5\u05DD?")).setItems(dayNames, (d, w) -> {
            Runnable after;
            if (w == 3) {
                Calendar k = Calendar.getInstance();
                new android.app.DatePickerDialog(a, (v, y, m, dd) -> {
                    Calendar s = Calendar.getInstance();
                    s.set(y, m, dd, 0, 0, 0);
                    askDur(a, x, dayStart(s.getTimeInMillis()), durs, durNames);
                }, k.get(Calendar.YEAR), k.get(Calendar.MONTH), k.get(Calendar.DAY_OF_MONTH)).show();
                return;
            }
            askDur(a, x, today + w * 86400_000L + 3600_000L, durs, durNames);
        }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private static void askDur(final android.app.Activity a, final JSONObject x, final long day0, final int[] durs, final String[] durNames) {
        final long day = dayStart(day0);
        new android.app.AlertDialog.Builder(a).setTitle("⏱️ " + T.t("\u05DB\u05DE\u05D4 \u05D6\u05DE\u05DF \u05D6\u05D4 \u05D3\u05D5\u05E8\u05E9?")).setItems(durNames, (d, w) -> {
            try { x.put("dur", durs[w]); } catch (Exception ignored) { Err.log(ignored); }
            android.widget.Toast.makeText(a, T.t("\u05DE\u05E9\u05D1\u05E5 \u05D1\u05DC\u05D5\"\u05D6\u2026"), android.widget.Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                final int[] res = schedule(a, day, x);
                a.runOnUiThread(() -> {
                    if (res[0] < 0) { android.widget.Toast.makeText(a, T.t("\u05DB\u05D1\u05E8 \u05E0\u05DE\u05E6\u05D0 \u05D1\u05DC\u05D5\"\u05D6 \u05E9\u05DC \u05D4\u05D9\u05D5\u05DD \u05D4\u05D6\u05D4"), android.widget.Toast.LENGTH_LONG).show(); return; }
                    JSONObject r = load(a, day);
                    JSONObject s = null;
                    JSONArray st = stops(r);
                    for (int i = 0; i < st.length(); i++) if (x.optString("id").equals(st.optJSONObject(i).optString("id"))) s = st.optJSONObject(i);
                    String when = s != null && s.optLong("arr") > 0 ? " · " + T.t("\u05D4\u05D2\u05E2\u05D4 \u05DE\u05E9\u05D5\u05E2\u05E8\u05EA") + " " + hm(s.optLong("arr")) : "";
                    String msg = T.t("\u05E0\u05D5\u05E1\u05E3 \u05DC\u05DC\u05D5\"\u05D6 \u05E9\u05DC") + " " + new java.text.SimpleDateFormat("EEEE d/M", java.util.Locale.getDefault()).format(new java.util.Date(day))
                            + "\n" + T.t("\u05EA\u05D7\u05E0\u05D4") + " " + (res[0] + 1) + " " + T.t("\u05DE\u05EA\u05D5\u05DA") + " " + res[1] + when
                            + (res[2] == 1 ? "\n" + T.t("\u26A0\uFE0F \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05DB\u05EA\u05D5\u05D1\u05EA \u2013 \u05E0\u05D5\u05E1\u05E3 \u05D1\u05E1\u05D5\u05E3. \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E2\u05D3\u05DB\u05DF \u05DB\u05EA\u05D5\u05D1\u05EA \u05D1\u05DE\u05E1\u05DC\u05D5\u05DC.") : "");
                    new android.app.AlertDialog.Builder(a).setTitle("✅ " + T.t("\u05E0\u05D5\u05E1\u05E3 \u05DC\u05DC\u05D5\"\u05D6")).setMessage(msg)
                            .setPositiveButton("🗺️ " + T.t("\u05E4\u05EA\u05D7 \u05D0\u05EA \u05DE\u05E1\u05DC\u05D5\u05DC \u05D4\u05D9\u05D5\u05DD"), (q, z) -> a.startActivity(new Intent(a, RouteActivity.class).putExtra("day", day)))
                            .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
                });
            }).start();
        }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    /** Background thread. @return {position, count, 1 = no place found} or {-1} when it is in that day already. */
    static int[] schedule(Context c, long day, JSONObject x) {
        JSONObject r = load(c, day);
        JSONArray st = stops(r);
        if (has(st, x.optString("kind"), x.optString("ref"))) return new int[]{-1};
        try { x.put("manual", true); } catch (Exception ignored) { Err.log(ignored); }   // chosen by hand: a refresh from the sources keeps it
        JSONObject one = new JSONObject();
        try { one.put("stops", new JSONArray().put(x)); } catch (Exception ignored) { Err.log(ignored); }
        locate(c, one);
        boolean noPlace = x.optDouble("lat", 0) == 0 && x.optDouble("lng", 0) == 0;
        int first = 0;
        for (int i = 0; i < st.length(); i++) if (st.optJSONObject(i) != null && st.optJSONObject(i).optBoolean("done")) first = i + 1;
        int best = st.length();
        if (!noPlace) {
            long bestCost = Long.MAX_VALUE;
            for (int pos = first; pos <= st.length(); pos++) {
                try {
                    JSONObject copy = new JSONObject(r.toString());
                    copy.remove("mx");
                    JSONArray cs = stops(copy), ns = new JSONArray();
                    for (int i = 0; i < cs.length(); i++) { if (i == pos) ns.put(new JSONObject(x.toString())); ns.put(cs.get(i)); }
                    if (pos == cs.length()) ns.put(new JSONObject(x.toString()));
                    copy.put("stops", ns);
                    timeline(copy);
                    long cost = 0;
                    for (int i = 0; i < ns.length(); i++) { JSONObject y = ns.getJSONObject(i); cost += y.optLong("drive") + y.optLong("late") * 4; }
                    JSONObject last = ns.getJSONObject(ns.length() - 1);
                    if (last.optLong("dep") > dayStart(day) + 20 * 3600_000L) cost += 600;   // past 20:00
                    if (cost < bestCost) { bestCost = cost; best = pos; }
                } catch (Exception ignored) { Err.log(ignored); }
            }
        }
        JSONArray ns = new JSONArray();
        for (int i = 0; i < st.length(); i++) { if (i == best) ns.put(x); ns.put(st.opt(i)); }
        if (best >= st.length()) ns.put(x);
        try { r.put("stops", ns); r.remove("mx"); } catch (Exception ignored) { Err.log(ignored); }
        timeline(r);
        save(c, r);
        return new int[]{best, ns.length(), noPlace ? 1 : 0};
    }

    /** calendar id -> its label, from the phone's calendars table. */
    static java.util.Map<String, String> calendarLabels(Context c) {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        String[] cols = {CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.ACCOUNT_TYPE};
        try (Cursor q = c.getContentResolver().query(CalendarContract.Calendars.CONTENT_URI, cols, null, null, null)) {
            while (q != null && q.moveToNext()) m.put(String.valueOf(q.getLong(0)), calLabel(q.getString(3), q.getString(2), q.getString(1)));
        } catch (Exception ignored) { Err.log(ignored); }
        return m;
    }

    /** "Google \u00B7 ron@gmail.com \u00B7 Work" for a phone calendar. */
    static String calLabel(String type, String account, String name) {
        String t = type == null ? "" : type.toLowerCase(Locale.ROOT);
        String kind = t.contains("google") ? "Google" : t.contains("outlook") || t.contains("microsoft") ? "Outlook" : t.contains("exchange") || t.contains("eas") ? "Exchange"
                : t.contains("samsung") || t.contains("osp") ? "Samsung" : t.contains("local") ? "\u05D1\u05D8\u05DC\u05E4\u05D5\u05DF" : "\u05D9\u05D5\u05DE\u05DF";
        StringBuilder s = new StringBuilder(kind);
        if (account != null && !account.isEmpty() && account.contains("@")) s.append(" \u00B7 ").append(account);
        if (name != null && !name.isEmpty() && !name.equals(account)) s.append(" \u00B7 ").append(name);
        return s.toString();
    }

    /** Done in the route = done in its source (task / reminder). */
    static void markSource(Context c, JSONObject x, boolean done) {
        try {
            if ("task".equals(x.optString("kind"))) com.clientcaller.app.Tasks.setDone(c, Long.parseLong(x.optString("ref")), done);
            else if ("rem".equals(x.optString("kind")) && done) Reminders.markDone(c, x.optString("ref"));
        } catch (Exception ignored) { Err.log(ignored); }
    }

    // ------------------------------------------------------------------ which calendars feed the route

    static final String SRC_ONIT = "route_src_onit", SRC_TEAM = "route_src_team", SRC_OUTLOOK = "route_src_ol", OFF_CALS = "route_cal_off",
            SRC_TASKS = "route_src_tasks", SRC_REM = "route_src_rem";

    static boolean src(Context c, String key, boolean def) { return CallLogger.prefs(c).getBoolean(key, def); }

    /** Phone calendars the user turned off (new calendars are on). */
    static java.util.Set<String> offCalendars(Context c) {
        java.util.Set<String> s = new java.util.HashSet<>();
        for (String x : CallLogger.prefs(c).getString(OFF_CALS, "").split(",")) if (!x.trim().isEmpty()) s.add(x.trim());
        return s;
    }

    /** Removes stops (not done yet) that came from a source that is now off. */
    static void prune(Context c, JSONObject r) {
        JSONArray st = stops(r), out = new JSONArray();
        java.util.Set<String> off = offCalendars(c);
        boolean onit = src(c, SRC_ONIT, true), ol = src(c, SRC_OUTLOOK, true) && OutlookMail.calendarOn(c), tasks = src(c, SRC_TASKS, true), rem = src(c, SRC_REM, true);
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x == null) continue;
            String k = x.optString("kind");
            boolean drop = !x.optBoolean("done") && (("meet".equals(k) && !onit) || ("ol".equals(k) && !ol) || ("cal".equals(k) && off.contains(x.optString("calId")))
                    || ("task".equals(k) && !tasks && !x.optBoolean("manual")) || ("rem".equals(k) && !rem));
            if (!drop) out.put(x);
        }
        try { if (out.length() != st.length()) r.put("stops", out); } catch (Exception ignored) { Err.log(ignored); }
    }

    /** The same meeting from another calendar (e.g. Outlook synced to the phone as well): same start, similar title. */
    static boolean same(JSONArray st, String title, long start) {
        String t = norm(title);
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x == null || x.optLong("fix") != start) continue;
            String o = norm(x.optString("title"));
            if (t.isEmpty() || o.isEmpty() || t.equals(o) || t.contains(o) || o.contains(t)) return true;
        }
        return false;
    }

    private static String norm(String s) {
        return s == null ? "" : s.replaceAll("[^\\p{L}\\p{N}]+", "").toLowerCase(Locale.ROOT);
    }

    private static boolean isGuest(JSONObject m, String uid) {
        JSONArray who = m.optJSONArray("who");
        if (who != null) for (int i = 0; i < who.length(); i++) {
            JSONObject w = who.optJSONObject(i);
            if (w != null && uid.equals(w.optString("id"))) return true;
        }
        return false;
    }

    static boolean has(JSONArray st, String kind, String ref) {
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x != null && kind.equals(x.optString("kind")) && ref.equals(x.optString("ref"))) return true;
        }
        return false;
    }

    static JSONObject stop(String kind, String ref, String title, String client, String phone, String addr) {
        JSONObject x = new JSONObject();
        try {
            x.put("id", Long.toString(System.nanoTime(), 36)).put("kind", kind).put("ref", ref).put("title", title == null ? "" : title)
                    .put("client", client == null ? "" : client).put("phone", phone == null ? "" : phone).put("addr", addr == null ? "" : addr)
                    .put("dur", DEFAULT_DUR);
        } catch (Exception ignored) { Err.log(ignored); }
        return x;
    }

    /** Coordinates for stops that have only an address (background thread). @return how many are still without a place. */
    static int locate(Context c, JSONObject r) {
        JSONArray st = stops(r);
        int missing = 0;
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x == null || (x.optDouble("lat", 0) != 0 || x.optDouble("lng", 0) != 0)) continue;
            String a = x.optString("addr");
            if (a.isEmpty() && !x.optString("client").isEmpty()) a = Car.addressOf(c, x.optString("client"), x.optString("phone"));
            double[] ll = Geo.findCoords(a);
            if (ll == null) ll = LeaveAlert.geocode(c, a);
            if (ll == null) { missing++; continue; }
            try { x.put("lat", ll[0]).put("lng", ll[1]); if (x.optString("addr").isEmpty()) x.put("addr", a); } catch (Exception ignored) { Err.log(ignored); }
        }
        return missing;
    }

    // ------------------------------------------------------------------ the timeline

    /** Arrival / leaving time of every stop in the current order (fields "arr", "dep", "drive", "late" in minutes). */
    static final long LEAVE_EARLY_MIN = 10;   // arrive this much before a meeting with a set time

    /**
     * The departure, when it was not set by hand: back from the first stop with a set time (its time \u2212 the drive \u2212
     * 10 minutes), not before now on today; with no set time \u2013 now (today) or 08:00. Then the timeline.
     */
    static void timeline(JSONObject r) {
        long day0 = dayStart(r.optLong("day")), now = System.currentTimeMillis();
        boolean today = day0 == dayStart(now);
        if (!r.optBoolean("tfixed")) {
            long base = today ? now : day0 + 8 * 3600_000L;
            pass(r, base);
            JSONArray st = stops(r);
            long t = base;
            for (int i = 0; i < st.length(); i++) {
                JSONObject x = st.optJSONObject(i);
                if (x == null || x.optBoolean("done")) continue;
                if (x.optLong("fix") > 0) t = x.optLong("fix") - x.optLong("drive") * 60_000L - LEAVE_EARLY_MIN * 60_000L;
                break;
            }
            if (today) t = Math.max(now, t);
            else if (t < day0) t = day0;
            try { r.put("startAt", t).put("sauto", true); } catch (Exception ignored) { Err.log(ignored); }
        }
        pass(r, r.optLong("startAt"));
    }

    /** One run over the stops from the departure t: each stop leaves from the stop before it. */
    private static void pass(JSONObject r, long t) {
        JSONArray st = stops(r);
        if (t == 0) t = Math.max(System.currentTimeMillis(), dayStart(r.optLong("day")) + 8 * 3600_000L);
        JSONArray mx = null;
        try { mx = new JSONArray(r.optString("mx", "")); } catch (Exception ignored) { Err.log(ignored); }
        double sl = r.optDouble("slat", 0), sg = r.optDouble("slng", 0);
        String prevId = "";
        int prevMi = 0;
        double pl = sl, pg = sg;
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x == null) continue;
            long drive;
            int mi = x.optInt("mi", -1);
            // this stop leaves from another place than the stop before it (set by hand)
            boolean ownFrom = x.optDouble("fla", 0) != 0 || x.optDouble("flo", 0) != 0;
            if (ownFrom) { pl = x.optDouble("fla"); pg = x.optDouble("flo"); }
            if (ownFrom) drive = crow(pl, pg, x.optDouble("lat", 0), x.optDouble("lng", 0));
            else if (x.has("leg") && prevId.equals(x.optString("legFrom"))) drive = x.optLong("leg");
            else if (mx != null && mi > 0 && prevMi >= 0 && prevMi < mx.length() && mx.optJSONArray(prevMi) != null)
                drive = Math.round(mx.optJSONArray(prevMi).optDouble(mi, 0) * r.optDouble("traffic", 1));
            else drive = crow(pl, pg, x.optDouble("lat", 0), x.optDouble("lng", 0));
            boolean unknown = (pl == 0 && pg == 0) || (x.optDouble("lat", 0) == 0 && x.optDouble("lng", 0) == 0);
            try { x.put("unknown", unknown && !x.has("leg")); } catch (Exception ignored) { Err.log(ignored); }
            if (x.optBoolean("done") && x.optLong("here") > 0) t = Math.max(t, x.optLong("here"));
            long arr = t + drive * 1000;
            long fix = x.optLong("fix");
            long late = fix > 0 && arr > fix ? (arr - fix) / 60_000L : 0;
            long begin = fix > 0 ? Math.max(arr, fix) : arr;
            long dep = begin + x.optInt("dur", DEFAULT_DUR) * 60_000L;
            try { x.put("arr", arr).put("dep", dep).put("drive", drive / 60).put("late", late); } catch (Exception ignored) { Err.log(ignored); }
            t = dep;
            prevId = x.optString("id");
            prevMi = mi;
            pl = x.optDouble("lat", 0);
            pg = x.optDouble("lng", 0);
        }
    }

    /** Seconds by the air distance (x1.35 road, 45 km/h, +2 min), when there is no table. */
    static long crow(double a, double b, double c, double d) {
        if ((a == 0 && b == 0) || (c == 0 && d == 0)) return 15 * 60;
        float[] m = new float[1];
        Location.distanceBetween(a, b, c, d, m);
        return Math.round(m[0] * 1.35 / (45000.0 / 3600)) + 120;
    }

    /** Server planning (background thread): reorders the stops, stores the table and the traffic legs. @return error or null. */
    static String plan(Context c, JSONObject r) {
        if (!(Sync.on() && Cloud.user() != null)) return "cloud";
        JSONArray st = stops(r), with = new JSONArray(), without = new JSONArray(), req = new JSONArray();
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x == null) continue;
            if (x.optBoolean("done")) continue;
            if (x.optDouble("lat", 0) == 0 && x.optDouble("lng", 0) == 0) { without.put(x); continue; }
            with.put(x);
            try { req.put(new JSONObject().put("lat", x.optDouble("lat")).put("lng", x.optDouble("lng")).put("fix", x.optLong("fix")).put("dur", x.optInt("dur", DEFAULT_DUR))); } catch (Exception ignored) { Err.log(ignored); }
        }
        if (with.length() == 0) return "empty";
        try {
            Map<String, Object> m = new HashMap<>();
            m.put("kind", "route");
            m.put("text", "");
            m.put("lat", r.optDouble("slat"));
            m.put("lng", r.optDouble("slng"));
            m.put("now", String.valueOf(r.optLong("startAt")));
            m.put("cands", req.toString());
            m.put("by", Cloud.user().getUid());
            m.put("at", System.currentTimeMillis());
            DocumentReference ref = Tasks.await(Cloud.col("aiReq").add(m), 10, TimeUnit.SECONDS);
            for (int i = 0; i < 30; i++) {
                Thread.sleep(1500);
                DocumentSnapshot d = Tasks.await(ref.get(), 6, TimeUnit.SECONDS);
                String s = d.getString("status");
                if ("error".equals(s)) return String.valueOf(d.getString("error"));
                if (!"done".equals(s)) continue;
                java.util.List<?> order = (java.util.List<?>) d.get("order"), legs = (java.util.List<?>) d.get("legs");
                JSONArray mx = new JSONArray(String.valueOf(d.getString("mx")));
                JSONArray out = new JSONArray();
                // done stops stay first (the past), then the new order, then stops without a place
                for (int k = 0; k < st.length(); k++) if (st.optJSONObject(k) != null && st.optJSONObject(k).optBoolean("done")) out.put(st.optJSONObject(k));
                String prevId = "";
                double tableSum = 0, legSum = 0;
                int prevMi = 0;
                for (int k = 0; k < order.size(); k++) {
                    int idx = ((Number) order.get(k)).intValue();
                    JSONObject x = with.getJSONObject(idx);
                    x.put("mi", idx + 1);
                    long leg = legs != null && k < legs.size() ? ((Number) legs.get(k)).longValue() : 0;
                    x.put("leg", leg).put("legFrom", prevId);
                    tableSum += mx.getJSONArray(prevMi).optDouble(idx + 1, 0);
                    legSum += leg;
                    prevId = x.optString("id");
                    prevMi = idx + 1;
                    out.put(x);
                }
                for (int k = 0; k < without.length(); k++) out.put(without.get(k));
                r.put("stops", out).put("mx", mx.toString()).put("src", String.valueOf(d.getString("source")))
                        .put("traffic", tableSum > 0 && legSum > 0 ? legSum / tableSum : 1).put("planned", System.currentTimeMillis());
                timeline(r);
                return null;
            }
            return "timeout";
        } catch (Exception e) {
            return String.valueOf(e.getMessage());
        }
    }

    // ------------------------------------------------------------------ messages

    static String lateText(JSONObject x, long delayMin, long eta) {
        String who = x.optString("client").isEmpty() ? "" : " " + x.optString("client");
        return "\u05E9\u05DC\u05D5\u05DD" + who + ", \u05D0\u05E0\u05D9 \u05D1\u05D3\u05E8\u05DA \u05D0\u05DC\u05D9\u05DA \u2013 \u05E6\u05E4\u05D5\u05D9 \u05D0\u05D9\u05D7\u05D5\u05E8 \u05E9\u05DC \u05DB-" + delayMin + " \u05D3\u05E7'. \u05E9\u05E2\u05EA \u05D4\u05D2\u05E2\u05D4 \u05DE\u05E9\u05D5\u05E2\u05E8\u05EA: " + hm(eta) + ". \u05DE\u05EA\u05E0\u05E6\u05DC \u05E2\u05DC \u05D4\u05E2\u05D9\u05DB\u05D5\u05D1.";
    }

    static String etaText(JSONObject x, long arr) {
        String who = x.optString("client").isEmpty() ? "" : " " + x.optString("client");
        return "\u05E9\u05DC\u05D5\u05DD" + who + ", \u05D0\u05D2\u05D9\u05E2 \u05D0\u05DC\u05D9\u05DA \u05D4\u05D9\u05D5\u05DD \u05D1\u05E1\u05D1\u05D9\u05D1\u05D5\u05EA " + hm(arr) + " (\u00B115 \u05D3\u05E7'). \u05D0\u05E2\u05D3\u05DB\u05DF \u05D0\u05DD \u05D9\u05D4\u05D9\u05D4 \u05E9\u05D9\u05E0\u05D5\u05D9.";
    }

    static Intent whatsApp(String phone, String text) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(phone) + "?text=" + Uri.encode(text)));
    }

    // ------------------------------------------------------------------ the watch while the day runs

    static void startWatch(Context c, JSONObject r) {
        try { r.put("active", true); } catch (Exception ignored) { Err.log(ignored); }
        save(c, r);
        CallLogger.prefs(c).edit().putLong("route_active", r.optLong("day")).apply();
        alarm(c, System.currentTimeMillis() + 20_000L);
    }

    static void stopWatch(Context c, JSONObject r) {
        try { r.put("active", false); } catch (Exception ignored) { Err.log(ignored); }
        save(c, r);
        CallLogger.prefs(c).edit().remove("route_active").apply();
        c.getSystemService(AlarmManager.class).cancel(pi(c));
    }

    private static PendingIntent pi(Context c) {
        return PendingIntent.getBroadcast(c, 77310, new Intent(c, Watch.class).setAction(ACTION), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void alarm(Context c, long when) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi(c));
    }

    /** One check: where am I, arrived / left, and is the next client with a set time going to wait for me. */
    static void check(Context c) {
        long day = CallLogger.prefs(c).getLong("route_active", 0);
        if (day == 0) return;
        long now = System.currentTimeMillis();
        if (dayStart(now) != dayStart(day)) { CallLogger.prefs(c).edit().remove("route_active").apply(); return; }   // only today
        JSONObject r = load(c, day);
        if (!r.optBoolean("active")) return;
        JSONArray st = stops(r);
        Location me = LeaveAlert.where(c);
        boolean left = false;
        if (me != null) {
            for (int i = 0; i < st.length(); i++) {
                JSONObject x = st.optJSONObject(i);
                if (x == null || x.optBoolean("done") || (x.optDouble("lat", 0) == 0 && x.optDouble("lng", 0) == 0)) continue;
                float[] d = new float[1];
                Location.distanceBetween(me.getLatitude(), me.getLongitude(), x.optDouble("lat"), x.optDouble("lng"), d);
                try {
                    if (x.optLong("here") == 0 && d[0] < 300) x.put("here", now);
                    else if (x.optLong("here") > 0 && d[0] > 700) { x.put("done", true).put("left", now); left = true; }
                } catch (Exception ignored) { Err.log(ignored); }
            }
        }
        // the next stop: the first not done; if I am at one, the one after it, leaving when its time is up
        JSONObject at = null, next = null;
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x == null || x.optBoolean("done")) continue;
            if (x.optLong("here") > 0 && at == null) { at = x; continue; }
            next = x;
            break;
        }
        if (next == null && at == null) {   // all done
            stopWatch(c, r);
            return;
        }
        long wait = 10 * 60_000L;
        if (next != null && next.optLong("promised") > 0 && me != null && (next.optDouble("lat", 0) != 0 || next.optDouble("lng", 0) != 0)
                && next.optLong("promised") - now < 3 * 3600_000L) {
            long depart = at == null ? now : Math.max(now, at.optLong("here") + at.optInt("dur", DEFAULT_DUR) * 60_000L);
            float[] d = new float[1];
            Location.distanceBetween(me.getLatitude(), me.getLongitude(), next.optDouble("lat"), next.optDouble("lng"), d);
            // first the free estimate; Google with traffic (paid above the monthly free quota) only when it is getting tight
            long[] eta = LeaveAlert.etaFree(c, me.getLatitude(), me.getLongitude(), next.optDouble("lat"), next.optDouble("lng"), d[0]);
            long slack = (next.optLong("promised") - (depart + eta[0] * 1000)) / 60_000L;
            if (slack < SLACK_MIN) eta = LeaveAlert.eta(c, me.getLatitude(), me.getLongitude(), next.optDouble("lat"), next.optDouble("lng"), d[0]);
            else wait = Math.min(30, Math.max(10, slack - SLACK_MIN)) * 60_000L;   // plenty of time: check again later
            long expected = depart + eta[0] * 1000;
            long delay = (expected - next.optLong("promised")) / 60_000L;
            try { next.put("expect", expected).put("delay", delay); } catch (Exception ignored) { Err.log(ignored); }
            if (delay >= LATE_MIN && delay - next.optLong("warned", 0) >= (next.optLong("warned", 0) == 0 ? 0 : AGAIN_MIN)) {
                try { next.put("warned", delay); } catch (Exception ignored) { Err.log(ignored); }
                notifyLate(c, next, delay, expected);
            }
        }
        save(c, r);
        if (left) RouteActivity.refresh(c);
        alarm(c, now + wait);
    }

    private static void notifyLate(Context c, JSONObject x, long delay, long expected) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("route_late", T.t("\u05D0\u05D9\u05D7\u05D5\u05E8 \u05DC\u05DC\u05E7\u05D5\u05D7"), NotificationManager.IMPORTANCE_HIGH));
        int nid = 870000 + Math.abs(x.optString("id").hashCode() % 10000);
        int fl = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        String name = x.optString("client").isEmpty() ? x.optString("title") : x.optString("client");
        String text = T.t("\u05E0\u05E7\u05D1\u05E2 \u05DC-") + hm(x.optLong("promised")) + " \u00B7 " + T.t("\u05D4\u05D2\u05E2\u05D4 \u05DE\u05E9\u05D5\u05E2\u05E8\u05EA ") + hm(expected) + " " + T.t("(\u05DC\u05E4\u05D9 \u05D4\u05EA\u05E0\u05D5\u05E2\u05D4 \u05E2\u05DB\u05E9\u05D9\u05D5)");
        PendingIntent open = PendingIntent.getActivity(c, nid, new Intent(c, RouteActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fl);
        Notification.Builder b = new Notification.Builder(c, "route_late")
                .setSmallIcon(android.R.drawable.ic_menu_directions)
                .setContentTitle("\u26A0\uFE0F " + T.t("\u05E6\u05E4\u05D5\u05D9 \u05D0\u05D9\u05D7\u05D5\u05E8 \u05E9\u05DC ") + delay + T.t(" \u05D3\u05E7' \u2013 ") + name)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true);
        // a stop that is a ticket: the bot tells the client, in the background (works from a watch too)
        Notification.Action bot = "ticket".equals(x.optString("kind")) ? TicketQuick.late(c, x.optString("ref"), nid, lateText(x, delay, expected)) : null;
        if (bot != null) b.addAction(bot);
        if (!x.optString("phone").isEmpty()) {
            PendingIntent wa = PendingIntent.getActivity(c, nid + 1, whatsApp(x.optString("phone"), lateText(x, delay, expected)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fl);
            b.addAction(new Notification.Action.Builder(null, "\uD83D\uDCAC " + T.t("\u05E9\u05DC\u05D7 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E2\u05DC \u05D4\u05D0\u05D9\u05D7\u05D5\u05E8"), wa).build());
        }
        PendingIntent nav = PendingIntent.getActivity(c, nid + 2, new Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?ll=" + x.optDouble("lat") + "," + x.optDouble("lng") + "&navigate=yes")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fl);
        b.addAction(new Notification.Action.Builder(null, "\uD83E\uDDED Waze", nav).build());
        nm.notify(nid, b.build());
    }

    public static class Watch extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            final Context ac = c.getApplicationContext();
            final PendingResult pr = goAsync();
            new Thread(() -> { try { check(ac); } catch (Throwable ignored) { Err.log(ignored); } finally { pr.finish(); } }).start();
        }
    }
}
