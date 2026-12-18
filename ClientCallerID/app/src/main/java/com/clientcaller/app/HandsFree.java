package com.clientcaller.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Voice without hands, for the field and driving screens: a command by the Bluetooth headset / car button (play-pause),
 * by a touch anywhere, or by saying "\u05D4\u05D9\u05D9 On IT \u2026" (the screen listens all the time while it is open).
 */
final class HandsFree {
    interface Host {
        /** A command was said. */
        void onCommand(String said);
        /** What the screen shows about the listening. */
        void onState(String s, boolean listening);
        /** A command was asked for but nothing was heard (the screen may ask again). */
        default void onSilence() { }
    }

    /** Off unless switched on: continuous listening restarts the recognizer, and many phones beep each time. */
    static boolean wakeOn(Context c) { return CallLogger.prefs(c).getBoolean("hf_wake2", false); }

    // ------------------------------------------------------------------ silencing the recognizer's beep while waiting for "\u05D4\u05D9\u05D9 On IT"

    private static final int[] BEEP_STREAMS = {android.media.AudioManager.STREAM_NOTIFICATION, android.media.AudioManager.STREAM_SYSTEM,
            android.media.AudioManager.STREAM_MUSIC};
    private boolean muted;

    private void mute(boolean on) {
        if (on == muted) return;
        try {
            android.media.AudioManager am = (android.media.AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
            for (int s : BEEP_STREAMS)
                try { am.adjustStreamVolume(s, on ? android.media.AudioManager.ADJUST_MUTE : android.media.AudioManager.ADJUST_UNMUTE, 0); } catch (Exception ignored) { Err.log(ignored); }
            muted = on;
        } catch (Exception ignored) { Err.log(ignored); }
    }

    private static final Pattern WAKE = Pattern.compile("(?:\u05D4\u05D9\u05D9|\u05D4\u05D9|hey|hi)?\\s*(?:\u05D0\u05D5\u05DF\\s*-?\\s*\u05D0\u05D9+\\s*\u05D8\u05D9|\u05D0\u05D5\u05E0\\s*\u05D0\u05D9\u05D8\u05D9|\u05D0\u05D5\u05E0\u05D9\u05D8\u05D9|\u05D0\u05D5\u05DF\\s*\u05D0\u05D9\u05D8|\u05D0\u05D5\u05E0\u05D9\u05EA|\u05D0\u05D5\u05E0\u05D0\u05D9\u05D8\u05D9|\u05D4\u05D5\u05DF\\s*\u05D0\u05D9\u05D8\u05D9|on\\s*-?\\s*it|onit)[\\s,.!?]*(.*)$",
            Pattern.CASE_INSENSITIVE);

    private final Activity a;
    private final Host host;
    private final Handler h = new Handler(Looper.getMainLooper());
    private SpeechRecognizer sr;
    private MediaSession ms;
    private boolean on, listening, command;
    private int errors;
    /** What was heard so far in this command (partial results) and when it last changed. */
    private String partial = "";
    private long partialAt, startedAt;
    /** How long the words must stay the same to be the end: a command, or a dictated message (longer). */
    private long pauseMs = 1500;

    /**
     * In the car (Bluetooth, road noise) the recognizer often never hears the "silence" that ends a command and keeps
     * listening forever. So: when the words heard stop changing for a moment they are the command; and a command that
     * brought nothing after a few seconds goes to Google's listening window.
     */
    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (!on || !command || !listening) return;
            long now = System.currentTimeMillis();
            if (!partial.isEmpty() && now - partialAt >= pauseMs) { take(partial); return; }
            if (partial.isEmpty() && now - startedAt >= 7000) {
                stopRec();
                command = false;
                try { if (sr != null) sr.destroy(); } catch (Exception ignored) { Err.log(ignored); }
                sr = null;
                host.onState("\uD83C\uDF99\uFE0F \u05DE\u05E7\u05E9\u05D9\u05D1 \u05D3\u05E8\u05DA Google", true);
                listenGoogle();
                return;
            }
            if (now - startedAt >= (pauseMs > 1500 ? 45000 : 15000)) { take(partial); return; }
            h.postDelayed(this, 300);
        }
    };

    /** The command is what was heard so far. */
    private void take(String said) {
        h.removeCallbacks(watch);
        stopRec();
        listening = false;
        command = false;
        partial = "";
        host.onCommand(said);
    }

    HandsFree(Activity a, Host host) {
        this.a = a;
        this.host = host;
    }

    /** The screen is on top: the media button, and the "\u05D4\u05D9\u05D9 On IT" listening when it is on. */
    void resume() {
        on = true;
        errors = 0;
        mediaButton(true);
        if (a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 72);
            host.onState("\uD83C\uDFA4 \u05D0\u05E9\u05E8 \u05D2\u05D9\u05E9\u05D4 \u05DC\u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF", false);
            return;
        }
        idle();
    }

    void pause() {
        on = false;
        mute(false);
        h.removeCallbacksAndMessages(null);
        stopRec();
        mediaButton(false);
    }

    /** Listen for one command now (a touch, the headset button). */
    void command() { command(false); }

    /** dictation = a message is being dictated: waits for a longer pause before taking it. */
    void command(boolean dictation) {
        pauseMs = dictation ? 2600 : 1500;
        // Speak.stop() runs what was waiting for the end of the reading (often idle()), which used to reset the
        // command to "wait for Hey On IT" - so a touch / the car button while the phone spoke was not heard.
        Speak.stop();
        h.removeCallbacksAndMessages(null);
        command = true;
        errors = 0;
        mute(false);
        stopRec();
        host.onState("\uD83C\uDF99\uFE0F \u05DE\u05E7\u05E9\u05D9\u05D1 \u2013 \u05D0\u05DE\u05D5\u05E8 \u05E4\u05E7\u05D5\u05D3\u05D4", true);
        try { ((android.os.Vibrator) a.getSystemService(Context.VIBRATOR_SERVICE)).vibrate(android.os.VibrationEffect.createOneShot(60, 120)); } catch (Exception ignored) { Err.log(ignored); }
        h.postDelayed(this::startRec, 350);
    }

    /** Back to waiting: listening for "\u05D4\u05D9\u05D9 On IT" (when on), after the phone finished speaking. */
    void idle() {
        command = false;
        h.removeCallbacksAndMessages(null);
        if (!on) return;
        if (Speak.speaking()) { mute(false); h.postDelayed(this::idle, 600); return; }
        if (!wakeOn(a)) { stopRec(); host.onState("\uD83D\uDC46 \u05E0\u05D2\u05D9\u05E2\u05D4 \u05D1\u05DE\u05E1\u05DA / \u05DB\u05E4\u05EA\u05D5\u05E8 \u05D4\u05D0\u05D5\u05D6\u05E0\u05D9\u05D9\u05D4 \u2013 \u05D5\u05D3\u05D1\u05E8", false); return; }
        host.onState("\uD83D\uDC42 \u05D0\u05DE\u05D5\u05E8 \"\u05D4\u05D9\u05D9 On IT\" \u05D5\u05D0\u05D6 \u05D0\u05EA \u05D4\u05E4\u05E7\u05D5\u05D3\u05D4", false);
        h.postDelayed(this::startRec, 400);
    }

    private void startRec() {
        if (!on || !SpeechRecognizer.isRecognitionAvailable(a)) {
            if (command) listenGoogle();
            return;
        }
        if (!command && !wakeOn(a)) return;   // no "Hey On IT": listen only for a command
        if (Speak.speaking() && !command) { h.postDelayed(this::startRec, 600); return; }
        try {
            if (sr == null) {
                sr = SpeechRecognizer.createSpeechRecognizer(a);
                sr.setRecognitionListener(listener);
            }
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL")
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            if (command) i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, pauseMs > 1500 ? 3000L : 2000L);
            else {   // waiting for the wake words: long sessions (fewer restarts), silent
                i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 15000L);
                i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L);
                mute(true);
            }
            listening = true;
            partial = "";
            startedAt = partialAt = System.currentTimeMillis();
            sr.startListening(i);
            if (command) { h.removeCallbacks(watch); h.postDelayed(watch, 600); }
        } catch (Exception e) {
            listening = false;
            h.postDelayed(this::idle, 1500);
        }
    }

    private void stopRec() {
        listening = false;
        try { if (sr != null) sr.cancel(); } catch (Exception ignored) { Err.log(ignored); }
    }

    void destroy() {
        pause();
        try { if (sr != null) sr.destroy(); } catch (Exception ignored) { Err.log(ignored); }
        sr = null;
        try { if (ms != null) ms.release(); } catch (Exception ignored) { Err.log(ignored); }
        ms = null;
    }

    /** No recognizer in the phone: Google's dialog (needs a touch to close only when it fails). */
    private void listenGoogle() {
        try {
            a.startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL"), 7301);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** From the screen's onActivityResult (the Google dialog). */
    void result(int req, int res, Intent data) {
        if (req != 7301) return;
        ArrayList<String> x = data == null ? null : data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (x != null && !x.isEmpty()) host.onCommand(x.get(0));
        else { idle(); host.onSilence(); }
    }

    private void heard(ArrayList<String> x) {
        h.removeCallbacks(watch);
        if (command && (x == null || x.isEmpty() || x.get(0).trim().isEmpty()) && !partial.isEmpty()) { take(partial); return; }
        partial = "";
        listening = false;
        mute(false);
        if (x == null || x.isEmpty()) { again(); return; }
        if (command) { command = false; host.onCommand(x.get(0)); return; }
        for (String s : x) {
            Matcher m = WAKE.matcher(s);
            if (m.find()) {
                String rest = m.group(1) == null ? "" : m.group(1).trim();
                if (rest.length() > 2) host.onCommand(rest);
                else {
                    command = true;
                    host.onState("\uD83C\uDF99\uFE0F \u05DB\u05DF? \u05D0\u05DE\u05D5\u05E8 \u05E4\u05E7\u05D5\u05D3\u05D4", true);
                    Speak.say(a, "\u05DB\u05DF?", () -> h.postDelayed(this::startRec, 300));
                }
                return;
            }
        }
        again();
    }

    private void again() {
        if (command) {
            command = false;
            host.onState("\uD83E\uDD37 \u05DC\u05D0 \u05E0\u05E9\u05DE\u05E2 \u2013 \u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1", false);
            h.postDelayed(() -> { idle(); host.onSilence(); }, 1200);
            return;
        }
        h.postDelayed(this::startRec, 250);
    }

    private final RecognitionListener listener = new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle p) { if (!command) errors = 0; }
        @Override public void onBeginningOfSpeech() { }
        @Override public void onRmsChanged(float v) { }
        @Override public void onBufferReceived(byte[] b) { }
        @Override public void onEndOfSpeech() { }
        @Override public void onPartialResults(Bundle r) {
            if (!command) return;
            ArrayList<String> x = r == null ? null : r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String t = x == null || x.isEmpty() || x.get(0) == null ? "" : x.get(0).trim();
            if (t.isEmpty() || t.equals(partial)) return;
            partial = t;
            partialAt = System.currentTimeMillis();
            host.onState("\uD83C\uDF99\uFE0F " + t, true);   // what is being heard, live
        }
        @Override public void onEvent(int t, Bundle b) { }
        @Override public void onResults(Bundle r) { heard(r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)); }
        @Override public void onError(int e) {
            h.removeCallbacks(watch);
            if (command && !partial.isEmpty()) { take(partial); return; }
            listening = false;
            if (!on) return;
            if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { host.onState("\uD83C\uDFA4 \u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF", false); return; }
            if (command && (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) { again(); return; }
            errors++;
            // A command that the phone's recognizer cannot take (no Hebrew, no network, busy again and again):
            // Google's listening window instead of trying silently forever.
            if (command && (e == 12 || e == 13 || errors >= 3)) {
                errors = 0;
                command = false;
                try { if (sr != null) sr.destroy(); } catch (Exception ignored) { Err.log(ignored); }
                sr = null;
                host.onState("\uD83C\uDF99\uFE0F \u05DE\u05E7\u05E9\u05D9\u05D1 \u05D3\u05E8\u05DA Google", true);
                listenGoogle();
                return;
            }
            long wait = e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || e == SpeechRecognizer.ERROR_CLIENT ? 1200 : errors > 5 ? 4000 : 300;
            if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || e == SpeechRecognizer.ERROR_CLIENT) {
                try { if (sr != null) sr.destroy(); } catch (Exception ignored) { Err.log(ignored); }
                sr = null;
            }
            h.postDelayed(HandsFree.this::startRec, wait);
        }
    };

    // ------------------------------------------------------------------ the headset / car button

    private void mediaButton(boolean active) {
        try {
            if (ms == null) {
                ms = new MediaSession(a, "OnITHandsFree");
                ms.setCallback(new MediaSession.Callback() {
                    @Override
                    public boolean onMediaButtonEvent(Intent i) {
                        KeyEvent k = i.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                        if (k == null || k.getAction() != KeyEvent.ACTION_DOWN || k.getRepeatCount() > 0) return true;
                        switch (k.getKeyCode()) {
                            case KeyEvent.KEYCODE_HEADSETHOOK: case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                            case KeyEvent.KEYCODE_MEDIA_PLAY: case KeyEvent.KEYCODE_MEDIA_PAUSE: case KeyEvent.KEYCODE_VOICE_ASSIST:
                                if (Speak.speaking()) Speak.stop(); else command();
                                return true;
                            default: return super.onMediaButtonEvent(i);
                        }
                    }
                });
            }
            ms.setPlaybackState(new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE)
                    .setState(active ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_STOPPED, 0, 1f).build());
            ms.setActive(active);
            if (active) claim();
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** The phone gives the media button to the app that played sound last: a moment of silence makes it ours. */
    private void claim() {
        new Thread(() -> {
            try {
                int rate = 8000, n = rate / 5;
                android.media.AudioTrack t = new android.media.AudioTrack.Builder()
                        .setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(new android.media.AudioFormat.Builder().setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(rate).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(n * 2).setTransferMode(android.media.AudioTrack.MODE_STATIC).build();
                t.write(new short[n], 0, n);
                t.play();
                Thread.sleep(300);
                t.release();
            } catch (Exception ignored) { Err.log(ignored); }
        }).start();
    }
}
