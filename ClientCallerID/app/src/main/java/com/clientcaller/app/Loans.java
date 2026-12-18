package com.clientcaller.app;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Equipment on loan: who has what, until when; reminders until it comes back. */
final class Loans {
    static final String ACTION_REMIND = "com.clientcaller.app.LOAN_REMIND";
    static final String ACTION_RETURNED = "com.clientcaller.app.LOAN_RETURNED";
    static final String ACTION_EXTEND = "com.clientcaller.app.LOAN_EXTEND";
    static final String EXTRA_ID = "loan_id";
    private static final String CHANNEL = "loans";
    private static final int REMIND_HOUR = 9;
    static final long DAY = 86400000L;
    static final String KIND_WORK = "work", KIND_PERSONAL = "personal";
    static final int REQ_CONTACT = 4720;

    static final class Loan {
        long id, outAt, dueAt, returnedAt, created;
        String item = "", serial = "", borrower = "", phone = "", notes = "", deposit = "", returnNote = "";
        String kind = KIND_WORK;
        boolean personal() { return KIND_PERSONAL.equals(kind); }
        String icon() { return personal() ? "\uD83C\uDFE0" : "\uD83D\uDCBC"; }

        boolean isOut() { return returnedAt == 0; }
        boolean isOverdue() { return isOut() && dueAt > 0 && dueAt < startOfToday(); }
        boolean isDueToday() { return isOut() && dueAt >= startOfToday() && dueAt < startOfToday() + DAY; }
        long daysLate() { return isOverdue() ? (startOfToday() - dueAt) / DAY + 1 : 0; }

        String when() {
            if (!isOut()) return T.t("\u05D4\u05D5\u05D7\u05D6\u05E8 ") + date(returnedAt);
            if (dueAt == 0) return T.t("\u05DC\u05DC\u05D0 \u05EA\u05D0\u05E8\u05D9\u05DA \u05D4\u05D7\u05D6\u05E8\u05D4");
            if (isOverdue()) return T.t("\u23F0 \u05D1\u05D0\u05D9\u05D7\u05D5\u05E8 ") + daysLate() + T.t(" \u05D9\u05DE\u05D9\u05DD (") + date(dueAt) + ")";
            if (isDueToday()) return T.t("\uD83D\uDCC5 \u05DC\u05D4\u05D7\u05D6\u05E8\u05D4 \u05D4\u05D9\u05D5\u05DD");
            return T.t("\u05DC\u05D4\u05D7\u05D6\u05E8\u05D4 \u05E2\u05D3 ") + date(dueAt);
        }
    }

    private Loans() { }

    // ------------------------------------------------------------------ storage (tickets.db v13)
    static void create(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS loans (_id INTEGER PRIMARY KEY AUTOINCREMENT, item TEXT, serial TEXT,"
                + " borrower TEXT, phone TEXT, out_at INTEGER, due_at INTEGER, returned_at INTEGER, notes TEXT,"
                + " deposit TEXT, return_note TEXT, created INTEGER, kind TEXT DEFAULT 'work')");
    }

    /** v15: work / personal. */
    static void addKind(SQLiteDatabase db) {
        try { db.execSQL("ALTER TABLE loans ADD COLUMN kind TEXT DEFAULT 'work'"); } catch (Exception ignored) { Err.log(ignored); }
    }

    private static SQLiteDatabase db(Context c) { return TicketDb.get(c).getWritableDatabase(); }

    static List<Loan> query(Context c, String where, String[] args) {
        List<Loan> out = new ArrayList<>();
        try (Cursor k = db(c).query("loans", null, where, args, null, null, "returned_at>0, due_at=0, due_at, _id DESC")) {
            while (k.moveToNext()) {
                Loan l = new Loan();
                l.id = k.getLong(k.getColumnIndexOrThrow("_id"));
                l.item = s(k, "item"); l.serial = s(k, "serial"); l.borrower = s(k, "borrower"); l.phone = s(k, "phone");
                l.notes = s(k, "notes"); l.deposit = s(k, "deposit"); l.returnNote = s(k, "return_note");
                l.outAt = k.getLong(k.getColumnIndexOrThrow("out_at"));
                l.dueAt = k.getLong(k.getColumnIndexOrThrow("due_at"));
                l.returnedAt = k.getLong(k.getColumnIndexOrThrow("returned_at"));
                l.created = k.getLong(k.getColumnIndexOrThrow("created"));
                String kd = s(k, "kind");
                l.kind = kd.isEmpty() ? KIND_WORK : kd;
                out.add(l);
            }
        }
        return out;
    }

    private static String s(Cursor k, String col) {
        String v = k.getString(k.getColumnIndexOrThrow(col));
        return v == null ? "" : v;
    }

    static List<Loan> all(Context c) { return query(c, null, null); }
    static List<Loan> out(Context c) { return query(c, "returned_at=0", null); }
    static List<Loan> forBorrower(Context c, String name) { return query(c, "borrower=?", new String[]{name}); }

    static Loan load(Context c, long id) {
        List<Loan> r = query(c, "_id=?", new String[]{String.valueOf(id)});
        return r.isEmpty() ? null : r.get(0);
    }

    static int overdueCount(Context c) {
        int n = 0;
        for (Loan l : out(c)) if (l.isOverdue()) n++;
        return n;
    }

    static void save(Context c, Loan l) {
        ContentValues v = new ContentValues();
        v.put("item", l.item); v.put("serial", l.serial); v.put("borrower", l.borrower); v.put("phone", l.phone);
        v.put("out_at", l.outAt); v.put("due_at", l.dueAt); v.put("returned_at", l.returnedAt);
        v.put("notes", l.notes); v.put("deposit", l.deposit); v.put("return_note", l.returnNote);
        v.put("kind", l.kind);
        if (l.created == 0) l.created = System.currentTimeMillis();
        v.put("created", l.created);
        if (l.id == 0) l.id = db(c).insert("loans", null, v);
        else db(c).update("loans", v, "_id=?", new String[]{String.valueOf(l.id)});
        schedule(c, l);
    }

    static void delete(Context c, long id) {
        cancel(c, id);
        for (java.io.File f : Media.photos(c, "l" + id)) f.delete();
        db(c).delete("loans", "_id=?", new String[]{String.valueOf(id)});
    }

    static void markReturned(Context c, Loan l, String note) {
        l.returnedAt = System.currentTimeMillis();
        l.returnNote = note == null ? "" : note;
        save(c, l);
        c.getSystemService(NotificationManager.class).cancel(nid(l.id));
    }

    // ------------------------------------------------------------------ reminders
    /** Reminder at 09:00 on the return day, then every morning until it is back. */
    static void schedule(Context c, Loan l) {
        cancel(c, l.id);
        if (!l.isOut() || l.dueAt == 0) return;
        long at = Math.max(at9(l.dueAt), System.currentTimeMillis() < at9(l.dueAt) ? 0 : nextMorning());
        c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, remindIntent(c, l.id));
    }

    static void rescheduleAll(Context c) {
        for (Loan l : out(c)) schedule(c, l);
    }

    private static void cancel(Context c, long id) {
        try { c.getSystemService(AlarmManager.class).cancel(remindIntent(c, id)); } catch (Exception ignored) { Err.log(ignored); }
    }

    private static PendingIntent remindIntent(Context c, long id) {
        return PendingIntent.getBroadcast(c, 720000 + (int) (id % 100000),
                new Intent(c, FollowupReceiver.class).setAction(ACTION_REMIND).putExtra(EXTRA_ID, id),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static int nid(long id) { return 730000 + (int) (id % 100000); }

    static void onReceive(Context c, Intent i) {
        long id = i.getLongExtra(EXTRA_ID, 0);
        Loan l = load(c, id);
        if (l == null) return;
        String a = i.getAction();
        if (ACTION_RETURNED.equals(a)) {
            markReturned(c, l, "");
            Toast.makeText(c, T.t("\u2714 \u05E1\u05D5\u05DE\u05DF \u05DB\u05D4\u05D5\u05D7\u05D6\u05E8: ") + l.item, Toast.LENGTH_SHORT).show();
            return;
        }
        if (ACTION_EXTEND.equals(a)) {
            l.dueAt = Math.max(l.dueAt, startOfToday()) + 7 * DAY;
            save(c, l);
            c.getSystemService(NotificationManager.class).cancel(nid(l.id));
            Toast.makeText(c, T.t("\uD83D\uDCC5 \u05D4\u05D5\u05D0\u05E8\u05DA \u05E2\u05D3 ") + date(l.dueAt), Toast.LENGTH_SHORT).show();
            return;
        }
        if (!l.isOut()) return;
        notifyDue(c, l);
        // keep reminding every morning until it is returned / extended
        c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMorning(), remindIntent(c, l.id));
    }

    private static void notifyDue(Context c, Loan l) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, T.t("\u05D4\u05D7\u05D6\u05E8\u05EA \u05E6\u05D9\u05D5\u05D3 \u05D1\u05D4\u05E9\u05D0\u05DC\u05D4"), NotificationManager.IMPORTANCE_HIGH));
        int fl = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        int n = nid(l.id);
        PendingIntent open = PendingIntent.getActivity(c, n, new Intent(c, LoansActivity.class).putExtra(EXTRA_ID, l.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fl);
        Notification.Builder b = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_revert)
                .setContentTitle(l.icon() + " " + (l.isOverdue() ? T.t("\u23F0 \u05D1\u05D0\u05D9\u05D7\u05D5\u05E8: ") : T.t("\u05DC\u05D4\u05D7\u05D6\u05E8\u05D4 \u05D4\u05D9\u05D5\u05DD: ")) + l.item)
                .setContentText(l.borrower + (l.isOverdue() ? " \u2022 " + l.daysLate() + T.t(" \u05D9\u05DE\u05D9 \u05D0\u05D9\u05D7\u05D5\u05E8") : ""))
                .setContentIntent(open)
                .setAutoCancel(true)
                .addAction(new Notification.Action.Builder(null, T.t("\u2714 \u05D4\u05D5\u05D7\u05D6\u05E8"), PendingIntent.getBroadcast(c, n + 1,
                        new Intent(c, FollowupReceiver.class).setAction(ACTION_RETURNED).putExtra(EXTRA_ID, l.id), fl)).build())
                .addAction(new Notification.Action.Builder(null, T.t("\uD83D\uDCC5 \u05D4\u05D0\u05E8\u05DA \u05E9\u05D1\u05D5\u05E2"), PendingIntent.getBroadcast(c, n + 2,
                        new Intent(c, FollowupReceiver.class).setAction(ACTION_EXTEND).putExtra(EXTRA_ID, l.id), fl)).build());
        if (!l.phone.isEmpty())
            b.addAction(new Notification.Action.Builder(null, T.t("\uD83D\uDCAC \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DC\u05DC\u05E7\u05D5\u05D7"), PendingIntent.getActivity(c, n + 3,
                    waIntent(c, l).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fl)).build());
        nm.notify(n, b.build());
    }

    /** WhatsApp to the borrower with a polite return reminder. */
    static Intent waIntent(Context c, Loan l) {
        String prevLang = T.begin(T.ofClient(c, l.borrower, l.phone));
        String msg;
        try {
        msg = l.personal()
                ? T.t("\u05D4\u05D9\u05D9 ") + l.borrower + T.t(", \u05E8\u05E7 \u05DE\u05D6\u05DB\u05D9\u05E8 \u05DC\u05D2\u05D1\u05D9 \u05D4") + l.item + T.t(" \u05E9\u05D4\u05E9\u05D0\u05DC\u05EA\u05D9 \u05DC\u05DA")
                    + (l.dueAt > 0 ? (l.isOverdue() ? T.t(" (\u05E1\u05D9\u05DB\u05DE\u05E0\u05D5 \u05E2\u05D3 ") : T.t(" (\u05E2\u05D3 ")) + date(l.dueAt) + ")" : "") + T.t(". \u05DE\u05EA\u05D9 \u05E0\u05D5\u05D7 \u05DC\u05D4\u05D7\u05D6\u05D9\u05E8? \u05EA\u05D5\u05D3\u05D4 \uD83D\uDE42")
                : T.t("\u05E9\u05DC\u05D5\u05DD ") + l.borrower + T.t(", \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DC\u05D2\u05D1\u05D9 \u05D4\u05E6\u05D9\u05D5\u05D3 \u05E9\u05D4\u05D5\u05E9\u05D0\u05DC \u05DC\u05DA: ") + l.item
                    + (l.serial.isEmpty() ? "" : " (" + l.serial + ")")
                    + (l.dueAt > 0 ? (l.isOverdue() ? T.t(". \u05DE\u05D5\u05E2\u05D3 \u05D4\u05D4\u05D7\u05D6\u05E8\u05D4 \u05D4\u05D9\u05D4 ") : T.t(". \u05DE\u05D5\u05E2\u05D3 \u05D4\u05D4\u05D7\u05D6\u05E8\u05D4: ")) + date(l.dueAt) : "")
                    + T.t(". \u05E0\u05E9\u05DE\u05D7 \u05DC\u05EA\u05D0\u05DD \u05D4\u05D7\u05D6\u05E8\u05D4. \u05EA\u05D5\u05D3\u05D4!");
        } finally {
            T.end(prevLang);
        }
        return WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(l.phone) + "?text=" + Uri.encode(msg)));
    }

    // ------------------------------------------------------------------ time helpers
    static long startOfToday() {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }

    private static long at9(long day) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(day);
        k.set(Calendar.HOUR_OF_DAY, REMIND_HOUR); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }

    private static long nextMorning() {
        long t = at9(System.currentTimeMillis());
        return t > System.currentTimeMillis() ? t : t + DAY;
    }

    static String date(long ms) {
        return ms == 0 ? "" : new SimpleDateFormat("dd/MM/yy", Locale.US).format(new Date(ms));
    }

    // ------------------------------------------------------------------ editor
    static void edit(final Activity a, final Loan l, final Runnable after) {
        ScrollView sv = new ScrollView(a);
        LinearLayout lay = new LinearLayout(a);
        lay.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 18);
        lay.setPadding(p, Ui.dp(a, 8), p, 0);
        lay.setLayoutDirection(T.dir());
        sv.addView(lay);

        // work / personal
        if (l.id == 0 && l.borrower.isEmpty()) l.kind = CallLogger.prefs(a).getString("loan_kind", KIND_WORK);
        final String[] kind = {l.kind};
        LinearLayout kr = new LinearLayout(a);
        final Button bWork = new Button(a), bp = new Button(a);
        bWork.setText(T.t("\uD83D\uDCBC \u05E2\u05D1\u05D5\u05D3\u05D4"));
        bp.setText(T.t("\uD83C\uDFE0 \u05D0\u05D9\u05E9\u05D9"));
        final Runnable paintKind = () -> {
            bWork.setAlpha(KIND_WORK.equals(kind[0]) ? 1f : 0.45f);
            bp.setAlpha(KIND_PERSONAL.equals(kind[0]) ? 1f : 0.45f);
        };
        bWork.setOnClickListener(v -> { kind[0] = KIND_WORK; paintKind.run(); });
        bp.setOnClickListener(v -> { kind[0] = KIND_PERSONAL; paintKind.run(); });
        paintKind.run();
        kr.addView(bWork, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        kr.addView(bp, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        lay.addView(kr);

        final EditText item = field(a, lay, T.t("\u05E4\u05E8\u05D9\u05D8 (\u05DC\u05DE\u05E9\u05DC: \u05E0\u05EA\u05D1 \u05D2\u05D9\u05D1\u05D5\u05D9, \u05DE\u05D7\u05E9\u05D1 \u05E0\u05D9\u05D9\u05D3)"), l.item, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        LinearLayout sr = new LinearLayout(a);
        final EditText serial = new EditText(a);
        serial.setHint(T.t("\u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9 / \u05D1\u05E8\u05E7\u05D5\u05D3"));
        serial.setText(l.serial);
        Ui.styleField(serial);
        sr.addView(serial, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button scan = new Button(a);
        scan.setText("\uD83D\uDCF7");
        scan.setOnClickListener(v -> Scanner.scan(a, serial::setText));
        sr.addView(scan);
        lay.addView(sr);

        LinearLayout wr = new LinearLayout(a);
        final AutoCompleteTextView who = new AutoCompleteTextView(a);
        who.setHint(T.t("\u05DE\u05D5\u05E9\u05D0\u05DC \u05DC (\u05DC\u05E7\u05D5\u05D7 / \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 / \u05E9\u05DD)"));
        who.setText(l.borrower);
        who.setThreshold(1);
        Ui.styleField(who);
        wr.addView(who, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button pick = new Button(a);
        pick.setText("\uD83D\uDC64");
        wr.addView(pick);
        lay.addView(wr);
        final ClientStore st = Data.get(a);
        final java.util.Map<String, String> contactPhones = new java.util.HashMap<>();
        List<String> names = new ArrayList<>();
        for (int r = 0; r < st.rows.size(); r++) { String n = st.name(r); if (n != null && !n.trim().isEmpty()) names.add(n.trim()); }
        for (String[] cp : phoneContacts(a)) if (!names.contains(cp[0])) { names.add(cp[0]); contactPhones.put(cp[0], cp[1]); }
        who.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_dropdown_item_1line, names));
        final EditText phone = field(a, lay, T.t("\u05D8\u05DC\u05E4\u05D5\u05DF"), l.phone, InputType.TYPE_CLASS_PHONE);
        who.setOnItemClickListener((parent, view, pos, id) -> {
            String n = String.valueOf(parent.getItemAtPosition(pos));
            int r = CallPopup.findClientRow(a, n);
            if (r >= 0) phone.setText(st.firstPhone(r));
            else if (contactPhones.containsKey(n)) phone.setText(contactPhones.get(n));
        });
        pick.setOnClickListener(v -> {
            pendingWho = who;
            pendingPhone = phone;
            try {
                a.startActivityForResult(new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_CONTACT);
            } catch (Exception e) {
                Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8"), Toast.LENGTH_SHORT).show();
            }
        });

        final long[] due = {l.dueAt == 0 && l.id == 0 ? startOfToday() + 7 * DAY : l.dueAt};
        final long[] outAt = {l.outAt == 0 ? System.currentTimeMillis() : l.outAt};
        final TextView dueTv = Ui.text(a, "", 15, Ui.TEXT, true);
        dueTv.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 4));
        final Runnable showDue = () -> dueTv.setText(T.t("\uD83D\uDCC5 \u05D4\u05D7\u05D6\u05E8\u05D4 \u05E2\u05D3: ") + (due[0] == 0 ? T.t("\u05DC\u05DC\u05D0 \u05EA\u05D0\u05E8\u05D9\u05DA") : date(due[0])) + T.t("   (\u05D4\u05D5\u05E9\u05D0\u05DC ") + date(outAt[0]) + ")");
        showDue.run();
        lay.addView(dueTv);
        LinearLayout chips = new LinearLayout(a);
        String[] lbl = {T.t("3 \u05D9\u05DE\u05D9\u05DD"), T.t("\u05E9\u05D1\u05D5\u05E2"), T.t("\u05E9\u05D1\u05D5\u05E2\u05D9\u05D9\u05DD"), T.t("\u05D7\u05D5\u05D3\u05E9"), T.t("\u05EA\u05D0\u05E8\u05D9\u05DA\u2026")};
        int[] days = {3, 7, 14, 30, -1};
        for (int i = 0; i < lbl.length; i++) {
            final int d = days[i];
            Button b = new Button(a);
            b.setAllCaps(false);
            b.setTextSize(12);
            b.setText(lbl[i]);
            b.setOnClickListener(v -> {
                if (d > 0) { due[0] = startOfToday() + d * DAY; showDue.run(); return; }
                Calendar k = Calendar.getInstance();
                if (due[0] > 0) k.setTimeInMillis(due[0]);
                new DatePickerDialog(a, (dp, y, m, dd) -> {
                    Calendar z = Calendar.getInstance();
                    z.set(y, m, dd, 0, 0, 0);
                    z.set(Calendar.MILLISECOND, 0);
                    due[0] = z.getTimeInMillis();
                    showDue.run();
                }, k.get(Calendar.YEAR), k.get(Calendar.MONTH), k.get(Calendar.DAY_OF_MONTH)).show();
            });
            chips.addView(b, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        lay.addView(chips);
        final EditText deposit = field(a, lay, T.t("\u05E4\u05D9\u05E7\u05D3\u05D5\u05DF / \u05E2\u05E8\u05D5\u05D1\u05D4 (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)"), l.deposit, InputType.TYPE_CLASS_TEXT);
        final EditText notes = field(a, lay, T.t("\u05D4\u05E2\u05E8\u05D5\u05EA / \u05DE\u05E6\u05D1 \u05D4\u05E6\u05D9\u05D5\u05D3 \u05D1\u05DE\u05E1\u05D9\u05E8\u05D4"), l.notes, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);

        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle(l.id == 0 ? T.t("\uD83D\uDCE6 \u05D4\u05E9\u05D0\u05DC\u05D4 \u05D7\u05D3\u05E9\u05D4") : T.t("\uD83D\uDCE6 \u05E2\u05E8\u05D9\u05DB\u05EA \u05D4\u05E9\u05D0\u05DC\u05D4"))
                .setView(sv)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    String it = item.getText().toString().trim();
                    String bw = who.getText().toString().trim();
                    if (it.isEmpty() || bw.isEmpty()) { Toast.makeText(a, T.t("\u05E6\u05E8\u05D9\u05DA \u05E4\u05E8\u05D9\u05D8 \u05D5\u05DC\u05DE\u05D9 \u05D4\u05D5\u05E9\u05D0\u05DC"), Toast.LENGTH_SHORT).show(); return; }
                    l.item = it;
                    l.serial = serial.getText().toString().trim();
                    l.borrower = bw;
                    l.phone = phone.getText().toString().trim();
                    l.deposit = deposit.getText().toString().trim();
                    l.notes = notes.getText().toString().trim();
                    l.dueAt = due[0];
                    l.outAt = outAt[0];
                    l.kind = kind[0];
                    CallLogger.prefs(a).edit().putString("loan_kind", l.kind).apply();
                    boolean isNew = l.id == 0;
                    save(a, l);
                    if (isNew) new AlertDialog.Builder(a).setTitle(T.t("\uD83D\uDCF7 \u05EA\u05DE\u05D5\u05E0\u05D4 \u05E9\u05DC \u05D4\u05E6\u05D9\u05D5\u05D3?"))
                            .setMessage(T.t("\u05DE\u05D5\u05DE\u05DC\u05E5 \u05DC\u05E6\u05DC\u05DD \u05D0\u05EA \u05D4\u05E6\u05D9\u05D5\u05D3 \u05D1\u05DE\u05E1\u05D9\u05E8\u05D4 \u2013 \u05DE\u05EA\u05E2\u05D3 \u05D0\u05EA \u05D4\u05DE\u05E6\u05D1 \u05E9\u05DC\u05D5 \u05D5\u05D0\u05EA \u05D4\u05D0\u05D1\u05D9\u05D6\u05E8\u05D9\u05DD."))
                            .setPositiveButton(T.t("\uD83D\uDCF7 \u05E6\u05DC\u05DD"), (d2, w2) -> Media.takePhoto(a, prefix(l)))
                            .setNeutralButton(T.t("\uD83D\uDDBC\uFE0F \u05DE\u05D4\u05D2\u05DC\u05E8\u05D9\u05D4"), (d2, w2) -> Media.pickPhotos(a, prefix(l)))
                            .setNegativeButton(T.t("\u05DC\u05D0 \u05E2\u05DB\u05E9\u05D9\u05D5"), null).show();
                    Toast.makeText(a, l.dueAt > 0 ? T.t("\u05E0\u05E9\u05DE\u05E8 \u2022 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D1-") + date(l.dueAt) + " 09:00" : T.t("\u05E0\u05E9\u05DE\u05E8"), Toast.LENGTH_SHORT).show();
                    if (after != null) after.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null);
        if (l.id != 0) b.setNeutralButton(T.t("\uD83D\uDDD1 \u05DE\u05D7\u05E7"), (d, w) -> new AlertDialog.Builder(a).setMessage(T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05D4\u05D4\u05E9\u05D0\u05DC\u05D4?"))
                .setPositiveButton(T.t("\u05DE\u05D7\u05E7"), (d2, w2) -> { delete(a, l.id); if (after != null) after.run(); })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show());
        rtl(b.show());
    }

    /** Right-to-left for a whole dialog (title, list, buttons, fields). */
    static void rtl(AlertDialog d) {
        try { d.getWindow().getDecorView().setLayoutDirection(T.dir()); } catch (Exception ignored) { Err.log(ignored); }
    }

    // ------------------------------------------------------------------ borrower from the phone's contacts
    private static AutoCompleteTextView pendingWho;
    private static EditText pendingPhone;

    /** All phone contacts with a number (only if the contacts permission was given). */
    /** Phone contacts {name, number}, one per name: its mobile number when it has one, else its first number. */
    static List<String[]> phoneContacts(Context c) {
        List<String[]> out = new ArrayList<>();
        if (c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return out;
        java.util.Map<String, String[]> by = new java.util.LinkedHashMap<>();
        try (Cursor k = c.getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER,
                        android.provider.ContactsContract.CommonDataKinds.Phone.TYPE},
                null, null, android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)) {
            while (k != null && k.moveToNext()) {
                String n = k.getString(0), num = k.getString(1);
                if (n == null || num == null) continue;
                n = n.trim();
                boolean mob = k.getInt(2) == android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE || ClientStore.mobile(num);
                String[] cur = by.get(n);
                if (cur == null || (mob && !ClientStore.mobile(cur[1]))) by.put(n, new String[]{n, num});
            }
        } catch (Exception ignored) { Err.log(ignored); }
        out.addAll(by.values());
        return out;
    }

    /** From the activity's onActivityResult (contact picker). */
    static boolean onResult(Activity a, int req, int res, Intent data) {
        if (req != REQ_CONTACT) return false;
        if (res == Activity.RESULT_OK && data != null && data.getData() != null && pendingWho != null) {
            try (Cursor k = a.getContentResolver().query(data.getData(), new String[]{
                    android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null)) {
                if (k != null && k.moveToFirst()) {
                    pendingWho.setText(k.getString(0));
                    pendingWho.dismissDropDown();
                    if (pendingPhone != null) pendingPhone.setText(k.getString(1));
                }
            } catch (Exception ignored) { Err.log(ignored); }
        }
        return true;
    }

    /** Actions on one loan (list / client card). */
    static void options(final Activity a, final Loan l, final Runnable after) {
        List<String> o = new ArrayList<>();
        List<Runnable> r = new ArrayList<>();
        if (l.isOut()) {
            o.add(T.t("\u2714 \u05D4\u05D5\u05D7\u05D6\u05E8")); r.add(() -> returnDialog(a, l, after));
            o.add(T.t("\uD83D\uDCC5 \u05D4\u05D0\u05E8\u05DA \u05E9\u05D1\u05D5\u05E2")); r.add(() -> { l.dueAt = Math.max(l.dueAt, startOfToday()) + 7 * DAY; save(a, l); if (after != null) after.run(); });
            if (!l.phone.isEmpty()) {
                o.add(T.t("\uD83D\uDCAC \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4")); r.add(() -> a.startActivity(waIntent(a, l)));
                o.add(T.t("\uD83D\uDCDE \u05D4\u05EA\u05E7\u05E9\u05E8")); r.add(() -> a.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + l.phone))));
            }
        } else {
            o.add(T.t("\u21A9 \u05E1\u05DE\u05DF \u05DB\u05E2\u05D3\u05D9\u05D9\u05DF \u05DE\u05D5\u05E9\u05D0\u05DC")); r.add(() -> { l.returnedAt = 0; save(a, l); if (after != null) after.run(); });
        }
        o.add(T.t("\uD83D\uDCF7 \u05E6\u05DC\u05DD \u05EA\u05DE\u05D5\u05E0\u05D4")); r.add(() -> Media.takePhoto(a, prefix(l)));
        o.add(T.t("\uD83D\uDDBC\uFE0F \u05EA\u05DE\u05D5\u05E0\u05D4 \u05DE\u05D4\u05D2\u05DC\u05E8\u05D9\u05D4")); r.add(() -> Media.pickPhotos(a, prefix(l)));
        o.add(T.t("\uD83D\uDCC4 \u05E1\u05E8\u05D5\u05E7 \u05DE\u05E1\u05DE\u05DA")); r.add(() -> Media.scan(a, prefix(l)));
        o.add(T.t("\u270F\uFE0F \u05E2\u05E8\u05D9\u05DB\u05D4")); r.add(() -> edit(a, l, after));
        String info = (l.personal() ? T.t("\uD83C\uDFE0 \u05D0\u05D9\u05E9\u05D9") : T.t("\uD83D\uDCBC \u05E2\u05D1\u05D5\u05D3\u05D4")) + "\n" + l.item + (l.serial.isEmpty() ? "" : " \u2022 " + l.serial) + "\n" + l.borrower + (l.phone.isEmpty() ? "" : " \u2022 " + l.phone)
                + T.t("\n\u05D4\u05D5\u05E9\u05D0\u05DC ") + date(l.outAt) + " \u2022 " + l.when()
                + (l.deposit.isEmpty() ? "" : T.t("\n\u05E4\u05D9\u05E7\u05D3\u05D5\u05DF: ") + l.deposit) + (l.notes.isEmpty() ? "" : "\n" + l.notes)
                + (l.returnNote.isEmpty() ? "" : T.t("\n\u05D1\u05D4\u05D7\u05D6\u05E8\u05D4: ") + l.returnNote);
        LinearLayout v = new LinearLayout(a);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setLayoutDirection(T.dir());
        v.setPadding(Ui.dp(a, 20), Ui.dp(a, 10), Ui.dp(a, 20), 0);
        v.addView(Ui.text(a, info, 14, Ui.MUTED, false));
        final AlertDialog[] dlg = new AlertDialog[1];
        List<java.io.File> pics = Media.photos(a, prefix(l));
        if (!pics.isEmpty()) {
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
            LinearLayout strip = new LinearLayout(a);
            for (final java.io.File f : pics) {
                android.widget.ImageView iv = new android.widget.ImageView(a);
                iv.setImageBitmap(Media.thumb(f, 200));
                iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                iv.setOnClickListener(x -> Media.view(a, f));
                iv.setOnLongClickListener(x -> {
                    new AlertDialog.Builder(a).setMessage(T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05D4\u05EA\u05DE\u05D5\u05E0\u05D4?"))
                            .setPositiveButton(T.t("\u05DE\u05D7\u05E7"), (d2, w2) -> { f.delete(); if (dlg[0] != null) dlg[0].dismiss(); options(a, l, after); })
                            .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
                    return true;
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, 90), Ui.dp(a, 90));
                lp.setMargins(0, Ui.dp(a, 8), Ui.dp(a, 6), 0);
                strip.addView(iv, lp);
            }
            hs.addView(strip);
            v.addView(hs);
        }
        dlg[0] = new AlertDialog.Builder(a).setTitle(l.icon() + " " + l.item)
                .setItems(o.toArray(new String[0]), (d, w) -> r.get(w).run())
                .setView(v)
                .show();
        rtl(dlg[0]);
    }

    private static void returnDialog(final Activity a, final Loan l, final Runnable after) {
        final EditText e = new EditText(a);
        e.setHint(T.t("\u05DE\u05E6\u05D1 \u05D4\u05E6\u05D9\u05D5\u05D3 \u05D1\u05D4\u05D7\u05D6\u05E8\u05D4 (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)"));
        Ui.styleField(e);
        LinearLayout box = new LinearLayout(a);
        int p = Ui.dp(a, 20);
        box.setPadding(p, Ui.dp(a, 8), p, 0);
        box.addView(e, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        box.setLayoutDirection(T.dir());
        AlertDialog.Builder rb = new AlertDialog.Builder(a).setTitle("\u2714 " + l.item + T.t(" \u05D4\u05D5\u05D7\u05D6\u05E8"))
                .setMessage(l.deposit.isEmpty() ? null : T.t("\u05DC\u05D4\u05D7\u05D6\u05D9\u05E8 \u05E4\u05D9\u05E7\u05D3\u05D5\u05DF: ") + l.deposit)
                .setView(box)
                .setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), (d, w) -> { markReturned(a, l, e.getText().toString().trim()); if (after != null) after.run(); })
                .setNeutralButton(T.t("\uD83D\uDCF7 \u05D0\u05D9\u05E9\u05D5\u05E8 + \u05E6\u05D9\u05DC\u05D5\u05DD \u05DE\u05E6\u05D1"), (d, w) -> {
                    markReturned(a, l, e.getText().toString().trim());
                    if (after != null) after.run();
                    Media.takePhoto(a, prefix(l));
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null);
        rtl(rb.show());
    }

    /** Photo files of a loan: l<id>_... in the app's photo folder (included in the backup). */
    static String prefix(Loan l) { return "l" + l.id; }

    static int photoCount(Context c, Loan l) { return l.id == 0 ? 0 : Media.photos(c, prefix(l)).size(); }

    /** Section on the client card: what this client has on loan. */
    static void show(final Activity a, final LinearLayout box, final String client, final String phone) {
        box.removeAllViews();
        List<Loan> mine = forBorrower(a, client);
        int out = 0;
        for (Loan l : mine) if (l.isOut()) out++;
        box.addView(Ui.sectionTitle(a, T.t("\uD83D\uDCE6 \u05E6\u05D9\u05D5\u05D3 \u05D1\u05D4\u05E9\u05D0\u05DC\u05D4") + (out == 0 ? "" : " (" + out + ")")));
        LinearLayout card = Ui.card(a);
        for (final Loan l : mine) {
            if (!l.isOut() && l.returnedAt < System.currentTimeMillis() - 90 * DAY) continue;
            int ph = photoCount(a, l);
            TextView tv = Ui.text(a, (l.isOut() ? l.icon() + " " : "\u2714 ") + l.item + " \u2022 " + l.when() + (ph > 0 ? " \u2022 \uD83D\uDCF7" + ph : ""), 15,
                    l.isOverdue() ? Ui.RED : l.isOut() ? Ui.TEXT : Ui.MUTED, false);
            tv.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
            tv.setOnClickListener(v -> options(a, l, () -> show(a, box, client, phone)));
            card.addView(tv);
        }
        TextView add = Ui.text(a, T.t("\u2795 \u05D4\u05E9\u05D0\u05DC \u05E6\u05D9\u05D5\u05D3 \u05DC\u05DC\u05E7\u05D5\u05D7"), 15, Ui.PRIMARY, true);
        add.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 6));
        add.setOnClickListener(v -> {
            Loan l = new Loan();
            l.borrower = client;
            l.phone = phone == null ? "" : phone;
            edit(a, l, () -> show(a, box, client, phone));
        });
        card.addView(add);
        box.addView(card);
    }

    private static EditText field(Activity a, LinearLayout lay, String hint, String val, int type) {
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setText(val);
        e.setInputType(type);
        Ui.styleField(e);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(a, 6);
        lay.addView(e, lp);
        return e;
    }
}
