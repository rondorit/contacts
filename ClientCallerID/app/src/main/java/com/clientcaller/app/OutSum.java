package com.clientcaller.app;

import android.app.Activity;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The text that goes OUT about a ticket (provider, share, extra contact): the relevant details and a short AI
 *  summary written for an outside reader \u2013 never the internal log (bot, templates, statuses, "sent by e-mail"). */
final class OutSum {
    private OutSum() { }

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("out_sum", 0); }

    private static String hash(TicketDb.Ticket t, List<String> es) {
        StringBuilder b = new StringBuilder("v2").append(t.title).append('\u0001').append(t.description);
        for (String e : es) b.append('\u0001').append(e);
        return Integer.toHexString(b.toString().hashCode());
    }

    private static List<String> log(Context c, TicketDb.Ticket t) {
        List<String> es = new java.util.ArrayList<>();
        for (TicketDb.Note n : TicketDb.get(c).notes(t.id)) es.add(n.text);
        return es;
    }

    /** Details + the AI lines when they are up to date with the ticket; otherwise the details alone. */
    static String text(Context c, TicketDb.Ticket t) {
        String d = Outsource.details(c, t);
        String ai = fresh(c, t);
        return ai.isEmpty() ? d : d + "\n\n" + ai;
    }

    private static String fresh(Context c, TicketDb.Ticket t) {
        try {
            JSONObject o = new JSONObject(p(c).getString("t" + t.id, "{}"));
            if (hash(t, log(c, t)).equals(o.optString("h"))) return o.optString("text");
        } catch (Exception ignored) { Err.log(ignored); }
        return "";
    }

    /** Makes sure the AI lines are fresh (asks the AI when the ticket changed), then gives the full text. Max ~20 s. */
    static void ready(final Activity a, final TicketDb.Ticket t, final java.util.function.Consumer<String> done) {
        if (!fresh(a, t).isEmpty() || !Sync.on() || Cloud.user() == null || t.id <= 0) { done.accept(text(a, t)); return; }
        final List<String> es = log(a, t);
        final String h = hash(t, es);
        JSONArray arr = new JSONArray();
        int total = 0;
        for (int i = es.size() - 1; i >= 0 && total < 9000; i--) { String e = es.get(i); e = e.length() > 600 ? e.substring(0, 600) : e; total += e.length() + 4; arr.put(e); }
        JSONArray inOrder = new JSONArray();
        for (int i = arr.length() - 1; i >= 0; i--) inOrder.put(arr.opt(i));
        String about = "#" + t.id + " | " + t.title + (t.description.isEmpty() ? "" : " | " + t.description) + (t.equipment.isEmpty() ? "" : " | " + t.equipment);
        Map<String, Object> m = new HashMap<>();
        m.put("kind", "outsum");
        m.put("text", about.length() > 1000 ? about.substring(0, 1000) : about);
        m.put("cands", inOrder.toString());
        m.put("by", Cloud.user().getUid());
        m.put("at", System.currentTimeMillis());
        final ProgressDialog pd = new ProgressDialog(a);
        pd.setMessage(T.t("\u05DE\u05DB\u05D9\u05DF \u05E1\u05D9\u05DB\u05D5\u05DD \u05E7\u05E6\u05E8 \u05DC\u05E9\u05DC\u05D9\u05D7\u05D4\u2026"));
        pd.setCancelable(false);
        pd.show();
        final boolean[] over = {false};
        final android.os.Handler hd = new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable finish = () -> {
            if (over[0]) return;
            over[0] = true;
            try { pd.dismiss(); } catch (Exception ignored) { Err.log(ignored); }
            if (!a.isFinishing()) done.accept(text(a, t));
        };
        hd.postDelayed(finish, 20000);
        Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
            final com.google.firebase.firestore.ListenerRegistration[] reg = new com.google.firebase.firestore.ListenerRegistration[1];
            reg[0] = ref.addSnapshotListener((d, err) -> {
                if (d == null || d.getString("status") == null) return;
                if (reg[0] != null) reg[0].remove();
                if ("done".equals(d.getString("status"))) try {
                    String tx = new JSONObject(String.valueOf(d.getString("sumJson"))).optString("text").trim();
                    if (!tx.isEmpty()) p(a).edit().putString("t" + t.id, new JSONObject().put("h", h).put("text", tx).toString()).apply();
                } catch (Exception ignored) { Err.log(ignored); }
                hd.post(finish);
            });
        }).addOnFailureListener(x -> hd.post(finish));
    }
}
