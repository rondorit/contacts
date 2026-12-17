package com.clientcaller.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * A request that came from a bot ("add a streamer"): the AI picks the matching template for the outsourcing provider
 * (e.g. "replace a decoder with a streamer"), fills what the client said, and the manager only approves and sends.
 */
final class TplSuggest {
    private TplSuggest() { }

    static final String EXTRA = "tplsug";
    private static SharedPreferences sp(Context c) { return CallLogger.prefs(c); }

    /** The prepared request for this ticket, or null. */
    static JSONObject get(Context c, long tid) {
        try {
            String s = sp(c).getString("tplsug_" + tid, "");
            return s.isEmpty() ? null : new JSONObject(s);
        } catch (Exception e) { return null; }
    }

    /** Why the last check found no template (the AI's short reason), or "". */
    static String lastNo(Context c) { return sp(c).getString("tplsug_no", ""); }

    static void clear(Context c, long tid) { sp(c).edit().remove("tplsug_" + tid).apply(); }

    /** Removed as not relevant: automatic checks (bot messages) don't prepare it again; the manual button still can. */
    static void keepDropped(Context c, long tid) { sp(c).edit().putBoolean("tpldrop_" + tid, true).apply(); }

    /** In the background; {@code done} (may be null) gets whether something was prepared. */
    static void check(final Context c0, final long tid, final boolean notify, final java.util.function.Consumer<Boolean> done) {
        final Context c = c0.getApplicationContext();
        new Thread(() -> {
            boolean ok = false;
            try { ok = run(c, tid, notify); } catch (Exception ignored) { Err.log(ignored); }
            if (done != null) done.accept(ok);
        }).start();
    }

    private static boolean run(Context c, long tid, boolean notify) throws Exception {
        if (!Sync.on() || Cloud.user() == null) return false;
        TicketDb.Ticket t = TicketDb.get(c).load(tid);
        if (t == null) return false;
        if (notify && sp(c).getBoolean("tpldrop_" + tid, false)) return false;
        JSONArray tp = new JSONArray();
        int size = 0;
        java.util.List<String> own = Templates.ofProvider(c, t.provider);   // the ticket's provider: only its default templates
        for (Templates.Tpl x : Templates.list(c)) {
            if (Templates.SUMMARY_TEMPLATE.equals(x.name)) continue;
            if (!own.isEmpty() && !own.contains(x.name)) continue;
            JSONObject o = new JSONObject().put("n", x.name).put("s", x.subject).put("b", x.body.length() > 1500 ? x.body.substring(0, 1500) : x.body);
            size += o.toString().length();
            if (size > 10500) break;
            tp.put(o);
        }
        if (tp.length() == 0) return false;
        JSONArray pv = new JSONArray();
        for (TicketDb.Provider p : TicketDb.get(c).providers()) pv.put(p.name);
        String text = (t.title + "\n" + (t.description.length() > 400 ? t.description.substring(0, 400) : t.description)).trim();
        StringBuilder said = new StringBuilder();   // what the client wrote since (WhatsApp notes), so the AI can fill the blanks
        for (TicketDb.Note n : TicketDb.get(c).notes(tid)) if (n.text.contains("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4") || n.text.startsWith("\uD83D\uDCAC") || n.text.startsWith("\uD83C\uDFA4")) said.append(n.text.replace('\n', ' ')).append('\n');
        if (said.length() > 0) {
            String tail = said.length() > 900 - text.length() ? said.substring(Math.max(0, said.length() - Math.max(0, 900 - text.length()))) : said.toString();
            text = text + "\n" + "\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7:" + "\n" + tail;
        }
        Map<String, Object> q = new HashMap<>();
        q.put("kind", "tplpick");
        q.put("text", text.length() > 1000 ? text.substring(0, 1000) : text);
        q.put("cands", tp.toString());
        String pvs = pv.toString();
        q.put("items", pvs.length() > 8000 ? "[]" : pvs);
        q.put("by", Cloud.user().getUid());
        q.put("at", System.currentTimeMillis());
        DocumentReference ref = Tasks.await(Cloud.col("aiReq").add(q), 1, TimeUnit.MINUTES);
        long t0 = System.currentTimeMillis();
        String js = null;
        while (System.currentTimeMillis() - t0 < 2 * 60_000L) {
            Thread.sleep(2000);
            DocumentSnapshot d = Tasks.await(ref.get(), 1, TimeUnit.MINUTES);
            String st = d.getString("status");
            if ("done".equals(st)) { js = d.getString("tplJson"); break; }
            if ("error".equals(st)) return false;
        }
        if (js == null) return false;
        JSONObject r = new JSONObject(js);
        if (r.optString("name").isEmpty()) { sp(c).edit().putString("tplsug_no", r.optString("why")).apply(); return false; }
        java.util.List<String> miss = Templates.missing(c, t, r.optString("subject") + "\n" + r.optString("body"));
        JSONArray ask = new JSONArray();
        for (String m : miss) ask.put(m);
        r.put("ask", ask);
        boolean asked = sp(c).getBoolean("tplask_" + tid, false);   // the client is asked once per ticket
        if (!miss.isEmpty() && !asked && Sync.on() && ClientStore.mobile(t.clientPhone)) {
            String to = r.optString("provider");
            QuickTicketActivity.askClient(c, tid, miss, T.t("\u05E9\u05DC\u05D5\u05DD! \u05DB\u05D3\u05D9 \u05DC\u05D4\u05E9\u05DC\u05D9\u05DD \u05D0\u05EA \u05D4\u05D1\u05E7\u05E9\u05D4") + (to.isEmpty() ? "" : T.t(" \u05DC") + to) + T.t(" (\u05E7\u05E8\u05D9\u05D0\u05D4 #") + tid + T.t("), \u05E0\u05E9\u05DE\u05D7 \u05E9\u05EA\u05E9\u05DC\u05D7\u05D5 \u05DB\u05D0\u05DF:"));
            r.put("asked", true);
            sp(c).edit().putBoolean("tplask_" + tid, true).apply();
            TicketDb.get(c).addNote(tid, "\uD83E\uDD16 " + T.t("\u05D4\u05D1\u05D5\u05D8 \u05D1\u05D9\u05E7\u05E9 \u05DE\u05D4\u05DC\u05E7\u05D5\u05D7 \u05DC\u05D4\u05E9\u05DC\u05D9\u05DD: ") + String.join(", ", miss));
        } else if (asked) r.put("asked", true);
        if (!t.provider.isEmpty()) r.put("provider", t.provider);
        else if (r.optString("provider").isEmpty()) r.put("provider", Templates.providerOf(c, r.optString("name")));
        sp(c).edit().putString("tplsug_" + tid, r.toString()).apply();
        String to = r.optString("provider");
        TicketDb.get(c).addNote(tid, "\uD83D\uDCDD " + T.t("\u05D4\u05D5\u05DB\u05E0\u05D4 \u05D1\u05E7\u05E9\u05D4 \u05DC\u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u05DC\u05E4\u05D9 \u05D4\u05EA\u05D1\u05E0\u05D9\u05EA \"") + r.optString("name") + "\""
                + (to.isEmpty() ? "" : T.t(" \u05DC") + to) + T.t(" \u2013 \u05DE\u05DE\u05EA\u05D9\u05E0\u05D4 \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8\u05DA.") + (r.optString("why").isEmpty() ? "" : "\n" + r.optString("why")));
        if (notify) {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("wa_bot", T.t("\u05D1\u05D5\u05D8 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), NotificationManager.IMPORTANCE_DEFAULT));
            Intent open = new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, tid).putExtra(EXTRA, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            int nid = 840000 + (int) (tid % 10000);
            String body = "#" + tid + " " + t.clientName + ": " + r.optString("name") + (to.isEmpty() ? "" : " \u2192 " + to);
            nm.notify(nid, new Notification.Builder(c, "wa_bot").setSmallIcon(android.R.drawable.ic_menu_send)
                    .setContentTitle("\uD83D\uDCDD " + T.t("\u05D1\u05E7\u05E9\u05D4 \u05DE\u05D5\u05DB\u05E0\u05D4 \u05DC\u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u2013 \u05DC\u05D0\u05E9\u05E8 \u05D5\u05DC\u05E9\u05DC\u05D5\u05D7?")).setContentText(body)
                    .setStyle(new Notification.BigTextStyle().bigText(body + (r.optString("why").isEmpty() ? "" : "\n" + r.optString("why"))))
                    .setContentIntent(PendingIntent.getActivity(c, nid, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                    .setAutoCancel(true).build());
        }
        return true;
    }

    /** Missing details as one line ("\u05D7\u05E1\u05E8: \u2026"), or "". */
    static String missing(JSONObject r) {
        JSONArray m = r.optJSONArray("missing");
        if (m == null || m.length() == 0) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < m.length(); i++) b.append(i == 0 ? "" : ", ").append(m.optString(i));
        return T.t("\u05D7\u05E1\u05E8: ") + b;
    }

    static boolean has(Context c, List<Long> ids) { for (long id : ids) if (get(c, id) != null) return true; return false; }
}
