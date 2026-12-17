package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * More than one contact on a ticket or a task, each with call / WhatsApp / e-mail,
 * plus files attached to the ticket / task that go with WhatsApp and e-mail.
 * Keyed by the files prefix: "t12" (ticket 12), "k5" (task 5), "kx\u2026" (a task not saved yet).
 */
final class ExtraContacts {
    private ExtraContacts() { }

    static final class P {
        String name = "", phone = "", email = "";
    }

    /** Returns the prefix, saving the ticket / task first if needed; null = cannot (e.g. empty form). */
    interface Prefix {
        String get();
    }

    /** Text for the message: subject + body. */
    interface Msg {
        String[] get();
    }

    /** A screen that must get the message ready first (the ticket's short AI summary) before msg.get(). */
    interface Prep { void prepOut(Runnable go); }

    /** Redraws the open section after a file pick (called from onActivityResult). */
    static Runnable pending;

    // ------------------------------------------------------------------ store

    private static String key(String prefix) {
        return "xc_" + prefix;
    }

    static List<P> list(Context c, String prefix) {
        List<P> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(CallLogger.prefs(c).getString(key(prefix), "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                P p = new P();
                p.name = o.optString("n");
                p.phone = o.optString("p");
                p.email = o.optString("e");
                out.add(p);
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return out;
    }

    static void save(Context c, String prefix, List<P> ps) {
        JSONArray a = new JSONArray();
        try {
            for (P p : ps) a.put(new JSONObject().put("n", p.name).put("p", p.phone).put("e", p.email));
        } catch (Exception ignored) { Err.log(ignored); }
        if (ps.isEmpty()) CallLogger.prefs(c).edit().remove(key(prefix)).apply();
        else CallLogger.prefs(c).edit().putString(key(prefix), a.toString()).apply();
    }

    /** A task saved for the first time: move its contacts and files from the temporary prefix. */
    static void rename(Context c, String from, String to) {
        List<P> ps = list(c, from);
        if (!ps.isEmpty()) {
            save(c, to, ps);
            save(c, from, new ArrayList<>());
        }
        TaskFiles.rename(c, from, to);
    }

    static void deleteAll(Context c, String prefix) {
        save(c, prefix, new ArrayList<>());
        TaskFiles.deleteAll(c, prefix);
    }

    // ------------------------------------------------------------------ UI section

    /**
     * Adds the "\uD83D\uDC65 Contacts and files" section to {@code box}.
     * {@code known} is the prefix when the ticket / task already exists, else null (asked from {@code prefix} on first use).
     */
    static void section(final Activity a, final LinearLayout box, final String known, final Prefix prefix, final Msg msg) {
        final LinearLayout sec = new LinearLayout(a);
        sec.setOrientation(LinearLayout.VERTICAL);
        box.addView(sec);
        final String[] pre = {known};
        final Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            sec.removeAllViews();
            List<P> ps = pre[0] == null ? new ArrayList<>() : list(a, pre[0]);
            List<java.io.File> fs = pre[0] == null ? new ArrayList<>() : TaskFiles.list(a, pre[0]);
            TextView h = Ui.text(a, "\uD83D\uDC65 " + T.t("\u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8 \u05E0\u05D5\u05E1\u05E4\u05D9\u05DD") + (ps.isEmpty() ? "" : " (" + ps.size() + ")"), 13, Ui.MUTED, true);
            h.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 4));
            sec.addView(h);
            for (final P p : ps) sec.addView(row(a, p, () -> pre[0], msg, () -> {
                List<P> all = list(a, pre[0]);
                for (int i = 0; i < all.size(); i++) {
                    P x = all.get(i);
                    if (x.name.equals(p.name) && x.phone.equals(p.phone)) { all.remove(i); break; }
                }
                save(a, pre[0], all);
                draw[0].run();
            }));
            // files
            StringBuilder fl = new StringBuilder("\uD83D\uDCCE " + T.t("\u05E7\u05D1\u05E6\u05D9\u05DD \u05DC\u05E9\u05DC\u05D9\u05D7\u05D4: ") + fs.size());
            for (int i = 0; i < fs.size() && i < 3; i++) fl.append("\n   \uD83D\uDCC4 ").append(TaskFiles.shownName(fs.get(i)));
            if (fs.size() > 3) fl.append("\n   \u2026");
            TextView ft = Ui.text(a, fl.toString(), 13, Ui.MUTED, false);
            ft.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 2));
            ft.setOnClickListener(v -> {
                if (pre[0] == null) return;
                pending = draw[0];
                TaskFiles.manage(a, pre[0], draw[0]);
            });
            sec.addView(ft);
            LinearLayout btns = new LinearLayout(a);
            btns.addView(btn(a, "\uFF0B " + T.t("\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8"), v -> {
                if (pre[0] == null) pre[0] = prefix.get();
                if (pre[0] == null) return;
                add(a, pre[0], draw[0]);
            }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            btns.addView(btn(a, "\uD83D\uDCCE " + T.t("\u05E6\u05E8\u05E3 \u05E7\u05D5\u05D1\u05E5"), v -> {
                if (pre[0] == null) pre[0] = prefix.get();
                if (pre[0] == null) return;
                pending = draw[0];
                TaskFiles.pick(a, pre[0]);
            }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            int withMail = 0;
            for (P p : ps) if (!p.email.isEmpty()) withMail++;
            if (withMail >= 2) {
                btns.addView(btn(a, "\u2709\uFE0F " + T.t("\u05DE\u05D9\u05D9\u05DC \u05DC\u05DB\u05D5\u05DC\u05DD"), v -> mailAll(a, pre[0], msg)),
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            for (int i = 0; i < btns.getChildCount(); i++) {
                LinearLayout.LayoutParams bl = (LinearLayout.LayoutParams) btns.getChildAt(i).getLayoutParams();
                bl.setMargins(Ui.dp(a, 3), Ui.dp(a, 4), Ui.dp(a, 3), 0);
            }
            sec.addView(btns);
        };
        draw[0].run();
    }

    private static View row(final Activity a, final P p, final Prefix pre, final Msg msg, final Runnable remove) {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        r.setBackground(Ui.rounded(0xFF151C1D, 8, a));
        r.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, Ui.dp(a, 3), 0, Ui.dp(a, 3));
        r.setLayoutParams(lp);
        LinearLayout txt = new LinearLayout(a);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView n = Ui.text(a, p.name.isEmpty() ? p.phone : p.name, 14, Theme.TEXT_PRIMARY, true);
        n.setSingleLine(true);
        txt.addView(n);
        String sub = p.phone + (p.email.isEmpty() ? "" : (p.phone.isEmpty() ? "" : "  \u00B7  ") + p.email);
        if (!sub.isEmpty()) {
            TextView s = Ui.text(a, sub, 12, 0xFF8E9C9A, false);
            s.setSingleLine(true);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            txt.addView(s);
        }
        r.addView(txt, new LinearLayout.LayoutParams(0, -2, 1f));
        if (!p.phone.isEmpty()) {
            r.addView(icon(a, R.drawable.ic_t_phone, T.t("\u05D4\u05EA\u05E7\u05E9\u05E8"), v -> {
                try { a.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + p.phone))); } catch (Exception ignored) { Err.log(ignored); }
            }));
            r.addView(icon(a, R.drawable.ic_t_chat, T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), v -> send(a, 1, p, pre.get(), msg)));
        }
        if (!p.email.isEmpty()) r.addView(icon(a, R.drawable.ic_t_mail, T.t("\u05DE\u05D9\u05D9\u05DC"), v -> send(a, 2, p, pre.get(), msg)));
        TextView x = Ui.text(a, "\u2715", 16, 0xFF6F7F7C, false);
        x.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 8), Ui.dp(a, 6));
        x.setContentDescription(T.t("\u05D4\u05E1\u05E8"));
        x.setOnClickListener(v -> new AlertDialog.Builder(a).setMessage(T.t("\u05DC\u05D4\u05E1\u05D9\u05E8 \u05D0\u05EA ") + (p.name.isEmpty() ? p.phone : p.name) + "?")
                .setPositiveButton(T.t("\u05D4\u05E1\u05E8"), (d, w) -> remove.run()).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show());
        r.addView(x);
        return r;
    }

    private static View btn(Activity a, String text, View.OnClickListener l) {
        TextView b = new TextView(a);
        b.setText(text);
        b.setTextSize(13);
        b.setGravity(android.view.Gravity.CENTER);
        b.setSingleLine(true);
        b.setTextColor(Theme.TEXT_PRIMARY);
        b.setTypeface(Theme.typeface(1));
        b.setBackground(Theme.buttonShape(a, false));
        b.setMinHeight(Ui.dp(a, 40));
        b.setPadding(Ui.dp(a, 6), 0, Ui.dp(a, 6), 0);
        b.setOnClickListener(l);
        return b;
    }

    private static View icon(Activity a, int res, String desc, View.OnClickListener l) {
        ImageView b = new ImageView(a);
        b.setImageResource(res);
        b.setColorFilter(0xFF9FB0AD);
        int pd = Ui.dp(a, 8);
        b.setPadding(pd, pd, pd, pd);
        b.setBackground(Ui.rounded(0xFF1C2628, 8, a));
        b.setContentDescription(desc);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, 36), Ui.dp(a, 36));
        lp.setMarginStart(Ui.dp(a, 6));
        b.setLayoutParams(lp);
        return b;
    }

    /** Pick a person: suggestions from the Excel clients and the phone's contacts; phone / e-mail editable. */
    private static void add(final Activity a, final String prefix, final Runnable after) {
        LinearLayout lay = new LinearLayout(a);
        lay.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 18);
        lay.setPadding(pad, Ui.dp(a, 8), pad, 0);
        final AutoCompleteTextView who = new AutoCompleteTextView(a);
        who.setHint("\uD83D\uDC64 " + T.t("\u05E9\u05DD (\u05DE\u05D4\u05D0\u05E7\u05E1\u05DC \u05D0\u05D5 \u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8)"));
        who.setThreshold(1);
        lay.addView(who);
        final EditText phone = new EditText(a);
        phone.setHint("\uD83D\uDCDE " + T.t("\u05D8\u05DC\u05E4\u05D5\u05DF"));
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        lay.addView(phone);
        final EditText mail = new EditText(a);
        mail.setHint("\u2709\uFE0F " + T.t("\u05DE\u05D9\u05D9\u05DC"));
        mail.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        lay.addView(mail);

        final List<String[]> people = new ArrayList<>();   // name, phone, email
        final List<String> names = new ArrayList<>();
        ClientStore st = Data.get(a);
        for (int r = 0; r < st.rows.size(); r++) {
            String n = st.name(r);
            if (n == null || n.trim().isEmpty() || names.contains(n.trim())) continue;
            names.add(n.trim());
            people.add(new String[]{n.trim(), st.firstPhone(r), TasksActivity.emailOf(st, r)});
        }
        for (String[] cp : Loans.phoneContacts(a)) {
            if (names.contains(cp[0])) continue;
            names.add(cp[0]);
            people.add(new String[]{cp[0], cp[1], ""});
        }
        final TextView mailNote = Ui.text(a, "", 12, Ui.MUTED, false);
        lay.addView(mailNote);
        final boolean[] typed = {false}, setting = {false};   // the user typed the e-mail himself: don't overwrite
        mail.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence q, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence q, int x, int y, int z) { }
            @Override public void afterTextChanged(android.text.Editable e) { if (!setting[0]) typed[0] = e.length() > 0; }
        });
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable look = () -> {
            if (typed[0] || !mail.getText().toString().trim().isEmpty()) return;
            String n = who.getText().toString().trim(), ph = phone.getText().toString().trim();
            if (n.length() < 2 && ph.replaceAll("[^0-9]", "").length() < 7) return;
            mailNote.setText("\uD83D\uDD0E " + T.t("\u05DE\u05D7\u05E4\u05E9 \u05DE\u05D9\u05D9\u05DC \u05D1\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8, \u05D1\u05DE\u05D9\u05D9\u05DC\u05D9\u05DD \u05D5\u05D1-Outlook\u2026"));
            EmailFind.find(a, n, ph, (m, where) -> {
                if (typed[0] || !mail.getText().toString().trim().isEmpty()) { mailNote.setText(""); return; }
                if (m.isEmpty()) { mailNote.setText(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05DE\u05D9\u05D9\u05DC \u2013 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05E7\u05DC\u05D9\u05D3")); return; }
                setting[0] = true; mail.setText(m); setting[0] = false;
                mailNote.setText("\u2709\uFE0F " + T.t("\u05D4\u05DE\u05D9\u05D9\u05DC \u05E0\u05DE\u05E6\u05D0 \u05D1") + T.t(where));
            });
        };
        android.text.TextWatcher relook = new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence q, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence q, int x, int y, int z) { }
            @Override public void afterTextChanged(android.text.Editable e) { h.removeCallbacks(look); h.postDelayed(look, 900); }
        };
        who.addTextChangedListener(relook);
        phone.addTextChangedListener(relook);
        who.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_dropdown_item_1line, names));
        who.setOnItemClickListener((parent, view, pos, id) -> {
            String n = String.valueOf(parent.getItemAtPosition(pos));
            for (String[] p : people) if (p[0].equals(n)) {
                phone.setText(p[1]);
                String m = p[2].isEmpty() ? contactEmail(a, n) : p[2];
                if (!m.isEmpty()) { setting[0] = true; mail.setText(m); setting[0] = false; }
                break;
            }
        });
        new AlertDialog.Builder(a)
                .setTitle("\uD83D\uDC65 " + T.t("\u05D4\u05D5\u05E1\u05E4\u05EA \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8"))
                .setView(lay)
                .setPositiveButton(T.t("\u05D4\u05D5\u05E1\u05E3"), (d, w) -> {
                    P p = new P();
                    p.name = who.getText().toString().trim();
                    p.phone = phone.getText().toString().trim();
                    p.email = mail.getText().toString().trim();
                    if (p.name.isEmpty() && p.phone.isEmpty() && p.email.isEmpty()) return;
                    List<P> all = list(a, prefix);
                    all.add(p);
                    save(a, prefix, all);
                    after.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    static String contactEmail(Context c, String name) {
        if (c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return "";
        try (android.database.Cursor k = c.getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                new String[]{android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS},
                android.provider.ContactsContract.CommonDataKinds.Email.DISPLAY_NAME + "=?", new String[]{name}, null)) {
            if (k != null && k.moveToFirst() && k.getString(0) != null) return k.getString(0).trim();
        } catch (Exception ignored) { Err.log(ignored); }
        return "";
    }

    // ------------------------------------------------------------------ sending (with the attached files)

    /** which: 1 WhatsApp, 2 e-mail. */
    static void send(final Activity a, final int which, final P p, final String prefix, final Msg msg) {
        if (a instanceof Prep) { ((Prep) a).prepOut(() -> sendNow(a, which, p, prefix, msg)); return; }
        sendNow(a, which, p, prefix, msg);
    }

    private static void sendNow(Activity a, int which, P p, String prefix, Msg msg) {
        String[] m = msg.get();
        String subject = MailReplies.tag(m[0], prefix), body = m[1];
        if (which == 2) MailReplies.sent(a, prefix, p.name, p.email);
        String hello = p.name.isEmpty() ? "" : T.t("\u05E9\u05DC\u05D5\u05DD ") + p.name + (which == 2 ? ",\n\n" : ",\n");
        ArrayList<Uri> files = prefix == null ? new ArrayList<>() : TaskFiles.shareUris(a, prefix);
        try {
            if (which == 1) {
                if (files.isEmpty()) {
                    a.startActivity(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(p.phone)
                            + "?text=" + Uri.encode(hello + body))));
                } else {
                    Intent s = stream(files).putExtra(Intent.EXTRA_TEXT, hello + body)
                            .putExtra("jid", DetailActivity.whatsAppNumber(p.phone) + "@s.whatsapp.net");
                    a.startActivity(WaApp.send(s));
                }
            } else {
                Intent s = files.isEmpty()
                        ? new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + p.email))
                        : stream(files).putExtra(Intent.EXTRA_EMAIL, new String[]{p.email});
                s.putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, hello + body);
                a.startActivity(files.isEmpty() ? s : Intent.createChooser(s, "\u2709\uFE0F " + T.t("\u05E9\u05DC\u05D7 \u05DE\u05D9\u05D9\u05DC")));
            }
        } catch (Exception e) {
            Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DE\u05EA\u05D0\u05D9\u05DE\u05D4"), Toast.LENGTH_SHORT).show();
        }
    }

    private static void mailAll(final Activity a, final String prefix, final Msg msg) {
        if (a instanceof Prep) { ((Prep) a).prepOut(() -> mailAllNow(a, prefix, msg)); return; }
        mailAllNow(a, prefix, msg);
    }

    private static void mailAllNow(Activity a, String prefix, Msg msg) {
        List<String> to = new ArrayList<>();
        for (P p : list(a, prefix)) if (!p.email.isEmpty()) to.add(p.email);
        if (to.isEmpty()) return;
        String[] m = msg.get();
        m[0] = MailReplies.tag(m[0], prefix);
        for (P p : list(a, prefix)) if (!p.email.isEmpty()) MailReplies.sent(a, prefix, p.name, p.email);
        ArrayList<Uri> files = TaskFiles.shareUris(a, prefix);
        Intent s = files.isEmpty() ? new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")) : stream(files);
        s.putExtra(Intent.EXTRA_EMAIL, to.toArray(new String[0])).putExtra(Intent.EXTRA_SUBJECT, m[0]).putExtra(Intent.EXTRA_TEXT, m[1]);
        try {
            a.startActivity(files.isEmpty() ? s : Intent.createChooser(s, "\u2709\uFE0F " + T.t("\u05E9\u05DC\u05D7 \u05DE\u05D9\u05D9\u05DC")));
        } catch (Exception e) {
            Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DE\u05EA\u05D0\u05D9\u05DE\u05D4"), Toast.LENGTH_SHORT).show();
        }
    }

    private static Intent stream(ArrayList<Uri> files) {
        Intent s;
        if (files.size() == 1) {
            s = new Intent(Intent.ACTION_SEND).setType(TaskFiles.mime(String.valueOf(files.get(0).getLastPathSegment())))
                    .putExtra(Intent.EXTRA_STREAM, files.get(0));
        } else {
            s = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, files);
        }
        return s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
}
