package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * \uD83D\uDEAB The WhatsApp bot's exclusion list: people the bot does not answer (family, friends, a supplier...).
 * Kept on the phone, and with the team cloud in orgs/{org}/botSkip/list - the same list the business bot on the
 * server reads, so neither bot answers them. Managers edit it.
 */
final class BotSkip {
    private BotSkip() {}

    private static final String KEY = "bot_skip", KEY_PULL = "bot_skip_pull";

    static final class Item {
        final String name, phone;
        Item(String name, String phone) { this.name = name == null ? "" : name.trim(); this.phone = phone == null ? "" : phone.trim(); }
    }

    // ------------------------------------------------------------------ pure (unit-tested; the same rule as the server's botSkipMatch)

    static String phoneKey(String p) {
        String d = p == null ? "" : p.replaceAll("\\D", "");
        return d.length() >= 7 ? d.substring(Math.max(0, d.length() - 9)) : "";
    }

    /** The entry that matches one of the sender's phones, or (an entry without a phone) his exact WhatsApp name. */
    static Item match(List<Item> items, List<String> phones, String name) {
        String n = name == null ? "" : name.trim().toLowerCase(java.util.Locale.ROOT);
        for (Item it : items) {
            String ik = phoneKey(it.phone);
            if (!ik.isEmpty()) {
                for (String p : phones) if (ik.equals(phoneKey(p))) return it;
            } else if (!it.name.isEmpty() && it.name.toLowerCase(java.util.Locale.ROOT).equals(n)) return it;
        }
        return null;
    }

    static List<Item> parse(String json) {
        List<Item> r = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json == null || json.isEmpty() ? "[]" : json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                Item it = new Item(o.optString("name"), o.optString("phone"));
                if (!it.name.isEmpty() || !phoneKey(it.phone).isEmpty()) r.add(it);
            }
        } catch (Exception e) {
            // a broken value: an empty list (nothing to log in the pure part)
        }
        return r;
    }

    static String toJson(List<Item> items) {
        JSONArray a = new JSONArray();
        try { for (Item it : items) a.put(new JSONObject().put("name", it.name).put("phone", it.phone)); }
        catch (Exception e) { return "[]"; }
        return a.toString();
    }

    // ------------------------------------------------------------------ the phone

    static List<Item> list(Context c) { return parse(CallLogger.prefs(c).getString(KEY, "[]")); }

    /** From the bot: is this sender on the list? (pulls the team's list now and then) */
    static Item check(Context c, List<String> phones, String name) {
        if (System.currentTimeMillis() - CallLogger.prefs(c).getLong(KEY_PULL, 0) > 30 * 60_000L) pull(c, null);
        return match(list(c), phones, name);
    }

    /** The team's list from the cloud into the phone. */
    static void pull(Context c, Runnable done) {
        CallLogger.prefs(c).edit().putLong(KEY_PULL, System.currentTimeMillis()).apply();
        if (!Sync.on()) { if (done != null) done.run(); return; }
        try {
            Cloud.col("botSkip").document("list").get().addOnCompleteListener(t -> {
                try {
                    if (t.isSuccessful() && t.getResult() != null && t.getResult().exists()) {
                        Object items = t.getResult().get("items");
                        JSONArray a = new JSONArray();
                        if (items instanceof List) for (Object o : (List<?>) items) if (o instanceof Map) {
                            Map<?, ?> m = (Map<?, ?>) o;
                            a.put(new JSONObject().put("name", String.valueOf(m.get("name") == null ? "" : m.get("name")))
                                    .put("phone", String.valueOf(m.get("phone") == null ? "" : m.get("phone"))));
                        }
                        CallLogger.prefs(c).edit().putString(KEY, a.toString()).apply();
                    }
                } catch (Exception e) { Err.log(e); }
                if (done != null) done.run();
            });
        } catch (Exception e) { Err.log(e); if (done != null) done.run(); }
    }

    private static void save(Activity a, List<Item> items, Runnable after) {
        CallLogger.prefs(a).edit().putString(KEY, toJson(items)).apply();
        if (Sync.on()) {
            if (!Sync.admin() && !Cloud.isOwner()) { Toast.makeText(a, T.t("\u05E8\u05E7 \u05DE\u05E0\u05D4\u05DC \u05D9\u05DB\u05D5\u05DC \u05DC\u05E9\u05E0\u05D5\u05EA \u05D0\u05EA \u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05D4\u05D7\u05E8\u05D2\u05D4 \u05E9\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA"), Toast.LENGTH_LONG).show(); pull(a, after); return; }
            try {
                List<Map<String, Object>> l = new ArrayList<>();
                for (Item it : items) { Map<String, Object> m = new HashMap<>(); m.put("name", it.name); m.put("phone", it.phone); l.add(m); }
                Map<String, Object> d = new HashMap<>();
                d.put("items", l);
                d.put("at", System.currentTimeMillis());
                d.put("by", Cloud.user().getUid());
                Cloud.col("botSkip").document("list").set(d)
                        .addOnFailureListener(e -> Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05E9\u05DE\u05E8 \u05D1\u05E2\u05E0\u05DF: ") + e.getMessage(), Toast.LENGTH_LONG).show());
            } catch (Exception e) { Err.log(e); }
        }
        if (after != null) after.run();
    }

    // ------------------------------------------------------------------ the screen (a dialog)

    static void manage(final Activity a) {
        pull(a, () -> { if (!a.isFinishing()) show(a); });
    }

    private static void show(final Activity a) {
        final List<Item> items = list(a);
        List<String> rows = new ArrayList<>();
        for (Item it : items) rows.add("\uD83D\uDEAB " + (it.name.isEmpty() ? it.phone : it.name + (it.phone.isEmpty() ? "" : " \u00B7 " + it.phone)));
        rows.add("\u2795 " + T.t("\u05DE\u05DE\u05D9 \u05E9\u05DB\u05EA\u05D1 \u05DC\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"));
        rows.add("\u2795 " + T.t("\u05D4\u05E7\u05DC\u05D3\u05EA \u05E9\u05DD / \u05D8\u05DC\u05E4\u05D5\u05DF"));
        new AlertDialog.Builder(a).setTitle("\uD83D\uDEAB " + T.t("\u05D4\u05D1\u05D5\u05D8 \u05DC\u05D0 \u05D9\u05E2\u05E0\u05D4 \u05DC\u2026 (") + items.size() + ")")
                .setItems(rows.toArray(new String[0]), (d, i) -> {
                    if (i < items.size()) {
                        final Item it = items.get(i);
                        new AlertDialog.Builder(a).setMessage(T.t("\u05DC\u05D4\u05D5\u05E6\u05D9\u05D0 \u05DE\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05D4\u05D7\u05E8\u05D2\u05D4? \u05D4\u05D1\u05D5\u05D8 \u05D9\u05E2\u05E0\u05D4 \u05E9\u05D5\u05D1 \u05DC") + (it.name.isEmpty() ? it.phone : it.name))
                                .setPositiveButton(T.t("\u05D4\u05D5\u05E6\u05D0"), (x, y) -> { items.remove(it); save(a, items, () -> show(a)); })
                                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), (x, y) -> show(a)).show();
                    } else if (i == items.size()) fromRecent(a, items);
                    else typed(a, items);
                }).setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
    }

    private static void fromRecent(final Activity a, final List<Item> items) {
        final List<WaRecent.Chat> chats = WaRecent.load(a);
        if (chats.isEmpty()) { Toast.makeText(a, T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05E8\u05D0\u05D5 \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2013 \u05D4\u05E7\u05DC\u05D3 \u05E9\u05DD \u05D0\u05D5 \u05D8\u05DC\u05E4\u05D5\u05DF"), Toast.LENGTH_LONG).show(); typed(a, items); return; }
        String[] names = new String[chats.size()];
        for (int i = 0; i < chats.size(); i++) names[i] = chats.get(i).name + (chats.get(i).phone.isEmpty() ? "" : " \u00B7 " + chats.get(i).phone);
        new AlertDialog.Builder(a).setTitle(T.t("\u05DE\u05D9 \u05DC\u05D0 \u05D9\u05E7\u05D1\u05DC \u05EA\u05E9\u05D5\u05D1\u05D5\u05EA \u05DE\u05D4\u05D1\u05D5\u05D8?")).setItems(names, (d, i) -> {
            WaRecent.Chat ch = chats.get(i);
            String ph = ch.phone;
            if (ph.isEmpty()) {   // the WhatsApp name: its phone from the clients list / the contacts
                int r = CallPopup.findClientRow(a, ch.name);
                if (r >= 0) ph = Data.get(a).firstPhone(r);
                else try { List<String> ns = PhoneContacts.numbersForName(a, ch.name); if (!ns.isEmpty()) ph = ns.get(0); } catch (Exception e) { Err.log(e); }
            }
            add(a, items, ch.name, ph);
        }).setOnCancelListener(d -> show(a)).show();
    }

    private static void typed(final Activity a, final List<Item> items) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 16);
        box.setPadding(p, p / 2, p, 0);
        final EditText nm = new EditText(a);
        nm.setHint(T.t("\u05E9\u05DD (\u05DB\u05DE\u05D5 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)"));
        nm.setSingleLine(true);
        final EditText ph = new EditText(a);
        ph.setHint(T.t("\u05D8\u05DC\u05E4\u05D5\u05DF (\u05DE\u05D5\u05DE\u05DC\u05E5)"));
        ph.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        box.addView(nm);
        box.addView(ph);
        new AlertDialog.Builder(a).setTitle("\uD83D\uDEAB " + T.t("\u05D4\u05D1\u05D5\u05D8 \u05DC\u05D0 \u05D9\u05E2\u05E0\u05D4 \u05DC\u2026")).setView(box)
                .setPositiveButton(T.t("\u05D4\u05D5\u05E1\u05E3"), (d, w) -> add(a, items, nm.getText().toString(), ph.getText().toString()))
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), (d, w) -> show(a)).show();
    }

    private static void add(Activity a, List<Item> items, String name, String phone) {
        Item it = new Item(name, phone);
        if (it.name.isEmpty() && phoneKey(it.phone).isEmpty()) { show(a); return; }
        List<String> ps = new ArrayList<>();
        ps.add(it.phone);
        if (match(items, ps, phoneKey(it.phone).isEmpty() ? it.name : "") != null) { Toast.makeText(a, T.t("\u05DB\u05D1\u05E8 \u05D1\u05E8\u05E9\u05D9\u05DE\u05D4"), Toast.LENGTH_SHORT).show(); show(a); return; }
        items.add(it);
        save(a, items, () -> show(a));
        Toast.makeText(a, "\uD83D\uDEAB " + T.t("\u05D4\u05D1\u05D5\u05D8 \u05DC\u05D0 \u05D9\u05E2\u05E0\u05D4 \u05DC") + (it.name.isEmpty() ? it.phone : it.name), Toast.LENGTH_SHORT).show();
    }
}
