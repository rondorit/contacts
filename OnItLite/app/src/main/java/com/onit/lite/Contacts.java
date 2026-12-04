package com.onit.lite;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * People linked to a task / reminder / list: chosen from the phone's contacts, or added by hand.
 * The app keeps its own short list ("my contacts"): the ones added by hand and the recently chosen.
 */
final class Contacts {
    interface Cb { void on(String name, String phone); }

    private Contacts() { }

    static String digits(String ph) { return ph == null ? "" : ph.replaceAll("[^0-9+]", ""); }

    static String label(String name, String ph) {
        if (name.isEmpty()) return ph;
        return ph.isEmpty() ? name : name + "  \u00B7  " + ph;
    }

    /** The chooser: phone contacts, a new one by hand, or one of mine. */
    static void choose(final Base a, final Cb cb) {
        final JSONArray people = Store.arr(a, Store.PEOPLE);
        List<String> opts = new ArrayList<>();
        opts.add("\uD83D\uDCC7 \u05D1\u05D7\u05D9\u05E8\u05D4 \u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF");
        opts.add("\u270D\uFE0F \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 \u05D7\u05D3\u05E9 (\u05D4\u05D5\u05E1\u05E4\u05D4 \u05D9\u05D3\u05E0\u05D9\u05EA)");
        for (int i = 0; i < people.length(); i++) {
            JSONObject p = people.optJSONObject(i);
            if (p != null) opts.add((p.optBoolean("manual") ? "\uD83D\uDC64 " : "\uD83D\uDD58 ") + label(p.optString("name"), p.optString("ph")));
        }
        Ui.dialog(a).setTitle("\u05D1\u05D7\u05D9\u05E8\u05EA \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8")
                .setItems(opts.toArray(new String[0]), (d, w) -> {
                    if (w == 0) a.pickPhone(cb);
                    else if (w == 1) manual(a, null, cb);
                    else {
                        JSONObject p = people.optJSONObject(w - 2);
                        if (p != null) {
                            remember(a, p.optString("name"), p.optString("ph"), p.optBoolean("manual"));
                            cb.on(p.optString("name"), p.optString("ph"));
                        }
                    }
                })
                .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
    }

    /** Add (p == null) or edit a contact by hand. */
    static void manual(final Activity a, final JSONObject p, final Cb cb) {
        LinearLayout f = Ui.form(a);
        f.addView(Ui.label(a, "\u05E9\u05DD"));
        final EditText name = Ui.field(a, "\u05E9\u05DD \u05D0\u05D9\u05E9 \u05D4\u05E7\u05E9\u05E8", p == null ? "" : p.optString("name"));
        f.addView(name, Ui.fill());
        f.addView(Ui.label(a, "\u05D8\u05DC\u05E4\u05D5\u05DF"));
        final EditText ph = Ui.field(a, "050-0000000", p == null ? "" : p.optString("ph"));
        ph.setInputType(InputType.TYPE_CLASS_PHONE);
        f.addView(ph, Ui.fill());
        final CheckBox keep = new CheckBox(a);
        keep.setText("\u05DC\u05E9\u05DE\u05D5\u05E8 \u05D1\u05E8\u05E9\u05D9\u05DE\u05EA \u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05E9\u05DC\u05D9");
        keep.setTextColor(Ui.TEXT);
        keep.setChecked(true);
        if (p == null) f.addView(keep);
        Ui.dialog(a).setTitle(p == null ? "\u270D\uFE0F \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 \u05D7\u05D3\u05E9" : "\u270F\uFE0F \u05E2\u05E8\u05D9\u05DB\u05EA \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8").setView(f)
                .setPositiveButton("\u05D0\u05D9\u05E9\u05D5\u05E8", (d, w) -> {
                    String n = name.getText().toString().trim(), x = ph.getText().toString().trim();
                    if (n.isEmpty() && x.isEmpty()) return;
                    if (p != null) {
                        Store.put(p, "name", n);
                        Store.put(p, "ph", x);
                        Store.save(a);
                    } else if (keep.isChecked()) remember(a, n, x, true);
                    if (cb != null) cb.on(n, x);
                })
                .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
    }

    /** Puts a person at the top of my list (no duplicates). Hand-added ones stay; chosen ones are "recent" (max 25). */
    static void remember(Context c, String name, String ph, boolean manual) {
        JSONArray a = Store.arr(c, Store.PEOPLE);
        String key = digits(ph);
        boolean wasManual = manual;
        for (int i = a.length() - 1; i >= 0; i--) {
            JSONObject p = a.optJSONObject(i);
            if (p == null) continue;
            boolean same = key.isEmpty() ? p.optString("name").equals(name) && digits(p.optString("ph")).isEmpty()
                    : digits(p.optString("ph")).equals(key);
            if (same) {
                wasManual |= p.optBoolean("manual");
                a.remove(i);
            }
        }
        JSONObject p = new JSONObject();
        Store.put(p, "name", name);
        Store.put(p, "ph", ph);
        Store.put(p, "manual", wasManual);
        JSONArray out = new JSONArray();
        out.put(p);
        int recent = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null) continue;
            if (!x.optBoolean("manual") && ++recent > 25) continue;
            out.put(x);
        }
        Store.put(Store.db(c), Store.PEOPLE, out);
        Store.save(c);
    }

    /** Call / WhatsApp / SMS to the person. */
    static void actions(final Activity a, final String name, final String ph, final String text) {
        if (digits(ph).isEmpty()) {
            Toast.makeText(a, "\u05D0\u05D9\u05DF \u05DE\u05E1\u05E4\u05E8 \u05D8\u05DC\u05E4\u05D5\u05DF", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] opts = {"\uD83D\uDCDE \u05D7\u05D9\u05D5\u05D2", "\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u2709\uFE0F \u05D4\u05D5\u05D3\u05E2\u05EA SMS"};
        Ui.dialog(a).setTitle("\uD83D\uDC64 " + label(name, ph)).setItems(opts, (d, w) -> {
            try {
                if (w == 0) a.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(ph))));
                else if (w == 1) a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + intl(ph)
                        + (text == null || text.isEmpty() ? "" : "?text=" + Uri.encode(text)))));
                else {
                    Intent s = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(ph)));
                    if (text != null && !text.isEmpty()) s.putExtra("sms_body", text);
                    a.startActivity(s);
                }
            } catch (Exception e) {
                Toast.makeText(a, "\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DE\u05EA\u05D0\u05D9\u05DE\u05D4", Toast.LENGTH_SHORT).show();
            }
        }).show();
    }

    /** 050-1234567 -> 972501234567 (for WhatsApp links). */
    static String intl(String ph) {
        String d = digits(ph).replace("+", "");
        if (d.startsWith("00")) d = d.substring(2);
        else if (d.startsWith("0")) d = "972" + d.substring(1);
        return d;
    }

    /** My contacts: edit / delete / add by hand. */
    static void manage(final Base a) {
        final JSONArray people = Store.arr(a, Store.PEOPLE);
        List<String> opts = new ArrayList<>();
        opts.add("\u2795 \u05D4\u05D5\u05E1\u05E4\u05D4 \u05D9\u05D3\u05E0\u05D9\u05EA");
        opts.add("\uD83D\uDCC7 \u05D4\u05D5\u05E1\u05E4\u05D4 \u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF");
        for (int i = 0; i < people.length(); i++) {
            JSONObject p = people.optJSONObject(i);
            if (p != null) opts.add((p.optBoolean("manual") ? "\uD83D\uDC64 " : "\uD83D\uDD58 ") + label(p.optString("name"), p.optString("ph")));
        }
        Ui.dialog(a).setTitle("\uD83D\uDC65 \u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05E9\u05DC\u05D9 (" + people.length() + ")")
                .setItems(opts.toArray(new String[0]), (d, w) -> {
                    if (w == 0) manual(a, null, (n, x) -> manage(a));
                    else if (w == 1) a.pickPhone((n, x) -> { remember(a, n, x, true); manage(a); });
                    else {
                        final JSONObject p = people.optJSONObject(w - 2);
                        if (p == null) return;
                        Ui.dialog(a).setTitle(label(p.optString("name"), p.optString("ph")))
                                .setItems(new String[]{"\uD83D\uDCDE \u05D7\u05D9\u05D5\u05D2 / \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 / SMS", "\u270F\uFE0F \u05E2\u05E8\u05D9\u05DB\u05D4", "\uD83D\uDDD1 \u05D4\u05E1\u05E8\u05D4 \u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4"}, (d2, w2) -> {
                                    if (w2 == 0) actions(a, p.optString("name"), p.optString("ph"), null);
                                    else if (w2 == 1) manual(a, p, (n, x) -> manage(a));
                                    else {
                                        for (int i = people.length() - 1; i >= 0; i--) if (people.opt(i) == p) people.remove(i);
                                        Store.save(a);
                                        manage(a);
                                    }
                                }).show();
                    }
                })
                .setNegativeButton("\u05E1\u05D2\u05D9\u05E8\u05D4", null).show();
    }
}
