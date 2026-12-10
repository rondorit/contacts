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

    static final String ACTION = "com.clientcaller.app.SPEAK", STOP = "com.clientcaller.app.SPEAK_STOP";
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
        app = c;
        String s = clean(text);
        if (s.isEmpty()) { if (done != null) done.run(); return; }
        after = done;
        final int my = ++session;   // whatever was being read stops
        stopPlayer();
        if (tts != null && ready) tts.stop();
        if (cloudOn(c)) {   // the natural voice from the cloud; the phone's voice if it does not arrive in time
            busy = true;
            focus(c, true);
            showStop(s);
            cloudSay(c, chunks(s), 0, my);
            return;
        }
        p(c).edit().putString("speak_engine", "phone").putString("speak_err", "phone".equals(voice(c)) ? "\u05E0\u05D1\u05D7\u05E8 \u05E7\u05D5\u05DC \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF" : "\u05D0\u05D9\u05DF \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E2\u05E0\u05DF")
                .putLong("speak_engine_at", System.currentTimeMillis()).apply();
        phoneSay(c, s);
    }

    /** The phone's own voice (no internet needed). */
    private static synchronized void phoneSay(Context c, String s) {
        busy = true;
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

    private static Context app;

    private static void go(String s) {
        tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "r" + System.currentTimeMillis());
        showStop(s);
    }

    /** While reading: a notification with \u23F9 to stop it from anywhere. */
    private static void showStop(String s) {
        if (app == null) return;
        try {
            android.app.NotificationManager nm = app.getSystemService(android.app.NotificationManager.class);
            nm.createNotificationChannel(new android.app.NotificationChannel("speak", "\u05D4\u05E7\u05E8\u05D0\u05D4 \u05D1\u05E7\u05D5\u05DC", android.app.NotificationManager.IMPORTANCE_LOW));
            android.app.Notification n = new android.app.Notification.Builder(app, "speak")
                    .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                    .setContentTitle("\uD83D\uDD0A \u05DE\u05E7\u05E8\u05D9\u05D0\u2026")
                    .setContentText(s.length() > 80 ? s.substring(0, 80) + "\u2026" : s)
                    .setOngoing(true)
                    .addAction(0, "\u23F9 \u05E2\u05E6\u05D5\u05E8", PendingIntent.getBroadcast(app, 889999, new Intent(app, Receiver.class).setAction(STOP),
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                    .build();
            nm.notify(889998, n);
        } catch (Exception ignored) { }
    }

    private static void hideStop() {
        try { if (app != null) app.getSystemService(android.app.NotificationManager.class).cancel(889998); } catch (Exception ignored) { }
    }

    private static synchronized void finish() {
        hideStop();
        busy = false;
        if (app != null) focus(app, false);
        Runnable r = after;
        after = null;
        if (r != null) r.run();
    }

    static synchronized void stop() {
        session++;
        stopPlayer();
        if (tts != null) tts.stop();
        finish();
    }

    static boolean speaking() { return busy || (tts != null && ready && tts.isSpeaking()); }

    // ------------------------------------------------------------------ the natural voice (Google Chirp 3 HD, via the cloud)

    private static int session;
    private static boolean busy;
    private static android.media.MediaPlayer mp;
    private static android.media.AudioFocusRequest afr;
    static final String[][] VOICES = {{"Kore", "\uD83D\uDC69 \u05E7\u05D5\u05E8\u05D4 \u2013 \u05D0\u05D9\u05E9\u05D4 (\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC)"}, {"Aoede", "\uD83D\uDC69 \u05D0\u05D0\u05D5\u05D3\u05D4 \u2013 \u05D0\u05D9\u05E9\u05D4"}, {"Leda", "\uD83D\uDC69 \u05DC\u05D3\u05D4 \u2013 \u05D0\u05D9\u05E9\u05D4"},
            {"Charon", "\uD83D\uDC68 \u05DB\u05E8\u05D5\u05DF \u2013 \u05D2\u05D1\u05E8"}, {"Puck", "\uD83D\uDC68 \u05E4\u05D0\u05E7 \u2013 \u05D2\u05D1\u05E8"}, {"Orus", "\uD83D\uDC68 \u05D0\u05D5\u05E8\u05D5\u05E1 \u2013 \u05D2\u05D1\u05E8"}, {"phone", "\uD83D\uDCF1 \u05E7\u05D5\u05DC \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF (\u05D1\u05DC\u05D9 \u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8)"}};

    static String voice(Context c) { return p(c).getString("speak_voice", "Kore"); }

    static boolean cloudOn(Context c) { return !"phone".equals(voice(c)) && Sync.on() && Cloud.user() != null; }

    /** Pieces of up to ~900 characters, cut at the end of a sentence. */
    static java.util.List<String> chunks(String s) {
        java.util.List<String> out = new java.util.ArrayList<>();
        String rest = s.trim();
        while (rest.length() > 900) {
            int cut = -1;
            for (String m : new String[]{". ", "? ", "! ", "\n", ", ", " "}) { int i = rest.lastIndexOf(m, 900); if (i > 300) { cut = i + 1; break; } }
            if (cut < 0) cut = 900;
            out.add(rest.substring(0, cut).trim());
            rest = rest.substring(cut).trim();
        }
        if (!rest.isEmpty()) out.add(rest);
        return out;
    }

    private static void cloudSay(final Context c, final java.util.List<String> parts, final int i, final int my) {
        if (my != session) return;
        if (i >= parts.size()) { focus(c, false); finish(); return; }
        fetch(c, parts.get(i), f -> {
            if (my != session) return;
            p(c).edit().putString("speak_engine", f == null ? "phone" : "cloud").putLong("speak_engine_at", System.currentTimeMillis()).apply();
            if (f == null) {   // no answer from the cloud: the phone reads the rest
                StringBuilder b = new StringBuilder();
                for (int k = i; k < parts.size(); k++) b.append(parts.get(k)).append(' ');
                phoneSay(c, b.toString());
                return;
            }
            if (i + 1 < parts.size()) fetch(c, parts.get(i + 1), x -> { });   // ready before it is needed
            play(c, f, () -> cloudSay(c, parts, i + 1, my), my);
        });
    }

    private interface Got { void got(java.io.File f); }

    private static final java.util.Map<String, java.util.List<Got>> inFlight = new java.util.HashMap<>();

    /** The audio of one piece: from the cache, or asked from the server (up to 12 s). */
    private static void fetch(final Context c, final String text, final Got cb) {
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        final String v = voice(c);
        final java.io.File dir = new java.io.File(c.getCacheDir(), "tts");
        dir.mkdirs();
        final java.io.File f = new java.io.File(dir, v + "_" + Integer.toHexString(text.hashCode()) + "_" + text.length() + ".mp3");
        if (f.length() > 0) { h.post(() -> cb.got(f)); return; }
        final String key = f.getName();
        synchronized (inFlight) {
            java.util.List<Got> w = inFlight.get(key);
            if (w != null) { w.add(cb); return; }
            w = new java.util.ArrayList<>();
            w.add(cb);
            inFlight.put(key, w);
        }
        final boolean[] done = {false};
        final Got all = file -> {
            java.util.List<Got> w;
            synchronized (inFlight) { if (done[0]) return; done[0] = true; w = inFlight.remove(key); }
            if (w != null) for (Got g : w) h.post(() -> g.got(file));
        };
        h.postDelayed(() -> { p(c).edit().putString("speak_err", "\u05D4\u05E7\u05D5\u05DC \u05DE\u05D4\u05E2\u05E0\u05DF \u05DC\u05D0 \u05D4\u05D2\u05D9\u05E2 \u05EA\u05D5\u05DA 12 \u05E9\u05E0\u05D9\u05D5\u05EA").apply(); all.got(null); }, 12_000);
        try {
            java.util.Map<String, Object> m = new java.util.HashMap<>();
            m.put("kind", "tts"); m.put("text", text.length() > 1000 ? text.substring(0, 1000) : text); m.put("type", v);
            m.put("q", String.valueOf(p(c).getFloat("speak_rate", 1f)));
            m.put("by", Cloud.user().getUid()); m.put("at", System.currentTimeMillis());
            Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
                final com.google.firebase.firestore.ListenerRegistration[] reg = new com.google.firebase.firestore.ListenerRegistration[1];
                reg[0] = ref.addSnapshotListener((d, err) -> {
                    if (d == null || d.getString("status") == null) return;
                    if (reg[0] != null) reg[0].remove();
                    String a = d.getString("audio");
                    ref.delete();
                    if (!"done".equals(d.getString("status")) || a == null) {
                        p(c).edit().putString("speak_err", String.valueOf(d.getString("error"))).apply();
                        all.got(null);
                        return;
                    }
                    try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
                        o.write(android.util.Base64.decode(a, android.util.Base64.DEFAULT));
                        all.got(f);
                    } catch (Exception e) { all.got(null); }
                    trimCache(dir);
                });
            }).addOnFailureListener(e -> all.got(null));
        } catch (Exception e) { all.got(null); }
    }

    private static void trimCache(java.io.File dir) {
        java.io.File[] fs = dir.listFiles();
        if (fs == null || fs.length < 300) return;
        java.util.Arrays.sort(fs, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < fs.length - 200; i++) fs[i].delete();
    }

    private static void play(Context c, java.io.File f, final Runnable next, final int my) {
        try {
            stopPlayer();
            mp = new android.media.MediaPlayer();
            mp.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
            mp.setDataSource(f.getPath());
            mp.setOnCompletionListener(x -> { if (my == session) next.run(); });
            mp.setOnErrorListener((x, a, b) -> { f.delete(); if (my == session) next.run(); return true; });
            mp.prepare();
            mp.start();
        } catch (Exception e) { f.delete(); if (my == session) next.run(); }
    }

    private static void stopPlayer() {
        try { if (mp != null) { mp.stop(); mp.release(); } } catch (Exception ignored) { }
        mp = null;
    }

    /** Lowers music / other sounds while reading. */
    private static void focus(Context c, boolean on) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (on) {
                afr = new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).build();
                am.requestAudioFocus(afr);
            } else if (afr != null) { am.abandonAudioFocusRequest(afr); afr = null; }
        } catch (Exception ignored) { }
    }

    /** Without emoji, links and symbols the voice would spell out. */
    static String clean(String s) {
        if (s == null) return "";
        return s.replaceAll("https?://\\S+", " \u05E7\u05D9\u05E9\u05D5\u05E8 ")
                .replaceAll("[\\p{So}\\p{Sk}\\p{Cs}\\uFE0F\\u200D]", " ")
                .replaceAll("#(\\d+)", "\u05DE\u05E1\u05E4\u05E8 $1")
                .replaceAll("\u05EA[\"\u05F4]\u05D6", "\u05EA\u05E2\u05D5\u05D3\u05EA \u05D6\u05D4\u05D5\u05EA").replaceAll("\u05E9[\"\u05F4]\u05D7|\u20AA", " \u05E9\u05E7\u05DC\u05D9\u05DD ").replaceAll("\u05D1\u05E2[\"\u05F4]\u05DE", "\u05D1\u05E2\u05DE")
                .replaceAll("\u05DE\u05E2[\"\u05F4]\u05DE", "\u05DE\u05E2\u05DE").replaceAll("(\\d)\\s*%", "$1 \u05D0\u05D7\u05D5\u05D6")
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
            if (inCall(c)) return;
            if (work) {   // work mode is on the screen: read it and offer to answer by voice
                p(c).edit().putBoolean("vr_pending", true).apply();
                try { c.startActivity(VoiceReplyActivity.intent(c)); } catch (Exception ignored) { }
                final Context ac = c.getApplicationContext();
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                    if (p(ac).getBoolean("vr_pending", false)) { p(ac).edit().putBoolean("vr_pending", false).apply(); say(ac, line); }
                }, 4000);
                return;
            }
            say(c, line);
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
            if (STOP.equals(i.getAction())) { stop(); return; }
            if (!ACTION.equals(i.getAction())) return;
            final PendingResult pr = goAsync();
            final boolean[] once = {false};
            final Runnable end = () -> { synchronized (once) { if (once[0]) return; once[0] = true; } try { pr.finish(); } catch (Exception ignored) { } };
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(end, 55_000);
            String t = i.getStringExtra("text");
            say(c, t == null || t.isEmpty() ? (last(c).isEmpty() ? "\u05D0\u05D9\u05DF \u05EA\u05D2\u05D5\u05D1\u05D5\u05EA \u05D7\u05D3\u05E9\u05D5\u05EA \u05DE\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA" : last(c)) : t, end);
        }
    }

    // ------------------------------------------------------------------ what to read

    private static final java.util.Map<String, String> STATUS = new java.util.HashMap<>();
    static {
        STATUS.put("Open", "\u05E4\u05EA\u05D5\u05D7\u05D4"); STATUS.put("In progress", "\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC"); STATUS.put("Waiting for client", "\u05DE\u05DE\u05EA\u05D9\u05E0\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7");
        STATUS.put("Waiting for outsourcing", "\u05DE\u05DE\u05EA\u05D9\u05E0\u05D4 \u05DC\u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5"); STATUS.put("Closed", "\u05E1\u05D2\u05D5\u05E8\u05D4");
    }

    /** A ticket in words: number, title, client, status, description and the last notes. */
    static String ticket(TicketDb.Ticket t, java.util.List<TicketDb.Note> notes, int lastNotes) {
        StringBuilder b = new StringBuilder("\u05E7\u05E8\u05D9\u05D0\u05D4 " + t.id + ". " + t.title + ". ");
        if (!t.clientName.isEmpty()) b.append("\u05DC\u05E7\u05D5\u05D7: ").append(t.clientName).append(". ");
        b.append("\u05E1\u05D8\u05D8\u05D5\u05E1: ").append(STATUS.containsKey(t.status) ? STATUS.get(t.status) : t.status).append(". ");
        if ("Urgent".equals(t.priority)) b.append("\u05D3\u05D7\u05D5\u05E4\u05D4. ");
        if (!t.description.trim().isEmpty()) b.append("\u05EA\u05D9\u05D0\u05D5\u05E8: ").append(t.description.trim()).append(". ");
        if (notes != null && lastNotes > 0 && !notes.isEmpty()) {
            b.append("\u05D4\u05E2\u05E8\u05D5\u05EA \u05D0\u05D7\u05E8\u05D5\u05E0\u05D5\u05EA: ");
            for (int i = Math.max(0, notes.size() - lastNotes); i < notes.size(); i++) b.append(notes.get(i).text.trim()).append(". ");
        }
        return b.toString();
    }

    /** A task in words. */
    static String task(Tasks.Task k) {
        StringBuilder b = new StringBuilder("\u05DE\u05E9\u05D9\u05DE\u05D4: " + k.title + ". ");
        if (!k.client.isEmpty()) b.append("\u05E2\u05D1\u05D5\u05E8 ").append(k.client).append(". ");
        if (k.dueAt > 0) b.append("\u05E2\u05D3 ").append(new java.text.SimpleDateFormat("d/M \u05D1\u05E9\u05E2\u05D4 HH:mm", Locale.ROOT).format(new java.util.Date(k.dueAt))).append(". ");
        if (!k.assignee.isEmpty()) b.append("\u05D0\u05D7\u05E8\u05D0\u05D9: ").append(k.assignee).append(". ");
        if (!k.notes.trim().isEmpty()) b.append("\u05D4\u05E2\u05E8\u05D5\u05EA: ").append(k.notes.trim()).append(". ");
        return b.toString();
    }

    static String voiceName(Context c) {
        for (String[] v : VOICES) if (v[0].equals(voice(c))) return v[1].replaceAll(" \u2013.*| \\(.*", "");
        return voice(c);
    }

    /** The voice: a natural one from the cloud (Google Chirp 3 HD) or the phone's own. */
    static void chooseVoice(final android.app.Activity a) {
        String[] names = new String[VOICES.length];
        int cur = VOICES.length - 1;
        for (int i = 0; i < VOICES.length; i++) { names[i] = VOICES[i][1]; if (VOICES[i][0].equals(voice(a))) cur = i; }
        new android.app.AlertDialog.Builder(a).setTitle("\uD83D\uDDE3\uFE0F \u05E7\u05D5\u05DC \u05D4\u05D4\u05E7\u05E8\u05D0\u05D4")
                .setSingleChoiceItems(names, cur, (d, w) -> {
                    p(a).edit().putString("speak_voice", VOICES[w][0]).apply();
                    say(a, "\u05E9\u05DC\u05D5\u05DD, \u05D6\u05D4 \u05D4\u05E7\u05D5\u05DC \u05D4\u05D7\u05D3\u05E9 \u05DC\u05D4\u05E7\u05E8\u05D0\u05D4. \u05E7\u05E8\u05D9\u05D0\u05D4 \u05DE\u05E1\u05E4\u05E8 125, \u05D4\u05DC\u05E7\u05D5\u05D7 \u05E2\u05E0\u05D4: \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05D2\u05D9\u05E2 \u05DE\u05D7\u05E8 \u05D1\u05E2\u05E9\u05E8 \u05D5\u05D7\u05E6\u05D9.");
                })
                .setNeutralButton("\u23E9 \u05DE\u05D4\u05D9\u05E8\u05D5\u05EA", (d, w) -> {
                    final float[] r = {0.85f, 1f, 1.15f, 1.3f};
                    new android.app.AlertDialog.Builder(a).setTitle("\u23E9 \u05DE\u05D4\u05D9\u05E8\u05D5\u05EA \u05D4\u05D4\u05E7\u05E8\u05D0\u05D4")
                            .setItems(new String[]{"\u05D0\u05D9\u05D8\u05D9", "\u05E8\u05D2\u05D9\u05DC", "\u05DE\u05D4\u05D9\u05E8", "\u05DE\u05D4\u05D9\u05E8 \u05DE\u05D0\u05D5\u05D3"}, (x, i) -> {
                                p(a).edit().putFloat("speak_rate", r[i]).apply();
                                say(a, "\u05D6\u05D5 \u05DE\u05D4\u05D9\u05E8\u05D5\u05EA \u05D4\u05D4\u05E7\u05E8\u05D0\u05D4.");
                            }).show();
                })
                .setPositiveButton("\u05E1\u05D2\u05D5\u05E8", null).show();
    }

    /** The choice: read automatically \u2013 never / only in work mode / always. */
    /** Which voice really read last time (and why the phone's, if so). */
    static String engineLine(Context c) {
        if (p(c).getLong("speak_engine_at", 0) == 0) return "\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D4\u05D5\u05E7\u05E8\u05D0 \u05DB\u05DC\u05D5\u05DD \u05D1\u05D2\u05E8\u05E1\u05D4 \u05D4\u05D6\u05D5";
        return "cloud".equals(p(c).getString("speak_engine", "")) ? "\u2705 \u05D4\u05D4\u05E7\u05E8\u05D0\u05D4 \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4: \u05E7\u05D5\u05DC \u05D8\u05D1\u05E2\u05D9 \u05DE\u05D4\u05E2\u05E0\u05DF"
                : "\u26A0\uFE0F \u05D4\u05D4\u05E7\u05E8\u05D0\u05D4 \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4: \u05E7\u05D5\u05DC \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u2013 " + p(c).getString("speak_err", "");
    }

    static void choose(final android.app.Activity a) {
        new android.app.AlertDialog.Builder(a).setTitle("\uD83D\uDD0A \u05D4\u05E7\u05E8\u05D0\u05EA \u05EA\u05D2\u05D5\u05D1\u05D5\u05EA \u05DE\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA\n" + engineLine(a))
                .setSingleChoiceItems(MODES, mode(a), (d, w) -> { setMode(a, w); d.dismiss();
                    android.widget.Toast.makeText(a, MODES[w], android.widget.Toast.LENGTH_SHORT).show(); })
                .setNeutralButton("\uD83D\uDDE3\uFE0F \u05E7\u05D5\u05DC: " + voiceName(a), (d, w) -> chooseVoice(a))
                .setNegativeButton("\u05E1\u05D2\u05D5\u05E8", null).show();
    }
}
