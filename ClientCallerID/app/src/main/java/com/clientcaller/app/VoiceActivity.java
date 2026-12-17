package com.clientcaller.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A service ticket by voice (from the widget): listens, finds the client named in what was said (client list /
 * phone contacts) and opens a new ticket filled in. No client named -> the default client (setting
 * "voice_ticket_client", "\u05E8\u05D5\u05DF \u05E1\u05D5\u05DC\u05D5\u05DE\u05D5\u05DF" unless changed).
 */
public class VoiceActivity extends Activity {
    private static final int REQ = 61;
    static final String DEFAULT_CLIENT = "\u05E8\u05D5\u05DF \u05E1\u05D5\u05DC\u05D5\u05DE\u05D5\u05DF";

    static Intent intent(Context c, String kind) {
        return new Intent(c, VoiceActivity.class).putExtra("kind", kind)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    static String defaultClient(Context c) {
        return CallLogger.prefs(c).getString("voice_ticket_client", DEFAULT_CLIENT);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) return;
        if (!Modules.on(this, Modules.TICKETS)) { Modules.gate(this, Modules.TICKETS); return; }
        try {
            Intent i = ListenActivity.intent(this, "\uD83C\uDFAB " + T.t("\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA: \u05DE\u05D4 \u05D4\u05EA\u05E7\u05DC\u05D4, \u05D5\u05D0\u05E6\u05DC \u05DE\u05D9"));
            startActivityForResult(i, REQ);
        } catch (Exception e) {
            Toast.makeText(this, T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"), Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        ArrayList<String> r = data == null ? null : data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (req != REQ || res != RESULT_OK || r == null || r.isEmpty()) { finish(); return; }
        final String said = r.get(0).trim();
        if (ListVoice.route(this, said)) { finish(); return; }   // "\u05EA\u05E4\u05EA\u05D7 \u05D0\u05EA \u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05E7\u05E0\u05D9\u05D5\u05EA" -> the lists
        // The client said first ("\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF \u05D4\u05DE\u05D3\u05E4\u05E1\u05EA \u05DC\u05D0 \u05DE\u05D3\u05E4\u05D9\u05E1\u05D4") -> the client list and the phone's contacts.
        final VoiceContact.Lead lead = VoiceContact.leading(this, said);
        VoiceContact.Hit one = lead.sure();
        if (one != null) { open(said, new String[]{one.name, one.phone, lead.rest, "\uD83D\uDC64 " + one.name}); return; }
        if (!lead.hits.isEmpty()) {
            VoiceContact.choose(this, lead.hits, h -> open(said, h != null
                    ? new String[]{h.name, h.phone, lead.rest, "\uD83D\uDC64 " + h.name}
                    : client(this, said)));
            return;
        }
        // a client named in the middle ("\u05DC\u05D4\u05EA\u05E7\u05D9\u05DF \u05DC\u05DE\u05D9\u05E0\u05D9\u05DE\u05E8\u05E7\u05D8 \u05D8\u05E8\u05DE\u05D9\u05E0\u05DC \u05E1\u05E8\u05D1\u05E8")
        final VoiceContact.Lead mid = VoiceContact.anywhere(this, said);
        VoiceContact.Hit m = mid.sure();
        if (m != null) { open(said, new String[]{m.name, m.phone, said, "\uD83D\uDC64 " + m.name}); return; }
        if (!mid.hits.isEmpty()) {
            VoiceContact.choose(this, mid.hits, h -> open(said, h != null
                    ? new String[]{h.name, h.phone, said, "\uD83D\uDC64 " + h.name}
                    : client(this, said)));
            return;
        }
        open(said, client(this, said));
    }

    private void open(String said, String[] who) {
        String title = who[2].isEmpty() ? said : who[2];
        if (title.length() > 0) title = title.substring(0, 1).toUpperCase(Locale.ROOT) + title.substring(1);
        Intent t = new Intent(this, TicketActivity.class)
                .putExtra(TicketActivity.EXTRA_TITLE_NEW, title.length() > 80 ? title.substring(0, 80) + "\u2026" : title)
                .putExtra(TicketActivity.EXTRA_DESC, said)
                .putExtra(TicketActivity.EXTRA_NAME, who[0])
                .putExtra(TicketActivity.EXTRA_PHONE, who[1] == null ? "" : who[1])
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(t);
        if (!who[3].isEmpty()) Toast.makeText(this, who[3], Toast.LENGTH_SHORT).show();
        finish();
    }

    /** {name, phone, text without the name, note}: the client named in the text, else the default client. */
    static String[] client(Context c, String said) {
        String low = " " + VoiceContact.norm(said) + " ";
        ClientStore st = Data.get(c);
        String best = null, phone = "";
        // a client's full name said anywhere ("\u05D4\u05DE\u05D3\u05E4\u05E1\u05EA \u05E9\u05DC \u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF \u05DC\u05D0 \u05E2\u05D5\u05D1\u05D3\u05EA")
        for (int r = 0; r < st.rows.size(); r++) {
            String n = st.name(r);
            if (n == null) continue;
            String nn = VoiceContact.norm(n);
            if (nn.length() < 4 || !nn.contains(" ")) continue;
            if (low.contains(" " + nn + " ") || low.contains(" \u05DC" + nn + " ") || low.contains(" \u05E9\u05DC" + nn + " ")) {
                if (best == null || nn.length() > VoiceContact.norm(best).length()) { best = n.trim(); phone = st.firstPhone(r); }
            }
        }
        // "\u05D0\u05E6\u05DC / \u05E9\u05DC / \u05E2\u05D1\u05D5\u05E8 / \u05DC<name>" or a "call X" verb
        if (best == null) {
            String[] words = VoiceContact.nameWords(said);
            if (words == null) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\s(?:\u05D0\u05E6\u05DC|\u05E9\u05DC|\u05E2\u05D1\u05D5\u05E8|\u05D1\u05E9\u05D1\u05D9\u05DC|\u05DE|\u05DC\u05E7\u05D5\u05D7)\\s+(\\S+(?:\\s+\\S+)?)").matcher(low);
                if (m.find()) words = m.group(1).split("\\s+");
            }
            if (words != null) {
                List<VoiceContact.Hit> h = VoiceContact.find(c, words);
                if (!h.isEmpty() && (h.get(0).exact || h.size() == 1)) { best = h.get(0).name; phone = h.get(0).phone; }
            }
        }
        if (best != null) {
            String rest = said;
            int i = rest.toLowerCase(Locale.ROOT).indexOf(best.toLowerCase(Locale.ROOT));
            if (i >= 0) rest = (rest.substring(0, i) + rest.substring(i + best.length())).replaceAll("\\s+(\u05E9\u05DC|\u05D0\u05E6\u05DC|\u05E2\u05D1\u05D5\u05E8|\u05DC)\\s*$", "").replaceAll("\\s+", " ").trim();
            return new String[]{best, phone == null ? "" : phone, rest, "\uD83D\uDC64 " + best};
        }
        String def = defaultClient(c);
        String ph = "";
        try {
            int r = CallPopup.findClientRow(c, def);
            if (r >= 0 && r < st.rows.size()) { def = st.name(r); ph = st.firstPhone(r); }
        } catch (Exception ignored) { Err.log(ignored); }
        return new String[]{def, ph == null ? "" : ph, said, "\uD83D\uDC64 " + def + " " + T.t("(\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC)")};
    }
}
