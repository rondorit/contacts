package com.clientcaller.app;

import android.app.Activity;
import android.widget.TextView;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Parcelable;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * "Question to another contact" from a ticket or a task: sends the question on WhatsApp,
 * logs it in the ticket / task, and when that person answers on WhatsApp the answer is
 * added to the same ticket / task automatically.
 * Target: "t:<ticket id>" or "k:<task id>".
 */
final class Ask {
    private static final String KEY = "asks";
    private static final String CHANNEL = "asks";
    private static final long OPEN_MS = 7L * 24 * 60 * 60 * 1000;   // waiting for an answer
    private static final long MORE_MS = 2L * 60 * 60 * 1000;        // more messages after the first answer

    private Ask() { }

    // ------------------------------------------------------------------ asking

    static void start(final Activity a, final String target, final String about) {
        start(a, target, about, "");
    }

    /** People at a service provider (Shlomi at Compbiz...): name, phone; remembered when you ask them from a ticket. */
    static List<String[]> providerPeople(Context c, String provider) {
        List<String[]> out = new ArrayList<>();
        if (provider == null || provider.trim().isEmpty()) return out;
        try {
            JSONArray a = new JSONArray(CallLogger.prefs(c).getString("prov_people_" + provider.trim(), "[]"));
            for (int i = 0; i < a.length(); i++) out.add(new String[]{a.getJSONArray(i).getString(0), a.getJSONArray(i).getString(1)});
        } catch (Exception ignored) { Err.log(ignored); }
        return out;
    }

    static void rememberPerson(Context c, String provider, String name, String phone) {
        if (provider == null || provider.trim().isEmpty() || phone.trim().isEmpty()) return;
        List<String[]> l = providerPeople(c, provider);
        JSONArray a = new JSONArray();
        a.put(new JSONArray().put(name).put(phone));
        for (String[] x : l) if (!ClientStore.key(x[1]).equals(ClientStore.key(phone))) a.put(new JSONArray().put(x[0]).put(x[1]));
        CallLogger.prefs(c).edit().putString("prov_people_" + provider.trim(), a.toString()).apply();
    }

    static void start(final Activity a, final String target, final String about, final String provider) {
        LinearLayout lay = new LinearLayout(a);
        lay.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 18);
        lay.setPadding(pad, Ui.dp(a, 8), pad, 0);
        lay.addView(Ui.text(a, "\uD83D\uDC64 " + T.t("\u05DC\u05DE\u05D9 \u05DC\u05E9\u05DC\u05D5\u05D7?"), 13, Ui.MUTED, true));
        final AutoCompleteTextView who = new AutoCompleteTextView(a);
        who.setHint(T.t("\u05E9\u05DD (\u05DE\u05D4\u05D0\u05E7\u05E1\u05DC \u05D0\u05D5 \u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8)"));
        who.setThreshold(1);
        lay.addView(who);
        final EditText phone = new EditText(a);
        phone.setHint("\uD83D\uDCDE " + T.t("\u05D8\u05DC\u05E4\u05D5\u05DF"));
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        lay.addView(phone);
        final android.widget.CheckBox ofProv = new android.widget.CheckBox(a);
        if (provider != null && !provider.trim().isEmpty()) {
            String pph = "";
            for (TicketDb.Provider pv : TicketDb.get(a).providers()) if (pv.name.equals(provider.trim())) pph = pv.phone;
            List<String[]> chips = new ArrayList<>();
            chips.addAll(providerPeople(a, provider));
            if (!pph.isEmpty()) chips.add(new String[]{provider.trim(), pph});
            if (!chips.isEmpty()) {
                lay.addView(Ui.text(a, "\uD83D\uDC77 " + T.t("\u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8 \u05D0\u05E6\u05DC") + " " + provider.trim() + ":", 12, Ui.MUTED, true), 0);
                android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
                LinearLayout cr = new LinearLayout(a);
                for (final String[] pp : chips) {
                    TextView chip = Ui.text(a, pp[0], 13, Theme.CALL_FG, true);
                    chip.setPadding(Ui.dp(a, 12), Ui.dp(a, 6), Ui.dp(a, 12), Ui.dp(a, 6));
                    chip.setBackground(Theme.shape(Theme.SURFACE_RAISED, 14, a));
                    chip.setOnClickListener(v -> { who.setText(pp[0]); phone.setText(pp[1]); });
                    LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
                    cl.setMarginEnd(Ui.dp(a, 6));
                    cr.addView(chip, cl);
                }
                hs.addView(cr);
                lay.addView(hs, 1);
            }
            ofProv.setText(T.t("\u05DC\u05D6\u05DB\u05D5\u05E8 \u05DB\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 \u05E9\u05DC") + " " + provider.trim());
            ofProv.setChecked(true);
            ofProv.setTextColor(Theme.TEXT_PRIMARY);
            lay.addView(ofProv);
        }
        lay.addView(Ui.text(a, "\u2753 " + T.t("\u05D4\u05E9\u05D0\u05DC\u05D4"), 13, Ui.MUTED, true));
        final EditText q = new EditText(a);
        q.setMinLines(3);
        q.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        q.setText(about.isEmpty() ? "" : about + "\n");
        lay.addView(q);
        lay.addView(Ui.text(a, T.t("\u05D4\u05EA\u05E9\u05D5\u05D1\u05D4 \u05E9\u05DC\u05D5 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05EA\u05E6\u05D5\u05E8\u05E3 \u05DC\u05DB\u05D0\u05DF \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA."), 12, Ui.MUTED, false));

        final List<String[]> people = new ArrayList<>();   // name, phone
        final List<String> names = new ArrayList<>();
        ClientStore st = Data.get(a);
        for (int r = 0; r < st.rows.size(); r++) {
            String n = st.name(r);
            if (n == null || n.trim().isEmpty() || names.contains(n.trim())) continue;
            names.add(n.trim());
            people.add(new String[]{n.trim(), st.firstPhone(r)});
        }
        for (String[] cp : Loans.phoneContacts(a)) {
            if (names.contains(cp[0])) continue;
            names.add(cp[0]);
            people.add(new String[]{cp[0], cp[1]});
        }
        who.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_dropdown_item_1line, names));
        who.setOnItemClickListener((parent, view, pos, id) -> {
            String n = String.valueOf(parent.getItemAtPosition(pos));
            for (String[] p : people) if (p[0].equals(n)) { phone.setText(p[1]); break; }
        });

        android.widget.ScrollView sc = new android.widget.ScrollView(a);
        sc.addView(lay);
        new AlertDialog.Builder(a)
                .setTitle("\u2753 " + T.t("\u05E9\u05D0\u05DC\u05D4 \u05DC\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 \u05E0\u05D5\u05E1\u05E3"))
                .setView(sc)
                .setPositiveButton("\uD83D\uDCAC " + T.t("\u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), (d, w) -> {
                    String name = who.getText().toString().trim();
                    String ph = phone.getText().toString().trim();
                    String question = q.getText().toString().trim();
                    if (ph.isEmpty() || question.isEmpty()) {
                        Toast.makeText(a, T.t("\u05E6\u05E8\u05D9\u05DA \u05D8\u05DC\u05E4\u05D5\u05DF \u05D5\u05E9\u05D0\u05DC\u05D4"), Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (name.isEmpty()) name = ph;
                    register(a, target, name, ph);
                    if (provider != null && !provider.trim().isEmpty() && ofProv.isChecked() && !name.equals(provider.trim())) rememberPerson(a, provider, name, ph);
                    log(a, target, "\u2753 " + T.t("\u05E9\u05D0\u05DC\u05D4 \u05DC") + name + ": " + question);
                    try {
                        a.startActivity(WaApp.view(android.net.Uri.parse("https://wa.me/"
                                + DetailActivity.whatsAppNumber(ph) + "?text=" + android.net.Uri.encode(question))));
                    } catch (Exception e) {
                        Toast.makeText(a, T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7"), Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    /** "About" line for a ticket / task, put at the top of the question. */
    static String about(String target, String title) {
        if (target.startsWith("t:")) return T.t("\u05DC\u05D2\u05D1\u05D9 \u05E7\u05E8\u05D9\u05D0\u05D4 #") + target.substring(2) + (title.isEmpty() ? "" : " \u2013 " + title) + ":";
        return title.isEmpty() ? "" : T.t("\u05DC\u05D2\u05D1\u05D9: ") + title + ":";
    }

    // ------------------------------------------------------------------ store

    private static JSONArray load(Context c) {
        try {
            return new JSONArray(CallLogger.prefs(c).getString(KEY, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private static void save(Context c, JSONArray a) {
        // Keep only live questions.
        JSONArray out = new JSONArray();
        long now = System.currentTimeMillis();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && live(o, now)) out.put(o);
        }
        CallLogger.prefs(c).edit().putString(KEY, out.toString()).apply();
    }

    private static boolean live(JSONObject o, long now) {
        long r = o.optLong("r", 0);
        return r == 0 ? now - o.optLong("at", 0) < OPEN_MS : now - r < MORE_MS;
    }

    static void register(Context c, String target, String name, String phone) {
        JSONArray a = load(c);
        try {
            JSONObject o = new JSONObject();
            o.put("t", target).put("n", name).put("k", ClientStore.key(phone)).put("at", System.currentTimeMillis()).put("r", 0)
                    .put("seen", new JSONArray());
            a.put(o);
        } catch (Exception ignored) { Err.log(ignored); }
        save(c, a);
    }

    /** Adds a line to the ticket's notes / the task's notes. */
    static void log(Context c, String target, String line) {
        try {
            long id = Long.parseLong(target.substring(2));
            if (target.startsWith("t:")) {
                TicketDb.get(c).addNote(id, line);
            } else {
                Tasks.Task t = Tasks.load(c, id);
                if (t == null) return;
                String stamp = new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(new java.util.Date());
                t.notes = (t.notes.isEmpty() ? "" : t.notes + "\n") + stamp + "  " + line;
                Tasks.save(c, t);
            }
        } catch (Exception ignored) { Err.log(ignored); }
    }

    // ------------------------------------------------------------------ the answer

    /** A WhatsApp message from someone we asked: attach it to the ticket / task. */
    static String fromWhatsApp(Context c, Notification n, String title) {
        Bundle ex = n.extras;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return null;
        if (ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return null;
        JSONArray all = load(c);
        String sender = title;
        CharSequence tx = ex.getCharSequence(Notification.EXTRA_TEXT);
        String text = tx == null ? "" : tx.toString();
        Parcelable[] msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            Bundle last = (Bundle) msgs[msgs.length - 1];
            CharSequence t = last.getCharSequence("text");
            if (t != null) text = t.toString();
            CharSequence s = last.getCharSequence("sender");
            if (s != null && s.length() > 0) sender = s.toString();
        }
        text = text.trim();
        String name = Outsource.clean(sender);
        if (text.isEmpty() || name.isEmpty()) return null;

        List<String> keys = new ArrayList<>();
        if (name.replaceAll("[^0-9]", "").length() >= 8) keys.add(ClientStore.key(name));
        try {
            for (String p : PhoneContacts.numbersForName(c, name)) keys.add(ClientStore.key(p));
        } catch (Exception ignored) { Err.log(ignored); }

        long now = System.currentTimeMillis();
        JSONObject hit = null;
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            if (o == null || !live(o, now)) continue;
            boolean byName = o.optString("n").equalsIgnoreCase(name);
            String k = o.optString("k");
            boolean byPhone = k.length() >= 7 && keys.contains(k);
            if ((byName || byPhone) && (hit == null || o.optLong("at") > hit.optLong("at"))) hit = o;
        }
        if (hit == null) return tagged(c, name, text);

        // WhatsApp shows the same message again when the notification is updated.
        String h = Integer.toHexString(text.hashCode());
        JSONArray seen = hit.optJSONArray("seen");
        if (seen == null) seen = new JSONArray();
        for (int i = 0; i < seen.length(); i++) if (h.equals(seen.optString(i))) return T.t("\u05EA\u05E9\u05D5\u05D1\u05D4 \u05DC\u05E9\u05D0\u05DC\u05D4 (\u05DB\u05D1\u05E8 \u05E0\u05E8\u05E9\u05DE\u05D4)");
        seen.put(h);
        try {
            hit.put("seen", seen);
            if (hit.optLong("r", 0) == 0) hit.put("r", now);
        } catch (Exception ignored) { Err.log(ignored); }
        save(c, all);

        String target = hit.optString("t");
        String who = hit.optString("n").isEmpty() ? name : hit.optString("n");
        VoiceReplyActivity.remember(c, hit.optString("k"), n);   // for answering by voice from this chat
        log(c, target, "\uD83D\uDCAC " + who + T.t(" \u05E2\u05E0\u05D4: ") + text + media(text));
        ClientDetails.onReply(c, target, text);   // ID / address / \u2026 asked for: into the client card
        lastChat(c, target, who);
        notifyAnswer(c, target, who, text);
        return T.t("\u05EA\u05E9\u05D5\u05D1\u05D4 \u05DC\u05E9\u05D0\u05DC\u05D4 \u05DE") + who + " \u2192 " + (target.startsWith("t:") ? T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + target.substring(2) : T.t("\u05DE\u05E9\u05D9\u05DE\u05D4"));
    }

    /** A WhatsApp message that names a ticket / task ("#T12", "[#K19]", "\u05E7\u05E8\u05D9\u05D0\u05D4 #12"): into its history. */
    private static String tagged(Context c, String who, String text) {
        String target = MailReplies.target(text.replaceAll("(?i)#([TK])(\\d+)", "[#$1$2]"));
        if (target == null) return null;
        long id = Long.parseLong(target.substring(2));
        if (target.startsWith("t:") ? TicketDb.get(c).load(id) == null : Tasks.load(c, id) == null) return null;
        String h = "tag" + Integer.toHexString((who + text).hashCode());
        android.content.SharedPreferences sp = CallLogger.prefs(c);
        if (sp.getString("wa_tag_seen", "").contains(h)) return null;
        String seen = sp.getString("wa_tag_seen", "");
        sp.edit().putString("wa_tag_seen", (seen.length() > 3000 ? seen.substring(seen.length() - 3000) : seen) + " " + h).apply();
        log(c, target, "\uD83D\uDCAC " + who + T.t(" \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4: ") + text);
        lastChat(c, target, who);
        notifyAnswer(c, target, who, text);
        return T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DE") + who + " \u2192 " + (target.startsWith("t:") ? T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + id : T.t("\u05DE\u05E9\u05D9\u05DE\u05D4"));
    }

    /** A photo / file in WhatsApp shows only as "\uD83D\uDCF7 Photo" in the notification: how to bring the file. */
    private static String media(String text) {
        String l = text.toLowerCase(java.util.Locale.ROOT);
        boolean m = l.contains("\uD83D\uDCF7") || l.contains("\uD83D\uDCC4") || l.contains("\uD83C\uDFA5") || l.contains("photo") || l.contains("document")
                || l.contains("\u05EA\u05DE\u05D5\u05E0\u05D4") || l.contains("\u05DE\u05E1\u05DE\u05DA") || l.contains("\u05E1\u05E8\u05D8\u05D5\u05DF") || l.contains("video");
        return m ? "\n" + T.t("(\u05E7\u05D5\u05D1\u05E5 \u2013 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4: \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u05E2\u05DC\u05D9\u05D5 \u2190 \u05E9\u05EA\u05E3 \u2190 \"\u05E6\u05E8\u05E3 \u05DC\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA\" \u2013 \u05D9\u05D5\u05E6\u05E2 \u05DC\u05E6\u05E8\u05E3 \u05DC\u05DB\u05D0\u05DF)") : "";
    }

    /** The ticket / task of the last WhatsApp message linked \u2013 a file shared from WhatsApp soon after goes there. */
    static void lastChat(Context c, String target, String who) {
        CallLogger.prefs(c).edit().putString("wa_last_t", target).putString("wa_last_n", who).putLong("wa_last_at", System.currentTimeMillis()).apply();
    }

    /** The target of a WhatsApp conversation linked in the last hour, or null. */
    static String recentChat(Context c) {
        android.content.SharedPreferences sp = CallLogger.prefs(c);
        return System.currentTimeMillis() - sp.getLong("wa_last_at", 0) < 60 * 60_000L ? sp.getString("wa_last_t", null) : null;
    }

    private static void notifyAnswer(Context c, String target, String who, String text) {
        Speak.reply(c, target, who, text);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, T.t("\u05EA\u05E9\u05D5\u05D1\u05D5\u05EA \u05DC\u05E9\u05D0\u05DC\u05D5\u05EA"), NotificationManager.IMPORTANCE_DEFAULT));
        long id = Long.parseLong(target.substring(2));
        Intent open = target.startsWith("t:")
                ? new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, id)
                : new Intent(c, TasksActivity.class).putExtra(Tasks.EXTRA_ID, id);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int nid = 680000 + (int) (id % 100000) + (target.startsWith("t:") ? 0 : 50000);
        String where = target.startsWith("t:") ? T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + id : T.t("\u05DE\u05E9\u05D9\u05DE\u05D4");
        Notification.Builder b = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle("\uD83D\uDCAC " + who + T.t(" \u05E2\u05E0\u05D4") + " \u00B7 " + where)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text + "\n" + T.t("\u05E0\u05E9\u05DE\u05E8 \u05D1") + where))
                .setContentIntent(PendingIntent.getActivity(c, nid, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .addAction(0, "\uD83D\uDD0A " + T.t("\u05D4\u05E7\u05E8\u05D0 \u05D5\u05D4\u05E9\u05D1 \u05D1\u05E7\u05D5\u05DC"), PendingIntent.getActivity(c, 880000 + nid % 100000, VoiceReplyActivity.intent(c),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true);
        nm.notify(nid, Car.build(c, b, nid, who + T.t(" \u05E2\u05E0\u05D4"), text, target));
    }
}
