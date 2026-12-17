package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * Dictation that waits longer before it closes: keeps listening through pauses and stops only after
 * a silence of {@link #pauseSec} seconds (Manage \u2192 microphone pause) or on "\u05E1\u05D9\u05D9\u05DE\u05EA\u05D9".
 * Returns like the system dictation: RESULT_OK + {@link RecognizerIntent#EXTRA_RESULTS}.
 * Without speech recognition or the microphone permission it falls back to the system dictation.
 */
public class ListenActivity extends Activity {
    static final String KEY_PAUSE = "mic_pause_sec";
    static final int[] PAUSES = {3, 5, 8, 12, 20};
    private static final int REQ_MIC = 71, REQ_SYS = 72;

    private final Handler h = new Handler(Looper.getMainLooper());
    private SpeechRecognizer sr;
    private final StringBuilder said = new StringBuilder();
    private String partial = "";
    private long lastVoice, started;
    private boolean finished, listening;
    private TextView text, status, mic;

    /** The intent to start for a result, instead of RecognizerIntent.ACTION_RECOGNIZE_SPEECH. */
    static Intent intent(Context c, String prompt) {
        return new Intent(c, ListenActivity.class).putExtra(RecognizerIntent.EXTRA_PROMPT, prompt == null ? "" : prompt);
    }

    static int pauseSec(Context c) {
        return CallLogger.prefs(c).getInt(KEY_PAUSE, 8);
    }

    static String lang() {
        return "en".equals(T.lang()) ? "en-US" : "ru".equals(T.lang()) ? "ru-RU" : "pt".equals(T.lang()) ? "pt-BR" : "ar".equals(T.lang()) ? "ar-IL" : "es".equals(T.lang()) ? "es-ES" : "he-IL";
    }

    /** Manage: how long a silence closes the microphone. */
    static void choosePause(Activity a, Runnable done) {
        String[] items = new String[PAUSES.length];
        int cur = pauseSec(a), sel = 0;
        for (int i = 0; i < PAUSES.length; i++) {
            items[i] = PAUSES[i] + " " + T.t("\u05E9\u05E0\u05D9\u05D5\u05EA");
            if (PAUSES[i] == cur) sel = i;
        }
        new android.app.AlertDialog.Builder(a)
                .setTitle("\uD83C\uDFA4 " + T.t("\u05D4\u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF \u05E0\u05E1\u05D2\u05E8 \u05D0\u05D7\u05E8\u05D9 \u05E9\u05E7\u05D8 \u05E9\u05DC:"))
                .setSingleChoiceItems(items, sel, (d, w) -> {
                    CallLogger.prefs(a).edit().putInt(KEY_PAUSE, PAUSES[w]).apply();
                    d.dismiss();
                    if (done != null) done.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        build();
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { system(); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        begin();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] g) {
        super.onRequestPermissionsResult(req, p, g);
        if (req != REQ_MIC) return;
        if (g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) begin();
        else system();
    }

    // ------------------------------------------------------------------ screen
    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x99000000);
        root.setOnClickListener(v -> finishWith(false));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = Theme.dp(this, 20);
        card.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.SURFACE);
        float r = Theme.dp(this, Theme.R_CARD);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        card.setBackground(bg);
        card.setOnClickListener(v -> { });

        TextView prompt = new TextView(this);
        prompt.setText(getIntent().getStringExtra(RecognizerIntent.EXTRA_PROMPT));
        prompt.setTextColor(Theme.TEXT_SECONDARY);
        prompt.setTextSize(14);
        prompt.setGravity(Gravity.CENTER);
        card.addView(prompt);

        mic = new TextView(this);
        mic.setText("\uD83C\uDFA4");
        mic.setTextSize(44);
        mic.setGravity(Gravity.CENTER);
        int m = Theme.dp(this, 88);
        GradientDrawable mb = new GradientDrawable();
        mb.setShape(GradientDrawable.OVAL);
        mb.setColor(Theme.MINT_CONTAINER);
        mic.setBackground(mb);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(m, m);
        ml.topMargin = Theme.dp(this, 14);
        ml.bottomMargin = Theme.dp(this, 10);
        card.addView(mic, ml);

        text = new TextView(this);
        text.setTextColor(Theme.TEXT_PRIMARY);
        text.setTextSize(18);
        text.setGravity(Gravity.CENTER);
        text.setMinHeight(Theme.dp(this, 48));
        card.addView(text, new LinearLayout.LayoutParams(-1, -2));

        status = new TextView(this);
        status.setTextColor(Theme.TEXT_TERTIARY);
        status.setTextSize(12);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, Theme.dp(this, 6), 0, Theme.dp(this, 12));
        card.addView(status, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(button("\u2713 " + T.t("\u05E1\u05D9\u05D9\u05DE\u05EA\u05D9"), Theme.MINT, Theme.ON_MINT, v -> finishWith(true)), new LinearLayout.LayoutParams(0, Theme.dp(this, 48), 1));
        View gap = new View(this);
        row.addView(gap, new LinearLayout.LayoutParams(Theme.dp(this, 10), 1));
        row.addView(button("\u2716 " + T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), Theme.SURFACE_RAISED, Theme.TEXT_PRIMARY, v -> finishWith(false)), new LinearLayout.LayoutParams(0, Theme.dp(this, 48), 1));
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));

        root.addView(card, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(root);
    }

    private TextView button(String label, int bgc, int fg, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(fg);
        t.setTextSize(16);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bgc);
        g.setCornerRadius(Theme.dp(this, Theme.R_BUTTON));
        t.setBackground(g);
        t.setOnClickListener(l);
        return t;
    }

    private void show() {
        String all = (said + (partial.isEmpty() ? "" : (said.length() > 0 ? " " : "") + partial)).trim();
        text.setText(all.isEmpty() ? T.t("\u05D3\u05D1\u05E8 \u05E2\u05DB\u05E9\u05D9\u05D5\u2026") : all);
        text.setTextColor(all.isEmpty() ? Theme.TEXT_TERTIARY : Theme.TEXT_PRIMARY);
    }

    // ------------------------------------------------------------------ listening
    private void begin() {
        started = System.currentTimeMillis();
        lastVoice = started;
        show();
        listen();
        h.post(tick);
    }

    /** Closes after the pause; before anything was said it waits a little longer. */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (finished) return;
            long now = System.currentTimeMillis();
            long limit = pauseSec(ListenActivity.this) * 1000L;
            boolean any = said.length() > 0 || !partial.isEmpty();
            if (!any) limit = Math.max(limit, 10_000L);
            long left = limit - (now - lastVoice);
            if (left <= 0) { finishWith(any); return; }
            status.setText(any && now - lastVoice > 1500
                    ? T.t("\u05E0\u05E1\u05D2\u05E8 \u05D1\u05E2\u05D5\u05D3 ") + ((left + 999) / 1000) + T.t(" \u05E9\u05E0\u05F3 \u2014 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05DE\u05E9\u05D9\u05DA \u05DC\u05D3\u05D1\u05E8")
                    : T.t("\u05DE\u05E7\u05E9\u05D9\u05D1\u2026 \u05E1\u05D2\u05D9\u05E8\u05D4 \u05D0\u05D7\u05E8\u05D9 \u05E9\u05E7\u05D8 \u05E9\u05DC ") + pauseSec(ListenActivity.this) + T.t(" \u05E9\u05E0\u05F3"));
            h.postDelayed(this, 250);
        }
    };

    private void listen() {
        if (finished) return;
        try {
            if (sr != null) sr.destroy();
        } catch (Exception ignored) { Err.log(ignored); }
        sr = createRecognizer(this);
        sr.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle p) { listening = true; }
            @Override public void onBeginningOfSpeech() { lastVoice = System.currentTimeMillis(); }
            @Override public void onRmsChanged(float db) {
                if (db > 4) lastVoice = System.currentTimeMillis();
                float s = 1f + Math.max(0f, Math.min(db, 10f)) / 40f;
                mic.setScaleX(s);
                mic.setScaleY(s);
            }
            @Override public void onBufferReceived(byte[] buf) { }
            @Override public void onEndOfSpeech() { listening = false; }
            @Override public void onEvent(int t, Bundle p) { }

            @Override public void onPartialResults(Bundle p) {
                String s = best(p);
                if (!s.isEmpty()) { partial = s; lastVoice = System.currentTimeMillis(); show(); }
            }

            @Override public void onResults(Bundle p) {
                listening = false;
                String s = best(p);
                if (s.isEmpty()) s = partial;
                if (!s.isEmpty()) { said.append(said.length() > 0 ? " " : "").append(s); lastVoice = System.currentTimeMillis(); }
                partial = "";
                show();
                again();
            }

            @Override public void onError(int e) {
                listening = false;
                if (!partial.isEmpty()) { said.append(said.length() > 0 ? " " : "").append(partial); partial = ""; show(); }
                if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { if (said.length() > 0) finishWith(true); else system(); return; }
                if (e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT || e == SpeechRecognizer.ERROR_SERVER) {
                    if (said.length() > 0) finishWith(true); else system();
                    return;
                }
                if (e == 10 || e == 11 || e == 12 || e == 13) {   // too many requests / service gone / language not supported or not downloaded
                    if (said.length() > 0) finishWith(true); else system();
                    return;
                }
                again();   // a pause (no match / speech timeout) or a busy recognizer: keep listening
            }
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang())
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName())
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, pauseSec(this) * 1000L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, pauseSec(this) * 1000L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 15_000L);
        try {
            sr.startListening(i);
        } catch (Exception e) {
            if (said.length() > 0) finishWith(true); else system();
        }
    }

    private static final android.content.ComponentName GOOGLE = new android.content.ComponentName(
            "com.google.android.googlequicksearchbox", "com.google.android.voicesearch.serviceapi.GoogleRecognitionService");

    /** Google's recognition service when installed and enabled, else the phone's default. */
    static SpeechRecognizer createRecognizer(Context c) {
        try {
            for (android.content.pm.ResolveInfo ri : c.getPackageManager().queryIntentServices(new Intent(android.speech.RecognitionService.SERVICE_INTERFACE), 0))
                if (ri.serviceInfo != null && GOOGLE.getPackageName().equals(ri.serviceInfo.packageName) && GOOGLE.getClassName().equals(ri.serviceInfo.name))
                    return SpeechRecognizer.createSpeechRecognizer(c, GOOGLE);
        } catch (Exception ignored) { Err.log(ignored); }
        return SpeechRecognizer.createSpeechRecognizer(c);
    }

    private void again() {
        if (finished) return;
        h.postDelayed(this::listen, 150);
    }

    private static String best(Bundle p) {
        ArrayList<String> r = p == null ? null : p.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return r == null || r.isEmpty() || r.get(0) == null ? "" : r.get(0).trim();
    }

    private void finishWith(boolean ok) {
        if (finished) return;
        finished = true;
        h.removeCallbacksAndMessages(null);
        try { if (sr != null) { sr.cancel(); sr.destroy(); } } catch (Exception ignored) { Err.log(ignored); }
        sr = null;
        String all = (said + (partial.isEmpty() ? "" : " " + partial)).trim();
        if (ok && !all.isEmpty()) {
            ArrayList<String> out = new ArrayList<>();
            out.add(all);
            setResult(RESULT_OK, new Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, out));
        } else {
            setResult(RESULT_CANCELED);
        }
        finish();
    }

    // ------------------------------------------------------------------ fallback: the system dictation
    private void system() {
        if (finished) return;
        h.removeCallbacksAndMessages(null);
        try { if (sr != null) sr.destroy(); } catch (Exception ignored) { Err.log(ignored); }
        sr = null;
        try {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang())
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, getIntent().getStringExtra(RecognizerIntent.EXTRA_PROMPT))
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, pauseSec(this) * 1000L)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, pauseSec(this) * 1000L);
            startActivityForResult(i, REQ_SYS);
        } catch (Exception e) {
            android.widget.Toast.makeText(this, T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"), android.widget.Toast.LENGTH_LONG).show();
            finished = true;
            setResult(RESULT_CANCELED);
            finish();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_SYS) return;
        finished = true;
        setResult(res, data);
        finish();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // leaving the screen (home button, a call) ends the dictation with what was said so far
        if (isFinishing() || finished || sr == null) return;
        finishWith(true);
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        try { if (sr != null) sr.destroy(); } catch (Exception ignored) { Err.log(ignored); }
        super.onDestroy();
    }
}
