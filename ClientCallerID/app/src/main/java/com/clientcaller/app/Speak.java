package com.clientcaller.app;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;

/**
 * Reads client replies aloud: "\uD83D\uDD0A \u05D4\u05E7\u05E8\u05D0" on the notification, in the ticket notes, a big button in work mode,
 * a home tile \u2013 and, if chosen, automatically when a reply comes in (default: only in work mode).
 */
final class Speak {
    private Speak() { }

    static final String ACTION = "com.clientcaller.app.SPEAK";
    static final int OFF = 0, WORK = 1, ALWAYS = 2;
    static final String[] MODES = {"\uD83D\uDD07 \u05DC\u05D0 \u05DC\u05D4\u05E7\u05E8\u05D9\u05D0 \u05DC\u05D1\u05D3", "\uD83D\uDEE0\uFE0F \u05DC\u05D4\u05E7\u05E8\u05D9\u05D0 \u05DC\u05D1\u05D3 \u05E8\u05E7 \u05D1\u05DE\u05E6\u05D1 \u05E2\u05D1\u05D5\u05D3\u05D4", "\uD83D\uDD0A \u05DC\u05D4\u05E7\u05E8\u05D9\u05D0 \u05DC\u05D1\u05D3 \u05DB\u05DC \u05EA\u05D2\u05D5\u05D1\u05D4"};

    private static TextToSpeech tts;
    private static boolean ready;
    private static String waiting;
    private static Runnable after;

    private static SharedPreferences p(Context c) { return CallLogger.prefs(c); }

    static int mode(Context c) { return p(c).getInt("speak_mode", WORK); }

    static void setMode(Context c, int m) { p(c).edit().putInt("speak_mode", m).apply(); }

    /** Says the text (stops what was being said). */
    static synchronized void say(Context c0, String text) { say(c0, text, null); }

    static synchronized void say(Context c0, String text, Runnable done) {
        final Context c = c0.getApplicationContext();
        String s = clean(text);
        if (s.isEmpty()) { if (done != null) done.run(); return; }
        after = done;
        if (tts != null && ready) { go(s); return; }
        waiting = s;
        if (tts != null) return;   // starting
        tts = new TextToSpeech(c, st -> {
            synchronized (Speak.class) {
                if (st != TextToSpeech.SUCCESS) { tts = null; finish(); return; }
                int r = tts.setLanguage(new Locale("he", "IL"));
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts.setLanguage(new Locale("iw", "IL"));
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { }
                    @Override public void onDone(String id) { finish(); }
                    @Override public void onError(String id) { finish(); }
                });
                ready = true;
                if (waiting != null) { go(waiting); waiting = null; }
            }
        });
    }

    private static void go(String s) {
        tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "r" + System.currentTimeMillis());
    }

    private static synchronized void finish() {
        Runnable r = after;
        after = null;
        if (r != null) r.run();
    }

    static synchronized void stop() {
        if (tts != null) tts.stop();
        finish();
    }

    static boolean speaking() { return tts != null && ready && tts.isSpeaking(); }

    /** Without emoji, links and symbols the voice would spell out. */
    static String clean(String s) {
        if (s == null) return "";
        return s.replaceAll("https?://\\S+", " \u05E7\u05D9\u05E9\u05D5\u05E8 ")
                .replaceAll("[\\p{So}\\p{Sk}\\p{Cs}\\uFE0F\\u200D]", " ")
                .replaceAll("#(\\d+)", "\u05DE\u05E1\u05E4\u05E8 $1")
                .replaceAll("[*_~|<>\\[\\]{}]", " ")
                .replaceAll("\\s+", " ").trim();
    }

    // ------------------------------------------------------------------ the last reply

    /** A client replied (WhatsApp / e-mail): remembered for "read the last reply", and read now when chosen. */
    static void reply(Context c, String target, String who, String text) {
        String where = target != null && target.startsWith("t:") ? "\u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 " + target.substring(2) : "";
        String line = "\u05EA\u05D2\u05D5\u05D1\u05D4 \u05DE" + who + (where.isEmpty() ? "" : " " + where) + ": " + text;
        p(c).edit().putString("speak_last", line).putString("speak_last_who", who).putLong("speak_last_at", System.currentTimeMillis())
                .putString("speak_last_t", target == null ? "" : target).apply();
        int m = mode(c);
        boolean work = p(c).getBoolean(WorkModeActivity.ON, false);
        if (m == ALWAYS || (m == WORK && work)) {
            if (!inCall(c)) say(c, line);
        }
    }

    static String last(Context c) { return p(c).getString("speak_last", ""); }

    static String lastWho(Context c) { return p(c).getString("speak_last_who", ""); }

    static long lastAt(Context c) { return p(c).getLong("speak_last_at", 0); }

    static String lastTarget(Context c) { return p(c).getString("speak_last_t", ""); }

    /** Reads the last reply, or says there is none. */
    static void sayLast(Context c) {
        String l = last(c);
        say(c, l.isEmpty() ? "\u05D0\u05D9\u05DF \u05EA\u05D2\u05D5\u05D1\u05D5\u05EA \u05D7\u05D3\u05E9\u05D5\u05EA \u05DE\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA" : l);
    }

    private static boolean inCall(Context c) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            int m = am.getMode();
            return m == android.media.AudioManager.MODE_IN_CALL || m == android.media.AudioManager.MODE_IN_COMMUNICATION;
        } catch (Exception e) { return false; }
    }

    /** "\uD83D\uDD0A \u05D4\u05E7\u05E8\u05D0" on a notification: reads that text (or the last reply). */
    static PendingIntent action(Context c, int req, String text) {
        Intent i = new Intent(c, Receiver.class).setAction(ACTION);
        if (text != null) i.putExtra("text", text);
        return PendingIntent.getBroadcast(c, 880000 + req, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    public static class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            if (!ACTION.equals(i.getAction())) return;
            final PendingResult pr = goAsync();
            final boolean[] once = {false};
            final Runnable end = () -> { synchronized (once) { if (once[0]) return; once[0] = true; } try { pr.finish(); } catch (Exception ignored) { } };
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(end, 55_000);
            String t = i.getStringExtra("text");
            say(c, t == null || t.isEmpty() ? (last(c).isEmpty() ? "\u05D0\u05D9\u05DF \u05EA\u05D2\u05D5\u05D1\u05D5\u05EA \u05D7\u05D3\u05E9\u05D5\u05EA \u05DE\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA" : last(c)) : t, end);
        }
    }

    /** The choice: read automatically \u2013 never / only in work mode / always. */
    static void choose(final android.app.Activity a) {
        new android.app.AlertDialog.Builder(a).setTitle("\uD83D\uDD0A \u05D4\u05E7\u05E8\u05D0\u05EA \u05EA\u05D2\u05D5\u05D1\u05D5\u05EA \u05DE\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA")
                .setSingleChoiceItems(MODES, mode(a), (d, w) -> { setMode(a, w); d.dismiss();
                    android.widget.Toast.makeText(a, MODES[w], android.widget.Toast.LENGTH_SHORT).show(); })
                .setNeutralButton("\u25B6\uFE0F \u05E0\u05E1\u05D4", (d, w) -> sayLast(a))
                .setNegativeButton("\u05E1\u05D2\u05D5\u05E8", null).show();
    }
}
