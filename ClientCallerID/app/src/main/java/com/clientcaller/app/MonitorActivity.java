package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * \uD83D\uDEF0\uFE0F \u05E0\u05D9\u05D8\u05D5\u05E8: the network equipment (routers, switches, UPS, cameras...) checked every minute by the On IT agent on a PC in that
 * network (ping / a TCP port), or by the cloud for public addresses. Down 3 checks in a row -> the server opens an urgent ticket and
 * the managers get a push; back up -> a note and a push. Here: the status, "check now", and (managers) add / edit / delete.
 * Data: orgs/{org}/monDevices, monAgents (the PCs), monReq (check-now requests).
 */
public class MonitorActivity extends Activity {
    static final String[][] KINDS = {{"router", "\uD83D\uDCF6 \u05E0\u05EA\u05D1"}, {"switch", "\uD83D\uDD00 \u05DE\u05EA\u05D2"}, {"ap", "\uD83D\uDCE1 \u05E0\u05E7\u05D5\u05D3\u05EA \u05D2\u05D9\u05E9\u05D4"}, {"ups", "\uD83D\uDD0B UPS"},
            {"camera", "\uD83D\uDCF7 \u05DE\u05E6\u05DC\u05DE\u05D4"}, {"nvr", "\uD83D\uDCFC \u05DE\u05E7\u05DC\u05D9\u05D8"}, {"server", "\uD83D\uDDC4\uFE0F \u05E9\u05E8\u05EA"}, {"pc", "\uD83D\uDDA5\uFE0F \u05DE\u05D7\u05E9\u05D1"}, {"printer", "\uD83D\uDDA8\uFE0F \u05DE\u05D3\u05E4\u05E1\u05EA"}, {"other", "\uD83D\uDD0C \u05D0\u05D7\u05E8"}};

    private LinearLayout page;
    private final List<DocumentSnapshot> devs = new ArrayList<>();
    private final List<DocumentSnapshot> agents = new ArrayList<>();
    private ListenerRegistration l1, l2;

    static String kindLabel(String k) {
        for (String[] x : KINDS) if (x[0].equals(k)) return x[1];
        return KINDS[KINDS.length - 1][1];
    }

    /** "5 \u05D3\u05E7'" / "2 \u05E9' 10 \u05D3\u05E7'" */
    static String dur(long ms) {
        long m = Math.max(0, ms / 60000);
        return m < 60 ? m + " \u05D3\u05E7'" : m < 1440 ? (m / 60) + " \u05E9'" + (m % 60 > 0 ? " " + (m % 60) + " \u05D3\u05E7'" : "") : (m / 1440) + " \u05D9\u05DE\u05D9\u05DD";
    }

    /** A host as typed: an IP or a name (letters, digits, dots, dashes, IPv6 colons) - nothing else is ever checked. */
    static boolean hostOk(String h) { return h != null && h.matches("[A-Za-z0-9.\\-:\\[\\]]{1,253}"); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.applyWindow(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 60));
        ScrollView sv = new ScrollView(this);
        sv.addView(page);
        setContentView(sv);
        He.rtl(this);
        if (!Sync.on() || Cloud.user() == null || Cloud.org().isEmpty()) {
            page.addView(Theme.header(this, "\uD83D\uDEF0\uFE0F \u05E0\u05D9\u05D8\u05D5\u05E8"));
            page.addView(Ui.text(this, T.t("\u05D4\u05E0\u05D9\u05D8\u05D5\u05E8 \u05E2\u05D5\u05D1\u05D3 \u05D3\u05E8\u05DA \u05D4\u05E2\u05E0\u05DF \u05E9\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA. \u05DE\u05EA\u05D7\u05D1\u05E8\u05D9\u05DD \u05D1: \u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u2601\uFE0F \u05E2\u05E0\u05DF."), 15, Theme.TEXT_SECONDARY, false));
            return;
        }
        l1 = Cloud.col("monDevices").addSnapshotListener((s, e) -> {
            if (s == null) return;
            devs.clear();
            devs.addAll(s.getDocuments());
            devs.sort((a, c) -> {
                int x = ("down".equals(a.getString("st")) ? 0 : 1) - ("down".equals(c.getString("st")) ? 0 : 1);
                return x != 0 ? x : String.valueOf(a.getString("name")).compareTo(String.valueOf(c.getString("name")));
            });
            show();
        });
        l2 = Cloud.col("monAgents").addSnapshotListener((s, e) -> {
            if (s == null) return;
            agents.clear();
            agents.addAll(s.getDocuments());
            show();
        });
        show();
    }

    @Override
    protected void onDestroy() {
        if (l1 != null) l1.remove();
        if (l2 != null) l2.remove();
        super.onDestroy();
    }

    private static String hm(long t) { return t <= 0 ? "" : new java.text.SimpleDateFormat(System.currentTimeMillis() - t < 20 * 3600000L ? "HH:mm" : "d/M HH:mm", java.util.Locale.ROOT).format(new java.util.Date(t)); }

    private static long num(DocumentSnapshot d, String f) { Number n = (Number) d.get(f); return n == null ? 0 : n.longValue(); }
    private static String str(DocumentSnapshot d, String f) { String s = d.getString(f); return s == null ? "" : s; }

    private void show() {
        page.removeAllViews();
        page.addView(Theme.header(this, "\uD83D\uDEF0\uFE0F \u05E0\u05D9\u05D8\u05D5\u05E8"));
        int up = 0, down = 0;
        for (DocumentSnapshot d : devs) {
            if (Boolean.FALSE.equals(d.getBoolean("on"))) continue;
            if ("down".equals(d.getString("st"))) down++; else if ("up".equals(d.getString("st"))) up++;
        }
        TextView sum = Ui.text(this, devs.isEmpty() ? T.t("\u05E2\u05D5\u05D3 \u05D0\u05D9\u05DF \u05E6\u05D9\u05D5\u05D3 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8.")
                : "\uD83D\uDFE2 \u05EA\u05E7\u05D9\u05DF: " + up + (down > 0 ? "   \u00B7   \uD83D\uDD34 \u05DC\u05D0 \u05DE\u05D2\u05D9\u05D1: " + down : "   \u00B7   \u2705 \u05D4\u05DB\u05D5\u05DC \u05EA\u05E7\u05D9\u05DF"), 18, down > 0 ? Theme.DANGER : Theme.MINT, true);
        sum.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        page.addView(sum);
        // the PCs that check: is each one reporting?
        long now = System.currentTimeMillis();
        StringBuilder ag = new StringBuilder();
        for (DocumentSnapshot a : agents) {
            long at = num(a, "at");
            ag.append(ag.length() > 0 ? "\n" : "").append(now - at < 15 * 60000 ? "\uD83D\uDFE2 " : "\uD83D\uDD34 ").append(a.getId())
                    .append(" \u00B7 ").append(num(a, "n")).append(" \u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD").append(now - at < 15 * 60000 ? "" : " \u00B7 \u05DC\u05D0 \u05DE\u05D3\u05D5\u05D5\u05D7 \u05DE\u05D0\u05D6 " + hm(at));
        }
        TextView agv = Ui.text(this, ag.length() == 0 ? T.t("\uD83D\uDDA5\uFE0F \u05D0\u05D9\u05DF \u05E2\u05D3\u05D9\u05D9\u05DF \u05DE\u05D7\u05E9\u05D1 \u05E9\u05D1\u05D5\u05D3\u05E7. \u05DE\u05EA\u05E7\u05D9\u05E0\u05D9\u05DD \u05D0\u05EA On IT \u05DC-Windows \u05D1\u05DE\u05D7\u05E9\u05D1 \u05E9\u05D1\u05E8\u05E9\u05EA, \u05D5\u05D1\u05D5: \uD83D\uDEF0\uFE0F \u05E0\u05D9\u05D8\u05D5\u05E8 \u2190 \u2795 \u05D4\u05D5\u05E1\u05E3 \u05E6\u05D9\u05D5\u05D3.")
                : "\uD83D\uDDA5\uFE0F \u05D1\u05D5\u05D3\u05E7\u05D9\u05DD \u05DE\u05D4\u05DE\u05D7\u05E9\u05D1\u05D9\u05DD:\n" + ag, 13, Theme.TEXT_SECONDARY, false);
        agv.setPadding(0, 0, 0, Ui.dp(this, 8));
        page.addView(agv);
        LinearLayout acts = new LinearLayout(this);
        Button all = Theme.primaryButton(this, "\uD83D\uDD04 \u05D1\u05D3\u05D5\u05E7 \u05D4\u05DB\u05D5\u05DC \u05E2\u05DB\u05E9\u05D9\u05D5");
        all.setOnClickListener(v -> ask("all"));
        acts.addView(all, new LinearLayout.LayoutParams(0, -2, 1f));
        if (Sync.admin()) {
            Button add = Theme.secondaryButton(this, "\u2795 \u05E6\u05D9\u05D5\u05D3");
            add.setOnClickListener(v -> edit(null));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 0.6f);
            lp.setMarginStart(Ui.dp(this, 8));
            acts.addView(add, lp);
        }
        page.addView(acts);
        for (DocumentSnapshot d : devs) page.addView(row(d), Theme.cardParams(this));
    }

    private View row(final DocumentSnapshot d) {
        LinearLayout c = Theme.card(this);
        String st = str(d, "st");
        boolean off = Boolean.FALSE.equals(d.getBoolean("on"));
        long now = System.currentTimeMillis();
        String dot = off ? "\u23F8\uFE0F" : "up".equals(st) ? "\uD83D\uDFE2" : "down".equals(st) ? "\uD83D\uDD34" : "\u26AA";
        c.addView(Ui.text(this, dot + " " + (str(d, "name").isEmpty() ? str(d, "host") : str(d, "name")), 17, Theme.TEXT_PRIMARY, true));
        String where = "cloud".equals(str(d, "site")) ? "\u2601\uFE0F \u05E2\u05E0\u05DF" : "\uD83D\uDDA5\uFE0F " + str(d, "site").replaceFirst("^pc:", "");
        c.addView(Ui.text(this, kindLabel(str(d, "kind")) + (str(d, "client").isEmpty() ? "" : " \u00B7 " + str(d, "client")) + "\n"
                + "\u200E" + str(d, "host") + (num(d, "port") > 0 ? ":" + num(d, "port") : "") + "\u200F \u00B7 " + where, 13, Theme.TEXT_SECONDARY, false));
        TextView s = Ui.text(this, off ? T.t("\u05DE\u05D5\u05E9\u05D4\u05D4") : "down".equals(st) ? "\uD83D\uDD34 \u05DC\u05D0 \u05DE\u05D2\u05D9\u05D1 \u05DB\u05D1\u05E8 " + dur(now - num(d, "since"))
                : "up".equals(st) ? "\u05EA\u05E7\u05D9\u05DF" + (num(d, "ms") > 0 ? " \u00B7 " + num(d, "ms") + "ms" : "") + " \u00B7 \u05E0\u05D1\u05D3\u05E7 " + hm(num(d, "at"))
                : T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05D1\u05D3\u05E7"), 14, "down".equals(st) ? Theme.DANGER : Theme.TEXT_SECONDARY, "down".equals(st));
        c.addView(s);
        c.setOnClickListener(v -> menu(d));
        return c;
    }

    private void ask(String dev) {
        Map<String, Object> m = new HashMap<>();
        m.put("by", Cloud.user().getUid());
        m.put("at", System.currentTimeMillis());
        m.put("dev", dev);
        Cloud.col("monReq").add(m)
                .addOnSuccessListener(r -> Toast.makeText(this, T.t("\uD83D\uDD04 \u05D1\u05D5\u05D3\u05E7\u2026 \u05D4\u05EA\u05D5\u05E6\u05D0\u05D4 \u05EA\u05D5\u05E4\u05D9\u05E2 \u05DB\u05D0\u05DF \u05D1\u05E2\u05D5\u05D3 \u05DB\u05DE\u05D4 \u05E9\u05E0\u05D9\u05D5\u05EA"), Toast.LENGTH_SHORT).show())
                .addOnFailureListener(e -> Toast.makeText(this, T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + e.getMessage(), Toast.LENGTH_LONG).show());
    }

    private void menu(final DocumentSnapshot d) {
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        labels.add("\uD83D\uDD04 \u05D1\u05D3\u05D5\u05E7 \u05E2\u05DB\u05E9\u05D9\u05D5"); acts.add(() -> ask(d.getId()));
        final String tk = str(d, "ticket");
        if (!tk.isEmpty()) {
            labels.add("\uD83C\uDFAB \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E9\u05DC \u05D4\u05EA\u05E7\u05DC\u05D4");
            acts.add(() -> startActivity(Sync.openIntent(this, "ticket", tk)));
        }
        if (Sync.admin()) { labels.add("\u270F\uFE0F \u05E2\u05E8\u05D9\u05DB\u05D4"); acts.add(() -> edit(d)); }
        new AlertDialog.Builder(this).setTitle(str(d, "name").isEmpty() ? str(d, "host") : str(d, "name"))
                .setItems(labels.toArray(new String[0]), (x, i) -> acts.get(i).run()).show();
    }

    /** Add (d == null) or edit a device - managers only (the cloud rules check it too). */
    private void edit(final DocumentSnapshot d) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
        final EditText name = field(f, "\u05E9\u05DD", d == null ? "" : str(d, "name"), "\u05E0\u05EA\u05D1 \u05E8\u05D0\u05E9\u05D9 \u2013 \u05DE\u05E9\u05E8\u05D3", false);
        f.addView(Ui.text(this, T.t("\u05E1\u05D5\u05D2"), 13, Theme.TEXT_SECONDARY, false));
        final Spinner kind = new Spinner(this);
        String[] kl = new String[KINDS.length];
        int ki = 0;
        for (int i = 0; i < KINDS.length; i++) { kl[i] = KINDS[i][1]; if (d != null && KINDS[i][0].equals(str(d, "kind"))) ki = i; }
        kind.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, kl));
        kind.setSelection(ki);
        f.addView(kind);
        final EditText host = field(f, "\u05DB\u05EA\u05D5\u05D1\u05EA IP / \u05E9\u05DD \u05DE\u05D7\u05E9\u05D1", d == null ? "" : str(d, "host"), "192.168.1.1", true);
        final EditText port = field(f, "\u05E4\u05D5\u05E8\u05D8 (\u05E8\u05D9\u05E7 = ping)", d == null || num(d, "port") == 0 ? "" : String.valueOf(num(d, "port")), "80 / 443 / 554", true);
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        final EditText client = field(f, "\u05DC\u05E7\u05D5\u05D7 / \u05DE\u05E7\u05D5\u05DD", d == null ? "" : str(d, "client"), "", false);
        f.addView(Ui.text(this, T.t("\u05E0\u05D1\u05D3\u05E7 \u05DE"), 13, Theme.TEXT_SECONDARY, false));
        final List<String> siteIds = new ArrayList<>();
        List<String> siteNames = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (DocumentSnapshot a : agents) {
            siteIds.add("pc:" + a.getId());
            siteNames.add("\uD83D\uDDA5\uFE0F " + a.getId() + (now - num(a, "at") < 15 * 60000 ? "" : " (\u05DC\u05D0 \u05DE\u05D3\u05D5\u05D5\u05D7)"));
        }
        if (d != null && str(d, "site").startsWith("pc:") && !siteIds.contains(str(d, "site"))) { siteIds.add(str(d, "site")); siteNames.add("\uD83D\uDDA5\uFE0F " + str(d, "site").substring(3)); }
        siteIds.add("cloud");
        siteNames.add("\u2601\uFE0F \u05D4\u05E2\u05E0\u05DF \u2013 \u05DB\u05EA\u05D5\u05D1\u05EA \u05E6\u05D9\u05D1\u05D5\u05E8\u05D9\u05EA");
        final Spinner site = new Spinner(this);
        site.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, siteNames));
        if (d != null && siteIds.contains(str(d, "site"))) site.setSelection(siteIds.indexOf(str(d, "site")));
        f.addView(site);
        final CheckBox on = new CheckBox(this);
        on.setText(T.t("\u05E4\u05E2\u05D9\u05DC \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8"));
        on.setChecked(d == null || !Boolean.FALSE.equals(d.getBoolean("on")));
        f.addView(on);
        if (agents.isEmpty()) f.addView(Ui.text(this, T.t("\u2139\uFE0F \u05E6\u05D9\u05D5\u05D3 \u05D1\u05E8\u05E9\u05EA \u05D4\u05E4\u05E0\u05D9\u05DE\u05D9\u05EA \u05E0\u05D1\u05D3\u05E7 \u05E8\u05E7 \u05DE\u05DE\u05D7\u05E9\u05D1 \u05E2\u05DD On IT \u05DC-Windows \u05D1\u05D0\u05D5\u05EA\u05D4 \u05E8\u05E9\u05EA. \u05D1\u05DC\u05D9 \u05DE\u05D7\u05E9\u05D1 \u05DB\u05D6\u05D4 \u2013 \u05E8\u05E7 \u05DB\u05EA\u05D5\u05D1\u05D5\u05EA \u05E6\u05D9\u05D1\u05D5\u05E8\u05D9\u05D5\u05EA (\u2601\uFE0F \u05E2\u05E0\u05DF)."), 12, Theme.WARNING, false));
        ScrollView sv = new ScrollView(this);
        sv.addView(f);
        AlertDialog.Builder bld = new AlertDialog.Builder(this).setTitle(d == null ? "\u2795 \u05E6\u05D9\u05D5\u05D3 \u05D7\u05D3\u05E9 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8" : "\u270F\uFE0F \u05E2\u05E8\u05D9\u05DB\u05EA \u05E6\u05D9\u05D5\u05D3").setView(sv)
                .setPositiveButton("\uD83D\uDCBE \u05E9\u05DE\u05D5\u05E8", null).setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null);
        if (d != null) bld.setNeutralButton("\uD83D\uDDD1\uFE0F \u05DE\u05D7\u05E7", (x, w) -> new AlertDialog.Builder(this).setMessage("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05DE\u05D4\u05E0\u05D9\u05D8\u05D5\u05E8?")
                .setPositiveButton("\u05DE\u05D7\u05E7", (y, z) -> d.getReference().delete()).setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show());
        final AlertDialog dlg = bld.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String h = host.getText().toString().trim();
            if (!hostOk(h)) { host.setError(T.t("\u05DB\u05EA\u05D5\u05D1\u05EA \u05DC\u05D0 \u05EA\u05E7\u05D9\u05E0\u05D4")); return; }
            int p = 0;
            try { p = Math.max(0, Math.min(65535, Integer.parseInt(port.getText().toString().trim()))); } catch (Exception ignored) { }
            Map<String, Object> m = new HashMap<>();
            m.put("name", name.getText().toString().trim().isEmpty() ? h : name.getText().toString().trim());
            m.put("kind", KINDS[kind.getSelectedItemPosition()][0]);
            m.put("host", h);
            m.put("port", p);
            m.put("client", client.getText().toString().trim());
            m.put("site", siteIds.get(site.getSelectedItemPosition()));
            m.put("on", on.isChecked());
            if (d == null) {
                m.put("st", "unknown"); m.put("since", System.currentTimeMillis()); m.put("at", 0); m.put("ms", 0); m.put("ticket", "");
                m.put("by", Cloud.user().getUid()); m.put("created", System.currentTimeMillis());
                Cloud.col("monDevices").add(m).addOnSuccessListener(r -> ask(r.getId()));
            } else d.getReference().update(m);
            dlg.dismiss();
        });
    }

    private EditText field(LinearLayout f, String label, String val, String hint, boolean ltr) {
        f.addView(Ui.text(this, T.t(label), 13, Theme.TEXT_SECONDARY, false));
        EditText e = new EditText(this);
        e.setText(val);
        e.setHint(hint);
        e.setSingleLine(true);
        if (ltr) { e.setTextDirection(View.TEXT_DIRECTION_LTR); e.setGravity(Gravity.END); }
        f.addView(e);
        return e;
    }
}
