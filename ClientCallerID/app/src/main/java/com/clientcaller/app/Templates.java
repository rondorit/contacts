package com.clientcaller.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Message templates for outsourcing providers, with {fields} filled from the ticket and the Excel row. */
final class Templates {
    private static final String KEY = "templates";

    static final class Tpl {
        String name = "", subject = "", body = "";
    }

    /** Fields taken from the ticket. */
    static final String[] TICKET_FIELDS = {
            "{\u05DE\u05E1\u05E4\u05E8 \u05E7\u05E8\u05D9\u05D0\u05D4}", "{\u05DC\u05E7\u05D5\u05D7}", "{\u05D8\u05DC\u05E4\u05D5\u05DF}", "{\u05E0\u05D5\u05E9\u05D0}", "{\u05EA\u05D9\u05D0\u05D5\u05E8}", "{\u05E6\u05D9\u05D5\u05D3}", "{MAC}",
            "{\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4}", "{\u05D3\u05D7\u05D9\u05E4\u05D5\u05EA}", "{\u05E1\u05D8\u05D8\u05D5\u05E1}", "{\u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA}", "{\u05E4\u05E8\u05D8\u05D9 \u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5}",
            "{\u05DE\u05E2\u05E7\u05D1}", "{\u05EA\u05D0\u05E8\u05D9\u05DA \u05E4\u05EA\u05D9\u05D7\u05D4}", "{\u05D4\u05D9\u05D5\u05DD}", "{\u05D4\u05E2\u05E8\u05D5\u05EA}", "{\u05E1\u05D9\u05DB\u05D5\u05DD \u05D8\u05D9\u05E4\u05D5\u05DC}", "{\u05E7\u05D5 \u05D8\u05DC\u05E4\u05D5\u05DF}"};

    private Templates() { }

    private static final String SEEDED = "templates_seed_1";

    /** Built-in templates added once (the user can edit or delete them). */
    private static List<Tpl> builtIn() {
        List<Tpl> out = new ArrayList<>();
        Tpl t = new Tpl();
        t.name = T.t("\u05D4\u05D7\u05DC\u05E4\u05EA \u05DE\u05DE\u05D9\u05E8 \u05D1\u05E1\u05D8\u05E8\u05D9\u05DE\u05E8");
        t.subject = T.t("\u05D1\u05E7\u05E9\u05EA \u05DC\u05E7\u05D5\u05D7 \u05DC\u05D4\u05D7\u05DC\u05E4\u05EA \u05DE\u05DE\u05D9\u05E8 \u05D1\u05E1\u05D8\u05E8\u05D9\u05DE\u05E8 - {\u05DC\u05E7\u05D5\u05D7} - \u05D0\u05EA\u05E8 {\u05D0\u05EA\u05E8}");
        t.body = T.t("\u05E9\u05DC\u05D5\u05DD \u05E8\u05D1.\n\u05DC\u05D4\u05DC\u05DF, \u05D1\u05E7\u05E9\u05EA \u05DC\u05E7\u05D5\u05D7 \u05DC\u05D4\u05D7\u05DC\u05E4\u05EA \u05DE\u05DE\u05D9\u05E8 \u05D1\u05E1\u05D8\u05E8\u05D9\u05DE\u05E8\n\n\u05E9\u05DD: {\u05DC\u05E7\u05D5\u05D7}\n\u05DE\u05E1\u05E4\u05E8 \u05D0\u05EA\u05E8: {\u05D0\u05EA\u05E8}\n\u05D8\u05DC\u05E4\u05D5\u05DF: {\u05D8\u05DC\u05E4\u05D5\u05DF}\n\n\u05DE\u05E1\u05E4\u05E8\u05D9 \u05D4\u05DB\u05E8\u05D8\u05D9\u05E1\u05D9\u05DD \u05D1\u05DE\u05DE\u05D9\u05E8\u05D9\u05DD \u05D4\u05E7\u05D9\u05D9\u05DE\u05D9\u05DD:\n1. 0002-\n2. 0002-\n3. \n\n\u05E1\u05D4\"\u05DB, \u05D4\u05D7\u05DC\u05E4\u05EA ___ \u05DE\u05DE\u05D9\u05E8\u05D9\u05DD \u05D1\u05E1\u05D8\u05E8\u05D9\u05DE\u05E8\u05D9\u05DD, \u05DB\u05D5\u05DC\u05DC \u05D9\u05E6\u05D9\u05E8\u05EA/\u05E2\u05D3\u05DB\u05D5\u05DF \u05D4\u05DE\u05E0\u05D5\u05D9 \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4.\n\n[\u05D0\u05DD \u05D9\u05E9 \u05E6\u05D9\u05D5\u05D3 \u05E0\u05D5\u05E1\u05E3 \u05DC\u05D1\u05D9\u05D8\u05D5\u05DC: \u05E0\u05D0 \u05DC\u05D1\u05D8\u05DC \u05D2\u05DD \u05DE\u05DE\u05D9\u05E8/\u05E6\u05D9\u05D5\u05D3 \u05DE\u05E1\u05E4\u05E8 ______].\n\n\u05DC\u05EA\u05D0\u05DD \u05D1\u05D1\u05E7\u05E9\u05D4 \u05D0\u05EA \u05D4\u05D4\u05D7\u05DC\u05E4\u05D4/\u05D4\u05D0\u05D9\u05E1\u05D5\u05E3 \u05E2\u05DD \u05E9\u05DC\u05D9\u05D7 \u05D9\u05E9\u05D9\u05E8\u05D5\u05EA \u05DE\u05D5\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E0\u05D9\u05D9\u05D3 \u05E9\u05DC\u05D5.\n\n\u05D1\u05D1\u05E8\u05DB\u05D4 \u05D5\u05EA\u05D5\u05D3\u05D4,\n\u05E8\u05D5\u05DF \u05E1\u05D5\u05DC\u05D5\u05DE\u05D5\u05DF\n\u05DE\u05E0\u05D4\u05DC \u05EA\u05E9\u05EA\u05D9\u05D5\u05EA \u05DE\u05D7\u05E9\u05D5\u05D1 \u05D5\u05EA\u05E7\u05E9\u05D5\u05E8\u05EA\n\u05E7.\u05DE\u05E6\u05E8");
        out.add(t);
        t = new Tpl();
        t.name = T.t("\u05DE\u05E0\u05D5\u05D9 \u05D7\u05D3\u05E9");
        t.subject = T.t("\u05D1\u05E7\u05E9\u05D4 \u05DC\u05D9\u05E6\u05D9\u05E8\u05EA \u05DE\u05E0\u05D5\u05D9 \u05D7\u05D3\u05E9 - {\u05DC\u05E7\u05D5\u05D7}");
        t.body = T.t("\u05E9\u05DC\u05D5\u05DD \u05E8\u05D1.\n\n\u05D0\u05D1\u05E7\u05E9 \u05DC\u05D9\u05E6\u05D5\u05E8 \u05DE\u05E0\u05D5\u05D9 \u05D7\u05D3\u05E9:\n\n\u05E1\u05D5\u05D2 \u05DE\u05E1\u05DC\u05D5\u05DC: \n\u05E9\u05DD: {\u05DC\u05E7\u05D5\u05D7}\n\u05EA\u05E2\u05D5\u05D3\u05EA \u05D6\u05D4\u05D5\u05EA: {\u05D6\u05D4\u05D5\u05EA}\n\u05D8\u05DC\u05E4\u05D5\u05DF: {\u05D8\u05DC\u05E4\u05D5\u05DF}\n\n\u05E0\u05D0 \u05DC\u05D9\u05E6\u05D5\u05E8 \u05D2\u05DD \u05DE\u05E0\u05D5\u05D9 \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E2\u05D1\u05D5\u05E8 ___ \u05D7\u05D9\u05D1\u05D5\u05E8\u05D9\u05DD \u05D1\u05D4\u05EA\u05D0\u05DD \u05DC\u05DE\u05E1\u05DC\u05D5\u05DC.\n\n[\u05D0\u05D9\u05DF \u05E6\u05D5\u05E8\u05DA \u05DC\u05E9\u05DC\u05D5\u05D7 \u05E1\u05D8\u05E8\u05D9\u05DE\u05E8 - \u05D4\u05DC\u05E7\u05D5\u05D7 \u05D9\u05E9\u05EA\u05DE\u05E9 \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 / \u05E0\u05D0 \u05DC\u05E9\u05D9\u05D9\u05DA \u05E1\u05D8\u05E8\u05D9\u05DE\u05E8 \u05DE\u05E1\u05E4\u05E8 ______].\n\n\u05D1\u05D1\u05E8\u05DB\u05D4 \u05D5\u05EA\u05D5\u05D3\u05D4,\n\u05E8\u05D5\u05DF \u05E1\u05D5\u05DC\u05D5\u05DE\u05D5\u05DF - \u05DE\u05E0\u05D4\u05DC \u05EA\u05E9\u05EA\u05D9\u05D5\u05EA \u05DE\u05D7\u05E9\u05D5\u05D1 \u05D5\u05EA\u05E7\u05E9\u05D5\u05E8\u05EA\n\u05E7\u05D9\u05D1\u05D5\u05E5 \u05DE\u05E6\u05E8");
        out.add(t);
        t = new Tpl();
        t.name = T.t("\u05E9\u05D9\u05E0\u05D5\u05D9 \u05DE\u05E1\u05DC\u05D5\u05DC \u05D5\u05E9\u05D9\u05D5\u05DA \u05E1\u05D8\u05E8\u05D9\u05DE\u05E8");
        t.subject = T.t("\u05E9\u05D9\u05E0\u05D5\u05D9 \u05DE\u05E1\u05DC\u05D5\u05DC \u05D5\u05E9\u05D9\u05D5\u05DA \u05E1\u05D8\u05E8\u05D9\u05DE\u05E8 - {\u05DC\u05E7\u05D5\u05D7} - \u05D0\u05EA\u05E8 {\u05D0\u05EA\u05E8}");
        t.body = T.t("\u05E9\u05DC\u05D5\u05DD \u05E8\u05D1.\n\n\u05DC\u05E7\u05D5\u05D7:\n\u05E9\u05DD: {\u05DC\u05E7\u05D5\u05D7}\n\u05DE\u05E1\u05F3 \u05D0\u05EA\u05E8: {\u05D0\u05EA\u05E8}\n\u05D8\u05DC\u05E4\u05D5\u05DF: {\u05D8\u05DC\u05E4\u05D5\u05DF}\n\n\u05DE\u05D1\u05E7\u05E9 \u05DC\u05E9\u05E0\u05D5\u05EA \u05D0\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7 \u05DC\u05DE\u05E1\u05DC\u05D5\u05DC ___ (\u05D0\u05F3/\u05D1\u05F3/\u05D2\u05F3/\u05D3\u05F3).\n\n\u05D1\u05E0\u05D5\u05E1\u05E3, \u05DC\u05E4\u05EA\u05D5\u05D7 \u05DE\u05E0\u05D5\u05D9 \u05DC\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05D5\u05DC\u05E9\u05D9\u05D9\u05DA \u05D0\u05EA \u05D4\u05E1\u05D8\u05E8\u05D9\u05DE\u05E8 \u05D4\u05D1\u05D0:\n\u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9 \u05E1\u05D8\u05E8\u05D9\u05DE\u05E8: ______\n\n\u05E1\u05D9\u05D3\u05D5\u05E8\u05D9 \u05DE\u05DE\u05D9\u05E8 \u05E7\u05D9\u05D9\u05DD:\n0002-\n\n\u05D1\u05DE\u05D9\u05D3\u05EA \u05D4\u05E6\u05D5\u05E8\u05DA \u05DC\u05EA\u05D0\u05DD \u05D0\u05D9\u05E1\u05D5\u05E3 \u05E9\u05DC \u05D4\u05DE\u05DE\u05D9\u05E8 \u05D4\u05E7\u05D9\u05D9\u05DD \u05DE\u05D5\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7.\n\n\u05EA\u05D5\u05D3\u05D4.\n\u05E8\u05D5\u05DF \u05E1\u05D5\u05DC\u05D5\u05DE\u05D5\u05DF - \u05DE\u05E0\u05D4\u05DC \u05EA\u05E9\u05EA\u05D9\u05D5\u05EA \u05DE\u05D7\u05E9\u05D5\u05D1 \u05D5\u05EA\u05E7\u05E9\u05D5\u05E8\u05EA\n\u05E7\u05D9\u05D1\u05D5\u05E5 \u05DE\u05E6\u05E8");
        out.add(t);
        t = new Tpl();
        t.name = T.t("\u05D1\u05D9\u05D8\u05D5\u05DC \u05DE\u05E0\u05D5\u05D9");
        t.subject = T.t("\u05D1\u05E7\u05E9\u05D4 \u05DC\u05D1\u05D9\u05D8\u05D5\u05DC \u05DE\u05E0\u05D5\u05D9 - {\u05DC\u05E7\u05D5\u05D7} - \u05D0\u05EA\u05E8 {\u05D0\u05EA\u05E8}");
        t.body = T.t("\u05E9\u05DC\u05D5\u05DD \u05E8\u05D1.\n\n\u05D1\u05D1\u05E7\u05E9\u05D4 \u05DC\u05D1\u05D8\u05DC \u05D0\u05EA \u05D4\u05DE\u05E0\u05D5\u05D9 \u05D4\u05D1\u05D0:\n\n\u05E9\u05DD \u05D4\u05DC\u05E7\u05D5\u05D7: {\u05DC\u05E7\u05D5\u05D7}\n\u05DE\u05E1\u05E4\u05E8 \u05D0\u05EA\u05E8 / \u05DE\u05E0\u05D5\u05D9: {\u05D0\u05EA\u05E8}\n\u05DE\u05E1\u05E4\u05E8 \u05DB\u05E8\u05D8\u05D9\u05E1 \u05DE\u05DE\u05D9\u05E8: 0002-\n\n\u05E1\u05D9\u05D1\u05EA \u05D4\u05D1\u05D9\u05D8\u05D5\u05DC: ______ (\u05E2\u05D6\u05D1 \u05D0\u05EA \u05D4\u05E7\u05D9\u05D1\u05D5\u05E5 / \u05D1\u05E7\u05E9\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7 / \u05E1\u05D9\u05D1\u05D4 \u05D0\u05D7\u05E8\u05EA).\n\n\u05D1\u05D1\u05E7\u05E9\u05D4 \u05DC\u05E2\u05D3\u05DB\u05DF \u05DC\u05D0\u05D7\u05E8 \u05D1\u05D9\u05E6\u05D5\u05E2 \u05D4\u05D1\u05D9\u05D8\u05D5\u05DC \u05D5\u05DC\u05EA\u05D0\u05DD \u05D0\u05D9\u05E1\u05D5\u05E3 \u05E6\u05D9\u05D5\u05D3 \u05D1\u05DE\u05D9\u05D3\u05EA \u05D4\u05E6\u05D5\u05E8\u05DA.\n\n\u05EA\u05D5\u05D3\u05D4,\n\u05E8\u05D5\u05DF \u05E1\u05D5\u05DC\u05D5\u05DE\u05D5\u05DF\n\u05DE\u05E0\u05D4\u05DC \u05EA\u05E9\u05EA\u05D9\u05D5\u05EA \u05DE\u05D7\u05E9\u05D5\u05D1 \u05D5\u05EA\u05E7\u05E9\u05D5\u05E8\u05EA\n\u05E7\u05D9\u05D1\u05D5\u05E5 \u05DE\u05E6\u05E8");
        out.add(t);
        t = new Tpl();
        t.name = SUMMARY_TEMPLATE;
        t.subject = T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05D8\u05D9\u05E4\u05D5\u05DC - \u05E7\u05E8\u05D9\u05D0\u05D4 {\u05DE\u05E1\u05E4\u05E8 \u05E7\u05E8\u05D9\u05D0\u05D4}");
        t.body = T.t("\u05E9\u05DC\u05D5\u05DD {\u05DC\u05E7\u05D5\u05D7},\n\u05E7\u05E8\u05D9\u05D0\u05EA \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u05E9\u05DC\u05DA (\u05DE\u05E1' {\u05DE\u05E1\u05E4\u05E8 \u05E7\u05E8\u05D9\u05D0\u05D4}) \u05D1\u05E0\u05D5\u05E9\u05D0 \"{\u05E0\u05D5\u05E9\u05D0}\" \u05D8\u05D5\u05E4\u05DC\u05D4 \u05D5\u05E0\u05E1\u05D2\u05E8\u05D4 \u2705\n\n\u05E1\u05D9\u05DB\u05D5\u05DD \u05D4\u05D8\u05D9\u05E4\u05D5\u05DC:\n{\u05E1\u05D9\u05DB\u05D5\u05DD \u05D8\u05D9\u05E4\u05D5\u05DC}\n\n\u05D0\u05DD \u05D4\u05EA\u05E7\u05DC\u05D4 \u05D7\u05D5\u05D6\u05E8\u05EA, \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E4\u05E0\u05D5\u05EA \u05D0\u05DC\u05D9\u05D9 \u05D1\u05DB\u05DC \u05E2\u05EA.\n\u05D1\u05D1\u05E8\u05DB\u05D4,\n\u05E8\u05D5\u05DF \u05E1\u05D5\u05DC\u05D5\u05DE\u05D5\u05DF\n\u05DE\u05E0\u05D4\u05DC \u05EA\u05E9\u05EA\u05D9\u05D5\u05EA \u05DE\u05D7\u05E9\u05D5\u05D1 \u05D5\u05EA\u05E7\u05E9\u05D5\u05E8\u05EA\n\u05E7\u05D9\u05D1\u05D5\u05E5 \u05DE\u05E6\u05E8");
        out.add(t);
        return out;
    }

    static List<Tpl> list(Context c) {
        List<Tpl> seeds = builtIn();
        List<Tpl> all = null;
        for (int i = 0; i < seeds.size(); i++) {
            String key = i == 0 ? SEEDED : "templates_seed_" + (i + 1);
            if (CallLogger.prefs(c).getBoolean(key, false)) continue;
            if (all == null) all = read(c);
            all.add(Math.min(i, all.size()), seeds.get(i));
            CallLogger.prefs(c).edit().putBoolean(key, true).apply();
        }
        if (all != null) save(c, all);
        // One-time fix: use the real Excel column names for site number and ID.
        if (!CallLogger.prefs(c).getBoolean("templates_fix_1", false)) {
            List<Tpl> fix = read(c);
            for (Tpl t : fix) {
                t.subject = t.subject.replace("{\u05DE\u05E1\u05E4\u05E8 \u05D0\u05EA\u05E8}", T.t("{\u05D0\u05EA\u05E8}")).replace("{\u05EA\u05E2\u05D5\u05D3\u05EA \u05D6\u05D4\u05D5\u05EA}", T.t("{\u05D6\u05D4\u05D5\u05EA}"));
                t.body = t.body.replace("{\u05DE\u05E1\u05E4\u05E8 \u05D0\u05EA\u05E8}", T.t("{\u05D0\u05EA\u05E8}")).replace("{\u05EA\u05E2\u05D5\u05D3\u05EA \u05D6\u05D4\u05D5\u05EA}", T.t("{\u05D6\u05D4\u05D5\u05EA}"));
            }
            save(c, fix);
            CallLogger.prefs(c).edit().putBoolean("templates_fix_1", true).apply();
        }
        return read(c);
    }

    private static List<Tpl> read(Context c) {
        List<Tpl> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(CallLogger.prefs(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Tpl t = new Tpl();
                t.name = o.optString("name");
                t.subject = o.optString("subject");
                t.body = o.optString("body");
                out.add(t);
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return out;
    }

    static void save(Context c, List<Tpl> items) {
        JSONArray a = new JSONArray();
        try {
            for (Tpl t : items) {
                JSONObject o = new JSONObject();
                o.put("name", t.name);
                o.put("subject", t.subject);
                o.put("body", t.body);
                a.put(o);
            }
        } catch (Exception ignored) { Err.log(ignored); }
        CallLogger.prefs(c).edit().putString(KEY, a.toString()).apply();
    }

    /** All fields that can be used: ticket fields, then the Excel column titles. */
    static List<String> allFields(Context c) {
        List<String> out = new ArrayList<>();
        for (String f : TICKET_FIELDS) out.add(f);
        for (String h : Data.get(c).headers) {
            String f = "{" + h + "}";
            if (!out.contains(f)) out.add(f);
        }
        return out;
    }

    /** Fills a template for a client (no ticket): name, phone, today and the Excel columns. */
    static String fillClient(Context c, int row, String text) {
        ClientStore s = Data.get(c);
        TicketDb.Ticket t = new TicketDb.Ticket();
        t.clientName = s.name(row);
        t.clientPhone = s.firstPhone(row);
        t.status = "";
        t.priority = "";
        t.category = "";
        return fill(c, t, text);
    }

    static final String SUMMARY_TEMPLATE = "\u05E1\u05D9\u05DB\u05D5\u05DD \u05D8\u05D9\u05E4\u05D5\u05DC \u05DC\u05DC\u05E7\u05D5\u05D7";

    /** The last note the user wrote (not automatic ones); otherwise the problem description. */
    static String workSummary(TicketDb db, TicketDb.Ticket t) {
        String last = "";
        if (t.id > 0) {
            for (TicketDb.Note n : db.notes(t.id)) {
                String x = n.text.trim();
                if ((x.startsWith("\u05E1\u05D8\u05D8\u05D5\u05E1:") || x.startsWith(T.t("\u05E1\u05D8\u05D8\u05D5\u05E1: ").trim())) || (x.startsWith("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E0\u05E4\u05EA\u05D7\u05D4") || x.startsWith(T.t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E0\u05E4\u05EA\u05D7\u05D4 (").trim())) || (x.startsWith("\u05E0\u05E9\u05DC\u05D7 \u05DC") || x.startsWith(T.t("\u05E0\u05E9\u05DC\u05D7 \u05DC").trim()))
                        || (x.startsWith("\u05E1\u05D9\u05DB\u05D5\u05DD \u05E0\u05E9\u05DC\u05D7") || x.startsWith(T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05E0\u05E9\u05DC\u05D7 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4").trim()))) continue;
                String shared = x.startsWith("\uD83D\uDCC4 \u05D8\u05E7\u05E1\u05D8 \u05DE\u05E9\u05D5\u05EA\u05E3:") ? "\uD83D\uDCC4 \u05D8\u05E7\u05E1\u05D8 \u05DE\u05E9\u05D5\u05EA\u05E3:" : x.startsWith(T.t("\uD83D\uDCC4 \u05D8\u05E7\u05E1\u05D8 \u05DE\u05E9\u05D5\u05EA\u05E3:")) ? T.t("\uD83D\uDCC4 \u05D8\u05E7\u05E1\u05D8 \u05DE\u05E9\u05D5\u05EA\u05E3:") : null;
                last = shared != null ? x.substring(shared.length()).trim() : x;
            }
        }
        if (last.isEmpty()) last = t.description;
        return last.length() > 400 ? last.substring(0, 400) + "\u2026" : last;
    }

    /** The client summary template (built-in text if the user deleted it). */
    static Tpl summaryTemplate(Context c) {
        if (!"he".equals(T.current())) {
            // A client in another language: the user's own template in that language, else the built-in one.
            String nm = SUMMARY_TEMPLATE + " (" + T.current() + ")";
            for (Tpl t : list(c)) if (t.name.equals(nm)) return t;
            List<Tpl> b = builtIn();
            return b.get(b.size() - 1);
        }
        for (Tpl t : list(c)) if (t.name.equals(SUMMARY_TEMPLATE)) return t;
        List<Tpl> b = builtIn();
        return b.get(b.size() - 1);
    }

    /** Replaces the {fields} in text with this ticket's data and the client's Excel row. */
    /**
     * The {\u2026} places of a template that stay empty for this ticket \u2013 what the client should still send:
     * an empty "{}" (named by the words before it), a client-card column with no value, an unknown {name},
     * and the ticket's client-side fields (name, phone, description, equipment, MAC) when empty.
     */
    static List<String> missing(Context c, TicketDb.Ticket t, String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        ClientStore s = Data.get(c);
        int row = s.find(t.clientPhone);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\{([^{}\\n]*)\\}").matcher(text);
        while (m.find()) {
            String name = m.group(1).trim(), label = name;
            boolean empty;
            if (name.isEmpty()) {
                int ls = text.lastIndexOf('\n', m.start()) + 1;
                String before = text.substring(ls, m.start()).replaceAll("[\\s:\\-\u2013_.]+$", "").trim();
                String[] w = before.split("\\s+");
                label = w.length == 0 || before.isEmpty() ? T.t("\u05E4\u05E8\u05D8 \u05D7\u05E1\u05E8") : String.join(" ", java.util.Arrays.copyOfRange(w, Math.max(0, w.length - 4), w.length));
                empty = true;
            } else {
                int tf = java.util.Arrays.asList(TICKET_FIELDS).indexOf("{" + name + "}");
                if (tf >= 0) {
                    String[] v = {"", t.clientName, t.clientPhone, "", t.description, t.equipment, t.mac};
                    if (tf >= v.length || tf == 0 || tf == 3) continue;   // internal fields are not asked
                    empty = v[tf].trim().isEmpty();
                } else {
                    int col = s.headers.indexOf(name);
                    empty = col < 0 || row < 0 || s.rows.get(row).get(col).trim().isEmpty();
                }
            }
            if (empty && !out.contains(label)) out.add(label);
        }
        return out;
    }

    /** The default templates of a provider (names), set in the provider's card. */
    static List<String> ofProvider(Context c, String provider) {
        List<String> out = new ArrayList<>();
        if (provider == null || provider.trim().isEmpty()) return out;
        for (String x : CallLogger.prefs(c).getString("ptpl_" + provider.trim(), "").split("\t")) if (!x.trim().isEmpty()) out.add(x.trim());
        return out;
    }

    static void setOfProvider(Context c, String provider, List<String> names) {
        CallLogger.prefs(c).edit().putString("ptpl_" + provider.trim(), String.join("\t", names)).apply();
    }

    /** The provider a template belongs to by default, or "". */
    static String providerOf(Context c, String template) {
        for (TicketDb.Provider p : TicketDb.get(c).providers()) if (ofProvider(c, p.name).contains(template)) return p.name;
        return "";
    }

    /**
     * {\u05E7\u05D5 \u05D8\u05DC\u05E4\u05D5\u05DF}: the phone line the request is about - a number the client wrote in the ticket's title / description
     * ("move the line 04-6387863 through the router"), which is not the client's own phone. A landline (02-09, 07x) is
     * preferred over a mobile; the lines the bot adds ("\u05D8\u05DC\u05E4\u05D5\u05DF: \u2026") and the client's phone are skipped. "" when none.
     */
    static String lineNumber(TicketDb.Ticket t) {
        String own = t.clientPhone.replaceAll("\\D", "");
        if (own.startsWith("972")) own = "0" + own.substring(3);
        String txt = (t.title + "\n" + t.description).replaceAll("(?m)^\\s*\u05D8\u05DC\u05E4\u05D5\u05DF\\s*:.*$", "");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?<!\\d)(?:\\+?972[- ]?|0)\\d(?:[- ]?\\d){7,8}(?!\\d)").matcher(txt);
        String mobile = "";
        while (m.find()) {
            String d = m.group().replaceAll("\\D", "");
            if (d.startsWith("972")) d = "0" + d.substring(3);
            if (d.equals(own) || d.length() < 9 || d.length() > 10) continue;
            String nice = d.length() == 9 ? d.substring(0, 2) + "-" + d.substring(2) : d.substring(0, 3) + "-" + d.substring(3);
            if (!d.startsWith("05")) return nice;
            if (mobile.isEmpty()) mobile = nice;
        }
        return mobile;
    }

    static String fill(Context c, TicketDb.Ticket t, String text) {
        TicketDb db = TicketDb.get(c);
        StringBuilder notes = new StringBuilder();
        for (TicketDb.Note n : db.notes(t.id)) {
            notes.append(TicketDb.fmt(n.time)).append(" - ").append(n.text).append('\n');
        }
        // {MAC}: the ticket's field; when it is empty - the MAC read from a label photo (the "\uD83C\uDFF7\uFE0F \u2026 MAC xx:xx\u2026" note, the newest one)
        String mac = t.mac;
        if (mac.trim().isEmpty()) {
            java.util.regex.Matcher mm = java.util.regex.Pattern.compile("MAC\\s+((?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2})").matcher(notes);
            while (mm.find()) mac = mm.group(1).toUpperCase(java.util.Locale.ROOT).replace('-', ':');
        }
        String[] values = {
                t.id > 0 ? String.valueOf(t.id) : "", t.clientName, t.clientPhone, t.title, t.description, t.equipment, mac,
                He.category(t.category), He.priority(t.priority), He.status(t.status), t.provider, t.outsource,
                t.followupAt > 0 ? TicketDb.fmt(t.followupAt) : "",
                t.created > 0 ? TicketDb.fmt(t.created) : "",
                TicketDb.fmt(System.currentTimeMillis()).substring(0, 10),
                notes.toString().trim(),
                workSummary(db, t),
                lineNumber(t)};
        String out = text;
        for (int i = 0; i < TICKET_FIELDS.length; i++) out = out.replace(TICKET_FIELDS[i], values[i]);

        // Excel columns of this client (found by phone, or by name).
        ClientStore s = Data.get(c);
        int row = s.find(t.clientPhone);
        if (row < 0) {
            for (int r = 0; r < s.rows.size(); r++) {
                if (!t.clientName.isEmpty() && s.name(r).equalsIgnoreCase(t.clientName)) { row = r; break; }
            }
        }
        for (int col = 0; col < s.headers.size(); col++) {
            String v = row >= 0 ? s.rows.get(row).get(col) : "";
            out = out.replace("{" + s.headers.get(col) + "}", v);
        }
        return out;
    }
}
