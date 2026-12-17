package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * \uD83D\uDE97 Driving: nothing to read, nothing to press. The whole screen is one button ("speak"); the car / headset button
 * and "\u05D4\u05D9\u05D9 On IT" do the same. Messages are read aloud with a voice reply offered, clients get an automatic answer,
 * "\u05E0\u05D5\u05D5\u05D8" opens Waze to the next stop. Opens by itself when the phone connects to the car's Bluetooth.
 */
public class DriveActivity extends Activity implements HandsFree.Host {
    private static java.lang.ref.WeakReference<DriveActivity> current;
    private final Handler h = new Handler(Looper.getMainLooper());
    private HandsFree hf;
    private VoiceDial dial;
    private TextView clock, next, state, mic;
    private LinearLayout picks;
    private boolean greeted;

    static void closeAll() {
        DriveActivity d = current == null ? null : current.get();
        if (d != null) d.finish();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        current = new java.lang.ref.WeakReference<>(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        if (!Modes.driving(this)) {
            CallLogger.prefs(this).edit().putString("mode_before_drive", Modes.current(this)).apply();
            Modes.set(this, Modes.DRIVE);
        }
        hf = new HandsFree(this, this);
        dial = new VoiceDial(this, new VoiceDial.Screen() {
            // the end of a reading may come from the voice engine's thread: everything on the screen's thread
            @Override public void listen(boolean dictation) { runOnUiThread(() -> { if (!isFinishing()) hf.command(dictation); }); }
            @Override public void state(String s) { runOnUiThread(() -> { if (!isFinishing()) onState(s, false); }); }
            @Override public void choices(java.util.List<VoiceContact.Hit> hits) { runOnUiThread(() -> { if (!isFinishing()) showPicks(hits); }); }
            @Override public void over() { runOnUiThread(() -> { if (!isFinishing()) { showPicks(new java.util.ArrayList<>()); hf.idle(); } }); }
        });
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 20), Ui.dp(this, 20));
        root.setOnClickListener(v -> tap());
        TextView title = Ui.text(this, "\uD83D\uDE97 \u05DE\u05E6\u05D1 \u05E0\u05D4\u05D9\u05D2\u05D4", 18, Theme.TEXT_SECONDARY, true);
        root.addView(title);
        clock = Ui.text(this, "", 64, Theme.TEXT_PRIMARY, true);
        clock.setGravity(Gravity.CENTER);
        root.addView(clock, new LinearLayout.LayoutParams(-1, -2));
        next = Ui.text(this, "\u2026", 22, Theme.TEXT_PRIMARY, false);
        next.setGravity(Gravity.CENTER);
        next.setMaxLines(4);
        root.addView(next, new LinearLayout.LayoutParams(-1, -2));
        mic = Ui.text(this, "\uD83C\uDF99\uFE0F", 110, Theme.MINT, false);
        mic.setGravity(Gravity.CENTER);
        root.addView(mic, new LinearLayout.LayoutParams(-1, 0, 1f));
        picks = new LinearLayout(this);   // the people to choose from when calling by voice
        picks.setOrientation(LinearLayout.VERTICAL);
        picks.setGravity(Gravity.CENTER);
        picks.setVisibility(View.GONE);
        root.addView(picks, new LinearLayout.LayoutParams(-1, 0, 1f));
        state = Ui.text(this, "", 24, Theme.MINT, true);
        state.setGravity(Gravity.CENTER);
        root.addView(state, new LinearLayout.LayoutParams(-1, -2));
        TextView hint = Ui.text(this, "\u05E0\u05D2\u05D9\u05E2\u05D4 \u05D1\u05DB\u05DC \u05DE\u05E7\u05D5\u05DD \u00B7 \u05DB\u05E4\u05EA\u05D5\u05E8 \u05D4\u05D4\u05D2\u05D4 / \u05D4\u05D0\u05D5\u05D6\u05E0\u05D9\u05D9\u05D4 \u00B7 \"\u05D4\u05D9\u05D9 On IT\"", 15, Theme.TEXT_SECONDARY, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 14));
        root.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout talk = new LinearLayout(this);   // \uD83D\uDCDE call \u00B7 \uD83D\uDCAC WhatsApp, by voice
        talk.addView(big("\uD83D\uDCDE \u05D4\u05EA\u05E7\u05E9\u05E8", 0xFF1E9E52, 0xFFFFFFFF, v -> dial.start(null)), weight(true));
        talk.addView(big("\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", 0xFF128C7E, 0xFFFFFFFF, v -> dial.startWa(null)), weight(false));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 88));
        clp.bottomMargin = Ui.dp(this, 10);
        root.addView(talk, clp);
        LinearLayout row = new LinearLayout(this);
        row.addView(big("\uD83E\uDDED \u05E0\u05D5\u05D5\u05D8 \u05DC\u05D9\u05E2\u05D3 \u05D4\u05D1\u05D0", Theme.MINT, Theme.ON_MINT, v -> { Speak.stop(); VoiceCmd.navigateNext(this, () -> hf.idle()); }), weight(true));
        row.addView(big("\uD83D\uDD0A \u05D4\u05D5\u05D3\u05E2\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4", 0xFF1F6FEB, 0xFFFFFFFF, v -> {
            if (Speak.speaking()) { Speak.stop(); return; }
            startActivity(VoiceReplyActivity.intent(this));
        }), weight(false));
        root.addView(row, new LinearLayout.LayoutParams(-1, Ui.dp(this, 96)));
        TextView exit = Ui.text(this, "\u23F9 \u05D9\u05E6\u05D9\u05D0\u05D4 \u05DE\u05DE\u05E6\u05D1 \u05E0\u05D4\u05D9\u05D2\u05D4 (\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4)", 14, Theme.DANGER, true);
        exit.setGravity(Gravity.CENTER);
        exit.setPadding(0, Ui.dp(this, 14), 0, 0);
        exit.setOnClickListener(v -> android.widget.Toast.makeText(this, "\u05DC\u05D9\u05E6\u05D9\u05D0\u05D4 \u2013 \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4", android.widget.Toast.LENGTH_SHORT).show());
        exit.setOnLongClickListener(v -> { exit(); return true; });
        root.addView(exit, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
    }

    private LinearLayout.LayoutParams weight(boolean first) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        if (first) lp.setMarginEnd(Ui.dp(this, 10));
        return lp;
    }

    private TextView big(String s, int bg, int fg, View.OnClickListener l) {
        TextView t = Ui.text(this, s, 20, fg, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Theme.shape(bg, 20, this));
        t.setOnClickListener(l);
        return t;
    }

    private void tap() {
        if (dial.active()) { hf.command(dial.dictating()); return; }   // in the middle of "who to call / what to write": answer now
        if (Speak.speaking()) { Speak.stop(); hf.idle(); return; }
        hf.command();
    }

    /** Big rows to touch: "1  \u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF \u00B7 \u05DC\u05E7\u05D5\u05D7"; a touch dials. Empty = back to the microphone. */
    private void showPicks(java.util.List<VoiceContact.Hit> hits) {
        picks.removeAllViews();
        boolean on = hits != null && !hits.isEmpty();
        picks.setVisibility(on ? View.VISIBLE : View.GONE);
        mic.setVisibility(on ? View.GONE : View.VISIBLE);
        if (!on) return;
        int size = hits.size() > 3 ? 19 : 23;
        for (int i = 0; i < hits.size(); i++) {
            final VoiceContact.Hit x = hits.get(i);
            String kind = x.client ? "\u05DC\u05E7\u05D5\u05D7" : "\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8";
            TextView t = big((hits.size() > 1 ? (i + 1) + "   " : dial.whatsapp() ? "\uD83D\uDCAC  " : "\uD83D\uDCDE  ") + x.name + "  \u00B7  " + kind, Theme.SURFACE_RAISED, Theme.TEXT_PRIMARY, v -> dial.touched(x));
            t.setTextSize(size);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 0, 1f);
            lp.bottomMargin = Ui.dp(this, 6);
            picks.addView(t, lp);
        }
        TextView no = big("\u2716 \u05D1\u05D9\u05D8\u05D5\u05DC", 0xFF3A1E1E, Theme.DANGER, v -> { Speak.stop(); dial.cancel(); });
        no.setTextSize(18);
        picks.addView(no, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            clock.setText(new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date()));
            h.postDelayed(this, 20_000);
        }
    };

    private void loadNext(final boolean say) {
        new Thread(() -> {
            JSONObject x = null;
            try { x = CarCommands.nextStop(CarCommands.today(getApplicationContext())); } catch (Throwable ignored) { Err.log(ignored); }
            final String line = x == null ? "\u05D0\u05D9\u05DF \u05E2\u05D5\u05D3 \u05D9\u05E2\u05D3\u05D9\u05DD \u05D4\u05D9\u05D5\u05DD" : "\u05D4\u05D1\u05D0: " + CarCommands.stopLine(x);
            h.post(() -> {
                if (isFinishing()) return;
                next.setText(line);
                if (say) Speak.say(this, "\u05DE\u05E6\u05D1 \u05E0\u05D4\u05D9\u05D2\u05D4. " + line + " \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D5\u05DE\u05E8 \u05D4\u05D9\u05D9 \u05D0\u05D5\u05DF \u05D0\u05D9\u05D8\u05D9, \u05D0\u05D5 \u05DC\u05DC\u05D7\u05D5\u05E5 \u05E2\u05DC \u05DB\u05E4\u05EA\u05D5\u05E8 \u05D4\u05D4\u05D2\u05D4.", () -> hf.idle());
            });
        }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        current = new java.lang.ref.WeakReference<>(this);
        h.post(tick);
        boolean btn = getIntent() != null && getIntent().getBooleanExtra("listen", false);
        loadNext(!greeted && !btn);   // opened by the steering-wheel / headset button: straight to the command, no greeting
        greeted = true;
        hf.resume();
        if (btn) {
            getIntent().removeExtra("listen");
            h.postDelayed(() -> { if (!isFinishing()) { Speak.stop(); hf.command(); } }, 700);
        }
    }

    /** The voice button pressed again while this screen is open: listen for a command. */
    @Override
    protected void onNewIntent(android.content.Intent i) {
        super.onNewIntent(i);
        setIntent(i);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
        dial.drop();   // the dialer / another screen came up: the question is over, quietly
        hf.pause();
    }

    @Override
    protected void onDestroy() {
        hf.destroy();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        hf.result(req, res, data);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] r) {
        super.onRequestPermissionsResult(req, p, r);
        hf.resume();
    }

    private void exit() {
        Speak.stop();
        String back = CallLogger.prefs(this).getString("mode_before_drive", "");
        Modes.set(this, back.isEmpty() || Modes.DRIVE.equals(back) ? Modes.FIELD : back);
        Drive.ended(this);
        finish();
    }

    @Override
    public void onState(String s, boolean listening) {
        state.setText(s);
        state.setTextColor(listening ? Theme.WARNING : Theme.MINT);
    }

    @Override
    public void onSilence() { dial.silence(); }

    @Override
    public void onCommand(String said) {
        state.setText("\u23F3 " + said);
        if (dial.active()) { dial.heard(said); return; }
        String who = VoiceDial.callName(said);
        if (who != null) { dial.start(who); return; }
        String to = VoiceDial.waName(said);
        if (to != null) { dial.startWa(to); return; }   // "\u05E9\u05DC\u05D7 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05D3\u05E0\u05D9": who, what to write, read back, send   // "\u05EA\u05EA\u05E7\u05E9\u05E8 \u05DC\u05DE\u05E9\u05D4": asks "\u05DC\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF?" before dialing
        VoiceCmd.handle(this, said, (s, n) -> {
            if (n.matches(".*\\s(\u05E1\u05D9\u05D9\u05DD \u05E0\u05D4\u05D9\u05D2\u05D4|\u05E1\u05D9\u05D9\u05DE\u05EA\u05D9 \u05DC\u05E0\u05E1\u05D5\u05E2|\u05D9\u05E6\u05D9\u05D0\u05D4|\u05E6\u05D0 \u05DE\u05D4\u05DE\u05E1\u05DA|\u05D4\u05D2\u05E2\u05EA\u05D9)\\s.*")) {
                Speak.say(this, "\u05D9\u05D5\u05E6\u05D0 \u05DE\u05DE\u05E6\u05D1 \u05E0\u05D4\u05D9\u05D2\u05D4", this::exit);
                return true;
            }
            return false;
        }, () -> { if (!isFinishing()) { loadNext(false); hf.idle(); } }, this, true);
    }
}
