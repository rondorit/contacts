package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.CallLog;
import android.speech.RecognizerIntent;
import android.telecom.TelecomManager;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * \uD83D\uDEE0\uFE0F Work mode: one hand, a tool in the other. Five big buttons on the thumb's side (right or left hand):
 * answer / call back, open the latest ticket, a voice note to it, a photo to it, WhatsApp to its client.
 * The screen stays on. After 60 minutes (a setting): "still in work mode?" \u2013 no answer within 5 minutes: it ends.
 * Leaving: a long press on "\u05D9\u05E6\u05D9\u05D0\u05D4", so a glove or a tool does not end it by mistake.
 */
public class WorkModeActivity extends Activity implements HandsFree.Host {
    static final String ON = "work_on", END = "work_end", MINUTES = "work_minutes", HAND = "work_left";
    private static final int REQ_VOICE = 61, REQ_ANSWER = 62;

    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout col;
    private TextView head, card, answer, speakBtn, hfState;
    private HandsFree hf;
    private TicketDb.Ticket last;
    private long lastSeenId = -1, started;

    private SharedPreferences p() { return CallLogger.prefs(this); }
    private int dp(float v) { return Ui.dp(this, v); }

    /** Enter: from the home screen button / the shortcut. */
    static void start(Context c) {
        begin(c);
        c.startActivity(new Intent(c, WorkModeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
    }

    /** Work mode on: the clock starts and the "still working?" alarm is set. */
    static void begin(Context c) {
        Modes.set(c, Modes.FIELD);
        SharedPreferences p = CallLogger.prefs(c);
        long end = System.currentTimeMillis() + p.getInt(MINUTES, 60) * 60_000L;
        p.edit().putBoolean(ON, true).putLong(END, end).putLong("work_started", System.currentTimeMillis()).apply();
        Ask.schedule(c, end, Ask.ASK);
    }

    static void stop(Context c) {
        CallLogger.prefs(c).edit().putBoolean(ON, false).apply();
        Ask.cancelAll(c);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (android.os.Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
        if (!p().getBoolean(ON, false)) begin(this);   // from the app-icon shortcut
        started = p().getLong("work_started", System.currentTimeMillis());
        build();
    }

    private void build() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Theme.CANVAS);
        page.setPadding(dp(12), dp(14), dp(12), dp(12));
        head = Ui.text(this, "", 15, Theme.MINT, true);
        page.addView(head);
        card = Ui.text(this, "", 16, Theme.TEXT_PRIMARY, true);
        card.setPadding(dp(14), dp(10), dp(14), dp(10));
        card.setBackground(round(Theme.SURFACE_RAISED, Theme.WARNING));
        card.setOnClickListener(v -> openTicket());
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.topMargin = dp(10);
        page.addView(card, cl);
        // hands free: the headset button, "\u05D4\u05D9\u05D9 On IT", or a touch on any empty part of the screen
        hf = new HandsFree(this, this);
        hfState = Ui.text(this, "", 16, Theme.MINT, true);
        hfState.setPadding(dp(4), dp(10), dp(4), 0);
        page.addView(hfState);
        TextView ex = Ui.text(this, "\u05DC\u05DE\u05E9\u05DC: \"\u05D4\u05E2\u05E8\u05D4 \u05D4\u05D5\u05D7\u05DC\u05E3 \u05E1\u05E4\u05E7 \u05DB\u05D5\u05D7\" \u00B7 \"\u05E6\u05DC\u05DD\" \u00B7 \"\u05D7\u05D6\u05D5\u05E8 \u05DC\u05DC\u05E7\u05D5\u05D7\" \u00B7 \"\u05E0\u05D5\u05D5\u05D8\" \u00B7 \"\u05DE\u05D4 \u05D7\u05D3\u05E9\" \u00B7 \"\u05D4\u05E9\u05D1\" \u00B7 \"\u05DE\u05D4 \u05E0\u05E9\u05D0\u05E8 \u05D4\u05D9\u05D5\u05DD\" \u00B7 \"\u05EA\u05D6\u05DB\u05D9\u05E8 \u05DC\u05D9 \u05DE\u05D7\u05E8 \u05D1\u05EA\u05E9\u05E2\u2026\"", 12, Theme.TEXT_TERTIARY, false);
        ex.setPadding(dp(4), dp(2), dp(4), 0);
        page.addView(ex);
        page.setOnClickListener(v -> tap());
        // the buttons sit low, where the thumb reaches
        View spring = new View(this);
        page.addView(spring, new LinearLayout.LayoutParams(-1, 0, 1f));
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        page.addView(col, new LinearLayout.LayoutParams(-1, -2));
        btn("\uD83C\uDF99\uFE0F " + T.t("\u05E4\u05E7\u05D5\u05D3\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA"), 0xFF3C3489, 0xFFFFFFFF, v -> tap());
        answer = btn("\uD83D\uDCDE " + T.t("\u05D7\u05D6\u05D5\u05E8 \u05DC\u05E9\u05D9\u05D7\u05D4 \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4"), Theme.MINT, Theme.ON_MINT, v -> answerOrCall());
        btn("\uD83C\uDFAB " + T.t("\u05E4\u05EA\u05D7 \u05D0\u05EA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4"), Theme.SURFACE_RAISED, Theme.TEXT_PRIMARY, v -> openTicket());
        btn("\uD83C\uDFA4 " + T.t("\u05D4\u05E2\u05E8\u05D4 \u05D1\u05E7\u05D5\u05DC \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4"), Theme.SURFACE_RAISED, Theme.TEXT_PRIMARY, v -> voiceNote());
        btn("\uD83D\uDCF7 " + T.t("\u05E6\u05DC\u05DD \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4"), Theme.SURFACE_RAISED, Theme.TEXT_PRIMARY, v -> photo());
        btn("\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05DC\u05E7\u05D5\u05D7"), 0xFF25D366, 0xFF04342C, v -> whatsApp());
        speakBtn = btn("\uD83D\uDD0A " + T.t("\u05D4\u05E7\u05E8\u05D0 \u05D5\u05D4\u05E9\u05D1"), 0xFF1F6FEB, 0xFFFFFFFF, v -> {
            if (Speak.speaking()) { Speak.stop(); return; }
            startActivity(VoiceReplyActivity.intent(this));   // read the last reply, then "\u05DC\u05D4\u05E9\u05D9\u05D1?"
        });
        speakBtn.setOnLongClickListener(v -> { Speak.choose(this); return true; });
        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        TextView exit = Ui.text(this, "\u23F9 " + T.t("\u05D9\u05E6\u05D9\u05D0\u05D4 (\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4)"), 15, Theme.DANGER, true);
        exit.setPadding(dp(14), dp(12), dp(14), dp(12));
        exit.setBackground(round(Theme.CANVAS, Theme.HAIRLINE));
        exit.setOnClickListener(v -> Toast.makeText(this, T.t("\u05DC\u05D9\u05E6\u05D9\u05D0\u05D4 \u2013 \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4"), Toast.LENGTH_SHORT).show());
        exit.setOnLongClickListener(v -> { stop(this); finish(); return true; });
        foot.addView(exit);
        View sp = new View(this);
        foot.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        final TextView hand = Ui.text(this, "", 15, Theme.TEXT_SECONDARY, true);
        hand.setPadding(dp(12), dp(12), dp(12), dp(12));
        hand.setOnClickListener(v -> { p().edit().putBoolean(HAND, !p().getBoolean(HAND, false)).apply(); side(hand); });
        foot.addView(hand);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, -2);
        fl.topMargin = dp(10);
        page.addView(foot, fl);
        setContentView(page);
        He.rtl(this);
        side(hand);
    }

    /** Right hand: the buttons on the right edge; left hand: on the left. */
    private void side(TextView hand) {
        boolean left = p().getBoolean(HAND, false);
        // the screen is right-to-left: START = right
        col.setGravity(left ? Gravity.END : Gravity.START);
        hand.setText("\u270B " + (left ? T.t("\u05D9\u05D3 \u05E9\u05DE\u05D0\u05DC") : T.t("\u05D9\u05D3 \u05D9\u05DE\u05D9\u05DF")));
    }

    private TextView btn(String label, int bg, int fg, View.OnClickListener l) {
        TextView b = Ui.text(this, label, 20, fg, true);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setBackground(round(bg, bg == Theme.SURFACE_RAISED ? Theme.HAIRLINE : bg));
        b.setOnClickListener(l);
        b.setMaxLines(1);
        int w = (int) (getResources().getDisplayMetrics().widthPixels * 0.82f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, dp(74));
        lp.bottomMargin = dp(10);
        col.addView(b, lp);
        return b;
    }

    private GradientDrawable round(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(18));
        g.setStroke(dp(1), stroke);
        return g;
    }

    // ------------------------------------------------------------------ live: the clock, a new ticket, a ringing call

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!p().getBoolean(ON, false)) { finish(); return; }
            long now = System.currentTimeMillis();
            long el = (now - started) / 1000, left = Math.max(0, p().getLong(END, now) - now) / 60_000L;
            head.setText("\uD83D\uDEE0\uFE0F " + T.t("\u05DE\u05E6\u05D1 \u05E2\u05D1\u05D5\u05D3\u05D4") + " \u00B7 " + (el / 3600 > 0 ? el / 3600 + ":" : "") + two((el / 60) % 60) + ":" + two(el % 60)
                    + "   \u00B7   " + T.t("\u05E9\u05D0\u05DC\u05EA \u05D4\u05DE\u05E9\u05DA \u05D1\u05E2\u05D5\u05D3 ") + left + T.t(" \u05D3\u05E7'"));
            if (el % 5 == 0) refreshTicket();
            boolean ringing = false;
            try { ringing = ((TelephonyManager) getSystemService(TELEPHONY_SERVICE)).getCallState() == TelephonyManager.CALL_STATE_RINGING; } catch (Exception ignored) { Err.log(ignored); }
            answer.setText(ringing ? "\uD83D\uDCDE " + T.t("\u05E2\u05E0\u05D4 \u05DC\u05E9\u05D9\u05D7\u05D4") : "\uD83D\uDCDE " + T.t("\u05D7\u05D6\u05D5\u05E8 \u05DC\u05E9\u05D9\u05D7\u05D4 \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4"));
            long la = Speak.lastAt(WorkModeActivity.this);
            boolean fresh = la > 0 && now - la < 30 * 60_000L;
            speakBtn.setText(Speak.speaking() ? "\u23F9 " + T.t("\u05E2\u05E6\u05D5\u05E8 \u05D4\u05E7\u05E8\u05D0\u05D4")
                    : "\uD83D\uDD0A " + (fresh ? T.t("\u05D4\u05E7\u05E8\u05D0: ") + Speak.lastWho(WorkModeActivity.this) + " \u00B7 " + Math.max(0, (now - la) / 60_000L) + T.t(" \u05D3\u05E7'") : T.t("\u05D4\u05E7\u05E8\u05D0 \u05EA\u05D2\u05D5\u05D1\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4")));
            h.postDelayed(this, 1000);
        }
    };

    private static String two(long v) { return v < 10 ? "0" + v : String.valueOf(v); }

    /** The latest ticket that came in (open, newest by creation). A new one \u2013 the card changes and the phone vibrates. */
    private void refreshTicket() {
        TicketDb.Ticket best = null;
        for (TicketDb.Ticket t : TicketDb.get(this).all())
            if (t.isOpen() && (best == null || t.created > best.created)) best = t;
        last = best;
        if (best == null) { card.setText(T.t("\u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA")); return; }
        long ago = Math.max(0, (System.currentTimeMillis() - best.created) / 60_000L);
        card.setText(T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 \u00B7 \u05DC\u05E4\u05E0\u05D9 ") + (ago < 60 ? ago + T.t(" \u05D3\u05E7'") : ago / 60 + T.t(" \u05E9\u05E2'")) + "\n#" + best.id + " " + best.title
                + (best.clientName.isEmpty() ? "" : "\n\uD83D\uDC64 " + best.clientName) + ("Urgent".equals(best.priority) ? " \u00B7 \uD83D\uDD34 " + T.t("\u05D3\u05D7\u05D5\u05E4\u05D4") : ""));
        if (lastSeenId >= 0 && best.id != lastSeenId) {
            try { ((android.os.Vibrator) getSystemService(VIBRATOR_SERVICE)).vibrate(android.os.VibrationEffect.createWaveform(new long[]{0, 300, 150, 300}, -1)); } catch (Exception ignored) { Err.log(ignored); }
        }
        lastSeenId = best.id;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!p().getBoolean(ON, false)) { finish(); return; }
        refreshTicket();
        h.removeCallbacks(tick);
        h.post(tick);
        if (hf != null) hf.resume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
        if (hf != null) hf.pause();
    }

    @Override
    protected void onDestroy() {
        if (hf != null) hf.destroy();
        super.onDestroy();
    }

    private void tap() {
        if (Speak.speaking()) { Speak.stop(); hf.idle(); return; }
        hf.command();
    }

    @Override
    public void onState(String s, boolean listening) {
        if (hfState == null) return;
        hfState.setText(s);
        hfState.setTextColor(listening ? Theme.WARNING : Theme.MINT);
    }

    /** A voice command in the field: the ticket's own (a note, a photo, WhatsApp, call back), then everything else. */
    @Override
    public void onCommand(String said) {
        hfState.setText("\uD83D\uDC42 \u05E9\u05DE\u05E2\u05EA\u05D9: \"" + said + "\"");
        VoiceCmd.handle(this, said, (s, n) -> {
            java.util.regex.Matcher note = java.util.regex.Pattern.compile("^(?:\u05D4\u05E2\u05E8\u05D4|\u05EA\u05E8\u05E9\u05D5\u05DD|\u05E8\u05E9\u05D5\u05DD|\u05EA\u05DB\u05EA\u05D5\u05D1)\\s+(?:\u05DC\u05E7\u05E8\u05D9\u05D0\u05D4\\s+|\u05D1\u05E7\u05E8\u05D9\u05D0\u05D4\\s+)?(.+)$").matcher(s);
            if (note.find() && last != null) {
                TicketDb.get(this).addNote(last.id, "\uD83C\uDFA4 " + note.group(1).trim());
                Speak.say(this, "\u05E0\u05E8\u05E9\u05DD \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 " + last.id, () -> hf.idle());
                return true;
            }
            if (n.matches(".*\\s(\u05D4\u05E2\u05E8\u05D4|\u05D4\u05E2\u05E8\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA)\\s.*")) { voiceNote(); return true; }
            if (n.matches(".*\\s(\u05E6\u05DC\u05DD|\u05EA\u05E6\u05DC\u05DD|\u05EA\u05DE\u05D5\u05E0\u05D4|\u05DE\u05E6\u05DC\u05DE\u05D4)\\s.*")) { photo(); return true; }
            if (n.matches(".*\\s(\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4|\u05D5\u05D5\u05D8\u05E1\u05D0\u05E4|\u05D5\u05D5\u05E6\u05D0\u05E4)\\s.*") && !n.matches(".*\\s(\u05D4\u05E9\u05D1|\u05EA\u05E9\u05D9\u05D1)\\s.*")) { whatsApp(); return true; }
            if (n.matches(".*\\s(\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC\u05DC\u05E7\u05D5\u05D7|\u05D7\u05D9\u05D9\u05D2 \u05DC\u05DC\u05E7\u05D5\u05D7|\u05D7\u05D6\u05D5\u05E8 \u05DC\u05DC\u05E7\u05D5\u05D7|\u05E9\u05D9\u05D7\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4|\u05EA\u05E2\u05E0\u05D4|\u05E2\u05E0\u05D4)\\s.*")) { answerOrCall(); return true; }
            if (n.matches(".*\\s(\u05E4\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4|\u05E4\u05EA\u05D7 \u05D0\u05EA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4|\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E9\u05DC\u05D9)\\s.*")) { openTicket(); return true; }
            return false;
        }, () -> { if (!isFinishing()) { refreshTicket(); hf.idle(); } }, this, true);
    }

    // ------------------------------------------------------------------ the five buttons

    private void answerOrCall() {
        boolean ringing = false;
        try { ringing = ((TelephonyManager) getSystemService(TELEPHONY_SERVICE)).getCallState() == TelephonyManager.CALL_STATE_RINGING; } catch (Exception ignored) { Err.log(ignored); }
        if (ringing) {
            if (checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.ANSWER_PHONE_CALLS}, REQ_ANSWER);
                return;
            }
            try { ((TelecomManager) getSystemService(TELECOM_SERVICE)).acceptRingingCall(); } catch (SecurityException e) {
                Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05D4 \u05DC\u05E2\u05E0\u05D5\u05EA \u05DC\u05E9\u05D9\u05D7\u05D5\u05EA"), Toast.LENGTH_LONG).show();
            }
            return;
        }
        String num = null;
        try (Cursor q = getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.NUMBER}, null, null, CallLog.Calls.DATE + " DESC")) {
            if (q != null && q.moveToFirst()) num = q.getString(0);
        } catch (Exception ignored) { Err.log(ignored); }
        if (num == null || num.isEmpty()) { Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05E9\u05D9\u05D7\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4"), Toast.LENGTH_SHORT).show(); return; }
        Uri u = Uri.parse("tel:" + num);
        try {
            startActivity(new Intent(checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED ? Intent.ACTION_CALL : Intent.ACTION_DIAL, u));
        } catch (Exception e) { startActivity(new Intent(Intent.ACTION_DIAL, u)); }
    }

    private boolean haveTicket() {
        if (last != null) return true;
        Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4"), Toast.LENGTH_SHORT).show();
        return false;
    }

    private void openTicket() {
        if (!haveTicket()) return;
        startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, last.id));
    }

    private void voiceNote() {
        if (!haveTicket()) return;
        try {
            startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL")
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, T.t("\u05D4\u05E2\u05E8\u05D4 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 #") + last.id), REQ_VOICE);
        } catch (Exception e) { Toast.makeText(this, T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D4\u05D3\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF"), Toast.LENGTH_SHORT).show(); }
    }

    private void photo() {
        if (!haveTicket()) return;
        Media.takePhoto(this, last.id);
    }

    private void whatsApp() {
        if (!haveTicket()) return;
        String ph = last.clientPhone == null ? "" : last.clientPhone.trim();
        if (ph.isEmpty()) { Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4"), Toast.LENGTH_SHORT).show(); return; }
        String text = T.t("\u05E9\u05DC\u05D5\u05DD, \u05D1\u05E7\u05E9\u05E8 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 #") + last.id + " \u2013 " + last.title;
        try {
            startActivity(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(ph).replaceAll("[^0-9]", "") + "?text=" + Uri.encode(text))));
            TicketDb.get(this).addNote(last.id, "\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05DC\u05E7\u05D5\u05D7 (\u05DE\u05E6\u05D1 \u05E2\u05D1\u05D5\u05D3\u05D4)"));
        } catch (Exception e) { Toast.makeText(this, T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7"), Toast.LENGTH_SHORT).show(); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (hf != null) hf.result(req, res, data);
        if (req == REQ_VOICE && res == RESULT_OK && data != null && last != null) {
            java.util.ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) {
                TicketDb.get(this).addNote(last.id, "\uD83C\uDFA4 " + r.get(0));
                Toast.makeText(this, T.t("\u05E0\u05E8\u05E9\u05DD \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 #") + last.id, Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (Media.onResult(this, req, res, data) && res == RESULT_OK)
            Toast.makeText(this, "\uD83D\uDCF7 " + T.t("\u05D4\u05EA\u05DE\u05D5\u05E0\u05D4 \u05E0\u05E9\u05DE\u05E8\u05D4 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4"), Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == REQ_ANSWER && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) answerOrCall();
        if (req == 72 && hf != null) hf.resume();
    }

    // ------------------------------------------------------------------ "still in work mode?"

    /** The alarm after the set time: a pop-up "still in work mode?"; no answer within 5 minutes \u2013 work mode ends. */
    public static class Ask extends BroadcastReceiver {
        static final String ASK = "com.clientcaller.app.WORK_ASK", MORE = "com.clientcaller.app.WORK_MORE", EXIT = "com.clientcaller.app.WORK_EXIT";
        private static final int NID = 991200;

        static PendingIntent pi(Context c, String action) {
            return PendingIntent.getBroadcast(c, action.hashCode(), new Intent(c, Ask.class).setAction(action),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        }

        static void schedule(Context c, long at, String action) {
            AlarmManager am = c.getSystemService(AlarmManager.class);
            am.cancel(pi(c, ASK));
            am.cancel(pi(c, EXIT));
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(c, action));
        }

        static void cancelAll(Context c) {
            AlarmManager am = c.getSystemService(AlarmManager.class);
            am.cancel(pi(c, ASK));
            am.cancel(pi(c, EXIT));
            c.getSystemService(NotificationManager.class).cancel(NID);
        }

        @Override
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            SharedPreferences p = CallLogger.prefs(c);
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (!p.getBoolean(ON, false)) { nm.cancel(NID); return; }
            if (MORE.equals(a)) {
                long end = System.currentTimeMillis() + 30 * 60_000L;
                p.edit().putLong(END, end).apply();
                nm.cancel(NID);
                schedule(c, end, ASK);
            } else if (EXIT.equals(a)) {
                stop(c);
                nm.cancel(NID);
            } else if (ASK.equals(a)) {
                if (nm.getNotificationChannel("work_mode") == null) {
                    NotificationChannel ch = new NotificationChannel("work_mode", T.t("\u05DE\u05E6\u05D1 \u05E2\u05D1\u05D5\u05D3\u05D4"), NotificationManager.IMPORTANCE_HIGH);
                    ch.enableVibration(true);
                    nm.createNotificationChannel(ch);
                }
                Notification n = new Notification.Builder(c, "work_mode")
                        .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                        .setContentTitle("\uD83D\uDEE0\uFE0F " + T.t("\u05E2\u05D3\u05D9\u05D9\u05DF \u05D1\u05DE\u05E6\u05D1 \u05E2\u05D1\u05D5\u05D3\u05D4?"))
                        .setContentText(T.t("\u05D1\u05DC\u05D9 \u05EA\u05E9\u05D5\u05D1\u05D4 \u2013 \u05D9\u05D5\u05E6\u05D0 \u05D1\u05E2\u05D5\u05D3 5 \u05D3\u05E7\u05D5\u05EA"))
                        .setContentIntent(PendingIntent.getActivity(c, NID, new Intent(c, WorkModeActivity.class), PendingIntent.FLAG_IMMUTABLE))
                        .addAction(new Notification.Action.Builder(null, "\u23E9 " + T.t("\u05D4\u05DE\u05E9\u05DA 30 \u05D3\u05E7'"), pi(c, MORE)).build())
                        .addAction(new Notification.Action.Builder(null, "\u23F9 " + T.t("\u05E6\u05D0"), pi(c, EXIT)).build())
                        .setAutoCancel(true)
                        .build();
                nm.notify(NID, n);
                schedule(c, System.currentTimeMillis() + 5 * 60_000L, EXIT);
            }
        }
    }
}
