package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Voice commands of the field and driving screens: navigate to the next stop, read the last reply, answer it,
 * the screen's own commands \u2013 and everything the car understands (CarCommands: what is left today, call X,
 * I'm on my way, I'm late, done here, remind me, a new ticket / task \u2026). The answer is read aloud.
 */
final class VoiceCmd {
    private VoiceCmd() { }

    /** The screen's own commands; true = done (then it calls done itself). */
    interface Local {
        boolean run(String said, String n);
    }

    static final String HELP_EXTRA = " \u00B7 \u05E0\u05D5\u05D5\u05D8 \u00B7 \u05DE\u05D4 \u05D7\u05D3\u05E9 \u00B7 \u05D4\u05E9\u05D1 \u00B7 ";

    static void handle(final Activity a, final String said, final Local local, final Runnable done) {
        final String s = said == null ? "" : said.trim();
        final String n = " " + s.toLowerCase(Locale.ROOT).replaceAll("[.!?,]", " ") + " ";
        final Handler h = new Handler(Looper.getMainLooper());
        if (s.isEmpty()) { done.run(); return; }
        if (local != null && local.run(s, n)) return;
        if (n.matches(".*\\s(\u05E0\u05D5\u05D5\u05D8|\u05E0\u05D9\u05D5\u05D5\u05D8|\u05D5\u05D9\u05D9\u05D6|\u05D5\u05D5\u05D9\u05D9\u05D6|waze|\u05E1\u05E2|\u05EA\u05E1\u05E2|\u05E7\u05D7 \u05D0\u05D5\u05EA\u05D9)\\s.*")) { navigateNext(a, done); return; }
        if (n.matches(".*\\s(\u05D4\u05E7\u05E8\u05D0|\u05EA\u05E7\u05E8\u05D9\u05D0|\u05DE\u05D4 \u05D7\u05D3\u05E9|\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4|\u05EA\u05D2\u05D5\u05D1\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4|\u05DE\u05D4 \u05DB\u05EA\u05D1\u05D5|\u05DE\u05D9 \u05DB\u05EA\u05D1)\\s.*")) {
            String last = Speak.last(a);
            Speak.say(a, last.isEmpty() ? "\u05D0\u05D9\u05DF \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D7\u05D3\u05E9\u05D5\u05EA" : last, done);
            return;
        }
        if (n.matches(".*\\s(\u05D4\u05E9\u05D1|\u05EA\u05E9\u05D9\u05D1|\u05DC\u05E2\u05E0\u05D5\u05EA|\u05EA\u05E2\u05E0\u05D4|\u05DC\u05D4\u05E9\u05D9\u05D1|\u05EA\u05D2\u05D9\u05D1)\\s.*")) {
            try { a.startActivity(VoiceReplyActivity.intent(a)); } catch (Exception ignored) { }
            return;
        }
        new Thread(() -> {
            String ans = CarCommands.run(a.getApplicationContext(), s);
            h.post(() -> Speak.say(a, ans, done));
        }).start();
    }

    /** Waze to the next stop of the day (a ticket, a meeting, a task with an address). */
    static void navigateNext(final Activity a, final Runnable done) {
        final Handler h = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            JSONObject x = null;
            try { x = CarCommands.nextStop(CarCommands.today(a.getApplicationContext())); } catch (Throwable ignored) { }
            final JSONObject nx = x;
            h.post(() -> {
                String addr = nx == null ? "" : nx.optString("addr");
                if (addr.isEmpty()) { Speak.say(a, nx == null ? "\u05D0\u05D9\u05DF \u05E2\u05D5\u05D3 \u05D9\u05E2\u05D3\u05D9\u05DD \u05D4\u05D9\u05D5\u05DD" : "\u05DC\u05D9\u05E2\u05D3 \u05D4\u05D1\u05D0, " + CarCommands.name(nx) + ", \u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05EA", done); return; }
                String q = addr.replace(" ", "");
                Uri u = Place.isCoords(q) ? Uri.parse("https://waze.com/ul?ll=" + q + "&navigate=yes") : Uri.parse("https://waze.com/ul?q=" + Uri.encode(addr) + "&navigate=yes");
                Speak.say(a, "\u05DE\u05E0\u05D5\u05D5\u05D8 \u05DC" + CarCommands.name(nx), () -> {
                    try { a.startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
                    done.run();
                });
            });
        }).start();
    }
}
