package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.widget.Toast;

import java.util.ArrayList;

/**
 * Speech-to-text used by every microphone button.
 * 1) The system voice dialog (Google) when the phone has one.
 * 2) Otherwise / on failure: an in-app recognizer (SpeechRecognizer) with a small "listening" dialog.
 * Activities forward onActivityResult / onRequestPermissionsResult to {@link #onResult} / {@link #onPermission}.
 */
public final class Voice {
    public interface Cb { void onText(String text); }

    public static final int REQ_SPEECH = 7701;
    public static final int REQ_MIC = 7702;

    private static Cb pending;
    private static String pendingPrompt;
    private static SpeechRecognizer active;

    private Voice() { }

    private static Intent intent(String prompt) {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL")
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "he-IL")
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt);
    }

    public static void listen(Activity a, String prompt, Cb cb) {
        pending = cb;
        pendingPrompt = prompt;
        Intent i = intent(prompt);
        if (i.resolveActivity(a.getPackageManager()) != null) {
            try {
                a.startActivityForResult(i, REQ_SPEECH);
                return;
            } catch (Exception ignored) { }
        }
        inApp(a);
    }

    /** @return true if the result was ours. */
    public static boolean onResult(Activity a, int req, int res, Intent data) {
        if (req != REQ_SPEECH) return false;
        if (pending == null) return true;
        if (res == Activity.RESULT_OK && data != null) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty() && r.get(0) != null && !r.get(0).trim().isEmpty()) {
                deliver(r.get(0).trim());
                return true;
            }
        }
        if (res == Activity.RESULT_CANCELED) { pending = null; return true; }
        // system dialog reported an error (no match / network / audio) -> try the in-app recognizer
        inApp(a);
        return true;
    }

    public static boolean onPermission(Activity a, int req, int[] res) {
        if (req != REQ_MIC) return false;
        if (res != null && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) inApp(a);
        else {
            pending = null;
            toast(a, "\u05E0\u05D3\u05E8\u05E9\u05EA \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF \u05DC\u05D4\u05DB\u05EA\u05D1\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA");
        }
        return true;
    }

    private static void deliver(String text) {
        Cb cb = pending;
        pending = null;
        if (cb != null) cb.onText(text);
    }

    private static void inApp(final Activity a) {
        if (pending == null) return;
        if (!SpeechRecognizer.isRecognitionAvailable(a)) {
            pending = null;
            new AlertDialog.Builder(a)
                    .setTitle("\uD83C\uDFA4 \u05D6\u05D9\u05D4\u05D5\u05D9 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF")
                    .setMessage("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05E9\u05D9\u05E8\u05D5\u05EA \u05D6\u05D9\u05D4\u05D5\u05D9 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF. \u05D9\u05E9 \u05DC\u05D4\u05EA\u05E7\u05D9\u05DF/\u05DC\u05D4\u05E4\u05E2\u05D9\u05DC \u05D0\u05EA \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA Google (\u05D0\u05D5 \"Speech Recognition & Synthesis\") \u05D1\u05D7\u05E0\u05D5\u05EA Play \u05D5\u05DC\u05E0\u05E1\u05D5\u05EA \u05E9\u05D5\u05D1.")
                    .setPositiveButton("\u05D0\u05D9\u05E9\u05D5\u05E8", null).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        stop();
        final SpeechRecognizer sr;
        try {
            sr = SpeechRecognizer.createSpeechRecognizer(a);
        } catch (Exception e) {
            pending = null;
            toast(a, "\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF");
            return;
        }
        active = sr;
        final AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle("\uD83C\uDFA4 \u05DE\u05E7\u05E9\u05D9\u05D1\u2026")
                .setMessage(pendingPrompt == null ? "" : pendingPrompt)
                .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", (d, w) -> { pending = null; stop(); })
                .setOnCancelListener(d -> { pending = null; stop(); })
                .show();
        sr.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle b) { }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float v) { }
            @Override public void onBufferReceived(byte[] b) { }
            @Override public void onEndOfSpeech() { dlg.setTitle("\u23F3 \u05DE\u05E2\u05D1\u05D3\u2026"); }
            @Override public void onPartialResults(Bundle b) {
                ArrayList<String> r = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (r != null && !r.isEmpty()) dlg.setMessage(r.get(0));
            }
            @Override public void onEvent(int t, Bundle b) { }
            @Override public void onResults(Bundle b) {
                dismiss(dlg);
                stop();
                ArrayList<String> r = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (r != null && !r.isEmpty() && !r.get(0).trim().isEmpty()) deliver(r.get(0).trim());
                else { pending = null; toast(a, "\u05DC\u05D0 \u05D6\u05D5\u05D4\u05D4 \u05D3\u05D9\u05D1\u05D5\u05E8 \u2013 \u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1"); }
            }
            @Override public void onError(int err) {
                dismiss(dlg);
                stop();
                pending = null;
                toast(a, errorText(err));
            }
        });
        Intent i = intent(pendingPrompt == null ? "" : pendingPrompt)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, a.getPackageName());
        try {
            sr.startListening(i);
        } catch (Exception e) {
            dismiss(dlg);
            stop();
            pending = null;
            toast(a, "\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF");
        }
    }

    private static String errorText(int err) {
        switch (err) {
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return "\u05DC\u05D0 \u05D6\u05D5\u05D4\u05D4 \u05D3\u05D9\u05D1\u05D5\u05E8 \u2013 \u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1";
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "\u05D0\u05D9\u05DF \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E8\u05E9\u05EA \u2013 \u05D6\u05D9\u05D4\u05D5\u05D9 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05D1\u05E2\u05D1\u05E8\u05D9\u05EA \u05E6\u05E8\u05D9\u05DA \u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "\u05E0\u05D3\u05E8\u05E9\u05EA \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return "\u05D4\u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF \u05EA\u05E4\u05D5\u05E1 \u2013 \u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1 \u05D1\u05E2\u05D5\u05D3 \u05E8\u05D2\u05E2";
            default:
                return "\u05E9\u05D2\u05D9\u05D0\u05EA \u05D6\u05D9\u05D4\u05D5\u05D9 \u05D3\u05D9\u05D1\u05D5\u05E8 (" + err + ") \u2013 \u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1";
        }
    }

    private static void stop() {
        SpeechRecognizer s = active;
        active = null;
        if (s != null) {
            try { s.cancel(); } catch (Exception ignored) { }
            try { s.destroy(); } catch (Exception ignored) { }
        }
    }

    private static void dismiss(AlertDialog d) {
        try { if (d.isShowing()) d.dismiss(); } catch (Exception ignored) { }
    }

    private static void toast(Activity a, String s) {
        Toast.makeText(a, s, Toast.LENGTH_LONG).show();
    }
}
