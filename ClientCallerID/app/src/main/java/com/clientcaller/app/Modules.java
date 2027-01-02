package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Parts of the app that can be switched on or off.
 * The team manager decides in the cloud (orgs/{org}.modules): per role ("role_admin", "role_tech") and per
 * member ("u_<uid>", wins over the role); every user can also hide, on his own phone, modules he is allowed.
 * Without the team cloud only the phone's own choice counts.
 */
final class Modules {
    static final String TICKETS = "tickets", TASKS = "tasks", PROJECTS = "projects", QUOTES = "quotes", MAINT = "maint", REPORTS = "reports", CLIENTS = "clients", AI = "ai", CALENDAR = "calendar", REMINDERS = "reminders", ATTEND = "attend", ACCT = "acct", MONITOR = "monitor", PLANS = "plans",
            CATALOG = "catalog", QCHECK = "qcheck", ALU = "alu", LISTS = "lists", TRANSCRIBE = "transcribe", LOANS = "loans", ROUTE = "route", VAULT = "vault", BOT = "bot", FLOW = "flow";
    static final String[] KEYS = {TICKETS, TASKS, PROJECTS, QUOTES, MAINT, REPORTS, CLIENTS, AI, CALENDAR, REMINDERS, ATTEND, ACCT, MONITOR, PLANS, CATALOG, QCHECK, ALU, LISTS, TRANSCRIBE, LOANS, ROUTE, VAULT, BOT, FLOW};
    static final String[] ICONS = {"\uD83C\uDFAB", "\u2705", "\uD83D\uDCD0", "\uD83D\uDCB0", "\uD83D\uDD27", "\uD83D\uDCCA", "\uD83D\uDC65", "\uD83E\uDD16", "\uD83D\uDCC5", "\uD83D\uDD14", "\u23F1\uFE0F", "\uD83E\uDDFE", "\uD83D\uDEF0\uFE0F", "\uD83D\uDCCF", "\uD83C\uDFF7\uFE0F", "\uD83D\uDD0D", "\uD83E\uDE9F", "\uD83D\uDCDD", "\uD83C\uDF99\uFE0F", "\uD83D\uDCE6", "\uD83D\uDDFA\uFE0F", "\uD83D\uDD10", "\uD83E\uDD16", "\uD83E\uDDED"};
    static final String[] NAMES = {"\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA", "\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA", "\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8\u05D9\u05DD \u05D5\u05D2\u05D0\u05E0\u05D8", "\u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8 \u05D5\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF", "\u05EA\u05D7\u05D6\u05D5\u05E7\u05D4, \u05E6\u05D9\u05D5\u05D3 \u05D5\u05D4\u05E9\u05D0\u05DC\u05D5\u05EA", "\u05D3\u05D5\u05D7\u05D5\u05EA, \u05E0\u05EA\u05D5\u05E0\u05D9\u05DD \u05D5\u05DE\u05E4\u05EA \u05E6\u05D5\u05D5\u05EA", "\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF (\u05DE\u05D7\u05E9\u05D1 / \u05D0\u05D9\u05D9\u05E4\u05D5\u05DF)", "\u05D7\u05D9\u05E4\u05D5\u05E9 \u05E1\u05E4\u05E7\u05D9\u05DD \u05E2\u05DD AI", "\u05D9\u05D5\u05DE\u05DF \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA", "\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA", "\u05E9\u05E2\u05D5\u05DF \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA", "\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA\u0020\u05D5\u05D4\u05E0\u05D4\u05DC\u05EA\u0020\u05D7\u05E9\u05D1\u05D5\u05E0\u05D5\u05EA", "\u05E0\u05D9\u05D8\u05D5\u05E8 \u05E6\u05D9\u05D5\u05D3 \u05D5\u05E8\u05E9\u05EA", "\u05EA\u05DB\u05E0\u05D5\u05DF \u05D5\u05E9\u05E8\u05D8\u05D5\u05D8 (\u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA, \u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD)", "\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF \u05D5\u05E7\u05D8\u05DC\u05D5\u05D2", "\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05E6\u05E2\u05D5\u05EA \u05E1\u05E4\u05E7\u05D9\u05DD \u05D1-AI", "\u05E1\u05E7\u05D9\u05E6\u05D5\u05EA \u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD", "\u05E8\u05E9\u05D9\u05DE\u05D5\u05EA (\u05E7\u05E0\u05D9\u05D5\u05EA, \u05E6\u05D9\u05D5\u05D3, \u05DE\u05EA\u05DB\u05D5\u05E0\u05D9\u05DD)", "\u05EA\u05DE\u05DC\u05D5\u05DC \u05E9\u05D9\u05D7\u05D5\u05EA \u05D5\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA", "\u05E6\u05D9\u05D5\u05D3 \u05D1\u05D4\u05E9\u05D0\u05DC\u05D4", "\u05DE\u05E1\u05DC\u05D5\u05DC \u05D4\u05D9\u05D5\u05DD \u05D5\u05DE\u05E4\u05D4", "\u05DB\u05E1\u05E4\u05EA \u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD \u05D5\u05D8\u05E4\u05E1\u05D9\u05DD", "\u05D1\u05D5\u05D8 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D5\u05DC\u05D5\u05D7 \u05D1\u05E7\u05E8\u05D4", "\u05EA\u05E8\u05E9\u05D9\u05DE\u05D9 \u05D6\u05E8\u05D9\u05DE\u05D4 \u05D5\u05D8\u05D5\u05E4\u05D5\u05DC\u05D5\u05D2\u05D9\u05D9\u05EA \u05E8\u05E9\u05EA"};

    private Modules() { }

    /** A module split out of another one follows it - in the plan, in the permissions and in "what to show me" - until it is set by itself. */
    static String parent(String key) {
        switch (key) {
            case CATALOG: return QUOTES;
            case QCHECK: return QUOTES;
            case ALU: return PLANS;
            case FLOW: return PLANS;
            case LISTS: return REMINDERS;
            case TRANSCRIBE: return AI;
            case LOANS: return MAINT;
            default: return null;
        }
    }

    static String name(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return ICONS[i] + " " + T.t(NAMES[i]);
        return key;
    }

    private static JSONObject org(Context c) {
        try {
            return new JSONObject(CallLogger.prefs(c).getString("org_modules", "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** Kept by Sync from the organisation document. */
    static void cache(Context c, Map<String, Object> modules) {
        JSONObject o = modules == null ? new JSONObject() : (JSONObject) JSONObject.wrap(modules);
        CallLogger.prefs(c).edit().putString("org_modules", o == null ? "{}" : o.toString()).apply();
        try { VoiceWidget.updateAll(c); } catch (Throwable ignored) { Err.log(ignored); }
    }

    private static String uid() {
        return Cloud.user() == null ? "" : Cloud.user().getUid();
    }

    /** The organisation's plan (orgs/{org}.allowed, set by the platform): modules closed for everyone in it, the owner too. */
    static void cachePlan(Context c, Map<String, Object> allowed) {
        JSONObject o = allowed == null ? new JSONObject() : (JSONObject) JSONObject.wrap(allowed);
        CallLogger.prefs(c).edit().putString("org_allowed", o == null ? "{}" : o.toString()).apply();
        try { VoiceWidget.updateAll(c); } catch (Throwable ignored) { Err.log(ignored); }
    }

    static boolean inPlan(Context c, String key) {
        if (!Sync.on()) return true;
        boolean def = planDefault(key);
        try {
            JSONObject al = new JSONObject(CallLogger.prefs(c).getString("org_allowed", "{}"));
            if (!al.has(key) && parent(key) != null) return inPlan(c, parent(key));
            return al.optBoolean(key, def);
        } catch (Exception e) { return def; }
    }

    /** A module is in the plan unless the platform closed it. The monitoring is the other way round: a customer has it
     *  only when the platform opened it (orgs/{org}.allowed.monitor == true); the platform's own organisation always has it. */
    static boolean planDefault(String key) {
        return !MONITOR.equals(key) || Cloud.LEGACY_ORG.equals(Cloud.org());
    }

    /** The platform's manager (the owner of On IT's own organisation): the tools that run On IT itself - the customers'
     *  panel, the pre-pilot tests, the counters. A customer's owner is the super user of his organisation only. */
    static boolean platform() {
        return Sync.on() && Cloud.isOwner() && Cloud.LEGACY_ORG.equals(Cloud.org());
    }

    /** The platform's own team (its owner and managers): the pre-pilot tests - On IT's own testing, never a customer's. */
    static boolean platformTeam() {
        return Sync.on() && Cloud.LEGACY_ORG.equals(Cloud.org()) && (Sync.admin() || Cloud.isOwner());
    }

    /** At the top of a platform screen: closes it for everyone else. */
    static boolean gatePlatform(Activity a) {
        if (platformTeam()) return true;
        Toast.makeText(a, T.t("\u05D4\u05DE\u05E1\u05DA \u05D4\u05D6\u05D4 \u05E9\u05D9\u05D9\u05DA \u05DC\u05DE\u05E4\u05E2\u05D9\u05DC On IT \u05D1\u05DC\u05D1\u05D3"), Toast.LENGTH_LONG).show();
        a.finish();
        return false;
    }

    /** Allowed by the team manager (always true without the team cloud). */
    static boolean allowed(Context c, String key) {
        if (!inPlan(c, key)) return false;   // \uD83E\uDDFE not in the organisation's plan
        if (!Sync.on() || Cloud.isOwner()) return true;   // the super user has everything
        return byRole(c, key);
    }

    /** The manager's choice for this user: his own line, else his role's; a split module follows its parent until set by itself. */
    private static boolean byRole(Context c, String key) {
        JSONObject o = org(c);
        JSONObject u = o.optJSONObject("u_" + uid());
        if (u != null && u.has(key)) return u.optBoolean(key, true);
        String role = CallLogger.prefs(c).getString("cloud_role", "");
        JSONObject r = o.optJSONObject("role_" + role);
        if ((r == null || !r.has(key)) && parent(key) != null) return byRole(c, parent(key));
        // money (invoices / bookkeeping) is closed by default except for the managers
        boolean def = !ACCT.equals(key) || Cloud.ROLE_ADMIN.equals(role);
        return r == null ? def : r.optBoolean(key, def);
    }

    /** Hidden by the user on this phone ("what to show me"); a split module follows its parent until chosen by itself. */
    private static boolean hidden(Context c, String key) {
        android.content.SharedPreferences p = CallLogger.prefs(c);
        if (!p.contains("mod_off_" + key) && parent(key) != null) return hidden(c, parent(key));
        return p.getBoolean("mod_off_" + key, false);
    }

    static boolean on(Context c, String key) {
        return allowed(c, key) && !hidden(c, key);
    }

    /** At the top of a module's screen: closes it (with a note) when the module is off. */
    static boolean gate(Activity a, String key) {
        if (on(a, key)) return true;
        Toast.makeText(a, name(key) + " \u2013 " + (!inPlan(a, key) ? T.t("\u05DC\u05D0 \u05DB\u05DC\u05D5\u05DC \u05D1\u05DE\u05E1\u05DC\u05D5\u05DC \u05E9\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF (\u05DC\u05D4\u05E8\u05D7\u05D1\u05D4 \u2013 \u05DC\u05E4\u05E0\u05D5\u05EA \u05DC-On IT)") : allowed(a, key) ? T.t("\u05DB\u05D1\u05D5\u05D9 \u05D1\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05E9\u05DC\u05DA (\u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \uD83E\uDDE9 \u05DE\u05D5\u05D3\u05D5\u05DC\u05D9\u05DD)") : T.t("\u05DC\u05D0 \u05E4\u05EA\u05D5\u05D7 \u05E2\u05D1\u05D5\u05E8\u05DA (\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05DE\u05E0\u05D4\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA)")), Toast.LENGTH_LONG).show();
        a.finish();
        return false;
    }

    /** The modules of the organisation's plan (all of them without the team cloud). */
    static String[] planKeys(Context c) {
        java.util.List<String> l = new java.util.ArrayList<>();
        for (String k : KEYS) if (inPlan(c, k)) l.add(k);
        return l.toArray(new String[0]);
    }

    static String summary(Context c) {
        int n = 0, of = 0;
        for (String k : KEYS) if (!CLIENTS.equals(k) && inPlan(c, k)) { of++; if (on(c, k)) n++; }
        return n + "/" + of + T.t(" \u05E4\u05E2\u05D9\u05DC\u05D9\u05DD");
    }

    // ------------------------------------------------------------------ settings

    static void manage(final Activity a, final Runnable done) {
        boolean admin = Sync.on() && Sync.admin();
        if (!admin) { mine(a, done); return; }
        final boolean owner = Cloud.isOwner();
        // Managers set technicians only; the super user (owner) also sets the managers.
        final java.util.List<String> opts = new java.util.ArrayList<>();
        final java.util.List<Runnable> acts = new java.util.ArrayList<>();
        opts.add("\uD83D\uDE4B " + T.t("\u05D4\u05DE\u05D5\u05D3\u05D5\u05DC\u05D9\u05DD \u05E9\u05DC\u05D9 (\u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05D6\u05D4)")); acts.add(() -> mine(a, done));
        if (owner) { opts.add("\uD83D\uDC54 " + T.t("\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05DC\u05DE\u05E0\u05D4\u05DC\u05D9\u05DD")); acts.add(() -> role(a, Cloud.ROLE_ADMIN)); }
        opts.add("\uD83D\uDEE0\uFE0F " + T.t("\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05DC\u05D8\u05DB\u05E0\u05D0\u05D9\u05DD")); acts.add(() -> role(a, Cloud.ROLE_TECH));
        opts.add("\uD83D\uDC64 " + T.t("\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05DC\u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA\u2026")); acts.add(() -> person(a));
        new AlertDialog.Builder(a).setTitle("\uD83E\uDDE9 " + T.t("\u05DE\u05D5\u05D3\u05D5\u05DC\u05D9\u05DD \u05D5\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA") + (owner ? "  \u00B7  \uD83D\uDC51 " + T.t("\u05DE\u05E0\u05D4\u05DC-\u05E2\u05DC") : ""))
                .setItems(opts.toArray(new String[0]), (d, w) -> acts.get(w).run()).show();
    }

    private static void mine(final Activity a, final Runnable done) {
        final java.util.List<String> keys = new java.util.ArrayList<>();
        for (String k : KEYS) if (allowed(a, k) && !CLIENTS.equals(k)) keys.add(k);   // the phone's own list is always there
        final String[] labels = new String[keys.size()];
        final boolean[] checked = new boolean[keys.size()];
        for (int i = 0; i < keys.size(); i++) {
            labels[i] = name(keys.get(i));
            checked[i] = !hidden(a, keys.get(i));
        }
        StringBuilder locked = new StringBuilder();
        for (String k : KEYS) if (inPlan(a, k) && !allowed(a, k) && !CLIENTS.equals(k)) locked.append(locked.length() == 0 ? "" : ", ").append(name(k));
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle("\uD83D\uDE4B " + T.t("\u05DE\u05D4 \u05DC\u05D4\u05E6\u05D9\u05D2 \u05D0\u05E6\u05DC\u05D9"))
                .setMultiChoiceItems(labels, checked, (d, w, on) -> checked[w] = on)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    android.content.SharedPreferences.Editor e = CallLogger.prefs(a).edit();
                    for (int i = 0; i < keys.size(); i++) e.putBoolean("mod_off_" + keys.get(i), !checked[i]);
                    e.apply();
                    try { VoiceWidget.updateAll(a); } catch (Throwable ignored) { Err.log(ignored); }
                    if (done != null) done.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null);
        b.show();
        if (locked.length() > 0) Toast.makeText(a, T.t("\u05E1\u05D2\u05D5\u05E8 \u05E2\u05DC \u05D9\u05D3\u05D9 \u05DE\u05E0\u05D4\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA: ") + locked, Toast.LENGTH_LONG).show();
    }

    private static Map<String, Object> current(Context c) {
        Map<String, Object> m = new HashMap<>();
        JSONObject o = org(c);
        for (Iterator<String> it = o.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONObject v = o.optJSONObject(k);
            if (v == null) continue;
            Map<String, Object> mm = new HashMap<>();
            for (Iterator<String> i2 = v.keys(); i2.hasNext(); ) { String kk = i2.next(); mm.put(kk, v.optBoolean(kk, true)); }
            m.put(k, mm);
        }
        return m;
    }

    private static void store(final Activity a, Map<String, Object> m) {
        Cloud.db().collection("orgs").document(Cloud.org()).update("modules", m)
                .addOnSuccessListener(x -> Toast.makeText(a, T.t("\u05D4\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05E0\u05E9\u05DE\u05E8\u05D5 \u2013 \u05D9\u05EA\u05E2\u05D3\u05DB\u05E0\u05D5 \u05D0\u05E6\u05DC \u05DB\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA"), Toast.LENGTH_SHORT).show())
                .addOnFailureListener(e -> Toast.makeText(a, T.t("\u05D4\u05E9\u05DE\u05D9\u05E8\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage(), Toast.LENGTH_LONG).show());
        cache(a, m);
    }

    @SuppressWarnings("unchecked")
    private static void role(final Activity a, final String role) {
        final Map<String, Object> all = current(a);
        Map<String, Object> r0 = (Map<String, Object>) all.get("role_" + role);
        final Map<String, Object> r = r0 == null ? new HashMap<>() : r0;
        final String[] KEYS = planKeys(a);   // a module outside the organisation's plan is not offered at all
        final String[] labels = new String[KEYS.length];
        final boolean[] checked = new boolean[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) {
            labels[i] = name(KEYS[i]);
            Object v = r.get(KEYS[i]);
            if (v == null && parent(KEYS[i]) != null) v = r.get(parent(KEYS[i]));   // a split module shows its parent's choice until set
            checked[i] = v == null ? (!ACCT.equals(KEYS[i]) || Cloud.ROLE_ADMIN.equals(role)) : !Boolean.FALSE.equals(v);
        }
        new AlertDialog.Builder(a).setTitle((Cloud.ROLE_ADMIN.equals(role) ? "\uD83D\uDC54 " + T.t("\u05E4\u05EA\u05D5\u05D7 \u05DC\u05DE\u05E0\u05D4\u05DC\u05D9\u05DD") : "\uD83D\uDEE0\uFE0F " + T.t("\u05E4\u05EA\u05D5\u05D7 \u05DC\u05D8\u05DB\u05E0\u05D0\u05D9\u05DD")))
                .setMultiChoiceItems(labels, checked, (d, w, on) -> checked[w] = on)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    for (int i = 0; i < KEYS.length; i++) r.put(KEYS[i], checked[i]);
                    all.put("role_" + role, r);
                    store(a, all);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    /** Members this user may set: the owner sets everyone else; a manager sets technicians. */
    private static void person(final Activity a) {
        final boolean owner = Cloud.isOwner();
        final String me = uid(), top = Cloud.ownerUid();
        Cloud.col("members").get().addOnSuccessListener(q -> {
            final java.util.List<String[]> us = new java.util.ArrayList<>();
            for (com.google.firebase.firestore.QueryDocumentSnapshot d : q) {
                String r = d.getString("role"), n = d.getString("name"), e = d.getString("email");
                if (d.getId().equals(me) || d.getId().equals(top)) continue;
                if (!owner && Cloud.ROLE_ADMIN.equals(r)) continue;
                us.add(new String[]{d.getId(), (Cloud.ROLE_ADMIN.equals(r) ? "\u2B50 " : "\uD83D\uDC77 ") + (n == null || n.isEmpty() ? String.valueOf(e) : n)});
            }
            if (us.isEmpty()) { Toast.makeText(a, owner ? T.t("\u05D0\u05D9\u05DF \u05D0\u05E0\u05E9\u05D9 \u05E6\u05D5\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF") : T.t("\u05D0\u05D9\u05DF \u05D8\u05DB\u05E0\u05D0\u05D9\u05DD \u05D1\u05E6\u05D5\u05D5\u05EA"), Toast.LENGTH_SHORT).show(); return; }
            String[] names = new String[us.size()];
            for (int i = 0; i < us.size(); i++) names[i] = us.get(i)[1];
            new AlertDialog.Builder(a).setTitle("\uD83D\uDC64 " + T.t("\u05D1\u05D7\u05E8 \u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA")).setItems(names, (d, w) -> personEdit(a, us.get(w)[0], names[w])).show();
        }).addOnFailureListener(e -> Toast.makeText(a, T.t("\u05D4\u05E9\u05DE\u05D9\u05E8\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage(), Toast.LENGTH_LONG).show());
    }

    /** Per member: each module "by role" / on / off (tap to change). */
    @SuppressWarnings("unchecked")
    private static void personEdit(final Activity a, final String uid, String name) {
        final Map<String, Object> all = current(a);
        Map<String, Object> u0 = (Map<String, Object>) all.get("u_" + uid);
        final Map<String, Object> u = u0 == null ? new HashMap<>() : u0;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(a, 18), Ui.dp(a, 6), Ui.dp(a, 18), Ui.dp(a, 6));
        TextView help = Ui.text(a, T.t("\u05D4\u05E7\u05E9 \u05E2\u05DC \u05E9\u05D5\u05E8\u05D4 \u05DB\u05D3\u05D9 \u05DC\u05D4\u05D7\u05DC\u05D9\u05E3: \u05DC\u05E4\u05D9 \u05D4\u05EA\u05E4\u05E7\u05D9\u05D3 \u2190 \u05E4\u05EA\u05D5\u05D7 \u2190 \u05E1\u05D2\u05D5\u05E8"), 13, Theme.TEXT_SECONDARY, false);
        box.addView(help);
        for (final String k : planKeys(a)) {
            final TextView row = Ui.text(a, "", 16, Theme.TEXT_PRIMARY, false);
            row.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 12));
            row.setGravity(Gravity.CENTER_VERTICAL);
            final Runnable paint = () -> {
                Object v = u.get(k);
                row.setText(name(k) + "   " + (v == null ? T.t("\u00B7 \u05DC\u05E4\u05D9 \u05D4\u05EA\u05E4\u05E7\u05D9\u05D3") : Boolean.TRUE.equals(v) ? T.t("\u2713 \u05E4\u05EA\u05D5\u05D7") : T.t("\u2715 \u05E1\u05D2\u05D5\u05E8")));
                row.setTextColor(v == null ? Theme.TEXT_PRIMARY : Boolean.TRUE.equals(v) ? Theme.MINT : Theme.DANGER);
            };
            paint.run();
            row.setOnClickListener(v -> {
                Object cur = u.get(k);
                if (cur == null) u.put(k, true);
                else if (Boolean.TRUE.equals(cur)) u.put(k, false);
                else u.remove(k);
                paint.run();
            });
            box.addView(row);
        }
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        new AlertDialog.Builder(a).setTitle("\uD83D\uDC64 " + name).setView(sv)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    if (u.isEmpty()) all.remove("u_" + uid); else all.put("u_" + uid, u);
                    store(a, all);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }
}
