package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * In a ticket: more outsourcing providers besides the main one (each with its status there, details by WhatsApp,
 * replies update its status), and "\uD83D\uDCE4 update by WhatsApp" to the ticket's group or to each person separately.
 */
final class TicketPeople {
    interface Host {
        /** The ticket, saved (null when it cannot be saved yet). */
        TicketDb.Ticket ensure();
        void changed();
    }

    private final Activity a;
    private final Host host;
    private final LinearLayout list;

    TicketPeople(Activity a, Host host, LinearLayout list) { this.a = a; this.host = host; this.list = list; }

    // ------------------------------------------------------------------ more providers

    void refresh(TicketDb.Ticket t) {
        list.removeAllViews();
        if (t == null) return;
        TicketExtra x = TicketExtra.parse(t.extra);
        for (final TicketExtra.Prov p : x.provs) {
            TextView row = Ui.text(a, "\uD83E\uDD1D " + p.name + "  \u00B7  " + Outsource.label(p.status), 15, Theme.TEXT_PRIMARY, false);
            int pad = Ui.dp(a, 8);
            row.setPadding(pad, pad, pad, pad);
            row.setOnClickListener(v -> provMenu(p.name));
            list.addView(row);
        }
    }

    void add() {
        final TicketDb.Ticket t = host.ensure();
        if (t == null) return;
        final TicketExtra x = TicketExtra.parse(t.extra);
        final List<TicketDb.Provider> opts = new ArrayList<>();
        for (TicketDb.Provider p : TicketDb.get(a).providers())
            if (!p.name.equalsIgnoreCase(t.provider) && x.find(p.name) == null) opts.add(p);
        String[] names = new String[opts.size() + 1];
        for (int i = 0; i < opts.size(); i++) names[i] = "\uD83E\uDD1D " + opts.get(i).name;
        names[opts.size()] = "\u2699\uFE0F " + T.t("\u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA \u05D7\u05D3\u05E9 / \u05E0\u05D9\u05D4\u05D5\u05DC\u2026");
        new AlertDialog.Builder(a).setTitle("\u2795 " + T.t("\u05D2\u05D5\u05E8\u05DD \u05DE\u05D8\u05E4\u05DC \u05E0\u05D5\u05E1\u05E3")).setItems(names, (d, i) -> {
            if (i == opts.size()) { a.startActivity(new Intent(a, ProvidersActivity.class)); return; }
            TicketDb.Provider p = opts.get(i);
            if (x.add(p.name, p.phone, t.provider)) {
                save(t, x);
                TicketDb.get(a).addNote(t.id, "\uD83E\uDD1D " + T.t("\u05D2\u05D5\u05E8\u05DD \u05DE\u05D8\u05E4\u05DC \u05E0\u05D5\u05E1\u05E3: ") + p.name);
                host.changed();
                refresh(t);
                if (!p.phone.trim().isEmpty()) new AlertDialog.Builder(a).setMessage(T.t("\u05DC\u05E9\u05DC\u05D5\u05D7 \u05DC") + p.name + T.t(" \u05D0\u05EA \u05E4\u05E8\u05D8\u05D9 \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4?"))
                        .setPositiveButton(T.t("\u05E9\u05DC\u05D7"), (d2, w) -> sendDetails(p.name)).setNegativeButton(T.t("\u05DC\u05D0 \u05E2\u05DB\u05E9\u05D9\u05D5"), null).show();
            }
        }).show();
    }

    private void provMenu(final String name) {
        final TicketDb.Ticket t = host.ensure();
        if (t == null) return;
        final TicketExtra x = TicketExtra.parse(t.extra);
        final TicketExtra.Prov p = x.find(name);
        if (p == null) return;
        List<String> items = new ArrayList<>();
        items.add("\uD83D\uDCAC " + T.t("\u05E9\u05DC\u05D7 \u05E4\u05E8\u05D8\u05D9 \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"));
        items.add("\uD83D\uDD01 " + T.t("\u05D1\u05E7\u05E9 \u05E2\u05D3\u05DB\u05D5\u05DF \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"));
        for (int i = 1; i < Outsource.KEYS.length; i++) items.add("\uD83D\uDCE6 " + T.t("\u05E1\u05D8\u05D8\u05D5\u05E1: ") + Outsource.LABELS[i]);
        items.add("\uD83D\uDDD1 " + T.t("\u05D4\u05E1\u05E8 \u05DE\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4"));
        new AlertDialog.Builder(a).setTitle("\uD83E\uDD1D " + p.name + " \u00B7 " + Outsource.label(p.status)).setItems(items.toArray(new String[0]), (d, i) -> {
            if (i == 0) { sendDetails(p.name); return; }
            if (i == 1) {
                waTo(p.phone, T.t("\u05E9\u05DC\u05D5\u05DD, \u05DE\u05D4 \u05D4\u05DE\u05E6\u05D1 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + " (" + t.title + ")?" + Outsource.footer(t), p.name);
                return;
            }
            if (i == items.size() - 1) {
                x.remove(p.name);
                save(t, x);
                TicketDb.get(a).addNote(t.id, "\uD83D\uDDD1 " + T.t("\u05D4\u05D5\u05E1\u05E8 \u05D2\u05D5\u05E8\u05DD \u05DE\u05D8\u05E4\u05DC: ") + p.name);
            } else {
                String prev = p.status;
                p.status = Outsource.KEYS[i - 1];
                save(t, x);
                TicketDb.get(a).addNote(t.id, "\uD83E\uDD1D " + p.name + ": " + Outsource.label(prev) + " \u2190 " + Outsource.label(p.status));
            }
            host.changed();
            refresh(t);
        }).show();
    }

    private void sendDetails(String name) {
        TicketDb.Ticket t = host.ensure();
        if (t == null) return;
        TicketExtra x = TicketExtra.parse(t.extra);
        TicketExtra.Prov p = x.find(name);
        if (p == null) return;
        if (p.status.isEmpty()) { p.status = "Sent"; save(t, x); refresh(t); }
        waTo(p.phone, Outsource.details(a, t) + Outsource.footer(t), p.name);
    }

    /** The provider's phone (the list's own, else the providers list). */
    private String phoneOf(String name, String own) {
        if (own != null && !own.trim().isEmpty()) return own.trim();
        TicketDb.Provider p = TicketDb.get(a).providerByName(name);
        return p == null ? "" : p.phone.trim();
    }

    private void waTo(String phone, String text, String who) {
        TicketDb.Ticket t = host.ensure();
        String ph = phoneOf(who, phone);
        if (ph.isEmpty()) { Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC") + who + T.t(" \u2013 \u05D4\u05D5\u05E1\u05E3 \u05D0\u05D5\u05EA\u05D5 \u05D1'\u05E0\u05D9\u05D4\u05D5\u05DC'"), Toast.LENGTH_LONG).show(); return; }
        if (t != null) {
            Ask.register(a, "t:" + t.id, "", ph);
            TicketDb.get(a).addNote(t.id, T.t("\u05E0\u05E9\u05DC\u05D7 \u05DC") + who + T.t(" \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"));
            host.changed();
        }
        open(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(ph) + "?text=" + Uri.encode(text))));
    }

    private void save(TicketDb.Ticket t, TicketExtra x) {
        t.extra = x.toJson();
        TicketDb.get(a).save(t);
    }

    // ------------------------------------------------------------------ \uD83D\uDCE4 update to several people

    /** Pure (unit-tested): the default update text. */
    static String updateText(long id, String title, String client, String status, String mainProv, String mainStatus, List<TicketExtra.Prov> more) {
        StringBuilder sb = new StringBuilder();
        sb.append("\uD83D\uDCCB ").append(T.t("\u05E2\u05D3\u05DB\u05D5\u05DF \u2013 \u05E7\u05E8\u05D9\u05D0\u05D4 #")).append(id).append(title == null || title.isEmpty() ? "" : ": " + title);
        if (client != null && !client.isEmpty()) sb.append("\n\uD83D\uDC64 ").append(T.t("\u05DC\u05E7\u05D5\u05D7: ")).append(client);
        sb.append("\n\uD83D\uDCCC ").append(T.t("\u05E1\u05D8\u05D8\u05D5\u05E1: ")).append(status);
        if (mainProv != null && !mainProv.isEmpty()) sb.append("\n\uD83E\uDD1D ").append(mainProv).append(mainStatus == null || mainStatus.isEmpty() ? "" : ": " + Outsource.label(mainStatus));
        for (TicketExtra.Prov p : more) sb.append("\n\uD83E\uDD1D ").append(p.name).append(p.status.isEmpty() ? "" : ": " + Outsource.label(p.status));
        return sb.append("\n").toString();
    }

    void update() {
        final TicketDb.Ticket t = host.ensure();
        if (t == null) return;
        final TicketExtra x = TicketExtra.parse(t.extra);
        final EditText e = new EditText(a);
        e.setText(updateText(t.id, t.title, t.clientName, He.status(t.status), t.provider, t.outStatus, x.provs));
        e.setMinLines(4);
        new AlertDialog.Builder(a).setTitle("\uD83D\uDCE4 " + T.t("\u05E2\u05D3\u05DB\u05D5\u05DF \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2013 \u05D4\u05D5\u05E1\u05E3 \u05DE\u05D4 \u05E9\u05D7\u05D3\u05E9")).setView(e)
                .setPositiveButton(T.t("\u05D4\u05DE\u05E9\u05DA"), (d, w) -> toWhom(e.getText().toString().trim()))
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private void toWhom(final String text) {
        if (text.isEmpty()) return;
        final TicketDb.Ticket t = host.ensure();
        if (t == null) return;
        final TicketExtra x = TicketExtra.parse(t.extra);
        List<String> items = new ArrayList<>();
        if (x.hasGroup()) items.add("\uD83D\uDC65 " + T.t("\u05DC\u05E7\u05D1\u05D5\u05E6\u05D4: ") + x.groupName);
        items.add("\uD83D\uDC65 " + (x.hasGroup() ? T.t("\u05E7\u05D1\u05D5\u05E6\u05D4 \u05D0\u05D7\u05E8\u05EA\u2026") : T.t("\u05DC\u05E7\u05D1\u05D5\u05E6\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4\u2026")));
        items.add("\uD83D\uDC64 " + T.t("\u05DC\u05DB\u05DC \u05D0\u05D7\u05D3 \u05D1\u05E0\u05E4\u05E8\u05D3\u2026"));
        new AlertDialog.Builder(a).setTitle("\uD83D\uDCE4 " + T.t("\u05DC\u05E9\u05DC\u05D5\u05D7 \u05DC\u2026")).setItems(items.toArray(new String[0]), (d, i) -> {
            int k = x.hasGroup() ? i : i + 1;
            if (k == 0) toGroup(t, x, text);
            else if (k == 1) pickGroup(t, x, text);
            else each(t, x, text);
        }).show();
    }

    private void pickGroup(final TicketDb.Ticket t, final TicketExtra x, final String text) {
        final List<WaRecent.Group> gs = WaRecent.groups(a);
        String[] names = new String[gs.size() + 1];
        for (int i = 0; i < gs.size(); i++) names[i] = "\uD83D\uDC65 " + gs.get(i).name;
        names[gs.size()] = "\uD83D\uDCF2 " + T.t("\u05D1\u05D7\u05D9\u05E8\u05D4 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 (\u05D1\u05DC\u05D9 \u05DC\u05E9\u05DE\u05D5\u05E8)");
        new AlertDialog.Builder(a).setTitle(T.t("\u05D0\u05D9\u05D6\u05D5 \u05E7\u05D1\u05D5\u05E6\u05D4? (\u05E0\u05E9\u05DE\u05E8\u05EA \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4)"))
                .setMessage(gs.isEmpty() ? T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05E8\u05D0\u05D5 \u05E7\u05D1\u05D5\u05E6\u05D5\u05EA. \u05E7\u05D1\u05D5\u05E6\u05D4 \u05DE\u05D5\u05E4\u05D9\u05E2\u05D4 \u05DB\u05D0\u05DF \u05D0\u05D7\u05E8\u05D9 \u05E9\u05DE\u05D2\u05D9\u05E2\u05D4 \u05DE\u05DE\u05E0\u05D4 \u05D4\u05D5\u05D3\u05E2\u05D4 (\u05D4\u05EA\u05E8\u05D0\u05D4).") : null)
                .setItems(names, (d, i) -> {
                    if (i == gs.size()) { shareToWhatsApp(text); note(t, T.t("\u05E0\u05E9\u05DC\u05D7 \u05E2\u05D3\u05DB\u05D5\u05DF \u05DC\u05E7\u05D1\u05D5\u05E6\u05D4 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4")); return; }
                    WaRecent.Group g = gs.get(i);
                    x.groupName = g.name; x.groupJid = g.jid; x.groupPkg = g.pkg;
                    save(t, x);
                    toGroup(t, x, text);
                }).show();
    }

    private void toGroup(TicketDb.Ticket t, TicketExtra x, String text) {
        note(t, "\uD83D\uDC65 " + T.t("\u05E0\u05E9\u05DC\u05D7 \u05E2\u05D3\u05DB\u05D5\u05DF \u05DC\u05E7\u05D1\u05D5\u05E6\u05D4 ") + x.groupName + ":\n" + text);
        if (!x.groupJid.isEmpty()) {
            try {
                Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra("jid", x.groupJid);
                String pkg = !x.groupPkg.isEmpty() && WaApp.installed(x.groupPkg) ? x.groupPkg : WaApp.installed("com.whatsapp.w4b") ? "com.whatsapp.w4b" : "com.whatsapp";
                a.startActivity(i.setPackage(pkg));
                return;
            } catch (Exception e) { Err.log(e); }
        }
        Toast.makeText(a, T.t("\u05D1\u05D7\u05E8 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D0\u05EA \u05D4\u05E7\u05D1\u05D5\u05E6\u05D4: ") + x.groupName, Toast.LENGTH_LONG).show();
        shareToWhatsApp(text);
    }

    private void shareToWhatsApp(String text) {
        open(WaApp.send(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)));
    }

    // each separately: one chat after the other (back in the ticket \u2013 the next one)
    private static final List<String[]> queue = new ArrayList<>();   // {name, phone, text}
    private static long queueTicket;

    private void each(final TicketDb.Ticket t, TicketExtra x, final String text) {
        final List<String[]> people = new ArrayList<>();   // {label, name, phone}
        if (!t.clientPhone.trim().isEmpty()) people.add(new String[]{"\uD83D\uDC64 " + T.t("\u05DC\u05E7\u05D5\u05D7: ") + t.clientName, t.clientName.isEmpty() ? t.clientPhone : t.clientName, t.clientPhone});
        if (!t.assignee.isEmpty()) {
            Team.Member m = Team.byName(a, t.assignee);
            if (m != null && !m.phone.trim().isEmpty()) people.add(new String[]{"\uD83D\uDC77 " + t.assignee, t.assignee, m.phone});
        }
        if (!t.provider.isEmpty()) { String ph = phoneOf(t.provider, ""); if (!ph.isEmpty()) people.add(new String[]{"\uD83E\uDD1D " + t.provider, t.provider, ph}); }
        for (TicketExtra.Prov p : x.provs) { String ph = phoneOf(p.name, p.phone); if (!ph.isEmpty()) people.add(new String[]{"\uD83E\uDD1D " + p.name, p.name, ph}); }
        if (people.isEmpty()) { Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05E0\u05D9\u05DD \u05DC\u05DE\u05E9\u05EA\u05EA\u05E4\u05D9\u05DD \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4"), Toast.LENGTH_LONG).show(); return; }
        String[] labels = new String[people.size()];
        final boolean[] on = new boolean[people.size()];
        for (int i = 0; i < people.size(); i++) { labels[i] = people.get(i)[0]; on[i] = !labels[i].startsWith("\uD83D\uDC64"); }   // the client: only when chosen
        new AlertDialog.Builder(a).setTitle("\uD83D\uDC64 " + T.t("\u05DC\u05DE\u05D9 \u05DC\u05E9\u05DC\u05D5\u05D7?")).setMultiChoiceItems(labels, on, (d, i, c) -> on[i] = c)
                .setPositiveButton(T.t("\u05E9\u05DC\u05D7"), (d, w) -> {
                    queue.clear();
                    queueTicket = t.id;
                    List<String> who = new ArrayList<>();
                    for (int i = 0; i < people.size(); i++) if (on[i]) { queue.add(new String[]{people.get(i)[1], people.get(i)[2], text}); who.add(people.get(i)[1]); }
                    if (queue.isEmpty()) return;
                    note(t, "\uD83D\uDCE4 " + T.t("\u05E2\u05D3\u05DB\u05D5\u05DF \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC: ") + android.text.TextUtils.join(", ", who) + "\n" + text);
                    next();
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private void next() {
        if (queue.isEmpty()) return;
        String[] q = queue.remove(0);
        open(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(q[1]) + "?text=" + Uri.encode(q[2]))));
    }

    /** From the ticket's onResume: back from WhatsApp \u2013 offer the next person. */
    void resume(TicketDb.Ticket t) {
        if (queue.isEmpty() || t == null || t.id != queueTicket) return;
        String nm = queue.get(0)[0];
        new AlertDialog.Builder(a).setTitle("\uD83D\uDCE4 " + T.t("\u05D4\u05D1\u05D0 \u05D1\u05EA\u05D5\u05E8"))
                .setMessage(T.t("\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D0\u05EA \u05D4\u05E2\u05D3\u05DB\u05D5\u05DF \u05DC") + nm + "?" + (queue.size() > 1 ? "\n(" + T.t("\u05E0\u05E9\u05D0\u05E8\u05D5 ") + queue.size() + ")" : ""))
                .setPositiveButton(T.t("\u05E9\u05DC\u05D7"), (d, w) -> next())
                .setNegativeButton(T.t("\u05E1\u05D9\u05D5\u05DD"), (d, w) -> queue.clear())
                .setCancelable(false).show();
    }

    private void note(TicketDb.Ticket t, String s) {
        TicketDb.get(a).addNote(t.id, s);
        host.changed();
    }

    private void open(Intent i) {
        try { a.startActivity(i); }
        catch (Exception e) { Err.log(e); Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DC\u05E4\u05E2\u05D5\u05DC\u05D4 \u05D6\u05D5"), Toast.LENGTH_SHORT).show(); }
    }
}
