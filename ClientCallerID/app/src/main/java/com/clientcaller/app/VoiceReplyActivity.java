package com.clientcaller.app;

import android.app.Activity;
import android.app.Notification;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * Hands-free answer to a client: reads the reply aloud \u2192 "\u05DC\u05D4\u05E9\u05D9\u05D1?" \u2192 you say "\u05D4\u05E9\u05D1" \u2192 you dictate the answer \u2192
 * it is read back \u2192 "\u05DC\u05E9\u05DC\u05D5\u05D7?" \u2192 you say "\u05E9\u05DC\u05D7" \u2192 sent in your own WhatsApp (straight from the chat's notification,
 * like a watch / Android Auto reply; otherwise WhatsApp opens with the text ready).
 */
public class VoiceReplyActivity extends Activity {
    private static final int ASK_REPLY = 1, DICTATE = 2, ASK_SEND = 3, ASK_COMMIT = 4, ASK_INVITE = 5, ASK_REPEAT = 6;

    // ------------------------------------------------------------------ quick answers: one word and it is sent ("10 \u05D3\u05E7\u05D5\u05EA")

    static final String QUICK_DEFAULT =
            "10 \u05D3\u05E7\u05D5\u05EA|\u05E2\u05E9\u05E8 \u05D3\u05E7\u05D5\u05EA|\u05E8\u05D1\u05E2 \u05E9\u05E2\u05D4 = \u05D0\u05D7\u05D6\u05D5\u05E8 \u05D0\u05DC\u05D9\u05DA \u05EA\u05D5\u05DA 10 \u05D3\u05E7\u05D5\u05EA \u05E2\u05D3 \u05E8\u05D1\u05E2 \u05E9\u05E2\u05D4. \u05D1\u05DE\u05D9\u05D3\u05D4 \u05D5\u05D4\u05E0\u05D5\u05E9\u05D0 \u05D3\u05D7\u05D5\u05E3, \u05E0\u05D0 \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05E9\u05D5\u05D1.\n"
            + "\u05D7\u05E6\u05D9 \u05E9\u05E2\u05D4 = \u05D0\u05D7\u05D6\u05D5\u05E8 \u05D0\u05DC\u05D9\u05DA \u05EA\u05D5\u05DA \u05D7\u05E6\u05D9 \u05E9\u05E2\u05D4. \u05D1\u05DE\u05D9\u05D3\u05D4 \u05D5\u05D4\u05E0\u05D5\u05E9\u05D0 \u05D3\u05D7\u05D5\u05E3, \u05E0\u05D0 \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05E9\u05D5\u05D1.\n"
            + "\u05E9\u05E2\u05D4|\u05EA\u05D5\u05DA \u05E9\u05E2\u05D4 = \u05D0\u05D7\u05D6\u05D5\u05E8 \u05D0\u05DC\u05D9\u05DA \u05EA\u05D5\u05DA \u05E9\u05E2\u05D4. \u05D1\u05DE\u05D9\u05D3\u05D4 \u05D5\u05D4\u05E0\u05D5\u05E9\u05D0 \u05D3\u05D7\u05D5\u05E3, \u05E0\u05D0 \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05E9\u05D5\u05D1.\n"
            + "\u05D1\u05D3\u05E8\u05DA|\u05D0\u05E0\u05D9 \u05D1\u05D3\u05E8\u05DA = \u05D0\u05E0\u05D9 \u05D1\u05D3\u05E8\u05DA \u05D0\u05DC\u05D9\u05DA, \u05D0\u05E2\u05D3\u05DB\u05DF \u05DB\u05E9\u05D0\u05E0\u05D9 \u05DE\u05D2\u05D9\u05E2.\n"
            + "\u05D1\u05E4\u05D2\u05D9\u05E9\u05D4|\u05D0\u05E0\u05D9 \u05D1\u05E4\u05D2\u05D9\u05E9\u05D4 = \u05D0\u05E0\u05D9 \u05DB\u05E8\u05D2\u05E2 \u05D1\u05E4\u05D2\u05D9\u05E9\u05D4, \u05D0\u05D7\u05D6\u05D5\u05E8 \u05D0\u05DC\u05D9\u05DA \u05D1\u05D4\u05E7\u05D3\u05DD.\n"
            + "\u05DE\u05D7\u05E8|\u05DE\u05D7\u05E8 \u05D1\u05D1\u05D5\u05E7\u05E8 = \u05D0\u05D7\u05D6\u05D5\u05E8 \u05D0\u05DC\u05D9\u05DA \u05DE\u05D7\u05E8 \u05D1\u05D1\u05D5\u05E7\u05E8.\n"
            + "\u05E7\u05D9\u05D1\u05DC\u05EA\u05D9|\u05DE\u05D8\u05E4\u05DC = \u05E7\u05D9\u05D1\u05DC\u05EA\u05D9, \u05EA\u05D5\u05D3\u05D4. \u05DE\u05D8\u05E4\u05DC \u05D1\u05D6\u05D4.\n"
            + "\u05D8\u05D5\u05E4\u05DC|\u05E1\u05D2\u05D5\u05E8 = \u05D4\u05E0\u05D5\u05E9\u05D0 \u05D8\u05D5\u05E4\u05DC. \u05EA\u05D5\u05D3\u05D4!";

    static String quickText(android.content.Context c) { return CallLogger.prefs(c).getString("quick_replies", QUICK_DEFAULT); }

    /** [triggers, text] for each line "a|b = text". */
    static java.util.List<String[]> quick(android.content.Context c) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        for (String l : quickText(c).split("\n")) {
            int i = l.indexOf('=');
            if (i <= 0) continue;
            out.add(new String[]{l.substring(0, i).trim(), l.substring(i + 1).trim()});
        }
        return out;
    }

    /** The quick answer whose word I said (the whole short sentence), or null. */
    static String[] quickFor(android.content.Context c, String said) {
        String s = said.trim().replaceAll("[.!?,]", "");
        if (s.isEmpty() || s.split("\\s+").length > 5) return null;
        String[] best = null;
        int len = 0;
        for (String[] q : quick(c))
            for (String w : q[0].split("\\|")) {
                String t = w.trim();
                if (!t.isEmpty() && (s.equals(t) || s.endsWith(" " + t) || s.startsWith(t + " ") || s.contains(" " + t + " ")) && t.length() > len) { best = q; len = t.length(); }
            }
        return best;
    }

    /** Minutes in a quick answer ("10 \u05D3\u05E7\u05D5\u05EA", "\u05E8\u05D1\u05E2 \u05E9\u05E2\u05D4", "\u05D7\u05E6\u05D9 \u05E9\u05E2\u05D4", "\u05E9\u05E2\u05D4") \u2013 a reminder to call back then. */
    static int quickMinutes(String trig) {
        if (trig.contains("\u05E8\u05D1\u05E2")) return 15;
        if (trig.contains("\u05D7\u05E6\u05D9")) return 30;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)\\s*\u05D3\u05E7").matcher(trig);
        if (m.find()) return Integer.parseInt(m.group(1));
        if (trig.contains("\u05E2\u05E9\u05E8 \u05D3\u05E7\u05D5\u05EA")) return 10;
        if (trig.matches(".*(^|\\s|\u05EA\u05D5\u05DA )\u05E9\u05E2\u05D4.*")) return 60;
        return 0;
    }
    private String meetingId;   // a meeting made here \u2013 its invitation can go to the client
    private String pendingAs;   // chosen while still talking: made (with the invitation) when the message goes
    private boolean sent;
    private org.json.JSONObject commit;   // a reminder / meeting found in my answer (on the phone, instantly)
    private LinearLayout commitBox;
    private TextView commitT;

    // the WhatsApp chat's "reply" from its notification \u2013 kept by the notification listener
    private static Notification.Action waReply;
    private static String waReplyKey = "";
    private static long waReplyAt;

    /** From the WhatsApp notification of this person: its quick-reply action, for sending without opening WhatsApp. */
    /** Each chat's quick-reply action (by phone), from its latest notification. */
    private static final java.util.Map<String, Notification.Action> replies = new java.util.HashMap<>();
    private static final java.util.Map<String, Long> repliesAt = new java.util.HashMap<>();

    static void remember(Context c, String phoneKey, Notification n) {
        Notification.Action a = replyOf(n);
        if (a == null) return;
        if (phoneKey != null && !phoneKey.isEmpty()) { replies.put(phoneKey, a); repliesAt.put(phoneKey, System.currentTimeMillis()); }
        waReply = a;
        waReplyKey = phoneKey == null ? "" : phoneKey;
        waReplyAt = System.currentTimeMillis();
        CallLogger.prefs(c).edit().putString("vr_phone", waReplyKey).apply();
    }

    private static Notification.Action replyOf(Notification n) {
        if (n == null) return null;
        if (n.actions != null)
            for (Notification.Action a : n.actions) if (a.getRemoteInputs() != null && a.getRemoteInputs().length > 0) return a;
        try {
            for (Notification.Action a : new Notification.WearableExtender(n).getActions())
                if (a.getRemoteInputs() != null && a.getRemoteInputs().length > 0) return a;
        } catch (Exception ignored) { Err.log(ignored); }
        return null;
    }

    /** Opens the flow for the last reply (or a given one). */
    static Intent intent(Context c) {
        return new Intent(c, VoiceReplyActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView state, msgT;
    private String target = "", who = "", phone = "", reply = "", answer = "";
    private int misses;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        CallLogger.prefs(this).edit().putBoolean("vr_pending", false).apply();
        Intent in = getIntent();
        if (in.hasExtra("target")) {   // from a ticket: answer its client
            target = in.getStringExtra("target");
            who = in.getStringExtra("who") == null ? "" : in.getStringExtra("who");
            reply = in.getStringExtra("text") == null ? "" : in.getStringExtra("text");
            phone = in.getStringExtra("phone") == null ? "" : in.getStringExtra("phone");
        } else {
            target = Speak.lastTarget(this);
            who = Speak.lastWho(this);
            reply = Speak.last(this);
            phone = phoneFor();
        }
        build();
        if (reply.isEmpty()) { say("\u05D0\u05D9\u05DF \u05EA\u05D2\u05D5\u05D1\u05D5\u05EA \u05D7\u05D3\u05E9\u05D5\u05EA \u05DE\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA", this::finish); return; }
        say(reply + ". \u05DC\u05D4\u05E9\u05D9\u05D1?", () -> listen(ASK_REPLY, "\u05D0\u05DE\u05D5\u05E8 \"\u05D4\u05E9\u05D1\", \"\u05DC\u05D0\" \u05D0\u05D5 \u05D4\u05D5\u05D3\u05E2\u05D4 \u05DE\u05D4\u05D9\u05E8\u05D4 (\"10 \u05D3\u05E7\u05D5\u05EA\", \"\u05D1\u05D3\u05E8\u05DA\"\u2026)"));
    }

    private void build() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 20), Ui.dp(this, 20));
        box.setBackgroundColor(Theme.CANVAS);
        box.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        state = Ui.text(this, "\uD83D\uDD0A \u05DE\u05E7\u05E8\u05D9\u05D0\u2026", 22, Theme.MINT, true);
        box.addView(state);
        TextView r = Ui.text(this, reply, 17, Theme.TEXT_PRIMARY, false);
        r.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        box.addView(r);
        msgT = Ui.text(this, "", 18, Theme.TEXT_PRIMARY, true);
        box.addView(msgT);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, Ui.dp(this, 18), 0, 0);
        row.addView(btn("\uD83C\uDF99\uFE0F \u05D4\u05E9\u05D1", v -> dictate()), new LinearLayout.LayoutParams(0, Ui.dp(this, 60), 1f));
        row.addView(btn("\uD83D\uDCE4 \u05E9\u05DC\u05D7", v -> { if (!answer.isEmpty()) send(); }), gap());
        row.addView(btn("\u2716 \u05E1\u05D2\u05D5\u05E8", v -> { Speak.stop(); finish(); }), gap());
        final TextView waitT = Ui.text(this, "", 13, Theme.TEXT_SECONDARY, false);
        final Runnable wt = () -> waitT.setText("\u23F1\uFE0F \u05E9\u05E7\u05D8 \u05DC\u05E1\u05D9\u05D5\u05DD \u05D4\u05D4\u05E7\u05DC\u05D8\u05D4: " + patience(this) + " \u05E9\u05E0\u05D9\u05D5\u05EA \u00B7 \u05D0\u05DE\u05D5\u05E8 \"\u05E9\u05DC\u05D7\" \u05D1\u05E1\u05D5\u05E3 \u2190 "
                + (sendAtOnce(this) ? "\u26A1 \u05E0\u05E9\u05DC\u05D7 \u05DE\u05D9\u05D3" : "\uD83D\uDD01 \u05DE\u05D5\u05E7\u05E8\u05D0 \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8") + "\n(\u05D4\u05E7\u05E9\u05D4 \u2013 \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u00B7 \u05D1\u05D6\u05DE\u05DF \u05D4\u05E7\u05DC\u05D8\u05D4: \u05D4\u05E7\u05E9\u05D4 \u05DE\u05E1\u05D9\u05D9\u05DE\u05EA)");
        wt.run();
        waitT.setPadding(0, Ui.dp(this, 10), 0, 0);
        waitT.setOnClickListener(v -> {
            if (listeningFor >= 0) { finishListening(); return; }
            final int[] opts = {3, 4, 6, 8, 12};
            String[] names = {"\u23F1\uFE0F \u05E9\u05E7\u05D8 3 \u05E9\u05E0\u05D9\u05D5\u05EA", "\u23F1\uFE0F \u05E9\u05E7\u05D8 4 \u05E9\u05E0\u05D9\u05D5\u05EA", "\u23F1\uFE0F \u05E9\u05E7\u05D8 6 \u05E9\u05E0\u05D9\u05D5\u05EA", "\u23F1\uFE0F \u05E9\u05E7\u05D8 8 \u05E9\u05E0\u05D9\u05D5\u05EA", "\u23F1\uFE0F \u05E9\u05E7\u05D8 12 \u05E9\u05E0\u05D9\u05D5\u05EA",
                    sendAtOnce(this) ? "\uD83D\uDD01 \u05D0\u05D7\u05E8\u05D9 \"\u05E9\u05DC\u05D7\": \u05DC\u05D4\u05E7\u05E8\u05D9\u05D0 \u05D5\u05DC\u05D1\u05E7\u05E9 \u05D0\u05D9\u05E9\u05D5\u05E8" : "\u26A1 \u05D0\u05D7\u05E8\u05D9 \"\u05E9\u05DC\u05D7\": \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DE\u05D9\u05D3"};
            new android.app.AlertDialog.Builder(this).setTitle("\uD83C\uDF99\uFE0F \u05D4\u05E7\u05DC\u05D8\u05D4").setItems(names, (d, w) -> {
                if (w < opts.length) CallLogger.prefs(this).edit().putInt("voice_pause", opts[w]).apply();
                else CallLogger.prefs(this).edit().putBoolean("voice_send_now", !sendAtOnce(this)).apply();
                wt.run();
            }).show();
        });
        box.addView(row);
        TextView qk = btn("\u26A1 \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05DE\u05D4\u05D9\u05E8\u05D5\u05EA", v -> quickMenu());
        LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(-1, Ui.dp(this, 52));
        ql.topMargin = Ui.dp(this, 8);
        box.addView(qk, ql);
        box.addView(waitT);
        // a reminder / meeting in my answer: offered right here, at once
        commitBox = new LinearLayout(this);
        commitBox.setOrientation(LinearLayout.VERTICAL);
        commitBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        commitBox.setBackground(Theme.shape(Theme.SURFACE_RAISED, 16, this));
        commitT = Ui.text(this, "", 17, Theme.TEXT_PRIMARY, true);
        commitBox.addView(commitT);
        LinearLayout cr = new LinearLayout(this);
        cr.setPadding(0, Ui.dp(this, 10), 0, 0);
        cr.addView(btn("\u23F0 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA", v -> makeCommit("remind")), new LinearLayout.LayoutParams(0, Ui.dp(this, 64), 1f));
        cr.addView(btn("\uD83D\uDCC5 \u05E4\u05D2\u05D9\u05E9\u05D4", v -> makeCommit("meet")), gap());
        cr.addView(btn("\uD83D\uDCC5 \u05E4\u05D2\u05D9\u05E9\u05D4 + \u05D9\u05D5\u05DE\u05DF", v -> makeCommit("meetcal")), gap());
        commitBox.addView(cr);
        TextView no = btn("\u2716 \u05DC\u05D0 \u05E6\u05E8\u05D9\u05DA", v -> { commit = null; commitBox.setVisibility(android.view.View.GONE); Speak.stop(); finish(); });
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 48));
        nl.topMargin = Ui.dp(this, 8);
        commitBox.addView(no, nl);
        commitBox.setVisibility(android.view.View.GONE);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.topMargin = Ui.dp(this, 16);
        box.addView(commitBox, cl);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        setContentView(sv);
    }

    private LinearLayout.LayoutParams gap() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, Ui.dp(this, 60), 1f);
        l.setMarginStart(Ui.dp(this, 8));
        return l;
    }

    private TextView btn(String s, android.view.View.OnClickListener l) {
        TextView t = Ui.text(this, s, 18, Theme.TEXT_PRIMARY, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Theme.shape(Theme.SURFACE_RAISED, 16, this));
        t.setOnClickListener(l);
        return t;
    }

    /** The phone to answer: the WhatsApp chat it came from, else the ticket's client. */
    private String phoneFor() {
        String k = CallLogger.prefs(this).getString("vr_phone", "");
        if (target.startsWith("t:")) {
            try {
                TicketDb.Ticket t = TicketDb.get(this).load(Long.parseLong(target.substring(2)));
                if (t != null && !t.clientPhone.isEmpty() && (k.isEmpty() || ClientStore.key(t.clientPhone).equals(k))) return t.clientPhone;
            } catch (Exception ignored) { Err.log(ignored); }
        }
        return k.isEmpty() ? "" : (k.length() == 9 ? "0" + k : k);
    }

    // ------------------------------------------------------------------ speak, then listen

    private void say(String s, Runnable then) {
        state.setText("\uD83D\uDD0A \u05DE\u05E7\u05E8\u05D9\u05D0\u2026");
        Speak.say(this, s, () -> h.post(then));
    }

    // ------------------------------------------------------------------ listening: in the app, patient (no Google window that closes in a second)

    private android.speech.SpeechRecognizer rec;
    private int listeningFor = -1;
    private long listenStart, lastSpeech;
    private final StringBuilder heardSoFar = new StringBuilder();

    /** Seconds of silence while dictating before the mic closes (a pause to think does not end the message). */
    static int patience(android.content.Context c) { return CallLogger.prefs(c).getInt("voice_pause", 4); }

    /** After saying "\u05E9\u05DC\u05D7" at the end: read it back and confirm (false) or send at once (true). */
    static boolean sendAtOnce(android.content.Context c) { return CallLogger.prefs(c).getBoolean("voice_send_now", false); }

    private static final long START_WAIT = 6000;   // to start talking
    private static final java.util.regex.Pattern SEND_WORD = java.util.regex.Pattern.compile("(?:^|\\s)(?:\u05E9\u05DC\u05D7|\u05E9\u05DC\u05D7\u05D9|\u05EA\u05E9\u05DC\u05D7|\u05EA\u05E9\u05DC\u05D7\u05D9|\u05E9\u05DC\u05D7 \u05D4\u05D5\u05D3\u05E2\u05D4|\u05E9\u05DC\u05D7 \u05D0\u05EA \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4|\u05E1\u05D5\u05E3 \u05D4\u05D5\u05D3\u05E2\u05D4)[.!,]?\\s*$");
    private boolean saidSend;

    /** The dictation ends with "\u05E9\u05DC\u05D7": take the word off and finish now. */
    private boolean endsWithSend(String t) {
        if (listeningFor != DICTATE || t == null) return false;
        java.util.regex.Matcher m = SEND_WORD.matcher(t.trim());
        if (!m.find()) return false;
        saidSend = true;
        heardSoFar.setLength(0);
        heardSoFar.append(t.trim().substring(0, m.start()).trim());
        return true;
    }

    private void listen(int req, String prompt) {
        if (isFinishing()) return;
        state.setText("\uD83C\uDF99\uFE0F " + prompt);
        if (android.speech.SpeechRecognizer.isRecognitionAvailable(this) && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            listeningFor = req;
            saidSend = false;
            heardSoFar.setLength(0);
            listenStart = lastSpeech = System.currentTimeMillis();
            try { ((android.os.Vibrator) getSystemService(VIBRATOR_SERVICE)).vibrate(android.os.VibrationEffect.createOneShot(60, 120)); } catch (Exception ignored) { Err.log(ignored); }
            h.postDelayed(this::startRec, 450);   // the phone's voice has really stopped \u2013 the mic does not hear it
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 71);
        listenGoogle(req, prompt);
    }

    private void startRec() {
        try {
            if (rec == null) {
                rec = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
                rec.setRecognitionListener(new android.speech.RecognitionListener() {
                    @Override public void onReadyForSpeech(Bundle p) { state.setText(state.getText().toString().replace("\u23F3 ", "")); }
                    @Override public void onBeginningOfSpeech() { lastSpeech = System.currentTimeMillis(); }
                    @Override public void onRmsChanged(float v) { if (v > 4) lastSpeech = System.currentTimeMillis(); }
                    @Override public void onBufferReceived(byte[] b) { }
                    @Override public void onEndOfSpeech() { }
                    @Override public void onPartialResults(Bundle r) {
                        java.util.ArrayList<String> x = r.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                        if (x != null && !x.isEmpty() && !x.get(0).trim().isEmpty()) {
                            lastSpeech = System.currentTimeMillis();
                            String all = (heardSoFar + " " + x.get(0)).trim();
                            msgT.setText("\uD83C\uDF99\uFE0F " + all);
                            if (listeningFor == DICTATE) liveCommit(all);   // the meeting / reminder appears while I talk
                            if (endsWithSend(all)) finishListening();   // "\u2026 \u05E9\u05DC\u05D7" \u2013 no need to wait for the silence
                        }
                    }
                    @Override public void onEvent(int t, Bundle b) { }
                    @Override public void onResults(Bundle r) {
                        java.util.ArrayList<String> x = r.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                        String got = x == null || x.isEmpty() ? "" : x.get(0).trim();
                        if (!got.isEmpty()) { heardSoFar.append(heardSoFar.length() > 0 ? " " : "").append(got); lastSpeech = System.currentTimeMillis(); }
                        if (endsWithSend(heardSoFar.toString())) { finishListening(); return; }
                        more();
                    }
                    @Override public void onError(int e) { more(); }
                });
            }
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL")
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, listeningFor == DICTATE ? 3000L : 1500L)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, listeningFor == DICTATE ? 3000L : 1500L)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 2000L);
            rec.startListening(i);
        } catch (Exception e) { finishListening(); }
    }

    /**
     * A pause or a "no speech": listen again until I have been quiet for the whole waiting time.
     * While dictating, the sentences are joined \u2013 a pause to think does not end the message.
     */
    private void more() {
        if (listeningFor < 0 || isFinishing()) return;
        long now = System.currentTimeMillis(), pause = patience(this) * 1000L;
        boolean got = heardSoFar.length() > 0;
        if (!got && now - listenStart < START_WAIT) { h.postDelayed(this::startRec, 120); return; }      // not started talking yet
        if (got && listeningFor == DICTATE && now - lastSpeech < pause) { h.postDelayed(this::startRec, 120); return; }   // a pause in the middle: keep the mic open
        finishListening();
    }

    private void finishListening() {
        int req = listeningFor;
        listeningFor = -1;
        try { if (rec != null) rec.cancel(); } catch (Exception ignored) { Err.log(ignored); }
        if (req < 0) return;
        heard(req, heardSoFar.toString().trim());
    }

    private void listenGoogle(int req, String prompt) {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL")
                .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt);
        if (req == DICTATE) i.putExtra("android.speech.extra.SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS", 2500L);
        try { startActivityForResult(i, req); } catch (Exception e) { state.setText("\u26A0\uFE0F \u05D0\u05D9\u05DF \u05D6\u05D9\u05D4\u05D5\u05D9 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u2013 \u05D0\u05E4\u05E9\u05E8 \u05D1\u05DB\u05E4\u05EA\u05D5\u05E8\u05D9\u05DD"); }
    }

    private static boolean has(String said, String... words) {
        for (String w : words) if (said.contains(w)) return true;
        return false;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        String said = "";
        if (res == RESULT_OK && data != null) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) said = r.get(0).trim();
        }
        heard(req, said);
    }

    /** What I said (from the app's own listening or Google's window). */
    private void heard(int req, String said) {
        String s = said.toLowerCase(java.util.Locale.ROOT);
        if (req == ASK_REPLY || req == DICTATE) {
            String[] q = quickFor(this, said);
            if (q != null && (req == ASK_REPLY || said.trim().split("\\s+").length <= 3)) { sendQuick(q); return; }
        }
        if (req == ASK_REPLY) {
            if (has(s, "\u05D4\u05E9\u05D1", "\u05EA\u05E9\u05D9\u05D1", "\u05DC\u05D4\u05E9\u05D9\u05D1", "\u05EA\u05E2\u05E0\u05D4", "\u05E2\u05E0\u05D4", "\u05DB\u05DF", "\u05EA\u05D2\u05D9\u05D1")) { dictate(); return; }
            if (s.isEmpty() && ++misses < 2) { say("\u05DC\u05D0 \u05E9\u05DE\u05E2\u05EA\u05D9. \u05DC\u05D4\u05E9\u05D9\u05D1?", () -> listen(ASK_REPLY, "\u05D0\u05DE\u05D5\u05E8 \"\u05D4\u05E9\u05D1\" \u05D0\u05D5 \"\u05DC\u05D0\"")); return; }
            state.setText("\u2716 \u05DC\u05D0 \u05DE\u05E9\u05D9\u05D1\u05D9\u05DD");
            h.postDelayed(this::finish, 800);
        } else if (req == DICTATE) {
            if (said.isEmpty()) {
                if (++misses < 3) { say("\u05DC\u05D0 \u05E9\u05DE\u05E2\u05EA\u05D9. \u05DE\u05D4 \u05DC\u05DB\u05EA\u05D5\u05D1?", () -> listen(DICTATE, "\u05DE\u05D4 \u05DC\u05DB\u05EA\u05D5\u05D1 \u05DC" + who + "?")); return; }
                state.setText("\u2716 \u05D1\u05D5\u05D8\u05DC"); return;
            }
            said = said.replaceFirst("^\\s*\u05DE\u05D4 \u05DC\u05DB\u05EA\u05D5\u05D1(?:\\s+\u05DC\\S+)?\\s*\\??\\s*", "").trim();   // the end of my own question, heard by the mic
            if (said.isEmpty()) { dictate(); return; }
            answer = Greet.wrap(this, phone, who, said);
            msgT.setText("\uD83D\uDCDD " + answer);
            commit = ChatCommit.local(said, who, phone, target);   // instant \u2013 shown already now
            showCommit();
            misses = 0;
            if (sendAtOnce(this)) { send(); return; }   // "send at once" chosen
            say("\u05DC\u05D7\u05D6\u05D5\u05E8 \u05E2\u05DC \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4?", () -> listen(ASK_REPEAT, "\u05D0\u05DE\u05D5\u05E8 \"\u05DB\u05DF\" (\u05D0\u05E7\u05E8\u05D9\u05D0) \u05D0\u05D5 \"\u05DC\u05D0\" (\u05E0\u05E9\u05DC\u05D7)"));
        } else if (req == ASK_COMMIT) {
            if (has(s, "\u05D9\u05D5\u05DE\u05DF", "\u05DC\u05D5\u05D6", "\u05DC\u05D5\"\u05D6", "\u05DC\u05D5\u05D7")) { makeCommit("meetcal"); return; }
            if (has(s, "\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA", "\u05D6\u05DB\u05D9\u05E8", "\u05D6\u05DB\u05D5\u05E8", "\u05D4\u05D6\u05DB\u05E8")) { makeCommit("remind"); return; }
            if (has(s, "\u05E4\u05D2\u05D9\u05E9\u05D4", "\u05DB\u05DF", "\u05E6\u05D5\u05E8", "\u05EA\u05E7\u05D1\u05E2", "\u05E7\u05D1\u05E2")) { makeCommit(commit != null && "meeting".equals(commit.optString("type")) ? "meetcal" : "remind"); return; }
            if (has(s, "\u05DC\u05D0", "\u05D1\u05D8\u05DC", "\u05E2\u05D6\u05D5\u05D1")) { commit = null; done(); return; }
            state.setText("\u23F8 \u05D1\u05D7\u05E8 \u05D1\u05DB\u05E4\u05EA\u05D5\u05E8\u05D9\u05DD");
        } else if (req == ASK_REPEAT) {
            if (has(s, "\u05DB\u05DF", "\u05EA\u05D7\u05D6\u05D5\u05E8", "\u05EA\u05E7\u05E8\u05D9\u05D0", "\u05D4\u05E7\u05E8\u05D0", "\u05D7\u05D6\u05D5\u05E8")) { confirm(); return; }
            if (has(s, "\u05EA\u05E7\u05DF", "\u05DE\u05D7\u05D3\u05E9")) { dictate(); return; }
            if (has(s, "\u05D1\u05D8\u05DC", "\u05D1\u05D9\u05D8\u05D5\u05DC")) { Speak.say(this, "\u05D1\u05D5\u05D8\u05DC."); done(); return; }
            send();   // "\u05DC\u05D0" / "\u05E9\u05DC\u05D7" / quiet \u2013 what I asked is sent
        } else if (req == ASK_INVITE) {
            if (has(s, "\u05E9\u05DC\u05D7", "\u05DB\u05DF", "\u05EA\u05E9\u05DC\u05D7", "\u05D0\u05E9\u05E8")) { sendInvite(); return; }
            say("\u05D1\u05E1\u05D3\u05E8, \u05D1\u05DC\u05D9 \u05D6\u05D9\u05DE\u05D5\u05DF.", this::finish);
        } else if (req == ASK_SEND) {
            if (has(s, "\u05E9\u05DC\u05D7", "\u05EA\u05E9\u05DC\u05D7", "\u05D0\u05E9\u05E8", "\u05DE\u05D0\u05E9\u05E8", "\u05DB\u05DF", "\u05E1\u05D1\u05D1\u05D4", "\u05D9\u05D0\u05DC\u05DC\u05D4")) { send(); return; }
            if (has(s, "\u05EA\u05E7\u05DF", "\u05E9\u05E0\u05D4", "\u05DE\u05D7\u05D3\u05E9", "\u05E2\u05D5\u05D3 \u05E4\u05E2\u05DD", "\u05DC\u05D0 \u05E0\u05DB\u05D5\u05DF")) { dictate(); return; }
            if (has(s, "\u05D1\u05D8\u05DC", "\u05D1\u05D9\u05D8\u05D5\u05DC", "\u05DC\u05D0", "\u05E2\u05D6\u05D5\u05D1")) { say("\u05D1\u05D5\u05D8\u05DC. \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05DC\u05D0 \u05E0\u05E9\u05DC\u05D7\u05D4.", this::finish); return; }
            if (++misses < 2) { confirm(); return; }
            state.setText("\u23F8 \u05DE\u05DE\u05EA\u05D9\u05DF \u2013 \u05DC\u05D7\u05E5 \"\uD83D\uDCE4 \u05E9\u05DC\u05D7\" \u05D0\u05D5 \"\u2716 \u05E1\u05D2\u05D5\u05E8\"");
        }
    }

    private void dictate() {
        misses = 0;
        say("\u05DE\u05D4 \u05DC\u05DB\u05EA\u05D5\u05D1 \u05DC" + who + "?", () -> listen(DICTATE, "\u05DE\u05D4 \u05DC\u05DB\u05EA\u05D5\u05D1 \u05DC" + who + "? \u05D1\u05E1\u05D5\u05E3 \u05D0\u05DE\u05D5\u05E8 \"\u05E9\u05DC\u05D7\""));
    }

    /** The answer read back, then a spoken OK. */
    private void confirm() {
        String plus = pendingAs == null || commit == null ? "" : " \u05D5\u05D2\u05DD " + ("remind".equals(pendingAs) ? "\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA" : "\u05E4\u05D2\u05D9\u05E9\u05D4") + ": " + ChatCommit.spoken(commit) + ".";
        say("\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05DC" + who + ": " + answer + "." + plus + " \u05DC\u05E9\u05DC\u05D5\u05D7?", () -> listen(ASK_SEND, "\u05D0\u05DE\u05D5\u05E8 \"\u05E9\u05DC\u05D7\", \"\u05EA\u05E7\u05DF\" \u05D0\u05D5 \"\u05D1\u05D8\u05DC\""));
    }

    // ------------------------------------------------------------------ sending

    /** Sends a text to this chat: straight from the WhatsApp notification, else WhatsApp opens with it. True when sent directly. */
    private boolean deliver(String text) {
        if (true) return deliverTo(this, phone, text);
        boolean direct = false;
        String k = phone.isEmpty() ? "" : ClientStore.key(phone);
        if (waReply != null && System.currentTimeMillis() - waReplyAt < 6 * 3600_000L && (k.isEmpty() || waReplyKey.isEmpty() || k.equals(waReplyKey))) {
            try {
                Intent fill = new Intent();
                Bundle res = new Bundle();
                for (RemoteInput ri : waReply.getRemoteInputs()) res.putCharSequence(ri.getResultKey(), text);
                RemoteInput.addResultsToIntent(waReply.getRemoteInputs(), fill, res);
                waReply.actionIntent.send(this, 0, fill);
                direct = true;
            } catch (Exception ignored) { Err.log(ignored); }
        }
        if (!direct && !phone.isEmpty()) {
            try { startActivity(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(phone) + "?text=" + Uri.encode(text)))); } catch (Exception ignored) { Err.log(ignored); }
        }
        return direct;
    }

    private void send() {
        String text = answer;
        boolean direct = deliverTo(this, phone, text);   // the chat's reply action, or WhatsApp + automatic "send"
        if (!direct && phone.isEmpty()) { say("\u05D0\u05D9\u05DF \u05DE\u05E1\u05E4\u05E8 \u05DC\u05D4\u05E9\u05D9\u05D1 \u05D0\u05DC\u05D9\u05D5", this::done); return; }
        Greet.sent(this, phone, who, text);
        if (commit != null) ChatCommit.markSeen(this, text);   // offered here \u2013 no notification
        else ChatCommit.check(this, text, who, phone, target, true);
        if (target.startsWith("t:") || target.startsWith("k:")) {
            Ask.log(this, target, "\uD83C\uDF99\uFE0F " + "\u05E0\u05E9\u05DC\u05D7 \u05D1\u05E7\u05D5\u05DC \u05DC" + who + (direct ? "" : " (\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E0\u05E4\u05EA\u05D7 \u05DC\u05E9\u05DC\u05D9\u05D7\u05D4)") + ": " + text);
            if (!phone.isEmpty()) Ask.register(this, target, who, phone);
        }
        sent = true;
        if (commit != null && pendingAs != null) {   // chosen while talking: made now, with the invitation \u2013 no more questions
            String made = ChatCommit.make(this, commit, pendingAs);
            commit = null;
            commitBox.setVisibility(android.view.View.GONE);
            String what = made == null ? "" : "remind".equals(pendingAs) ? " \u05D4\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05E0\u05D5\u05E6\u05E8\u05D4." : " \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4 \u05E0\u05E7\u05D1\u05E2\u05D4" + ("meetcal".equals(pendingAs) ? " \u05D5\u05E0\u05DB\u05E0\u05E1\u05D4 \u05DC\u05D9\u05D5\u05DE\u05DF" : "") + ".";
            if (made != null && made.startsWith("m") && !phone.isEmpty()) inviteLater(made);
            if (made != null && made.startsWith("m") && !phone.isEmpty()) what += " \u05D4\u05D6\u05D9\u05DE\u05D5\u05DF \u05E0\u05E9\u05DC\u05D7 \u05DC" + who + ".";
            Speak.say(this, (direct ? "\u05E0\u05E9\u05DC\u05D7." : "") + what);
            done();
            return;
        }
        if (commit != null) {   // the message is out: now the reminder / meeting, by voice or a tap
            boolean meet = "meeting".equals(commit.optString("type"));
            say((direct ? "\u05E0\u05E9\u05DC\u05D7. " : "") + (meet ? "\u05DC\u05E7\u05D1\u05D5\u05E2 " : "\u05DC\u05D9\u05E6\u05D5\u05E8 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA: ") + ChatCommit.spoken(commit) + "? \u05D0\u05DE\u05D5\u05E8 \u05E4\u05D2\u05D9\u05E9\u05D4, \u05D9\u05D5\u05DE\u05DF, \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA, \u05D0\u05D5 \u05DC\u05D0.",
                    () -> listen(ASK_COMMIT, "\u05D0\u05DE\u05D5\u05E8 \"\u05E4\u05D2\u05D9\u05E9\u05D4\", \"\u05D9\u05D5\u05DE\u05DF\", \"\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA\" \u05D0\u05D5 \"\u05DC\u05D0\""));
            if (!direct) Speak.say(this, "\u05E4\u05EA\u05D7\u05EA\u05D9 \u05D0\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E2\u05DD \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4.");
            return;
        }
        Speak.say(this, direct ? "\u05E0\u05E9\u05DC\u05D7." : "\u05E4\u05EA\u05D7\u05EA\u05D9 \u05D0\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E2\u05DD \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4. \u05DC\u05D7\u05E5 \u05E9\u05DC\u05D7.");
        if (!direct && !WaSendService.enabled(this) && System.currentTimeMillis() - CallLogger.prefs(this).getLong("wa_send_asked", 0) > 86_400_000L) {
            CallLogger.prefs(this).edit().putLong("wa_send_asked", System.currentTimeMillis()).apply();
            WaSendService.ask(this);   // after the user sends this one by hand, the next ones go by themselves
            return;
        }
        done();
    }

    /** The meeting invitation goes right after the message (from the app, even when this screen is gone). */
    private void inviteLater(final String meetingId) {
        final android.content.Context app = getApplicationContext();
        final String ph = phone, wh = who;
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            org.json.JSONObject m = ChatCommit.meeting(app, meetingId);
            if (m == null) return;
            String inv = ChatCommit.invite(app, m);
            deliverTo(app, ph, inv);
            ChatCommit.invited(app, meetingId, wh, ph);
            ChatCommit.markSeen(app, inv);
        }, 1500);
    }

    private void sendInvite() {
        org.json.JSONObject m = meetingId == null ? null : ChatCommit.meeting(this, meetingId);
        if (m == null) { finish(); return; }
        String text = ChatCommit.invite(this, m);
        boolean direct = deliver(text);
        ChatCommit.invited(this, meetingId, who, phone);
        ChatCommit.markSeen(this, text);
        if (target.startsWith("t:") || target.startsWith("k:")) Ask.log(this, target, "\uD83D\uDCE8 \u05E0\u05E9\u05DC\u05D7 \u05D6\u05D9\u05DE\u05D5\u05DF \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4 \u05DC" + who + " (\u05E2\u05DD \u05DE\u05D9\u05E7\u05D5\u05DD, Waze \u05D5\u05D4\u05D5\u05E1\u05E4\u05D4 \u05DC\u05D9\u05D5\u05DE\u05DF)");
        if (direct) say("\u05D4\u05D6\u05D9\u05DE\u05D5\u05DF \u05E0\u05E9\u05DC\u05D7.", this::finish);
        else { Speak.say(this, "\u05E4\u05EA\u05D7\u05EA\u05D9 \u05D0\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E2\u05DD \u05D4\u05D6\u05D9\u05DE\u05D5\u05DF. \u05DC\u05D7\u05E5 \u05E9\u05DC\u05D7."); finish(); }
    }

    /** While dictating: a time / place heard \u2192 the panel shows now (it keeps a choice already made). */
    private void liveCommit(String text) {
        org.json.JSONObject c = ChatCommit.local(text.replaceFirst("^\\s*\u05DE\u05D4 \u05DC\u05DB\u05EA\u05D5\u05D1(?:\\s+\u05DC\\S+)?\\s*\\??\\s*", ""), who, phone, target);
        if (c == null) return;
        commit = c;
        showCommit();
    }

    private static String label(String as) {
        return "remind".equals(as) ? "\u23F0 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA" : "meetcal".equals(as) ? "\uD83D\uDCC5 \u05E4\u05D2\u05D9\u05E9\u05D4 + \u05D9\u05D5\u05DE\u05DF" : "\uD83D\uDCC5 \u05E4\u05D2\u05D9\u05E9\u05D4";
    }

    /** \u26A1 Tap one to send it now; "\u270F\uFE0F \u05E2\u05E8\u05D5\u05DA" \u2013 the words and the texts (one per line: "\u05DE\u05D9\u05DC\u05D9\u05DD = \u05D4\u05D5\u05D3\u05E2\u05D4"). */
    private void quickMenu() {
        Speak.stop();
        if (listeningFor >= 0) { listeningFor = -1; try { rec.cancel(); } catch (Exception ignored) { Err.log(ignored); } }
        final java.util.List<String[]> q = quick(this);
        String[] items = new String[q.size() + 1];
        for (int i = 0; i < q.size(); i++) items[i] = "\uD83D\uDDE3\uFE0F \"" + q.get(i)[0].split("\\|")[0] + "\" \u2013 " + q.get(i)[1];
        items[q.size()] = "\u270F\uFE0F \u05E2\u05E8\u05D5\u05DA \u05D0\u05EA \u05D4\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D4\u05DE\u05D4\u05D9\u05E8\u05D5\u05EA";
        new android.app.AlertDialog.Builder(this).setTitle("\u26A1 \u05D4\u05D5\u05D3\u05E2\u05D4 \u05DE\u05D4\u05D9\u05E8\u05D4 \u05DC" + who).setItems(items, (d, w) -> {
            if (w < q.size()) { sendQuick(q.get(w)); return; }
            final android.widget.EditText e = new android.widget.EditText(this);
            e.setText(quickText(this));
            e.setMinLines(8);
            e.setTextSize(14);
            new android.app.AlertDialog.Builder(this).setTitle("\u270F\uFE0F \u05E9\u05D5\u05E8\u05D4 \u05DC\u05DB\u05DC \u05D4\u05D5\u05D3\u05E2\u05D4: \u05DE\u05D9\u05DC\u05D9\u05DD \u05DC\u05D0\u05DE\u05D9\u05E8\u05D4 = \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4")
                    .setView(e)
                    .setPositiveButton("\u05E9\u05DE\u05D5\u05E8", (x, y) -> CallLogger.prefs(this).edit().putString("quick_replies", e.getText().toString().trim()).apply())
                    .setNeutralButton("\u21BA \u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC", (x, y) -> CallLogger.prefs(this).edit().remove("quick_replies").apply())
                    .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
        }).show();
    }

    private void showCommit() {
        if (commit == null) { commitBox.setVisibility(android.view.View.GONE); return; }
        boolean meet = "meeting".equals(commit.optString("type"));
        commitT.setText((pendingAs != null ? "\u2713 " + label(pendingAs) + " \u2013 \u05D9\u05D9\u05D5\u05D5\u05E6\u05E8 \u05DB\u05E9\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05EA\u05D9\u05E9\u05DC\u05D7" + (pendingAs.startsWith("meet") ? " (\u05E2\u05DD \u05D6\u05D9\u05DE\u05D5\u05DF \u05DC\u05DC\u05E7\u05D5\u05D7)" : "") + "\n" : "")
                + (meet ? "\uD83D\uDCC5 " : "\u23F0 ") + ChatCommit.describe(commit));
        commitBox.setVisibility(android.view.View.VISIBLE);
    }

    private void makeCommit(String as) {
        if (commit == null) return;
        if (!sent) {   // still talking / before sending: chosen now, made together with "\u05E9\u05DC\u05D7"
            pendingAs = as;
            showCommit();
            return;
        }
        String made = ChatCommit.make(this, commit, as);
        commit = null;
        commitBox.setVisibility(android.view.View.GONE);
        String msg = made == null ? "\u05DC\u05D0 \u05E0\u05D5\u05E6\u05E8" : "remind".equals(as) ? "\u05D4\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05E0\u05D5\u05E6\u05E8\u05D4" : "meetcal".equals(as) ? "\u05D4\u05E4\u05D2\u05D9\u05E9\u05D4 \u05E0\u05E7\u05D1\u05E2\u05D4 \u05D5\u05E0\u05DB\u05E0\u05E1\u05D4 \u05DC\u05D9\u05D5\u05DE\u05DF" : "\u05D4\u05E4\u05D2\u05D9\u05E9\u05D4 \u05E0\u05E7\u05D1\u05E2\u05D4";
        state.setText((made == null ? "\u26A0\uFE0F " : "\u2705 ") + msg);
        if (made != null && made.startsWith("m") && !phone.isEmpty()) { inviteLater(made); msg += ". \u05D4\u05D6\u05D9\u05DE\u05D5\u05DF \u05E0\u05E9\u05DC\u05D7 \u05DC" + who; }
        Speak.say(this, msg);
        done();
        if (true) return;
        if (made != null && made.startsWith("m") && !phone.isEmpty()) {   // and the invitation to the client
            meetingId = made;
            org.json.JSONObject m = ChatCommit.meeting(this, made);
            boolean hasPlace = m != null && !(m.optString("address") + m.optString("place")).trim().isEmpty();
            msgT.setText("\uD83D\uDCE8 " + ChatCommit.invite(this, m == null ? new org.json.JSONObject() : m));
            say(msg + ". \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DC" + who + " \u05D6\u05D9\u05DE\u05D5\u05DF \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4" + (hasPlace ? " \u05E2\u05DD \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D5\u05E7\u05D9\u05E9\u05D5\u05E8 \u05DC\u05D5\u05D5\u05D9\u05D9\u05D6" : "") + "? \u05D0\u05DE\u05D5\u05E8 \u05E9\u05DC\u05D7 \u05D0\u05D5 \u05DC\u05D0.",
                    () -> listen(ASK_INVITE, "\u05D0\u05DE\u05D5\u05E8 \"\u05E9\u05DC\u05D7\" \u05D0\u05D5 \"\u05DC\u05D0\""));
            return;
        }
        say(msg, this::finish);
    }

    /** Done: back to the field (work mode) screen at once \u2013 the voice keeps talking in the background. */
    private void done() {
        if (lastViaWhatsApp) { finish(); return; }
        if (Modes.driving(this)) {   // back to the driving screen
            try { startActivity(Modes.intent(this, Modes.DRIVE)); } catch (Exception ignored) { Err.log(ignored); }
            finish();
            return;
        }   // WhatsApp is on top: the service presses send and returns to the field screen
        if (CallLogger.prefs(this).getBoolean(WorkModeActivity.ON, false))
            try { startActivity(new Intent(this, WorkModeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)); } catch (Exception ignored) { Err.log(ignored); }
        finish();
    }

    /** The last text went by opening WhatsApp (the service presses send, then brings back the field screen). */
    static boolean lastViaWhatsApp;

    /** A text to this chat, from anywhere (also after this screen closed). */
    static boolean deliverTo(android.content.Context c0, String phone, String text) {
        android.content.Context c = c0.getApplicationContext();
        boolean direct = false;
        lastViaWhatsApp = false;
        String k = phone == null || phone.isEmpty() ? "" : ClientStore.key(phone);
        Notification.Action act = null;
        if (!k.isEmpty() && replies.containsKey(k) && System.currentTimeMillis() - repliesAt.get(k) < 12 * 3600_000L) act = replies.get(k);   // this chat's own
        else if (waReply != null && System.currentTimeMillis() - waReplyAt < 6 * 3600_000L && (k.isEmpty() || waReplyKey.isEmpty() || k.equals(waReplyKey))) act = waReply;
        if (act != null) {
            try {
                Intent fill = new Intent();
                Bundle res = new Bundle();
                for (RemoteInput ri : act.getRemoteInputs()) res.putCharSequence(ri.getResultKey(), text);
                RemoteInput.addResultsToIntent(act.getRemoteInputs(), fill, res);
                act.actionIntent.send(c, 0, fill);
                direct = true;
            } catch (Exception ignored) { if (!k.isEmpty()) replies.remove(k); }
        }
        if (!direct && phone != null && !phone.isEmpty()) {
            boolean auto = WaSendService.enabled(c);
            lastViaWhatsApp = auto;
            if (auto) WaSendService.arm(text, true);   // the accessibility service presses "send" in WhatsApp
            try { c.startActivity(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(phone) + "?text=" + Uri.encode(text))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { Err.log(ignored); }
            return auto;
        }
        return direct;
    }

    /** A quick answer: sent now (with a reminder to call back, for "10 \u05D3\u05E7\u05D5\u05EA" and the like), then back to work. */
    private void sendQuick(String[] q) {
        answer = Greet.wrap(this, phone, who, q[1]);
        int min = quickMinutes(q[0]);
        if (min > 0) {
            try {
                long at = System.currentTimeMillis() + min * 60_000L;
                commit = new org.json.JSONObject().put("type", "call").put("title", "\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8" + (who.isEmpty() ? "" : " \u05DC" + who))
                        .put("date", new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(new java.util.Date(at)))
                        .put("time", new java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(new java.util.Date(at)))
                        .put("who", who).put("phone", phone).put("target", target).put("src", q[1]);
                pendingAs = "remind";
            } catch (Exception ignored) { Err.log(ignored); }
        }
        send();
    }

    @Override
    protected void onDestroy() {
        listeningFor = -1;
        try { if (rec != null) rec.destroy(); } catch (Exception ignored) { Err.log(ignored); }
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
