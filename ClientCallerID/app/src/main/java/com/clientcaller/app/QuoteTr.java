package com.clientcaller.app;

import android.app.Activity;
import android.app.ProgressDialog;
import android.content.Context;
import android.widget.Toast;

import com.google.firebase.firestore.ListenerRegistration;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A quote's own content (title, line names, notes, the client's name, the issuer's details) in the client's language.
 * The app's fixed labels are translated by T; what the user typed is translated once by the AI (server,
 * aiReq kind "translate") and kept on the phone per quote and language, until the Hebrew text changes.
 */
final class QuoteTr {
    private QuoteTr() { }

    private static final int[] ISS = {0, 1, 2};   // issuer fields to translate: name, title, organisation (not phone / e-mail / tax id)

    private static String key(QuoteDb.Quote q, String lang) { return "qtr_" + q.id + "_" + lang; }

    /** The Hebrew texts, in a fixed order: title, notes, client, issuer fields, then each line. */
    private static List<String> sources(Context c, QuoteDb.Quote q) {
        List<String> s = new ArrayList<>();
        s.add(q.title);
        s.add(q.notes);
        s.add(q.clientName);
        Issuer.Profile p = Issuer.forQuote(c, q);
        for (int i : ISS) s.add(p.v[i]);
        for (QuoteDb.Line l : q.lines) s.add(l.name);
        return s;
    }

    private static boolean hebrew(String s) {
        for (int i = 0; i < s.length(); i++) { char ch = s.charAt(i); if (ch >= 0x0590 && ch <= 0x05FF) return true; }
        return false;
    }

    private static String hash(List<String> s) { return String.valueOf(String.join("\u0001", s).hashCode()); }

    /** The kept translation for this quote and language, if it matches the current Hebrew texts. */
    private static JSONArray cached(Context c, QuoteDb.Quote q, String lang, List<String> src) {
        try {
            JSONObject o = new JSONObject(CallLogger.prefs(c).getString(key(q, lang), "{}"));
            JSONArray a = o.optJSONArray("t");
            if (a != null && hash(src).equals(o.optString("h")) && a.length() == src.size()) return a;
        } catch (Exception ignored) { Err.log(ignored); }
        return null;
    }

    private static boolean needs(String lang) { return lang != null && !"he".equals(lang); }

    /** Before a PDF / message in the client's language: translate (once) what is in Hebrew, then go on. */
    static void ensure(final Activity a, final QuoteDb.Quote q, final Runnable then) {
        final String lang = T.ofClient(a, q.clientName, q.clientPhone);
        final List<String> src = sources(a, q);
        boolean any = false;
        for (String s : src) if (hebrew(s)) { any = true; break; }
        if (!needs(lang) || !any || cached(a, q, lang, src) != null) { then.run(); return; }
        if (!(Sync.on() && Modules.on(a, Modules.AI) && Cloud.user() != null)) {
            Toast.makeText(a, T.t("\u05EA\u05E8\u05D2\u05D5\u05DD \u05EA\u05D5\u05DB\u05DF \u05D4\u05D4\u05E6\u05E2\u05D4 (\u05E4\u05E8\u05D9\u05D8\u05D9\u05DD, \u05DB\u05D5\u05EA\u05E8\u05EA, \u05D4\u05E2\u05E8\u05D5\u05EA) \u05D3\u05D5\u05E8\u05E9 AI \u05D1\u05E2\u05E0\u05DF \u05D4\u05E6\u05D5\u05D5\u05EA \u2013 \u05D4\u05DB\u05D5\u05EA\u05E8\u05D5\u05EA \u05D4\u05E7\u05D1\u05D5\u05E2\u05D5\u05EA \u05D9\u05EA\u05D5\u05E8\u05D2\u05DE\u05D5, \u05D4\u05EA\u05D5\u05DB\u05DF \u05D9\u05D9\u05E9\u05D0\u05E8 \u05DB\u05E4\u05D9 \u05E9\u05E0\u05DB\u05EA\u05D1"), Toast.LENGTH_LONG).show();
            then.run();
            return;
        }
        final ProgressDialog pd = new ProgressDialog(a);
        pd.setMessage("\uD83C\uDF10 " + T.t("\u05DE\u05EA\u05E8\u05D2\u05DD \u05D0\u05EA \u05EA\u05D5\u05DB\u05DF \u05D4\u05D4\u05E6\u05E2\u05D4 \u05DC") + T.label(lang) + "\u2026");
        pd.setCancelable(false);
        pd.show();
        try {
            JSONObject payload = new JSONObject().put("to", lang).put("texts", new JSONArray(src));
            Map<String, Object> m = new HashMap<>();
            m.put("text", "translate");
            m.put("q", payload.toString());
            m.put("kind", "translate");
            m.put("lang", lang);
            m.put("by", Cloud.user().getUid());
            m.put("at", System.currentTimeMillis());
            final ListenerRegistration[] reg = new ListenerRegistration[1];
            Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> reg[0] = ref.addSnapshotListener((d, e) -> {
                if (d == null || d.getString("status") == null) return;
                if (reg[0] != null) reg[0].remove();
                try { pd.dismiss(); } catch (Exception ignored) { Err.log(ignored); }
                String json = d.getString("translatedJson");
                try {
                    JSONArray t = json == null ? null : new JSONArray(json);
                    if (t != null && t.length() == src.size()) {
                        JSONObject keep = new JSONObject().put("h", hash(src)).put("t", t);
                        Double ci = d.getDouble("costIls");
                        if (ci != null) keep.put("costIls", ci);
                        CallLogger.prefs(a).edit().putString(key(q, lang), keep.toString()).apply();
                        if (ci != null) Toast.makeText(a, "\uD83C\uDF10 " + T.t("\u05EA\u05D5\u05E8\u05D2\u05DD") + " \u00B7 \uD83D\uDCB8 \u20AA" + String.format(java.util.Locale.ROOT, "%.2f", ci), Toast.LENGTH_SHORT).show();
                    } else Toast.makeText(a, T.t("\u05D4\u05EA\u05E8\u05D2\u05D5\u05DD \u05E0\u05DB\u05E9\u05DC \u2013 \u05E0\u05E9\u05DC\u05D7 \u05DB\u05E4\u05D9 \u05E9\u05E0\u05DB\u05EA\u05D1"), Toast.LENGTH_LONG).show();
                } catch (Exception x) {
                    Toast.makeText(a, T.t("\u05D4\u05EA\u05E8\u05D2\u05D5\u05DD \u05E0\u05DB\u05E9\u05DC \u2013 \u05E0\u05E9\u05DC\u05D7 \u05DB\u05E4\u05D9 \u05E9\u05E0\u05DB\u05EA\u05D1"), Toast.LENGTH_LONG).show();
                }
                then.run();
            })).addOnFailureListener(e -> {
                try { pd.dismiss(); } catch (Exception ignored) { Err.log(ignored); }
                Toast.makeText(a, T.t("\u05D4\u05EA\u05E8\u05D2\u05D5\u05DD \u05E0\u05DB\u05E9\u05DC \u2013 \u05E0\u05E9\u05DC\u05D7 \u05DB\u05E4\u05D9 \u05E9\u05E0\u05DB\u05EA\u05D1"), Toast.LENGTH_LONG).show();
                then.run();
            });
        } catch (Exception e) {
            try { pd.dismiss(); } catch (Exception ignored) { Err.log(ignored); }
            then.run();
        }
    }

    /** The quote with its content in the language now being built (T.current()); the quote itself if none is kept. */
    static QuoteDb.Quote apply(Context c, QuoteDb.Quote q) {
        String lang = T.current();
        if (!needs(lang)) return q;
        List<String> src = sources(c, q);
        JSONArray t = cached(c, q, lang, src);
        if (t == null) return q;
        QuoteDb.Quote x = new QuoteDb.Quote();
        x.id = q.id; x.ticketId = q.ticketId; x.created = q.created; x.updated = q.updated; x.followupAt = q.followupAt;
        x.clientPhone = q.clientPhone; x.clientEmail = q.clientEmail; x.status = q.status; x.issuer = q.issuer;
        x.validDays = q.validDays; x.discountPct = q.discountPct;
        x.issuerOverride = issuer(c, q);
        x.title = pick(t, 0, q.title);
        x.notes = pick(t, 1, q.notes);
        x.clientName = pick(t, 2, q.clientName);
        int base = 3 + ISS.length;
        for (int i = 0; i < q.lines.size(); i++) {
            QuoteDb.Line l = q.lines.get(i), y = new QuoteDb.Line();
            y.name = pick(t, base + i, l.name);
            y.qty = l.qty;
            y.price = l.price;
            x.lines.add(y);
        }
        return x;
    }

    /** The issuer's details in the language now being built. */
    static Issuer.Profile issuer(Context c, QuoteDb.Quote q) {
        Issuer.Profile p = Issuer.forQuote(c, q);
        String lang = T.current();
        if (!needs(lang)) return p;
        JSONArray t = cached(c, q, lang, sources(c, q));
        if (t == null) return p;
        Issuer.Profile x = new Issuer.Profile();
        x.id = p.id;
        System.arraycopy(p.v, 0, x.v, 0, p.v.length);
        for (int k = 0; k < ISS.length; k++) x.v[ISS[k]] = pick(t, 3 + k, p.v[ISS[k]]);
        return x;
    }

    private static String pick(JSONArray t, int i, String dflt) {
        String s = t.optString(i, "");
        return s.trim().isEmpty() ? dflt : s;
    }
}
