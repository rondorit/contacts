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
 * "\uD83D\uDCDE \u05D4\u05EA\u05E7\u05E9\u05E8" by voice, for the driving screen: say a name, the phone finds it in the client list (Excel) and the
 * phone's contacts, asks "\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC... ?" and dials only after a "\u05DB\u05DF". Several matches: it reads them with numbers
 * ("\u05D0\u05D7\u05D3, \u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF, \u05DC\u05E7\u05D5\u05D7") and you say the number or the name, or touch it on the screen. "\u05D1\u05D9\u05D8\u05D5\u05DC" stops at any step.
 */
final class VoiceDial {
    /** What the screen does for the dialog. */
    interface Screen {
        /** Listen for one answer now. */
        void listen();
        void state(String s);
        /** Shows the people to choose from (empty = hide the list). */
        void choices(List<VoiceContact.Hit> hits);
        /** The dialog is over (back to normal). */
        void over();
    }

    private static final int NONE = 0, NAME = 1, CONFIRM = 2, CHOOSE = 3;
    private final Activity a;
    private final Screen ui;
    private int stage = NONE, misses;
    private List<VoiceContact.Hit> hits = new ArrayList<>();
    private VoiceContact.Hit pick;

    VoiceDial(Activity a, Screen ui) {
        this.a = a;
        this.ui = ui;
    }

    boolean active() { return stage != NONE; }

    /** "\u05EA\u05EA\u05E7\u05E9\u05E8 \u05DC\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF", "\u05D7\u05D9\u05D9\u05D2 \u05DC\u05D3\u05E0\u05D9", "\u05D4\u05EA\u05E7\u05E9\u05E8" -> the name (empty when none was said), or null if not a call command. */
    static String callName(String said) {
        String s = VoiceContact.norm(said);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "^(?:\u05D1\u05D1\u05E7\u05E9\u05D4\\s+|\u05EA\u05E2\u05E9\u05D4 \u05DC\u05D9\\s+)?(?:\u05EA\u05EA\u05E7\u05E9\u05E8|\u05D4\u05EA\u05E7\u05E9\u05E8|\u05EA\u05EA\u05E7\u05E9\u05E8\u05D9|\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8|\u05EA\u05D7\u05D9\u05D9\u05D2|\u05D7\u05D9\u05D9\u05D2|\u05EA\u05D7\u05D9\u05D9\u05D2\u05D9|\u05DC\u05D7\u05D9\u05D9\u05D2|\u05EA\u05E6\u05DC\u05E6\u05DC|\u05E6\u05DC\u05E6\u05DC|call)(?:\\s+(?:\u05D1\u05D1\u05E7\u05E9\u05D4|\u05E0\u05D0))?(?:\\s+(.*))?$").matcher(s);
        if (!m.find()) return null;
        String w = m.group(1) == null ? "" : m.group(1).trim();
        w = w.replaceAll("^(?:\u05D0\u05DC|\u05E2\u05DD|\u05DC|\u05DC-|to)\\s+", "").trim();
        w = w.replaceAll("\\s+(?:\u05D1\u05D1\u05E7\u05E9\u05D4|\u05E2\u05DB\u05E9\u05D9\u05D5|\u05D3\u05D7\u05D5\u05E3)$", "").trim();
        return w;
    }

    /** Starts the dialog: with a name -> looks it up; without -> asks for one. */
    void start(String name) {
        misses = 0;
        hits = new ArrayList<>();
        pick = null;
        if (!perms()) return;
        if (name == null || name.trim().isEmpty()) { askName("\u05DC\u05DE\u05D9 \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8? \u05D0\u05DE\u05D5\u05E8 \u05D0\u05EA \u05D4\u05E9\u05DD"); return; }
        lookup(name);
    }

    /** Both permissions are needed: contacts (to find the name) and calls (to dial without a touch). */
    private boolean perms() {
        List<String> need = new ArrayList<>();
        if (a.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.READ_CONTACTS);
        if (a.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.CALL_PHONE);
        if (need.isEmpty()) return true;
        // Without contacts only the client list is searched; without calls the dialer opens with the number.
        if (!a.getSharedPreferences("voice_dial", 0).getBoolean("asked", false)) {
            a.getSharedPreferences("voice_dial", 0).edit().putBoolean("asked", true).apply();
            a.requestPermissions(need.toArray(new String[0]), 74);
            Speak.say(a, "\u05D0\u05E9\u05E8 \u05D4\u05E8\u05E9\u05D0\u05D4 \u05DC\u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8 \u05D5\u05DC\u05E9\u05D9\u05D7\u05D5\u05EA, \u05D5\u05D0\u05D6 \u05DC\u05D7\u05E5 \u05E9\u05D5\u05D1 \u05E2\u05DC \u05D4\u05EA\u05E7\u05E9\u05E8", null);
            stage = NONE;
            ui.over();
            return false;
        }
        return true;
    }

    private void askName(String q) {
        stage = NAME;
        ui.choices(new ArrayList<>());
        ui.state("\uD83D\uDCDE " + q);
        Speak.say(a, q, ui::listen);
    }

    /** An answer that was heard. */
    void heard(String said) {
        String n = " " + VoiceContact.norm(said) + " ";
        if (n.matches(".*\\s(\u05D1\u05D9\u05D8\u05D5\u05DC|\u05D1\u05D8\u05DC|\u05EA\u05D1\u05D8\u05DC|\u05E2\u05D6\u05D5\u05D1|\u05DC\u05D0 \u05DE\u05E9\u05E0\u05D4|\u05EA\u05E4\u05E1\u05D9\u05E7|\u05E2\u05E6\u05D5\u05E8|cancel)\\s.*")) { end("\u05D1\u05D5\u05D8\u05DC"); return; }
        if (stage == CONFIRM) {
            if (n.matches("^\\s(\u05DB\u05DF|\u05E0\u05DB\u05D5\u05DF|\u05D1\u05D3\u05D9\u05D5\u05E7|\u05D9\u05D0\u05DC\u05DC\u05D4|\u05EA\u05EA\u05E7\u05E9\u05E8|\u05D4\u05EA\u05E7\u05E9\u05E8|\u05D7\u05D9\u05D9\u05D2|\u05EA\u05D7\u05D9\u05D9\u05D2|\u05D0\u05D9\u05E9\u05D5\u05E8|\u05DE\u05D0\u05E9\u05E8|\u05D1\u05D8\u05D7|\u05E0\u05DB\u05D5\u05DF \u05DE\u05D0\u05D5\u05D3|\u05D0\u05D5\u05E7\u05D9\u05D9|\u05D0\u05D5\u05E7\u05D9|\u05DB\u05DF \u05DB\u05DF|yes|ok|okay)(\\s.*)?$")) { dial(pick); return; }
            if (n.matches("^\\s(\u05DC\u05D0|\u05D8\u05E2\u05D5\u05EA|\u05DC\u05D0 \u05E0\u05DB\u05D5\u05DF|\u05DC\u05D0 \u05D6\u05D4|\u05DC\u05D0 \u05D4\u05D5\u05D0|\u05DC\u05D0 \u05D4\u05D9\u05D0|no)(\\s.*)?$")) {
                hits.remove(pick);
                if (!hits.isEmpty()) { choose(); return; }
                askName("\u05D0\u05DE\u05D5\u05E8 \u05E9\u05D5\u05D1 \u05D0\u05EA \u05D4\u05E9\u05DD");
                return;
            }
            String nm = callName(said);   // a different name said instead of yes / no
            lookup(nm != null && !nm.isEmpty() ? nm : said);
            return;
        }
        if (stage == CHOOSE) {
            int k = number(n);
            if (k >= 1 && k <= Math.min(hits.size(), 6)) { confirm(hits.get(k - 1)); return; }
            List<VoiceContact.Hit> in = within(VoiceContact.norm(said));
            if (in.size() == 1) { confirm(in.get(0)); return; }
            if (in.size() > 1) { hits = in; choose(); return; }
        }
        String nm = callName(said);
        lookup(nm != null && !nm.isEmpty() ? nm : said);
    }

    /** Nothing was heard: asks once more, then gives up. */
    void silence() {
        if (!active()) return;
        if (++misses > 2) { end("\u05DC\u05D0 \u05E9\u05DE\u05E2\u05EA\u05D9. \u05D1\u05D9\u05D8\u05DC\u05EA\u05D9 \u05D0\u05EA \u05D4\u05E9\u05D9\u05D7\u05D4"); return; }
        if (stage == CONFIRM) Speak.say(a, "\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC" + pick.name + "? \u05D0\u05DE\u05D5\u05E8 \u05DB\u05DF \u05D0\u05D5 \u05DC\u05D0", ui::listen);
        else if (stage == CHOOSE) Speak.say(a, "\u05D0\u05DE\u05D5\u05E8 \u05D0\u05EA \u05D4\u05DE\u05E1\u05E4\u05E8 \u05D0\u05D5 \u05D0\u05EA \u05D4\u05E9\u05DD, \u05D0\u05D5 \u05D1\u05D9\u05D8\u05D5\u05DC", ui::listen);
        else Speak.say(a, "\u05DC\u05DE\u05D9 \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8?", ui::listen);
    }

    /** A person touched on the screen: dials (a touch is a sure choice). */
    void touched(VoiceContact.Hit h) {
        Speak.stop();
        dial(h);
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
        ui.state("\u2753 \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC" + h.name + "?");
        Speak.say(a, "\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC" + h.name + ", " + kind(h) + "? \u05DB\u05DF \u05D0\u05D5 \u05DC\u05D0", ui::listen);
    }

    private void choose() {
        stage = CHOOSE;
        ui.choices(hits);
        StringBuilder b = new StringBuilder("\u05DE\u05E6\u05D0\u05EA\u05D9 " + hits.size() + ". ");
        for (int i = 0; i < hits.size(); i++) b.append(NUM[i]).append(", ").append(hits.get(i).name).append(", ").append(kind(hits.get(i))).append(". ");
        b.append("\u05D0\u05DE\u05D5\u05E8 \u05D0\u05EA \u05D4\u05DE\u05E1\u05E4\u05E8, \u05D0\u05D5 \u05D1\u05D9\u05D8\u05D5\u05DC");
        ui.state("\uD83D\uDC46 \u05DE\u05D9 \u05DE\u05D4\u05DD? \u05D0\u05DE\u05D5\u05E8 \u05DE\u05E1\u05E4\u05E8 \u05D0\u05D5 \u05D2\u05E2 \u05D1\u05E9\u05DD");
        Speak.say(a, b.toString(), ui::listen);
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
                try { a.startActivity(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", num, null))); } catch (Exception ignored) { }
            }
            ui.over();
        });
    }

    private void end(String say) {
        stage = NONE;
        hits = new ArrayList<>();
        pick = null;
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
        } catch (Throwable ignored) { }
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
