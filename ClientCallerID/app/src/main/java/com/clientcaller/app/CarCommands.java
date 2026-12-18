package com.clientcaller.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.net.Uri;
import android.telecom.TelecomManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Voice commands from the car: the "On IT" conversation on the Android Auto screen. The driver taps \uD83C\uDFA4 and says
 * a command; it runs here (off the UI thread) and the answer is read aloud. Nothing needs the phone's screen,
 * except a WhatsApp message, which waits on the phone for one tap (WhatsApp does not send without it).
 */
final class CarCommands {
    private CarCommands() { }

    static final String HELP = "\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D5\u05DE\u05E8: \u05DE\u05D4 \u05E0\u05E9\u05D0\u05E8 \u05D4\u05D9\u05D5\u05DD \u00B7 \u05DE\u05D4 \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4 \u05D4\u05D1\u05D0\u05D4 \u00B7 \u05D4\u05DC\u05E7\u05D5\u05D7 \u05D4\u05D1\u05D0 \u00B7 \u05D0\u05E0\u05D9 \u05D1\u05D3\u05E8\u05DA \u00B7 \u05E1\u05D9\u05D9\u05DE\u05EA\u05D9 \u05D0\u05E6\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7 \u00B7 "
            + "\u05D0\u05E0\u05D9 \u05DE\u05D0\u05D7\u05E8 \u05E8\u05D1\u05E2 \u05E9\u05E2\u05D4 \u00B7 \u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF \u00B7 \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05DC\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF \u05D4\u05DE\u05D3\u05E4\u05E1\u05EA \u05DC\u05D0 \u05DE\u05D3\u05E4\u05D9\u05E1\u05D4 \u00B7 \u05EA\u05D6\u05DB\u05D9\u05E8 \u05DC\u05D9 \u05DE\u05D7\u05E8 \u05D1\u05EA\u05E9\u05E2 \u05DC\u05D4\u05D7\u05DC\u05D9\u05E3 \u05D8\u05D5\u05E0\u05E8 \u00B7 "
            + "\u05DE\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05DC\u05D4\u05D6\u05DE\u05D9\u05DF \u05DB\u05D1\u05DC\u05D9\u05DD \u00B7 \u05EA\u05D5\u05E1\u05D9\u05E3 \u05D7\u05DC\u05D1 \u05DC\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05E7\u05E0\u05D9\u05D5\u05EA";

    /** Runs what was said; returns the answer to read aloud. */
    static String run(Context c, String said) { return run(c, said, true); }

    /** keep = what is not a command is saved as a task (the car); false = null (the field / driving screen asks the AI). */
    static String run(Context c, String said, boolean keep) {
        String s = said == null ? "" : said.trim().replaceAll("[.!?]+$", "").trim();
        String n = " " + s.toLowerCase(Locale.ROOT) + " ";
        try {
            if (s.isEmpty() || n.matches(".*\\s(\u05E2\u05D6\u05E8\u05D4|\u05E4\u05E7\u05D5\u05D3\u05D5\u05EA|\u05DE\u05D4 \u05D0\u05E4\u05E9\u05E8|\u05DE\u05D4 \u05D0\u05EA\u05D4 \u05D9\u05D5\u05D3\u05E2|help)\\s.*")) return HELP;
            if (n.matches(".*\\s(\u05DE\u05D4 \u05E0\u05E9\u05D0\u05E8|\u05DE\u05D4 \u05D9\u05E9 \u05DC\u05D9|\u05DE\u05D4 \u05D9\u05E9 \u05D4\u05D9\u05D5\u05DD|\u05E1\u05D9\u05DB\u05D5\u05DD|\u05E1\u05DB\u05DD)\\s.*")) return summary(c);
            if (n.matches(".*\\s(\u05D4\u05E4\u05D2\u05D9\u05E9\u05D4 \u05D4\u05D1\u05D0\u05D4|\u05E4\u05D2\u05D9\u05E9\u05D4 \u05D4\u05D1\u05D0\u05D4|\u05D4\u05DC\u05E7\u05D5\u05D7 \u05D4\u05D1\u05D0|\u05D4\u05EA\u05D7\u05E0\u05D4 \u05D4\u05D1\u05D0\u05D4|\u05DC\u05D0\u05DF \u05E2\u05DB\u05E9\u05D9\u05D5|\u05DC\u05D0\u05DF \u05D0\u05E0\u05D9 \u05E0\u05D5\u05E1\u05E2|\u05DE\u05D4 \u05D4\u05D1\u05D0)\\s.*")) return next(c);
            Matcher call = Pattern.compile("^(?:\u05EA\u05EA\u05E7\u05E9\u05E8|\u05D4\u05EA\u05E7\u05E9\u05E8|\u05EA\u05EA\u05E7\u05E9\u05E8\u05D9|\u05D7\u05D9\u05D9\u05D2|\u05EA\u05D7\u05D9\u05D9\u05D2|\u05EA\u05D7\u05D9\u05D9\u05D2\u05D9|\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8)\\s+(?:\u05DC|\u05D0\u05DC\\s+)?(.+)$").matcher(s);
            if (call.find()) return call(c, call.group(1));
            if (n.matches(".*\\s(\u05DE\u05D0\u05D7\u05E8|\u05DE\u05D0\u05D7\u05E8\u05EA|\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8|\u05D0\u05D0\u05D7\u05E8|\u05D0\u05EA\u05E2\u05DB\u05D1|\u05DE\u05EA\u05E2\u05DB\u05D1|\u05DE\u05EA\u05E2\u05DB\u05D1\u05EA)\\s.*")) return late(c, s);
            if (n.matches(".*\\s(\u05D0\u05E0\u05D9 \u05D1\u05D3\u05E8\u05DA|\u05D9\u05E6\u05D0\u05EA\u05D9|\u05D1\u05D3\u05E8\u05DA \u05D0\u05DC\u05D9\u05D5|\u05D1\u05D3\u05E8\u05DA \u05D0\u05DC\u05D9\u05D4|\u05D9\u05D5\u05E6\u05D0 \u05E2\u05DB\u05E9\u05D9\u05D5)\\s.*")) return onMyWay(c);
            if (n.matches("^\\s(\u05E1\u05D9\u05D9\u05DE\u05EA\u05D9|\u05D2\u05DE\u05E8\u05EA\u05D9|\u05E1\u05D9\u05D9\u05DE\u05E0\u05D5|\u05D1\u05D5\u05E6\u05E2|\u05D4\u05E1\u05EA\u05D9\u05D9\u05DD|\u05D9\u05E6\u05D0\u05EA\u05D9 \u05DE\u05D4\u05DC\u05E7\u05D5\u05D7)(\\s.*)?$")) return doneHere(c);
            Matcher rem = Pattern.compile("^(?:\u05EA\u05D6\u05DB\u05D9\u05E8|\u05EA\u05D6\u05DB\u05D9\u05E8\u05D9|\u05D4\u05D6\u05DB\u05E8|\u05DC\u05D4\u05D6\u05DB\u05D9\u05E8)\\s+(?:\u05DC\u05D9\\s+)?(.+)$").matcher(s);
            if (rem.find()) return reminder(c, rem.group(1));
            Matcher tk = Pattern.compile("^(?:\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4|\u05EA\u05E4\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4|\u05E4\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4|\u05EA\u05E4\u05EA\u05D7\u05D9 \u05E7\u05E8\u05D9\u05D0\u05D4|\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA|\u05E7\u05E8\u05D9\u05D0\u05D4)\\s+(.+)$").matcher(s);
            if (tk.find()) return ticket(c, tk.group(1));
            Matcher task = Pattern.compile("^(?:\u05DE\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4|\u05EA\u05D5\u05E1\u05D9\u05E3 \u05DE\u05E9\u05D9\u05DE\u05D4|\u05D4\u05D5\u05E1\u05E3 \u05DE\u05E9\u05D9\u05DE\u05D4|\u05EA\u05D5\u05E1\u05D9\u05E4\u05D9 \u05DE\u05E9\u05D9\u05DE\u05D4|\u05DE\u05E9\u05D9\u05DE\u05D4)\\s+(.+)$").matcher(s);
            if (task.find()) return task(c, task.group(1));
            String l = list(c, s);
            if (l != null) return l;
        } catch (Throwable e) {
            return "\u05DE\u05E9\u05D4\u05D5 \u05D4\u05E9\u05EA\u05D1\u05E9: " + e.getMessage();
        }
        if (!keep) return null;
        // not a command: kept as a task, so nothing said in the car is lost
        Tasks.Task t = new Tasks.Task();
        t.title = s;
        t.notes = "\uD83D\uDE97 \u05DE\u05D4\u05E8\u05DB\u05D1";
        Tasks.save(c, t);
        return "\u05DC\u05D0 \u05D6\u05D9\u05D4\u05D9\u05EA\u05D9 \u05E4\u05E7\u05D5\u05D3\u05D4, \u05D0\u05D6 \u05E9\u05DE\u05E8\u05EA\u05D9 \u05DB\u05DE\u05E9\u05D9\u05DE\u05D4: " + s + ". \u05D0\u05DE\u05D5\u05E8 \u05E2\u05D6\u05E8\u05D4 \u05DC\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05E4\u05E7\u05D5\u05D3\u05D5\u05EA.";
    }

    // ------------------------------------------------------------------ the day

    private static String summary(Context c) {
        int open = 0, urgent = 0, tasks = 0;
        for (TicketDb.Ticket t : TicketDb.get(c).all()) if (t.isOpen()) { open++; if ("Urgent".equals(t.priority)) urgent++; }
        long end = CarService.endOfToday();
        for (Tasks.Task t : Tasks.all(c)) if (!t.isDone() && t.dueAt > 0 && t.dueAt <= end) tasks++;
        JSONObject r = today(c);
        JSONArray st = RouteDay.stops(r);
        int left = 0;
        for (int i = 0; i < st.length(); i++) if (st.optJSONObject(i) != null && !st.optJSONObject(i).optBoolean("done")) left++;
        StringBuilder a = new StringBuilder();
        a.append(open).append(" \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA");
        if (urgent > 0) a.append(", \u05DE\u05D4\u05DF ").append(urgent).append(" \u05D3\u05D7\u05D5\u05E4\u05D5\u05EA");
        a.append(". ").append(tasks).append(" \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DC\u05D4\u05D9\u05D5\u05DD. ");
        a.append(left == 0 ? "\u05D0\u05D9\u05DF \u05EA\u05D7\u05E0\u05D5\u05EA \u05E9\u05E0\u05E9\u05D0\u05E8\u05D5 \u05D1\u05DE\u05E1\u05DC\u05D5\u05DC." : "\u05E0\u05E9\u05D0\u05E8\u05D5 " + left + " \u05EA\u05D7\u05E0\u05D5\u05EA \u05D1\u05DE\u05E1\u05DC\u05D5\u05DC. ");
        JSONObject nx = nextStop(r);
        if (nx != null) a.append(" \u05D4\u05D1\u05D0\u05D4: ").append(stopLine(nx));
        return a.toString().trim();
    }

    private static String next(Context c) {
        JSONObject nx = nextStop(today(c));
        if (nx == null) return "\u05D0\u05D9\u05DF \u05E2\u05D5\u05D3 \u05EA\u05D7\u05E0\u05D5\u05EA \u05D0\u05D5 \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD.";
        return "\u05D4\u05D1\u05D0\u05D4: " + stopLine(nx);
    }

    /** Today's route, with the day's meetings / tasks / reminders read in (no planning). */
    static JSONObject today(Context c) {
        long d = RouteDay.dayStart(System.currentTimeMillis());
        JSONObject r = RouteDay.load(c, d);
        try { RouteDay.importMeetings(c, r); RouteDay.locate(c, r); RouteDay.timeline(r); RouteDay.save(c, r); } catch (Throwable ignored) { Err.log(ignored); }
        return r;
    }

    static JSONObject nextStop(JSONObject r) {
        JSONArray st = RouteDay.stops(r);
        long now = System.currentTimeMillis();
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x == null || x.optBoolean("done") || x.optLong("here") > 0) continue;
            if (x.optLong("fix") > 0 && x.optLong("fix") + x.optInt("dur", RouteDay.DEFAULT_DUR) * 60_000L < now) continue;   // already over
            return x;
        }
        return null;
    }

    static String name(JSONObject x) {
        return x.optString("client").isEmpty() ? x.optString("title") : x.optString("client");
    }

    static String stopLine(JSONObject x) {
        StringBuilder a = new StringBuilder(name(x));
        if (!x.optString("client").isEmpty() && !x.optString("title").isEmpty()) a.append(", ").append(x.optString("title"));
        if (x.optLong("fix") > 0) a.append(", \u05D1\u05E9\u05E2\u05D4 ").append(RouteDay.hm(x.optLong("fix")));
        if (!x.optString("addr").isEmpty() && !Place.isCoords(x.optString("addr").replace(" ", ""))) a.append(", \u05D1").append(x.optString("addr"));
        if (x.optLong("fix") > 0 && x.optLong("drive") > 0 && !x.optBoolean("unknown"))
            a.append(". \u05E6\u05E8\u05D9\u05DA \u05DC\u05E6\u05D0\u05EA \u05E2\u05D3 ").append(RouteDay.hm(x.optLong("fix") - x.optLong("drive") * 60_000L - 5 * 60_000L));
        return a.append(".").toString();
    }

    private static String doneHere(Context c) {
        long d = RouteDay.dayStart(System.currentTimeMillis());
        JSONObject r = RouteDay.load(c, d);
        JSONArray st = RouteDay.stops(r);
        JSONObject cur = null;
        for (int i = 0; i < st.length() && cur == null; i++) {
            JSONObject x = st.optJSONObject(i);
            if (x != null && !x.optBoolean("done") && x.optLong("here") > 0) cur = x;
        }
        if (cur == null) cur = nextStop(r);
        if (cur == null) return "\u05D0\u05D9\u05DF \u05EA\u05D7\u05E0\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4 \u05D1\u05DE\u05E1\u05DC\u05D5\u05DC \u05E9\u05DC \u05D4\u05D9\u05D5\u05DD.";
        try { cur.put("done", true); if (cur.optLong("here") == 0) cur.put("here", System.currentTimeMillis()); } catch (Exception ignored) { Err.log(ignored); }
        RouteDay.markSource(c, cur, true);
        RouteDay.timeline(r);
        RouteDay.save(c, r);
        RouteActivity.refresh(c);
        JSONObject nx = nextStop(r);
        return "\u05E1\u05D9\u05DE\u05E0\u05EA\u05D9 \u05D1\u05D5\u05E6\u05E2: " + name(cur) + "." + (nx == null ? " \u05D6\u05D5 \u05D4\u05D9\u05D9\u05EA\u05D4 \u05D4\u05EA\u05D7\u05E0\u05D4 \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 \u05D4\u05D9\u05D5\u05DD." : " \u05D4\u05D1\u05D0\u05D4: " + stopLine(nx));
    }

    // ------------------------------------------------------------------ calls and messages

    private static String call(Context c, String who) {
        String[] p = person(c, who);
        if (p == null) return "\u05DC\u05D0 \u05DE\u05E6\u05D0\u05EA\u05D9 \u05D0\u05EA " + who + " \u05D1\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D5\u05D1\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8.";
        if (p[1].isEmpty()) return "\u05D0\u05D9\u05DF \u05DE\u05E1\u05E4\u05E8 \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC" + p[0] + ".";
        if (c.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED)
            return "\u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA. \u05D0\u05E9\u05E8 \u05D0\u05D5\u05EA\u05D4 \u05E4\u05E2\u05DD \u05D0\u05D7\u05EA \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF, \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4.";
        try {
            c.getSystemService(TelecomManager.class).placeCall(Uri.fromParts("tel", p[1], null), null);
            return "\u05DE\u05EA\u05E7\u05E9\u05E8 \u05DC" + p[0] + ".";
        } catch (Throwable e) {
            return "\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9 \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8: " + e.getMessage();
        }
    }

    /** {name, phone} for "\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF" / "\u05D4\u05DC\u05E7\u05D5\u05D7 \u05D4\u05D1\u05D0" / "\u05DC\u05E7\u05D5\u05D7". */
    static String[] person(Context c, String who) {
        String w = who.trim().replaceAll("^(?:\u05DC|\u05D0\u05DC)\\s*", "").trim();
        if (w.matches("(\u05D4\u05DC\u05E7\u05D5\u05D7 \u05D4\u05D1\u05D0|\u05DC\u05E7\u05D5\u05D7 \u05D4\u05D1\u05D0|\u05D4\u05D1\u05D0|\u05D4\u05DC\u05E7\u05D5\u05D7|\u05DC\u05E7\u05D5\u05D7|\u05D4\u05EA\u05D7\u05E0\u05D4 \u05D4\u05D1\u05D0\u05D4)")) {
            JSONObject nx = nextStop(today(c));
            if (nx == null) return null;
            return new String[]{name(nx), nx.optString("phone")};
        }
        List<VoiceContact.Hit> h = VoiceContact.find(c, w.split("\\s+"));
        if (h.isEmpty() && w.startsWith("\u05DC")) h = VoiceContact.find(c, w.substring(1).split("\\s+"));
        if (h.isEmpty()) return null;
        return new String[]{h.get(0).name, h.get(0).phone == null ? "" : h.get(0).phone};
    }

    /** "\u05D0\u05E0\u05D9 \u05DE\u05D0\u05D7\u05E8 \u05E8\u05D1\u05E2 \u05E9\u05E2\u05D4" / "\u05EA\u05D5\u05D3\u05D9\u05E2 \u05DC\u05D3\u05E0\u05D4 \u05E9\u05D0\u05E0\u05D9 \u05DE\u05D0\u05D7\u05E8 \u05E2\u05E9\u05E8 \u05D3\u05E7\u05D5\u05EA": a ready WhatsApp message on the phone. */
    private static String late(Context c, String s) {
        long min = minutes(s);
        String[] p = null;
        Matcher m = Pattern.compile("(?:\u05EA\u05D5\u05D3\u05D9\u05E2|\u05EA\u05D5\u05D3\u05D9\u05E2\u05D9|\u05D4\u05D5\u05D3\u05E2|\u05EA\u05D2\u05D9\u05D3|\u05EA\u05D2\u05D9\u05D3\u05D9|\u05EA\u05DB\u05EA\u05D5\u05D1|\u05E9\u05DC\u05D7)\\s+(?:\u05DC|\u05D0\u05DC\\s+)?(.+?)\\s+(?:\u05E9|\u05DB\u05D9)").matcher(s);
        if (m.find()) p = person(c, m.group(1));
        JSONObject nx = null;
        if (p == null) {
            nx = nextStop(today(c));
            if (nx != null) p = new String[]{name(nx), nx.optString("phone")};
        }
        if (p == null) return "\u05DC\u05DE\u05D9 \u05DC\u05D4\u05D5\u05D3\u05D9\u05E2? \u05D0\u05DE\u05D5\u05E8 \u05DC\u05DE\u05E9\u05DC: \u05EA\u05D5\u05D3\u05D9\u05E2 \u05DC\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF \u05E9\u05D0\u05E0\u05D9 \u05DE\u05D0\u05D7\u05E8 \u05E8\u05D1\u05E2 \u05E9\u05E2\u05D4.";
        if (p[1].isEmpty()) return "\u05D0\u05D9\u05DF \u05DE\u05E1\u05E4\u05E8 \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC" + p[0] + ".";
        long eta = nx != null && nx.optLong("fix") > 0 ? nx.optLong("fix") + min * 60_000L : System.currentTimeMillis() + min * 60_000L;
        String text = "\u05E9\u05DC\u05D5\u05DD " + p[0] + ", \u05D0\u05E0\u05D9 \u05D1\u05D3\u05E8\u05DA \u2013 \u05E6\u05E4\u05D5\u05D9 \u05D0\u05D9\u05D7\u05D5\u05E8 \u05E9\u05DC \u05DB-" + min + " \u05D3\u05E7'" + (nx != null && nx.optLong("fix") > 0 ? ", \u05D0\u05D2\u05D9\u05E2 \u05D1\u05E1\u05D1\u05D9\u05D1\u05D5\u05EA " + RouteDay.hm(eta) : "") + ". \u05DE\u05EA\u05E0\u05E6\u05DC \u05E2\u05DC \u05D4\u05E2\u05D9\u05DB\u05D5\u05D1.";
        waNotice(c, p[0], p[1], text);
        return "\u05D4\u05DB\u05E0\u05EA\u05D9 \u05D4\u05D5\u05D3\u05E2\u05D4 \u05DC" + p[0] + " \u05E2\u05DC \u05D0\u05D9\u05D7\u05D5\u05E8 \u05E9\u05DC " + min + " \u05D3\u05E7\u05D5\u05EA. \u05D4\u05D9\u05D0 \u05DE\u05D7\u05DB\u05D4 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF, \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05D7\u05EA \u05DC\u05E9\u05DC\u05D9\u05D7\u05D4 \u05DB\u05E9\u05EA\u05E2\u05E6\u05D5\u05E8.";
    }

    /** "\u05D0\u05E0\u05D9 \u05D1\u05D3\u05E8\u05DA": the next client gets the arrival time (by the current location and traffic). */
    private static String onMyWay(Context c) {
        JSONObject r = today(c);
        JSONObject nx = nextStop(r);
        if (nx == null) return "\u05D0\u05D9\u05DF \u05EA\u05D7\u05E0\u05D4 \u05D4\u05D1\u05D0\u05D4 \u05D1\u05DE\u05E1\u05DC\u05D5\u05DC.";
        long arr = System.currentTimeMillis() + 15 * 60_000L;
        Location me = LeaveAlert.where(c);
        if (me != null && (nx.optDouble("lat", 0) != 0 || nx.optDouble("lng", 0) != 0)) {
            float[] d = new float[1];
            Location.distanceBetween(me.getLatitude(), me.getLongitude(), nx.optDouble("lat"), nx.optDouble("lng"), d);
            arr = System.currentTimeMillis() + LeaveAlert.eta(c, me.getLatitude(), me.getLongitude(), nx.optDouble("lat"), nx.optDouble("lng"), d[0])[0] * 1000;
        }
        try { nx.put("promised", arr).put("warned", 0); } catch (Exception ignored) { Err.log(ignored); }
        RouteDay.save(c, r);
        if (nx.optString("phone").isEmpty()) return "\u05D1\u05D3\u05E8\u05DA \u05DC" + name(nx) + ", \u05D4\u05D2\u05E2\u05D4 \u05DE\u05E9\u05D5\u05E2\u05E8\u05EA " + RouteDay.hm(arr) + ". \u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D4\u05D5\u05D3\u05E2\u05D4.";
        waNotice(c, name(nx), nx.optString("phone"), RouteDay.etaText(nx, arr));
        return "\u05D1\u05D3\u05E8\u05DA \u05DC" + name(nx) + ", \u05D4\u05D2\u05E2\u05D4 \u05DE\u05E9\u05D5\u05E2\u05E8\u05EA " + RouteDay.hm(arr) + ". \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05DE\u05D7\u05DB\u05D4 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05E9\u05DC\u05D9\u05D7\u05D4.";
    }

    private static long minutes(String s) {
        String t = " " + s + " ";
        if (t.contains("\u05D7\u05E6\u05D9 \u05E9\u05E2\u05D4")) return 30;
        if (t.contains("\u05E8\u05D1\u05E2 \u05E9\u05E2\u05D4")) return 15;
        if (t.contains("\u05E9\u05E2\u05D4")) return 60;
        Matcher m = Pattern.compile("(\\d+)\\s*(?:\u05D3\u05E7|\u05D3\u05E7\u05D5\u05EA|\u05D3\u05E7\u05D4)?").matcher(t);
        if (m.find()) return Long.parseLong(m.group(1));
        String[][] w = {{"\u05D7\u05DE\u05E9", "5"}, {"\u05E2\u05E9\u05E8", "10"}, {"\u05E2\u05E9\u05E8\u05D9\u05DD", "20"}, {"\u05E9\u05DC\u05D5\u05E9\u05D9\u05DD", "30"}, {"\u05D0\u05E8\u05D1\u05E2\u05D9\u05DD", "40"}};
        long v = 0;
        for (String[] x : w) if (t.contains(" " + x[0] + " ")) v = Long.parseLong(x[1]);
        return v > 0 ? v : 15;
    }

    /** A notification on the phone (not the car) that opens WhatsApp with the message ready. */
    static void waNotice(Context c, String name, String phone, String text) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("car_wa", "\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DE\u05D4\u05E8\u05DB\u05D1", NotificationManager.IMPORTANCE_DEFAULT));
        int nid = 878000 + Math.abs(phone.hashCode() % 1000);
        PendingIntent wa = PendingIntent.getActivity(c, nid, RouteDay.whatsApp(phone, text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(nid, new Notification.Builder(c, "car_wa")
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle("\uD83D\uDCAC " + T.t("\u05DC\u05E9\u05DC\u05D5\u05D7 \u05DC") + name)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(wa)
                .setAutoCancel(true)
                .addAction(new Notification.Action.Builder(null, "\uD83D\uDCAC " + T.t("\u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), wa).build())
                .build());
    }

    // ------------------------------------------------------------------ new items

    private static String reminder(Context c, String what) {
        HebrewWhen.Parsed p = HebrewWhen.parse(what);
        String text = p.rest == null || p.rest.trim().isEmpty() ? what : p.rest.trim();
        try {
            String uid = Cloud.user() == null ? "" : Cloud.user().getUid();
            JSONObject r = new JSONObject().put("id", "r" + Long.toString(System.currentTimeMillis(), 36) + Long.toString((long) (Math.random() * 1679616), 36))
                    .put("text", text).put("notes", "\uD83D\uDE97 \u05DE\u05D4\u05E8\u05DB\u05D1").put("when", p.when).put("heb", "").put("repeat", "").put("done", false)
                    .put("by", uid).put("for", uid).put("created", System.currentTimeMillis()).put("updated", System.currentTimeMillis())
                    .put("client", "").put("phone", "").put("act", "").put("msg", "");
            Reminders.put(c, r, true);
        } catch (Exception e) {
            return "\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9 \u05DC\u05E9\u05DE\u05D5\u05E8 \u05D0\u05EA \u05D4\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA.";
        }
        return "\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA: " + text + (p.when > 0 ? ", " + TicketDb.fmt(p.when) : ", \u05D1\u05DC\u05D9 \u05E9\u05E2\u05D4") + ".";
    }

    private static String task(Context c, String what) {
        HebrewWhen.Parsed p = HebrewWhen.parse(what);
        Tasks.Task t = new Tasks.Task();
        t.title = p.rest == null || p.rest.trim().isEmpty() ? what : p.rest.trim();
        t.dueAt = p.when;
        t.notes = "\uD83D\uDE97 \u05DE\u05D4\u05E8\u05DB\u05D1";
        Tasks.save(c, t);
        return "\u05E0\u05D5\u05E1\u05E4\u05D4 \u05DE\u05E9\u05D9\u05DE\u05D4: " + t.title + (t.dueAt > 0 ? ", \u05DC" + TicketDb.fmt(t.dueAt) : "") + ".";
    }

    private static String ticket(Context c, String what) {
        String w = what.replaceAll("^(?:\u05DC|\u05D0\u05E6\u05DC|\u05E2\u05D1\u05D5\u05E8)\\s*", "").trim();
        String[] who = VoiceActivity.client(c, w);
        TicketDb.Ticket t = new TicketDb.Ticket();
        t.clientName = who[0];
        t.clientPhone = who[1] == null ? "" : who[1];
        String title = who[2].isEmpty() ? w : who[2];
        t.title = title.length() > 80 ? title.substring(0, 80) + "\u2026" : title;
        t.description = what + "\n\uD83D\uDE97 \u05E0\u05E4\u05EA\u05D7\u05D4 \u05DE\u05D4\u05E8\u05DB\u05D1";
        TicketDb.get(c).save(t);
        return "\u05E0\u05E4\u05EA\u05D7\u05D4 \u05E7\u05E8\u05D9\u05D0\u05D4 \u05DE\u05E1\u05E4\u05E8 " + t.id + " \u05DC" + t.clientName + ": " + t.title + ".";
    }

    /** "\u05EA\u05D5\u05E1\u05D9\u05E3 \u05D7\u05DC\u05D1 \u05D5\u05D1\u05D9\u05E6\u05D9\u05DD \u05DC\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05E7\u05E0\u05D9\u05D5\u05EA" / "\u05DC\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05E7\u05E0\u05D9\u05D5\u05EA \u05EA\u05D5\u05E1\u05D9\u05E3 \u05D7\u05DC\u05D1" -> the list (made if missing). */
    private static String list(Context c, String s) {
        Matcher m = Pattern.compile("^(?:\u05EA\u05D5\u05E1\u05D9\u05E3|\u05EA\u05D5\u05E1\u05D9\u05E4\u05D9|\u05D4\u05D5\u05E1\u05E3|\u05D4\u05D5\u05E1\u05D9\u05E4\u05D9|\u05EA\u05DB\u05E0\u05D9\u05E1|\u05EA\u05E8\u05E9\u05D5\u05DD|\u05E8\u05E9\u05D5\u05DD|\u05E9\u05D9\u05DD)\\s+(.+?)\\s+(?:\u05DC|\u05D0\u05DC\\s+)(?:\u05D4)?\u05E8\u05E9\u05D9\u05DE(?:\u05EA|\u05D4)\\s*(.*)$").matcher(s);
        String items = null, name = null;
        if (m.find()) { items = m.group(1); name = m.group(2); }
        else {
            m = Pattern.compile("^(?:\u05DC|\u05D0\u05DC\\s+)?(?:\u05D4)?\u05E8\u05E9\u05D9\u05DE(?:\u05EA|\u05D4)\\s+(\\S+(?:\\s+\\S+)?)\\s+(?:\u05EA\u05D5\u05E1\u05D9\u05E3|\u05EA\u05D5\u05E1\u05D9\u05E4\u05D9|\u05D4\u05D5\u05E1\u05E3|\u05D4\u05D5\u05E1\u05D9\u05E4\u05D9)\\s+(.+)$").matcher(s);
            if (m.find()) { name = m.group(1); items = m.group(2); }
        }
        if (items == null) return null;
        name = name == null ? "" : name.replaceAll("^\u05D4", "").trim();
        List<String> add = new ArrayList<>();
        for (String x : items.split("\\s*,\\s*|\\s+\u05D5\u05D2\u05DD\\s+|\\s+\u05D5(?=[\u05D0-\u05EA]{2,})")) if (!x.trim().isEmpty()) add.add(x.trim());
        try {
            JSONArray all = Reminders.all(c);
            JSONObject list = null;
            for (int i = 0; i < all.length(); i++) {
                JSONObject r = all.optJSONObject(i);
                if (r == null || r.optBoolean("deleted") || r.optBoolean("done") || r.optJSONArray("items") == null) continue;
                String ln = r.optString("list").replaceAll("^\u05D4", "").trim();
                if (name.isEmpty() ? ln.isEmpty() : (ln.equals(name) || ln.contains(name) || name.contains(ln) && !ln.isEmpty())) { list = r; break; }
            }
            String uid = Cloud.user() == null ? "" : Cloud.user().getUid();
            if (list == null) {
                list = new JSONObject().put("id", "r" + Long.toString(System.currentTimeMillis(), 36) + "c").put("text", name.isEmpty() ? "\u05E8\u05E9\u05D9\u05DE\u05D4" : "\u05E8\u05E9\u05D9\u05DE\u05EA " + name)
                        .put("list", name).put("items", new JSONArray()).put("notes", "").put("when", 0).put("done", false)
                        .put("by", uid).put("for", uid).put("created", System.currentTimeMillis());
            }
            JSONArray it = list.getJSONArray("items");
            for (String a : add) it.put(new JSONObject().put("t", a).put("d", false));
            list.put("updated", System.currentTimeMillis());
            Reminders.put(c, list, true);
            return "\u05D4\u05D5\u05E1\u05E4\u05EA\u05D9 " + String.join(", ", add) + " \u05DC" + list.optString("text") + ".";
        } catch (Exception e) {
            return "\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05DC\u05E8\u05E9\u05D9\u05DE\u05D4.";
        }
    }
}
