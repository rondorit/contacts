package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.telecom.TelecomManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * By voice, for the driving screen: "\uD83D\uDCDE \u05D4\u05EA\u05E7\u05E9\u05E8" and "\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4". Say a name, the phone finds it in the client list (Excel)
 * and the phone's contacts and asks "\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC... ?" / "\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC... ?"; several matches are read with numbers and
 * shown in big rows (say the number or the name, or touch). WhatsApp: then "\u05DE\u05D4 \u05DC\u05DB\u05EA\u05D5\u05D1?", the message is read back and is
 * sent only after a "\u05DB\u05DF" (pressed in WhatsApp by the accessibility service when it is on). "\u05D1\u05D9\u05D8\u05D5\u05DC" stops at any step.
 */
final class VoiceDial {
    /** What the screen does for the dialog. */
    interface Screen {
        /** Listen for one answer now (dictation = a whole message: waits for a longer pause). */
        void listen(boolean dictation);
        void state(String s);
        /** Shows the people to choose from (empty = hide the list). */
        void choices(List<VoiceContact.Hit> hits);
        /** The dialog is over (back to normal). */
        void over();
    }

    private static final int NONE = 0, NAME = 1, CONFIRM = 2, CHOOSE = 3, TEXT = 4, SEND = 5;
    private final Activity a;
    private final Screen ui;
    private int stage = NONE, misses;
    private boolean wa;
    private List<VoiceContact.Hit> hits = new ArrayList<>();
    private VoiceContact.Hit pick;
    private String msg = "";

    VoiceDial(Activity a, Screen ui) {
        this.a = a;
        this.ui = ui;
    }

    boolean active() { return stage != NONE; }

    /** Waiting for a dictated message (the screen listens longer). */
    boolean dictating() { return stage == TEXT; }

    /** WhatsApp (true) or a call. */
    boolean whatsapp() { return wa; }

    private void listen() { ui.listen(stage == TEXT); }

    /** "\u05EA\u05EA\u05E7\u05E9\u05E8 \u05DC\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF", "\u05D7\u05D9\u05D9\u05D2 \u05DC\u05D3\u05E0\u05D9", "\u05D4\u05EA\u05E7\u05E9\u05E8" -> the name (empty when none was said), or null if not a call command. */
    static String callName(String said) {
        return after(said, "^(?:\u05D1\u05D1\u05E7\u05E9\u05D4\\s+|\u05EA\u05E2\u05E9\u05D4 \u05DC\u05D9\\s+)?(?:\u05EA\u05EA\u05E7\u05E9\u05E8|\u05D4\u05EA\u05E7\u05E9\u05E8|\u05EA\u05EA\u05E7\u05E9\u05E8\u05D9|\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8|\u05EA\u05D7\u05D9\u05D9\u05D2|\u05D7\u05D9\u05D9\u05D2|\u05EA\u05D7\u05D9\u05D9\u05D2\u05D9|\u05DC\u05D7\u05D9\u05D9\u05D2|\u05EA\u05E6\u05DC\u05E6\u05DC|\u05E6\u05DC\u05E6\u05DC|call)(?:\\s+(?:\u05D1\u05D1\u05E7\u05E9\u05D4|\u05E0\u05D0))?(?:\\s+(.*))?$");
    }

    /** "\u05E9\u05DC\u05D7 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05D3\u05E0\u05D9", "\u05EA\u05DB\u05EA\u05D5\u05D1 \u05DC\u05DE\u05E9\u05D4", "\u05D4\u05D5\u05D3\u05E2\u05D4 \u05DC\u05D0\u05D1\u05D9", "\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4" -> the name (empty when none), or null. */
    static String waName(String said) {
        return after(said, "^(?:\u05D1\u05D1\u05E7\u05E9\u05D4\\s+)?(?:(?:\u05EA\u05E9\u05DC\u05D7|\u05E9\u05DC\u05D7|\u05EA\u05E9\u05DC\u05D7\u05D9|\u05E9\u05DC\u05D7\u05D9|\u05DC\u05E9\u05DC\u05D5\u05D7)\\s+(?:\u05D4\u05D5\u05D3\u05E2\u05D4|\u05D4\u05D5\u05D3\u05E2\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4|\u05D4\u05D5\u05D3\u05E2\u05EA \u05D5\u05D5\u05D8\u05E1\u05D0\u05E4|\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4|\u05D5\u05D5\u05D8\u05E1\u05D0\u05E4|\u05D5\u05D5\u05E6\u05D0\u05E4|\u05D5\u05D5\u05D0\u05E6\u05D0\u05E4|whatsapp)|(?:\u05EA\u05DB\u05EA\u05D5\u05D1|\u05DB\u05EA\u05D5\u05D1|\u05EA\u05DB\u05EA\u05D1\u05D9|\u05DC\u05DB\u05EA\u05D5\u05D1)(?:\\s+(?:\u05D4\u05D5\u05D3\u05E2\u05D4|\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4|\u05D5\u05D5\u05D8\u05E1\u05D0\u05E4))?|\u05D4\u05D5\u05D3\u05E2\u05D4(?=\\s+\u05DC)|\u05D4\u05D5\u05D3\u05E2\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4|\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4|\u05D5\u05D5\u05D8\u05E1\u05D0\u05E4|\u05D5\u05D5\u05E6\u05D0\u05E4|\u05D5\u05D5\u05D0\u05E6\u05D0\u05E4|whatsapp)(?:\\s+(?:\u05D1\u05D1\u05E7\u05E9\u05D4|\u05E0\u05D0))?(?:\\s+(.*))?$");
    }

    private static String after(String said, String re) {
        String s = VoiceContact.norm(said);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(re).matcher(s);
        if (!m.find()) return null;
        String w = m.group(1) == null ? "" : m.group(1).trim();
        w = w.replaceAll("^(?:\u05D0\u05DC|\u05E2\u05DD|\u05DC|\u05DC-|to)\\s+", "").trim();
        w = w.replaceAll("\\s+(?:\u05D1\u05D1\u05E7\u05E9\u05D4|\u05E2\u05DB\u05E9\u05D9\u05D5|\u05D3\u05D7\u05D5\u05E3)$", "").trim();
        return w;
    }

    /** A call: with a name -> looks it up; without -> asks for one. */
    void start(String name) { begin(false, name); }

    /** A WhatsApp message: with a name -> looks it up; without -> asks for one. */
    void startWa(String name) { begin(true, name); }

    private void begin(boolean whatsapp, String name) {
        wa = whatsapp;
        misses = 0;
        hits = new ArrayList<>();
        pick = null;
        msg = "";
        if (!perms()) return;
        if (name == null || name.trim().isEmpty()) { askName(wa ? "\u05DC\u05DE\u05D9 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4? \u05D0\u05DE\u05D5\u05E8 \u05D0\u05EA \u05D4\u05E9\u05DD" : "\u05DC\u05DE\u05D9 \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8? \u05D0\u05DE\u05D5\u05E8 \u05D0\u05EA \u05D4\u05E9\u05DD"); return; }
        lookup(name);
    }

    /** Contacts (to find the name) and, for calls, calls (to dial without a touch). */
    private boolean perms() {
        List<String> need = new ArrayList<>();
        if (a.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.READ_CONTACTS);
        if (!wa && a.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.CALL_PHONE);
        if (need.isEmpty()) return true;
        // Without contacts only the client list is searched; without calls the dialer opens with the number.
        String key = "asked_" + String.join(",", need);
        if (!a.getSharedPreferences("voice_dial", 0).getBoolean(key, false)) {
            a.getSharedPreferences("voice_dial", 0).edit().putBoolean(key, true).apply();
            a.requestPermissions(need.toArray(new String[0]), 74);
            Speak.say(a, "\u05D0\u05E9\u05E8 \u05D0\u05EA \u05D4\u05D4\u05E8\u05E9\u05D0\u05D4, \u05D5\u05D0\u05D6 \u05DC\u05D7\u05E5 \u05E9\u05D5\u05D1", null);
            stage = NONE;
            ui.over();
            return false;
        }
        return true;
    }

    private void askName(String q) {
        stage = NAME;
        ui.choices(new ArrayList<>());
        ui.state((wa ? "\uD83D\uDCAC " : "\uD83D\uDCDE ") + q);
        Speak.say(a, q, this::listen);
    }

    /** An answer that was heard. */
    void heard(String said) {
        String n = " " + VoiceContact.norm(said) + " ";
        boolean shortAnswer = n.trim().split(" ").length <= 3;
        // inside a dictated message "\u05E2\u05E6\u05D5\u05E8" may be part of the text: only a short answer cancels there
        if ((stage != TEXT || shortAnswer) && n.matches(".*\\s(\u05D1\u05D9\u05D8\u05D5\u05DC|\u05D1\u05D8\u05DC|\u05EA\u05D1\u05D8\u05DC|\u05E2\u05D6\u05D5\u05D1|\u05DC\u05D0 \u05DE\u05E9\u05E0\u05D4|\u05EA\u05E4\u05E1\u05D9\u05E7|\u05E2\u05E6\u05D5\u05E8|cancel)\\s.*")) { end("\u05D1\u05D5\u05D8\u05DC"); return; }
        if (stage == TEXT) {
            msg = said == null ? "" : said.trim();
            if (msg.isEmpty()) { silence(); return; }
            stage = SEND;
            ui.state("\uD83D\uDCAC " + pick.name + ": " + msg);
            Speak.say(a, "\u05DC\u05E9\u05DC\u05D5\u05D7 \u05DC" + pick.name + ": " + msg + ". \u05DC\u05E9\u05DC\u05D5\u05D7? \u05DB\u05DF \u05D0\u05D5 \u05DC\u05D0", this::listen);
            return;
        }
        if (stage == SEND) {
            if (yes(n)) { sendWa(); return; }
            if (no(n)) { askText("\u05DE\u05D4 \u05DC\u05DB\u05EA\u05D5\u05D1 \u05D1\u05DE\u05E7\u05D5\u05DD?"); return; }
            Speak.say(a, "\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D0\u05EA \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4? \u05D0\u05DE\u05D5\u05E8 \u05DB\u05DF \u05D0\u05D5 \u05DC\u05D0, \u05D0\u05D5 \u05D1\u05D9\u05D8\u05D5\u05DC", this::listen);
            return;
        }
        if (stage == CONFIRM) {
            if (yes(n)) { chosen(pick); return; }
            if (no(n)) {
                hits.remove(pick);
                if (!hits.isEmpty()) { choose(); return; }
                askName("\u05D0\u05DE\u05D5\u05E8 \u05E9\u05D5\u05D1 \u05D0\u05EA \u05D4\u05E9\u05DD");
                return;
            }
            lookup(nameIn(said));   // a different name said instead of yes / no
            return;
        }
        if (stage == CHOOSE) {
            int k = number(n);
            if (k >= 1 && k <= Math.min(hits.size(), 6)) { confirm(hits.get(k - 1)); return; }
            List<VoiceContact.Hit> in = within(VoiceContact.norm(said));
            if (in.size() == 1) { confirm(in.get(0)); return; }
            if (in.size() > 1) { hits = in; choose(); return; }
        }
        lookup(nameIn(said));
    }

    private String nameIn(String said) {
        String nm = wa ? waName(said) : callName(said);
        if (nm == null) nm = wa ? callName(said) : waName(said);
        return nm != null && !nm.isEmpty() ? nm : said;
    }

    private static boolean yes(String n) {
        return n.matches("^\\s(\u05DB\u05DF|\u05E0\u05DB\u05D5\u05DF|\u05D1\u05D3\u05D9\u05D5\u05E7|\u05D9\u05D0\u05DC\u05DC\u05D4|\u05EA\u05EA\u05E7\u05E9\u05E8|\u05D4\u05EA\u05E7\u05E9\u05E8|\u05D7\u05D9\u05D9\u05D2|\u05EA\u05D7\u05D9\u05D9\u05D2|\u05E9\u05DC\u05D7|\u05EA\u05E9\u05DC\u05D7|\u05D0\u05D9\u05E9\u05D5\u05E8|\u05DE\u05D0\u05E9\u05E8|\u05D1\u05D8\u05D7|\u05E0\u05DB\u05D5\u05DF \u05DE\u05D0\u05D5\u05D3|\u05D0\u05D5\u05E7\u05D9\u05D9|\u05D0\u05D5\u05E7\u05D9|\u05DB\u05DF \u05DB\u05DF|yes|ok|okay)(\\s.*)?$");
    }

    private static boolean no(String n) {
        return n.matches("^\\s(\u05DC\u05D0|\u05D8\u05E2\u05D5\u05EA|\u05DC\u05D0 \u05E0\u05DB\u05D5\u05DF|\u05DC\u05D0 \u05D6\u05D4|\u05DC\u05D0 \u05D4\u05D5\u05D0|\u05DC\u05D0 \u05D4\u05D9\u05D0|no)(\\s.*)?$");
    }

    /** Nothing was heard: asks once more, then gives up. */
    void silence() {
        if (!active()) return;
        if (++misses > 2) { end(wa ? "\u05DC\u05D0 \u05E9\u05DE\u05E2\u05EA\u05D9. \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05DC\u05D0 \u05E0\u05E9\u05DC\u05D7\u05D4" : "\u05DC\u05D0 \u05E9\u05DE\u05E2\u05EA\u05D9. \u05D1\u05D9\u05D8\u05DC\u05EA\u05D9 \u05D0\u05EA \u05D4\u05E9\u05D9\u05D7\u05D4"); return; }
        if (stage == CONFIRM) Speak.say(a, (wa ? "\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC" : "\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC") + pick.name + "? \u05D0\u05DE\u05D5\u05E8 \u05DB\u05DF \u05D0\u05D5 \u05DC\u05D0", this::listen);
        else if (stage == CHOOSE) Speak.say(a, "\u05D0\u05DE\u05D5\u05E8 \u05D0\u05EA \u05D4\u05DE\u05E1\u05E4\u05E8 \u05D0\u05D5 \u05D0\u05EA \u05D4\u05E9\u05DD, \u05D0\u05D5 \u05D1\u05D9\u05D8\u05D5\u05DC", this::listen);
        else if (stage == TEXT) Speak.say(a, "\u05DE\u05D4 \u05DC\u05DB\u05EA\u05D5\u05D1 \u05DC" + pick.name + "?", this::listen);
        else if (stage == SEND) Speak.say(a, "\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D0\u05EA \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4? \u05DB\u05DF \u05D0\u05D5 \u05DC\u05D0", this::listen);
        else Speak.say(a, wa ? "\u05DC\u05DE\u05D9 \u05DC\u05E9\u05DC\u05D5\u05D7?" : "\u05DC\u05DE\u05D9 \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8?", this::listen);
    }

    /** A person touched on the screen (a sure choice): calls / goes on to the message. */
    void touched(VoiceContact.Hit h) {
        Speak.stop();
        chosen(h);
    }

    /** Stops without a word (the screen went away). */
    void drop() {
        if (!active()) return;
        stage = NONE;
        hits = new ArrayList<>();
        pick = null;
        ui.choices(hits);
    }

    void cancel() { if (active()) end("\u05D1\u05D5\u05D8\u05DC"); }

    private void chosen(VoiceContact.Hit h) {
        if (!wa) { dial(h); return; }
        pick = h;
        if (h.phone == null || h.phone.replaceAll("[^0-9]", "").length() < 8) { end("\u05D0\u05D9\u05DF \u05DE\u05E1\u05E4\u05E8 \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC" + h.name); return; }
        misses = 0;
        askText("\u05DE\u05D4 \u05DC\u05DB\u05EA\u05D5\u05D1 \u05DC" + h.name + "?");
    }

    private void askText(String q) {
        stage = TEXT;
        List<VoiceContact.Hit> one = new ArrayList<>();
        one.add(pick);
        ui.choices(one);
        ui.state("\uD83C\uDFA4 " + q);
        Speak.say(a, q, this::listen);
    }

    private void lookup(String name) {
        ui.state("\uD83D\uDD0E " + name);
        List<VoiceContact.Hit> found = search(name);
        if (found.isEmpty()) {
            if (++misses > 2) { end("\u05DC\u05D0 \u05DE\u05E6\u05D0\u05EA\u05D9 \u05D0\u05EA " + name + ". \u05D1\u05D9\u05D8\u05DC\u05EA\u05D9"); return; }
            askName("\u05DC\u05D0 \u05DE\u05E6\u05D0\u05EA\u05D9 \u05D0\u05EA " + name + ". \u05D0\u05DE\u05D5\u05E8 \u05E9\u05D5\u05D1 \u05D0\u05EA \u05D4\u05E9\u05DD, \u05D0\u05D5 \u05D1\u05D9\u05D8\u05D5\u05DC");
            return;
        }
        hits = found.size() > 6 ? new ArrayList<>(found.subList(0, 6)) : found;
        if (hits.size() == 1 || (hits.get(0).exact && !hits.get(1).exact)) { confirm(hits.get(0)); return; }
        choose();
    }

    private void confirm(VoiceContact.Hit h) {
        pick = h;
        stage = CONFIRM;
        List<VoiceContact.Hit> one = new ArrayList<>();
        one.add(h);
        ui.choices(one);
        String q = (wa ? "\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC" : "\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC") + h.name;
        ui.state("\u2753 " + q + "?");
        Speak.say(a, q + ", " + kind(h) + "? \u05DB\u05DF \u05D0\u05D5 \u05DC\u05D0", this::listen);
    }

    private void choose() {
        stage = CHOOSE;
        ui.choices(hits);
        StringBuilder b = new StringBuilder("\u05DE\u05E6\u05D0\u05EA\u05D9 " + hits.size() + ". ");
        for (int i = 0; i < hits.size(); i++) b.append(NUM[i]).append(", ").append(hits.get(i).name).append(", ").append(kind(hits.get(i))).append(". ");
        b.append("\u05D0\u05DE\u05D5\u05E8 \u05D0\u05EA \u05D4\u05DE\u05E1\u05E4\u05E8, \u05D0\u05D5 \u05D1\u05D9\u05D8\u05D5\u05DC");
        ui.state("\uD83D\uDC46 \u05DE\u05D9 \u05DE\u05D4\u05DD? \u05D0\u05DE\u05D5\u05E8 \u05DE\u05E1\u05E4\u05E8 \u05D0\u05D5 \u05D2\u05E2 \u05D1\u05E9\u05DD");
        Speak.say(a, b.toString(), this::listen);
    }

    private static String kind(VoiceContact.Hit h) { return h.client ? "\u05DC\u05E7\u05D5\u05D7" : "\u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8"; }

    private void dial(VoiceContact.Hit h) {
        if (h == null) { end(null); return; }
        if (h.phone == null || h.phone.trim().isEmpty()) { end("\u05D0\u05D9\u05DF \u05DE\u05E1\u05E4\u05E8 \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC" + h.name); return; }
        final String num = h.phone.trim();
        stage = NONE;
        ui.choices(new ArrayList<>());
        ui.state("\uD83D\uDCDE \u05DE\u05EA\u05E7\u05E9\u05E8 \u05DC" + h.name);
        Speak.say(a, "\u05DE\u05EA\u05E7\u05E9\u05E8 \u05DC" + h.name, () -> {
            try {
                if (a.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED)
                    a.getSystemService(TelecomManager.class).placeCall(Uri.fromParts("tel", num, null), null);
                else a.startActivity(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", num, null)));
            } catch (Throwable e) {
                try { a.startActivity(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", num, null))); } catch (Exception ignored) { Err.log(ignored); }
            }
            ui.over();
        });
    }

    /** Opens the chat with the message; with automatic sending on, WhatsApp's "send" is pressed and the driving screen returns. */
    private void sendWa() {
        final VoiceContact.Hit h = pick;
        final String text = msg;
        final boolean auto = WaSendService.enabled(a);
        stage = NONE;
        ui.choices(new ArrayList<>());
        ui.state("\uD83D\uDCAC \u05E9\u05D5\u05DC\u05D7 \u05DC" + h.name);
        Speak.say(a, auto ? "\u05E9\u05D5\u05DC\u05D7 \u05DC" + h.name : "\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05DC" + h.name + " \u05DE\u05D5\u05DB\u05E0\u05D4 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4. \u05DC\u05D7\u05E5 \u05E9\u05DC\u05D7", () -> {
            try {
                if (auto) WaSendService.arm(text, a.getClass());
                a.startActivity(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(h.phone) + "?text=" + Uri.encode(text)))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable e) {
                Speak.say(a, "\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9 \u05DC\u05E4\u05EA\u05D5\u05D7 \u05D0\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", null);
            }
            ui.over();
        });
    }

    private void end(String say) {
        stage = NONE;
        hits = new ArrayList<>();
        pick = null;
        msg = "";
        ui.choices(hits);
        if (say == null) { ui.over(); return; }
        ui.state(say);
        Speak.say(a, say, ui::over);
    }

    // ------------------------------------------------------------------ finding the person

    private static final String[] NUM = {"\u05D0\u05D7\u05D3", "\u05E9\u05EA\u05D9\u05D9\u05DD", "\u05E9\u05DC\u05D5\u05E9", "\u05D0\u05E8\u05D1\u05E2", "\u05D7\u05DE\u05E9", "\u05E9\u05E9"};

    /** "\u05D0\u05D7\u05D3" / "\u05D4\u05E8\u05D0\u05E9\u05D5\u05DF" / "2" / "\u05DE\u05E1\u05E4\u05E8 \u05E9\u05DC\u05D5\u05E9" -> 1..6, else 0. */
    static int number(String n) {
        String[][] w = {
                {"1", "\u05D0\u05D7\u05D3", "\u05D0\u05D7\u05EA", "\u05E8\u05D0\u05E9\u05D5\u05DF", "\u05D4\u05E8\u05D0\u05E9\u05D5\u05DF", "\u05E8\u05D0\u05E9\u05D5\u05E0\u05D4", "\u05D4\u05E8\u05D0\u05E9\u05D5\u05E0\u05D4"},
                {"2", "\u05E9\u05EA\u05D9\u05D9\u05DD", "\u05E9\u05EA\u05D9\u05DD", "\u05E9\u05E0\u05D9\u05D9\u05DD", "\u05E9\u05E0\u05D9", "\u05D4\u05E9\u05E0\u05D9", "\u05E9\u05E0\u05D9\u05D9\u05D4", "\u05D4\u05E9\u05E0\u05D9\u05D9\u05D4", "\u05E9\u05E0\u05D9\u05D4", "\u05D4\u05E9\u05E0\u05D9\u05D4"},
                {"3", "\u05E9\u05DC\u05D5\u05E9", "\u05E9\u05DC\u05D5\u05E9\u05D4", "\u05E9\u05DC\u05D9\u05E9\u05D9", "\u05D4\u05E9\u05DC\u05D9\u05E9\u05D9", "\u05E9\u05DC\u05D9\u05E9\u05D9\u05EA", "\u05D4\u05E9\u05DC\u05D9\u05E9\u05D9\u05EA"},
                {"4", "\u05D0\u05E8\u05D1\u05E2", "\u05D0\u05E8\u05D1\u05E2\u05D4", "\u05E8\u05D1\u05D9\u05E2\u05D9", "\u05D4\u05E8\u05D1\u05D9\u05E2\u05D9", "\u05E8\u05D1\u05D9\u05E2\u05D9\u05EA", "\u05D4\u05E8\u05D1\u05D9\u05E2\u05D9\u05EA"},
                {"5", "\u05D7\u05DE\u05E9", "\u05D7\u05DE\u05D9\u05E9\u05D4", "\u05D7\u05DE\u05D9\u05E9\u05D9", "\u05D4\u05D7\u05DE\u05D9\u05E9\u05D9", "\u05D7\u05DE\u05D9\u05E9\u05D9\u05EA", "\u05D4\u05D7\u05DE\u05D9\u05E9\u05D9\u05EA"},
                {"6", "\u05E9\u05E9", "\u05E9\u05D9\u05E9\u05D4", "\u05E9\u05D9\u05E9\u05D9", "\u05D4\u05E9\u05D9\u05E9\u05D9", "\u05E9\u05D9\u05E9\u05D9\u05EA", "\u05D4\u05E9\u05D9\u05E9\u05D9\u05EA"}};
        for (int i = 0; i < w.length; i++)
            for (String x : w[i]) if (n.contains(" " + x + " ")) return i + 1;
        return 0;
    }

    /** Among the people offered: the ones whose name has a word that was said. */
    private List<VoiceContact.Hit> within(String said) {
        List<VoiceContact.Hit> out = new ArrayList<>();
        for (VoiceContact.Hit h : hits) {
            for (String w : VoiceContact.norm(h.name).split(" ")) {
                if (w.length() >= 2 && (" " + said + " ").contains(" " + w + " ")) { out.add(h); break; }
            }
        }
        return out;
    }

    /** The client list and the phone's contacts: as said, then the name anywhere in it, then close spellings. */
    private List<VoiceContact.Hit> search(String name) {
        List<VoiceContact.Hit> out = new ArrayList<>();
        try {
            String w = VoiceContact.norm(name);
            if (w.matches("(\u05D4\u05DC\u05E7\u05D5\u05D7 \u05D4\u05D1\u05D0|\u05DC\u05E7\u05D5\u05D7 \u05D4\u05D1\u05D0|\u05D4\u05D1\u05D0|\u05D4\u05EA\u05D7\u05E0\u05D4 \u05D4\u05D1\u05D0\u05D4)")) {
                String[] p = CarCommands.person(a, w);
                if (p != null) {
                    VoiceContact.Hit h = new VoiceContact.Hit();
                    h.name = p[0];
                    h.phone = p[1];
                    h.client = true;
                    h.exact = true;
                    out.add(h);
                }
                return out;
            }
            if (w.isEmpty()) return out;
            out = VoiceContact.find(a, w.split(" "));
            if (out.isEmpty()) out = VoiceContact.anywhere(a, name).hits;
            if (out.isEmpty()) out = close(w);
        } catch (Throwable ignored) { Err.log(ignored); }
        return new ArrayList<>(out);
    }

    /** Spellings the recognizer gets slightly wrong ("\u05E7\u05D5\u05D1\u05D9" / "\u05DB\u05D5\u05D1\u05D9", "\u05D0\u05D5\u05E8\u05DF" / "\u05D0\u05D5\u05E8\u05D9\u05DF"): one letter off per word. */
    private List<VoiceContact.Hit> close(String said) {
        String[] sw = said.split(" ");
        List<VoiceContact.Hit> out = new ArrayList<>();
        for (VoiceContact.Hit h : VoiceContact.people(a).values()) {
            String[] nw = VoiceContact.norm(h.name).split(" ");
            boolean all = true;
            for (String s : sw) {
                if (s.length() < 3) continue;
                boolean ok = false;
                for (String x : nw) if (x.length() >= 3 && dist(sound(s), sound(x)) <= 1) { ok = true; break; }
                if (!ok) { all = false; break; }
            }
            if (all && said.replace(" ", "").length() >= 3) out.add(h);
            if (out.size() >= 6) break;
        }
        return out;
    }

    /** Hebrew letters that sound alike count as one. */
    private static String sound(String s) {
        return s.toLowerCase(Locale.ROOT).replace('\u05DB', '\u05E7').replace('\u05DA', '\u05E7').replace('\u05D7', '\u05E7')
                .replace('\u05D8', '\u05EA').replace('\u05E1', '\u05E9').replace('\u05E2', '\u05D0').replace('\u05D4', '\u05D0')
                .replace('\u05DD', '\u05DE').replace('\u05DF', '\u05E0').replace('\u05E3', '\u05E4').replace('\u05E5', '\u05E6').replace('\u05D1', '\u05D5');
    }

    private static int dist(String x, String y) {
        int[] p = new int[y.length() + 1], c = new int[y.length() + 1];
        for (int j = 0; j <= y.length(); j++) p[j] = j;
        for (int i = 1; i <= x.length(); i++) {
            c[0] = i;
            for (int j = 1; j <= y.length(); j++)
                c[j] = Math.min(Math.min(c[j - 1] + 1, p[j] + 1), p[j - 1] + (x.charAt(i - 1) == y.charAt(j - 1) ? 0 : 1));
            int[] t = p; p = c; c = t;
        }
        return p[y.length()];
    }
}
