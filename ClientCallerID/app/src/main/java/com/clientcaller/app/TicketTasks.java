package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Tasks inside a service ticket, each with its own handler: me, a team member, an outsourcing provider,
 * a department / body, the client or another contact. Status is tracked per handler (sent, in progress,
 * done, waiting for pickup / approval), with their reference number; the handler gets the task by WhatsApp
 * and a provider's reply ("\u05DE\u05E9\u05D9\u05DE\u05D4 #12 \u05D8\u05D5\u05E4\u05DC") updates it. The ticket shows the progress and warns before
 * closing with open tasks.
 */
final class TicketTasks {
    private TicketTasks() { }

    static final String[] KINDS = {"me", "team", "provider", "dept", "client", "other"};

    static String kindIcon(String k) {
        switch (k == null ? "" : k) {
            case "me": return "\uD83D\uDE4B";
            case "team": return "\uD83D\uDC77";
            case "provider": return "\uD83E\uDD1D";
            case "dept": return "\uD83C\uDFE2";
            case "client": return "\uD83D\uDC64";
            case "other": return "\uD83D\uDCC7";
            default: return "";
        }
    }

    static String kindLabel(String k) {
        switch (k == null ? "" : k) {
            case "me": return T.t("\u05D0\u05E0\u05D9");
            case "team": return T.t("\u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA");
            case "provider": return T.t("\u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA (\u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5)");
            case "dept": return T.t("\u05DE\u05D7\u05DC\u05E7\u05D4 / \u05D2\u05D5\u05E3");
            case "client": return T.t("\u05D4\u05DC\u05E7\u05D5\u05D7");
            case "other": return T.t("\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 \u05D0\u05D7\u05E8");
            default: return T.t("\u05DC\u05DC\u05D0 \u05DE\u05D8\u05E4\u05DC");
        }
    }

    /** "\uD83E\uDD1D \u05D4\u05D5\u05D8 \u00B7 \u05D1\u05D8\u05D9\u05E4\u05D5\u05DC" \u2013 who handles it and the status there. */
    static String handlerLine(Tasks.Task k) {
        if (k.handlerKind.isEmpty()) return "";
        String who = "me".equals(k.handlerKind) ? T.t("\u05D0\u05E0\u05D9") : k.handler;
        StringBuilder sb = new StringBuilder(kindIcon(k.handlerKind)).append(' ').append(who.isEmpty() ? kindLabel(k.handlerKind) : who);
        if (!k.hStatus.isEmpty() && !k.isDone()) sb.append(" \u00B7 ").append(Outsource.label(k.hStatus));
        if (!k.hRef.isEmpty()) sb.append(" \u00B7 ").append(T.t("\u05D0\u05E6\u05DC\u05DD #")).append(k.hRef);
        return sb.toString();
    }

    static boolean external(Tasks.Task k) {
        return "provider".equals(k.handlerKind) || "dept".equals(k.handlerKind) || "other".equals(k.handlerKind);
    }

    static int open(Context c, long ticketId) {
        int n = 0;
        for (Tasks.Task k : Tasks.forTicket(c, ticketId)) if (!k.isDone()) n++;
        return n;
    }

    /** One line for the ticket: "\uD83D\uDCCB 2/5 \u00B7 \uD83E\uDD1D 2 \u05D1\u05D7\u05D5\u05E5 \u00B7 \u23F0 1". Empty when the ticket has no tasks. */
    static String summary(Context c, long ticketId) {
        List<Tasks.Task> all = Tasks.forTicket(c, ticketId);
        if (all.isEmpty()) return "";
        int done = 0, out = 0, late = 0;
        for (Tasks.Task k : all) {
            if (k.isDone()) { done++; continue; }
            if (external(k)) out++;
            if (k.isOverdue()) late++;
        }
        StringBuilder sb = new StringBuilder("\uD83D\uDCCB ").append(done).append('/').append(all.size()).append(T.t(" \u05D4\u05D5\u05E9\u05DC\u05DE\u05D5"));
        if (out > 0) sb.append(" \u00B7 \uD83E\uDD1D ").append(out).append(T.t(" \u05D0\u05E6\u05DC \u05D2\u05D5\u05E8\u05DE\u05D9 \u05D7\u05D5\u05E5"));
        if (late > 0) sb.append(" \u00B7 \u23F0 ").append(late).append(T.t(" \u05D1\u05D0\u05D9\u05D7\u05D5\u05E8"));
        return sb.toString();
    }

    // ------------------------------------------------------------------ the section in the ticket screen

    interface Host {
        /** Saves the ticket if needed; null if it can't be saved yet (no subject). */
        TicketDb.Ticket ensure();
        /** A task changed: refresh the history etc. */
        void changed();
    }

    static final class Section {
        final Activity a;
        final Host host;
        final LinearLayout list;
        final TextView head;
        long ticketId;

        Section(Activity a, Host host, LinearLayout list, TextView head) {
            this.a = a;
            this.host = host;
            this.list = list;
            this.head = head;
        }

        void refresh() {
            list.removeAllViews();
            List<Tasks.Task> all = Tasks.forTicket(a, ticketId);
            String sum = summary(a, ticketId);
            head.setText(sum.isEmpty() ? T.t("\u05E4\u05E8\u05E7\u05D5 \u05D0\u05EA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u2013 \u05DC\u05DB\u05DC \u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05D8\u05E4\u05DC \u05DE\u05E9\u05DC\u05D5 (\u05D8\u05DB\u05E0\u05D0\u05D9, \u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5, \u05DE\u05D7\u05DC\u05E7\u05D4) \u05D5\u05DE\u05E2\u05E7\u05D1 \u05E1\u05D8\u05D8\u05D5\u05E1.") : sum);
            head.setTextColor(sum.contains("\u23F0") ? Theme.WARNING : Ui.MUTED);
            for (final Tasks.Task k : all) list.addView(row(k));
        }

        private LinearLayout row(final Tasks.Task k) {
            LinearLayout r = new LinearLayout(a);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 4));
            CheckBox cb = new CheckBox(a);
            cb.setChecked(k.isDone());
            cb.setOnClickListener(v -> setDone(k, cb.isChecked()));
            r.addView(cb);
            LinearLayout txt = new LinearLayout(a);
            txt.setOrientation(LinearLayout.VERTICAL);
            TextView tv = Ui.text(a, k.title, 15, k.isDone() ? Ui.MUTED : Ui.TEXT, false);
            if (k.isDone()) tv.setPaintFlags(tv.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            txt.addView(tv);
            StringBuilder meta = new StringBuilder(handlerLine(k));
            if (k.dueAt > 0 && !k.isDone()) meta.append(meta.length() > 0 ? "  \u00B7  " : "").append(k.isOverdue() ? "\u23F0 " : "\uD83D\uDCC5 ").append(TicketDb.fmt(k.dueAt));
            if (k.isDone()) meta.append(meta.length() > 0 ? "  \u00B7  " : "").append("\u2705 ").append(TicketDb.fmt(k.doneAt));
            if (meta.length() > 0) {
                TextView mv = Ui.text(a, meta.toString(), 12, k.isOverdue() ? Theme.WARNING : Ui.MUTED, false);
                mv.setSingleLine(true);
                mv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                txt.addView(mv);
            }
            txt.setOnClickListener(v -> edit(k));
            txt.setOnLongClickListener(v -> { menu(k); return true; });
            r.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (!k.isDone() && !k.handlerKind.isEmpty() && !"me".equals(k.handlerKind)) {
                Button send = new Button(a);
                send.setAllCaps(false);
                send.setText("\uD83D\uDCE4");
                send.setOnClickListener(v -> send(k));
                r.addView(send, new LinearLayout.LayoutParams(Ui.dp(a, 52), ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            return r;
        }

        /** Quick add: the title, then who handles it. */
        void add(String title) {
            title = title == null ? "" : title.trim();
            if (title.isEmpty()) { Toast.makeText(a, T.t("\u05DB\u05EA\u05D5\u05D1 \u05DE\u05D4 \u05E6\u05E8\u05D9\u05DA \u05DC\u05E2\u05E9\u05D5\u05EA"), Toast.LENGTH_SHORT).show(); return; }
            TicketDb.Ticket t = host.ensure();
            if (t == null) return;
            ticketId = t.id;
            final Tasks.Task k = new Tasks.Task();
            k.title = title;
            k.ticketId = t.id;
            k.client = t.clientName;
            k.phone = t.clientPhone;
            k.remind = false;
            k.list = T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA");
            pickHandler(k, () -> {
                Tasks.save(a, k);
                TicketDb.get(a).addNote(t.id, "\uD83D\uDCCB " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05E0\u05D5\u05E1\u05E4\u05D4: ") + k.title + (k.handlerKind.isEmpty() ? "" : " \u2192 " + handlerLine(k)));
                refresh();
                host.changed();
                if (!k.handlerKind.isEmpty() && !"me".equals(k.handlerKind))
                    new AlertDialog.Builder(a).setMessage(T.t("\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D0\u05EA \u05D4\u05DE\u05E9\u05D9\u05DE\u05D4 \u05DC") + (k.handler.isEmpty() ? kindLabel(k.handlerKind) : k.handler) + T.t(" \u05E2\u05DB\u05E9\u05D9\u05D5?"))
                            .setPositiveButton("\uD83D\uDCAC " + T.t("\u05E9\u05DC\u05D7"), (d, w) -> send(k))
                            .setNegativeButton(T.t("\u05DC\u05D0 \u05E2\u05DB\u05E9\u05D9\u05D5"), null).show();
            });
        }

        void setDone(Tasks.Task k, boolean done) {
            Tasks.Task cur = Tasks.load(a, k.id);
            if (cur == null) return;
            if (done && external(cur) && !cur.hStatus.isEmpty()) { cur.hStatus = "Done"; Tasks.save(a, cur); }
            Tasks.setDone(a, cur.id, done);
            TicketDb.get(a).addNote(cur.ticketId, (done ? "\u2705 " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05D4\u05D5\u05E9\u05DC\u05DE\u05D4: ") : "\u21A9 " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05E0\u05E4\u05EA\u05D7\u05D4 \u05DE\u05D7\u05D3\u05E9: ")) + cur.title);
            refresh();
            host.changed();
            if (done && open(a, cur.ticketId) == 0)
                Toast.makeText(a, T.t("\u05DB\u05DC \u05D4\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D4\u05D5\u05E9\u05DC\u05DE\u05D5 \u2013 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E1\u05D2\u05D5\u05E8 \u05D0\u05D5\u05EA\u05D4"), Toast.LENGTH_LONG).show();
        }

        /** Who handles the task: the kind, then the name. */
        void pickHandler(final Tasks.Task k, final Runnable then) {
            String[] items = new String[KINDS.length + 1];
            for (int i = 0; i < KINDS.length; i++) items[i] = kindIcon(KINDS[i]) + " " + kindLabel(KINDS[i]);
            items[KINDS.length] = "\u2716 " + T.t("\u05D1\u05DC\u05D9 \u05DE\u05D8\u05E4\u05DC \u05E2\u05DB\u05E9\u05D9\u05D5");
            new AlertDialog.Builder(a).setTitle(T.t("\u05DE\u05D9 \u05DE\u05D8\u05E4\u05DC \u05D1\u05DE\u05E9\u05D9\u05DE\u05D4?")).setItems(items, (d, w) -> {
                if (w == KINDS.length) { k.handlerKind = ""; k.handler = ""; then.run(); return; }
                pickName(k, KINDS[w], then);
            }).setOnCancelListener(d -> then.run()).show();
        }

        void pickName(final Tasks.Task k, final String kind, final Runnable then) {
            final String prevKind = k.handlerKind;
            switch (kind) {
                case "me":
                    k.handlerKind = kind;
                    k.handler = "";
                    then.run();
                    return;
                case "team":
                    Team.choose(a, k.handler, name -> {
                        if (name.isEmpty()) { k.handlerKind = ""; k.handler = ""; k.assignee = ""; }
                        else { k.handlerKind = kind; k.handler = name; k.assignee = name; }
                        then.run();
                    });
                    return;
                case "client": {
                    TicketDb.Ticket t = TicketDb.get(a).load(k.ticketId);
                    k.handlerKind = kind;
                    k.handler = t == null ? k.client : t.clientName;
                    k.hPhone = t == null ? k.phone : t.clientPhone;
                    then.run();
                    return;
                }
                case "provider": {
                    final List<TicketDb.Provider> ps = TicketDb.get(a).providers();
                    String[] names = new String[ps.size() + 1];
                    for (int i = 0; i < ps.size(); i++) names[i] = (ps.get(i).name.equals(k.handler) ? "\u2713 " : "\uD83E\uDD1D ") + ps.get(i).name;
                    names[ps.size()] = "\u2699\uFE0F " + T.t("\u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA \u2013 \u05E0\u05D9\u05D4\u05D5\u05DC / \u05D4\u05D5\u05E1\u05E4\u05D4");
                    new AlertDialog.Builder(a).setTitle(T.t("\u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA")).setItems(names, (d, w) -> {
                        if (w == ps.size()) { a.startActivity(new Intent(a, ProvidersActivity.class)); then.run(); return; }
                        k.handlerKind = kind;
                        k.handler = ps.get(w).name;
                        k.hPhone = ps.get(w).phone;
                        then.run();
                    }).setOnCancelListener(d -> then.run()).show();
                    return;
                }
                default: {   // dept / other: a name (departments are remembered) and a phone
                    final List<String> known = "dept".equals(kind) ? depts(a) : new ArrayList<>();
                    LinearLayout lay = new LinearLayout(a);
                    lay.setOrientation(LinearLayout.VERTICAL);
                    lay.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), 0);
                    lay.setLayoutDirection(T.dir());
                    final android.widget.AutoCompleteTextView n = new android.widget.AutoCompleteTextView(a);
                    n.setHint("dept".equals(kind) ? T.t("\u05E9\u05DD \u05D4\u05DE\u05D7\u05DC\u05E7\u05D4 / \u05D4\u05D2\u05D5\u05E3 (\u05DC\u05DE\u05E9\u05DC: \u05D0\u05D7\u05D6\u05E7\u05D4, \u05D4\u05E0\u05D4\"\u05D7, \u05D7\u05E9\u05DE\u05DC)") : T.t("\u05E9\u05DD \u05D0\u05D9\u05E9 \u05D4\u05E7\u05E9\u05E8"));
                    n.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_dropdown_item_1line, known));
                    n.setThreshold(0);
                    if (kind.equals(prevKind)) n.setText(k.handler);
                    lay.addView(n);
                    final EditText ph = new EditText(a);
                    ph.setHint(T.t("\u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 (\u05E8\u05E9\u05D5\u05EA)"));
                    ph.setInputType(InputType.TYPE_CLASS_PHONE);
                    if (kind.equals(prevKind)) ph.setText(k.hPhone);
                    lay.addView(ph);
                    n.setOnItemClickListener((p, v, i, id) -> {
                        String num = CallLogger.prefs(a).getString("dept_ph_" + n.getText().toString().trim(), "");
                        if (ph.getText().length() == 0) ph.setText(num);
                    });
                    new AlertDialog.Builder(a).setTitle(kindIcon(kind) + " " + kindLabel(kind)).setView(lay)
                            .setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), (d, w) -> {
                                k.handlerKind = kind;
                                k.handler = n.getText().toString().trim();
                                k.hPhone = ph.getText().toString().trim();
                                if ("dept".equals(kind) && !k.handler.isEmpty()) rememberDept(a, k.handler, k.hPhone);
                                then.run();
                            })
                            .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), (d, w) -> then.run()).show();
                }
            }
        }

        /** Edit: title, handler, status there, their reference, due date, notes. */
        void edit(final Tasks.Task k0) {
            final Tasks.Task k = Tasks.load(a, k0.id);
            if (k == null) { refresh(); return; }
            LinearLayout lay = new LinearLayout(a);
            lay.setOrientation(LinearLayout.VERTICAL);
            lay.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), 0);
            lay.setLayoutDirection(T.dir());
            final EditText title = new EditText(a);
            title.setHint(T.t("\u05D4\u05DE\u05E9\u05D9\u05DE\u05D4"));
            title.setText(k.title);
            lay.addView(title);
            final Button who = new Button(a);
            who.setAllCaps(false);
            who.setText(k.handlerKind.isEmpty() ? "\uD83D\uDC64 " + T.t("\u05D1\u05D7\u05E8 \u05DE\u05D8\u05E4\u05DC") : handlerLine(k));
            who.setOnClickListener(v -> pickHandler(k, () -> who.setText(k.handlerKind.isEmpty() ? "\uD83D\uDC64 " + T.t("\u05D1\u05D7\u05E8 \u05DE\u05D8\u05E4\u05DC") : handlerLine(k))));
            lay.addView(who);
            lay.addView(Ui.text(a, T.t("\u05E1\u05D8\u05D8\u05D5\u05E1 \u05D0\u05E6\u05DC \u05D4\u05DE\u05D8\u05E4\u05DC"), 13, Ui.MUTED, false));
            final Spinner st = new Spinner(a);
            ArrayAdapter<String> sa = new ArrayAdapter<>(a, android.R.layout.simple_spinner_item, Outsource.LABELS);
            sa.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            st.setAdapter(sa);
            st.setSelection(Math.max(0, java.util.Arrays.asList(Outsource.KEYS).indexOf(k.isDone() ? "Done" : k.hStatus)));
            lay.addView(st);
            final EditText ref = new EditText(a);
            ref.setHint(T.t("\u05DE\u05E1' \u05E7\u05E8\u05D9\u05D0\u05D4 / \u05D4\u05D6\u05DE\u05E0\u05D4 \u05D0\u05E6\u05DC\u05DD"));
            ref.setText(k.hRef);
            lay.addView(ref);
            final long[] due = {k.dueAt};
            final Button dueB = new Button(a);
            dueB.setAllCaps(false);
            final Runnable showDue = () -> dueB.setText("\uD83D\uDCC5 " + (due[0] > 0 ? T.t("\u05D9\u05E2\u05D3: ") + TicketDb.fmt(due[0]) : T.t("\u05DC\u05DC\u05D0 \u05EA\u05D0\u05E8\u05D9\u05DA \u05D9\u05E2\u05D3")));
            showDue.run();
            dueB.setOnClickListener(v -> {
                String[] opts = {T.t("\u05D4\u05D9\u05D5\u05DD 17:00"), T.t("\u05DE\u05D7\u05E8 9:00"), T.t("\u05D1\u05E2\u05D5\u05D3 3 \u05D9\u05DE\u05D9\u05DD"), T.t("\u05D1\u05E2\u05D5\u05D3 \u05E9\u05D1\u05D5\u05E2"), T.t("\u05D1\u05D7\u05E8 \u05EA\u05D0\u05E8\u05D9\u05DA\u2026"), T.t("\u05DC\u05DC\u05D0 \u05EA\u05D0\u05E8\u05D9\u05DA")};
                new AlertDialog.Builder(a).setItems(opts, (d, w) -> {
                    Calendar c = Calendar.getInstance();
                    c.set(Calendar.SECOND, 0);
                    c.set(Calendar.MINUTE, 0);
                    if (w == 0) c.set(Calendar.HOUR_OF_DAY, 17);
                    else if (w == 1) { c.add(Calendar.DAY_OF_MONTH, 1); c.set(Calendar.HOUR_OF_DAY, 9); }
                    else if (w == 2) { c.add(Calendar.DAY_OF_MONTH, 3); c.set(Calendar.HOUR_OF_DAY, 9); }
                    else if (w == 3) { c.add(Calendar.DAY_OF_MONTH, 7); c.set(Calendar.HOUR_OF_DAY, 9); }
                    else if (w == 4) {
                        new DatePickerDialog(a, (dp, y, m, day) -> {
                            Calendar x = Calendar.getInstance();
                            x.set(y, m, day, 9, 0, 0);
                            due[0] = x.getTimeInMillis();
                            showDue.run();
                        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
                        return;
                    } else { due[0] = 0; showDue.run(); return; }
                    due[0] = c.getTimeInMillis();
                    showDue.run();
                }).show();
            });
            lay.addView(dueB);
            final CheckBox rem = new CheckBox(a);
            rem.setText(T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D1\u05EA\u05D0\u05E8\u05D9\u05DA \u05D4\u05D9\u05E2\u05D3"));
            rem.setChecked(k.remind && k.dueAt > 0);
            lay.addView(rem);
            final EditText notes = new EditText(a);
            notes.setHint(T.t("\u05D4\u05E2\u05E8\u05D5\u05EA"));
            notes.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            notes.setText(k.notes);
            lay.addView(notes);
            android.widget.ScrollView sv = new android.widget.ScrollView(a);
            sv.addView(lay);
            AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle("\uD83D\uDCCB " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 #") + k.ticketId).setView(sv)
                    .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                        String prevSt = k.isDone() ? "Done" : k.hStatus;
                        k.title = title.getText().toString().trim().isEmpty() ? k.title : title.getText().toString().trim();
                        k.hStatus = Outsource.KEYS[st.getSelectedItemPosition()];
                        k.hRef = ref.getText().toString().trim();
                        k.dueAt = due[0];
                        k.remind = rem.isChecked() && due[0] > 0;
                        k.notes = notes.getText().toString().trim();
                        boolean nowDone = "Done".equals(k.hStatus);
                        Tasks.save(a, k);
                        if (nowDone != k.isDone()) Tasks.setDone(a, k.id, nowDone);
                        if (!k.hStatus.equals(prevSt))
                            TicketDb.get(a).addNote(k.ticketId, "\uD83D\uDCCB " + k.title + ": " + Outsource.label(prevSt) + " \u2190 " + Outsource.label(k.hStatus));
                        refresh();
                        host.changed();
                    })
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                    .setNeutralButton(T.t("\u05E2\u05D5\u05D3\u2026"), (d, w) -> menu(k));
            b.show();
        }

        void menu(final Tasks.Task k) {
            List<String> items = new ArrayList<>();
            final List<Runnable> acts = new ArrayList<>();
            if (!k.handlerKind.isEmpty() && !"me".equals(k.handlerKind)) {
                items.add("\uD83D\uDCAC " + T.t("\u05E9\u05DC\u05D7 \u05DC\u05DE\u05D8\u05E4\u05DC \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"));
                acts.add(() -> send(k));
                items.add("\uD83D\uDD14 " + T.t("\u05D1\u05E7\u05E9 \u05E2\u05D3\u05DB\u05D5\u05DF \u05DE\u05D4\u05DE\u05D8\u05E4\u05DC"));
                acts.add(() -> askUpdate(k));
            }
            items.add("\uD83D\uDC64 " + T.t("\u05D4\u05D7\u05DC\u05E3 \u05DE\u05D8\u05E4\u05DC"));
            acts.add(() -> pickHandler(k, () -> { Tasks.save(a, k); refresh(); }));
            items.add("\u2705 " + T.t("\u05E4\u05EA\u05D7 \u05D1\u05DE\u05E1\u05DA \u05D4\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA (\u05E6'\u05E7\u05DC\u05D9\u05E1\u05D8, \u05EA\u05DE\u05D5\u05E0\u05D5\u05EA, \u05DE\u05D9\u05E7\u05D5\u05DD)"));
            acts.add(() -> a.startActivity(new Intent(a, TasksActivity.class).putExtra(Tasks.EXTRA_ID, k.id)));
            items.add("\uD83D\uDDD1\uFE0F " + T.t("\u05DE\u05D7\u05E7 \u05DE\u05E9\u05D9\u05DE\u05D4"));
            acts.add(() -> Auth.confirm(a, T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05D4\u05DE\u05E9\u05D9\u05DE\u05D4?"), () -> {
                Tasks.delete(a, k.id);
                TicketDb.get(a).addNote(k.ticketId, "\uD83D\uDDD1\uFE0F " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05E0\u05DE\u05D7\u05E7\u05D4: ") + k.title);
                refresh();
                host.changed();
            }));
            new AlertDialog.Builder(a).setTitle(k.title).setItems(items.toArray(new String[0]), (d, w) -> acts.get(w).run()).show();
        }

        /** The task (and, for outside handlers, the ticket details) to the handler by WhatsApp. */
        void send(final Tasks.Task k) {
            TicketDb.Ticket t = TicketDb.get(a).load(k.ticketId);
            String phone = phoneOf(a, k, t);
            StringBuilder sb = new StringBuilder();
            sb.append(T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 #")).append(k.id).append(T.t(" (\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA #")).append(k.ticketId).append(")\n");
            sb.append(k.title).append('\n');
            if (!k.notes.isEmpty()) sb.append(k.notes).append('\n');
            if (k.dueAt > 0) sb.append(T.t("\u05D9\u05E2\u05D3: ")).append(TicketDb.fmt(k.dueAt)).append('\n');
            if (t != null && !"client".equals(k.handlerKind)) sb.append('\n').append(Outsource.details(a, t)).append('\n');
            if (!"client".equals(k.handlerKind))
                sb.append(T.t("\n\u2014 \u05DC\u05E2\u05D3\u05DB\u05D5\u05DF \u05D4\u05E9\u05D1: \"\u05DE\u05E9\u05D9\u05DE\u05D4 #")).append(k.id).append(T.t(" \u05D1\u05D8\u05D9\u05E4\u05D5\u05DC\" / \"\u05D8\u05D5\u05E4\u05DC\" / \"\u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8\""));
            if (phone.isEmpty()) {
                share(sb.toString());
            } else {
                try {
                    a.startActivity(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(phone) + "?text=" + Uri.encode(sb.toString()))));
                } catch (Exception e) { share(sb.toString()); }
            }
            if ("team".equals(k.handlerKind)) CallLogger.prefs(a).edit().putString("team_last_" + k.handler, "k:" + k.id).apply();
            Tasks.Task cur = Tasks.load(a, k.id);
            if (cur != null && cur.hStatus.isEmpty()) { cur.hStatus = "Sent"; Tasks.save(a, cur); }
            TicketDb.get(a).addNote(k.ticketId, "\uD83D\uDCE4 " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 #") + k.id + T.t(" \u05E0\u05E9\u05DC\u05D7\u05D4 \u05DC") + (k.handler.isEmpty() ? kindLabel(k.handlerKind) : k.handler) + ": " + k.title);
            refresh();
            host.changed();
        }

        void askUpdate(final Tasks.Task k) {
            TicketDb.Ticket t = TicketDb.get(a).load(k.ticketId);
            String phone = phoneOf(a, k, t);
            String msg = T.t("\u05E9\u05DC\u05D5\u05DD, \u05DE\u05D4 \u05DE\u05E6\u05D1 \u05DE\u05E9\u05D9\u05DE\u05D4 #") + k.id + " (" + k.title + ")" + (k.hRef.isEmpty() ? "" : T.t(", \u05D0\u05E6\u05DC\u05DB\u05DD #") + k.hRef)
                    + T.t("?\n\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05E9\u05D9\u05D1: \"\u05DE\u05E9\u05D9\u05DE\u05D4 #") + k.id + T.t(" \u05D1\u05D8\u05D9\u05E4\u05D5\u05DC\" / \"\u05D8\u05D5\u05E4\u05DC\".");
            if (phone.isEmpty()) share(msg);
            else try { a.startActivity(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(phone) + "?text=" + Uri.encode(msg)))); } catch (Exception e) { share(msg); }
            if ("team".equals(k.handlerKind)) CallLogger.prefs(a).edit().putString("team_last_" + k.handler, "k:" + k.id).apply();
            TicketDb.get(a).addNote(k.ticketId, "\uD83D\uDD14 " + T.t("\u05E0\u05E9\u05DC\u05D7\u05D4 \u05D1\u05E7\u05E9\u05EA \u05E2\u05D3\u05DB\u05D5\u05DF \u05E2\u05DC \u05DE\u05E9\u05D9\u05DE\u05D4 #") + k.id + T.t(" \u05DC") + (k.handler.isEmpty() ? kindLabel(k.handlerKind) : k.handler));
            host.changed();
        }

        private void share(String text) {
            try {
                a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), T.t("\u05E9\u05DC\u05D9\u05D7\u05EA \u05D4\u05DE\u05E9\u05D9\u05DE\u05D4")));
            } catch (Exception ignored) { Err.log(ignored); }
        }
    }

    static String phoneOf(Context c, Tasks.Task k, TicketDb.Ticket t) {
        if (!k.hPhone.trim().isEmpty()) return k.hPhone.trim();
        if ("team".equals(k.handlerKind)) { Team.Member m = Team.byName(c, k.handler); return m == null ? "" : m.phone.trim(); }
        if ("provider".equals(k.handlerKind)) { TicketDb.Provider p = TicketDb.get(c).providerByName(k.handler); return p == null ? "" : p.phone.trim(); }
        if ("client".equals(k.handlerKind) && t != null) return t.clientPhone.trim();
        return "";
    }

    static List<String> depts(Context c) {
        List<String> out = new ArrayList<>();
        for (String s : CallLogger.prefs(c).getString("ticket_depts", "").split("\n")) if (!s.trim().isEmpty()) out.add(s.trim());
        return out;
    }

    static void rememberDept(Context c, String name, String phone) {
        List<String> d = depts(c);
        d.remove(name);
        d.add(0, name);
        while (d.size() > 30) d.remove(d.size() - 1);
        CallLogger.prefs(c).edit().putString("ticket_depts", String.join("\n", d))
                .putString("dept_ph_" + name, phone == null ? "" : phone).apply();
    }

    // ------------------------------------------------------------------ provider replies about a task

    /** A provider's WhatsApp reply about one of its tasks: status, a line in the task and in its ticket, a notification. */
    static String providerReply(Context c, TicketDb.Provider p, Tasks.Task k, String text) {
        String to = Outsource.detect(text);
        String prev = k.isDone() ? "Done" : k.hStatus;
        k.notes = (k.notes.isEmpty() ? "" : k.notes + "\n") + "\uD83C\uDFE2 " + p.name + ": " + text;
        if (to != null && !to.equals(prev)) k.hStatus = to; else to = null;
        Tasks.save(c, k);
        if ("Done".equals(to)) Tasks.setDone(c, k.id, true);
        TicketDb db = TicketDb.get(c);
        db.addNote(k.ticketId, "\uD83D\uDCCB " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 #") + k.id + " (" + k.title + ") \u2013 " + p.name + ": " + text
                + (to == null ? "" : "\n" + Outsource.label(prev) + " \u2190 " + Outsource.label(to)));
        int left = k.ticketId > 0 ? open(c, k.ticketId) : -1;
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("out_replies", T.t("\u05E2\u05D3\u05DB\u05D5\u05E0\u05D9\u05DD \u05DE\u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5"), NotificationManager.IMPORTANCE_HIGH));
            int nid = 640000 + (int) (k.id % 100000);
            int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
            Intent open = new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, k.ticketId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pOpen = PendingIntent.getActivity(c, nid, open, flags);
            String icon = "Done".equals(to) ? "\u2705 " : "Pickup".equals(to) ? "\uD83D\uDCE6 " : "Approval".equals(to) ? "\u2753 " : "\uD83C\uDFE2 ";
            Notification.Builder b = new Notification.Builder(c, "out_replies")
                    .setSmallIcon(android.R.drawable.ic_menu_info_details)
                    .setContentTitle(icon + p.name + T.t(": \u05DE\u05E9\u05D9\u05DE\u05D4 #") + k.id + (to == null ? "" : " \u2013 " + Outsource.label(to)))
                    .setContentText(k.title + " \u2013 \u201E" + text + "\u201C")
                    .setStyle(new Notification.BigTextStyle().bigText(k.title + T.t(" (\u05E7\u05E8\u05D9\u05D0\u05D4 #") + k.ticketId + ")\n\u201E" + text + "\u201C"
                            + (left == 0 ? "\n\n" + T.t("\u05DB\u05DC \u05D4\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D4\u05D5\u05E9\u05DC\u05DE\u05D5") : "")))
                    .setContentIntent(pOpen)
                    .setAutoCancel(true);
            if (left == 0 && k.ticketId > 0) {
                Intent close = new Intent(c, FollowupReceiver.class).setAction(Team.ACTION_STATUS)
                        .putExtra(TicketActivity.EXTRA_TICKET, k.ticketId).putExtra("status", "Closed");
                b.addAction(new Notification.Action.Builder(null, T.t("\u2714 \u05E1\u05D2\u05D5\u05E8 \u05E7\u05E8\u05D9\u05D0\u05D4"), PendingIntent.getBroadcast(c, nid + 1, close, flags)).build());
            }
            nm.notify(nid, b.build());
        } catch (Exception ignored) { Err.log(ignored); }
        return p.name + T.t(" \u2192 \u05DE\u05E9\u05D9\u05DE\u05D4 #") + k.id + (to == null ? T.t(": \u05E0\u05D5\u05E1\u05E4\u05D4 \u05D4\u05E2\u05E8\u05D4") : ": " + Outsource.label(to));
    }
}
