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

    static void handle(final Activity a, final String said, final Local local, final Runnable done) { handle(a, said, local, done, null, true); }

    /** show: what was heard / answered, on the screen; ai: a command not understood goes to the AI once. */
    static void handle(final Activity a, final String said, final Local local, final Runnable done, final HandsFree.Host show, final boolean ai) {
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
            try { a.startActivity(VoiceReplyActivity.intent(a)); } catch (Exception ignored) { Err.log(ignored); }
            return;
        }
        new Thread(() -> {
            String ans = CarCommands.run(a.getApplicationContext(), s, false);
            h.post(() -> {
                if (ans != null) { if (show != null) show.onState("\uD83D\uDCAC " + ans, false); Speak.say(a, ans, done); return; }
                if (ai && Sync.on() && Cloud.user() != null) { understand(a, s, local, done, show); return; }
                notUnderstood(a, s, done, show);
            });
        }).start();
    }

    private static void notUnderstood(Activity a, String s, Runnable done, HandsFree.Host show) {
        String t = "\u05DC\u05D0 \u05D4\u05D1\u05E0\u05EA\u05D9: " + s + ". \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D5\u05DE\u05E8 \u05DC\u05DE\u05E9\u05DC: \u05DE\u05D4 \u05E0\u05E9\u05D0\u05E8 \u05D4\u05D9\u05D5\u05DD, \u05D4\u05DC\u05E7\u05D5\u05D7 \u05D4\u05D1\u05D0, \u05E0\u05D5\u05D5\u05D8, \u05DE\u05D4 \u05D7\u05D3\u05E9, \u05D4\u05E9\u05D1, \u05D4\u05E2\u05E8\u05D4 \u05D5\u05D0\u05D7\u05E8\u05D9\u05D4 \u05D4\u05D8\u05E7\u05E1\u05D8, \u05EA\u05D6\u05DB\u05D9\u05E8 \u05DC\u05D9 \u05DE\u05D7\u05E8 \u05D1\u05EA\u05E9\u05E2\u2026";
        if (show != null) show.onState("\uD83E\uDD37 \u05DC\u05D0 \u05D4\u05D1\u05E0\u05EA\u05D9: \"" + s + "\"", false);
        Speak.say(a, t, done);
    }

    /** The AI turns what was said (even misheard) into one of the commands, then it runs. */
    private static void understand(final Activity a, final String s, final Local local, final Runnable done, final HandsFree.Host show) {
        if (show != null) show.onState("\uD83E\uDD16 \u05DE\u05D1\u05D9\u05DF \u05D0\u05EA \u05D4\u05E4\u05E7\u05D5\u05D3\u05D4\u2026", false);
        final Handler h = new Handler(Looper.getMainLooper());
        final boolean[] over = {false};
        final Runnable timeout = () -> { if (!over[0]) { over[0] = true; notUnderstood(a, s, done, show); } };
        h.postDelayed(timeout, 9000);
        try {
            java.util.Map<String, Object> m = new java.util.HashMap<>();
            m.put("kind", "voicecmd");
            m.put("text", s.length() > 400 ? s.substring(0, 400) : s);
            m.put("type", Modes.driving(a) ? "drive" : "field");
            m.put("lang", "he");
            m.put("by", Cloud.user().getUid());
            m.put("at", System.currentTimeMillis());
            Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
                final com.google.firebase.firestore.ListenerRegistration[] reg = new com.google.firebase.firestore.ListenerRegistration[1];
                reg[0] = ref.addSnapshotListener((d, err) -> {
                    if (d == null || d.getString("status") == null) return;
                    if (reg[0] != null) reg[0].remove();
                    try { ref.delete(); } catch (Exception ignored) { Err.log(ignored); }
                    if (over[0]) return;
                    over[0] = true;
                    h.removeCallbacks(timeout);
                    String cmd = d.getString("cmd");
                    if (cmd == null || cmd.trim().isEmpty()) { notUnderstood(a, s, done, show); return; }
                    if (show != null) show.onState("\u2714 " + cmd, false);
                    handle(a, cmd, local, done, show, false);
                });
            }).addOnFailureListener(e -> timeout.run());
        } catch (Exception e) { timeout.run(); }
    }

    /** Waze to the next stop of the day (a ticket, a meeting, a task with an address). */
    static void navigateNext(final Activity a, final Runnable done) {
        final Handler h = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            JSONObject x = null;
            try { x = CarCommands.nextStop(CarCommands.today(a.getApplicationContext())); } catch (Throwable ignored) { Err.log(ignored); }
            final JSONObject nx = x;
            h.post(() -> {
                String addr = nx == null ? "" : nx.optString("addr");
                if (addr.isEmpty()) { Speak.say(a, nx == null ? "\u05D0\u05D9\u05DF \u05E2\u05D5\u05D3 \u05D9\u05E2\u05D3\u05D9\u05DD \u05D4\u05D9\u05D5\u05DD" : "\u05DC\u05D9\u05E2\u05D3 \u05D4\u05D1\u05D0, " + CarCommands.name(nx) + ", \u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05EA", done); return; }
                String q = addr.replace(" ", "");
                Uri u = Place.isCoords(q) ? Uri.parse("https://waze.com/ul?ll=" + q + "&navigate=yes") : Uri.parse("https://waze.com/ul?q=" + Uri.encode(addr) + "&navigate=yes");
                Speak.say(a, "\u05DE\u05E0\u05D5\u05D5\u05D8 \u05DC" + CarCommands.name(nx), () -> {
                    try { a.startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { Err.log(ignored); }
                    done.run();
                });
            });
        }).start();
    }
}
