package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.Calendar;

/**
 * Check / edit a reminder or meeting found in a chat before making it; also "\uD83D\uDCC5 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA / \u05E4\u05D2\u05D9\u05E9\u05D4" in the text-selection
 * menu of any app (mark a message in WhatsApp \u2192 it is read for a time, a place and who).
 */
public class OfferActivity extends Activity {
    static boolean waiting;

    static void show(Context c, String id) {
        Intent i = new Intent(c, OfferActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (id != null) i.putExtra("id", id); else i.putExtra("none", true);
        c.startActivity(i);
    }

    private JSONObject o;
    private String id;
    private AlertDialog wait;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        handle(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handle(i);
    }

    private void handle(Intent i) {
        if (Intent.ACTION_PROCESS_TEXT.equals(i.getAction()) || Intent.ACTION_SEND.equals(i.getAction())) {
            CharSequence t = Intent.ACTION_PROCESS_TEXT.equals(i.getAction()) ? i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) : i.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (t == null || t.toString().trim().isEmpty() || !Sync.on() || Cloud.user() == null) {
                android.widget.Toast.makeText(this, Sync.on() ? "\u05D0\u05D9\u05DF \u05D8\u05E7\u05E1\u05D8" : "\u05E6\u05E8\u05D9\u05DA \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E2\u05E0\u05DF (\u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u2601\uFE0F \u05E2\u05E0\u05DF)", android.widget.Toast.LENGTH_LONG).show();
                finish();
                return;
            }
            waiting = true;
            wait = new AlertDialog.Builder(this).setMessage("\uD83D\uDD0E \u05E7\u05D5\u05E8\u05D0 \u05D0\u05EA \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u2013 \u05DE\u05EA\u05D9, \u05D0\u05D9\u05E4\u05D4 \u05D5\u05E2\u05DD \u05DE\u05D9\u2026").setOnCancelListener(d -> { waiting = false; finish(); }).show();
            ChatCommit.ask(this, t.toString(), "", "", "", true, true);
            return;
        }
        if (wait != null) { wait.dismiss(); wait = null; }
        waiting = false;
        if (i.getBooleanExtra("none", false)) {
            new AlertDialog.Builder(this).setMessage("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D5 \u05D1\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D6\u05DE\u05DF \u05D5\u05E4\u05E2\u05D5\u05DC\u05D4 \u05DC\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D0\u05D5 \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4.")
                    .setPositiveButton("\u05E1\u05D2\u05D5\u05E8", null).setOnDismissListener(d -> finish()).show();
            return;
        }
        id = i.getStringExtra("id");
        int nid = i.getIntExtra("nid", 0);
        if (nid != 0) getSystemService(android.app.NotificationManager.class).cancel(nid);
        try { o = new JSONObject(getSharedPreferences("chat_commit", 0).getString(id, "{}")); } catch (Exception e) { finish(); return; }
        form();
    }

    private void form() {
        final boolean[] meet = {"meeting".equals(o.optString("type"))};
        final long[] w = {ChatCommit.when(o)};
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
        final TextView kind = Ui.text(this, "", 16, Theme.MINT, true);
        kind.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        Runnable k = () -> kind.setText(meet[0] ? "\uD83D\uDCC5 \u05E4\u05D2\u05D9\u05E9\u05D4 \u05D1\u05DC\u05D5\"\u05D6  (\u05D4\u05E7\u05E9\u05D4 \u2013 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D1\u05DE\u05E7\u05D5\u05DD)" : "\u23F0 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA  (\u05D4\u05E7\u05E9\u05D4 \u2013 \u05E4\u05D2\u05D9\u05E9\u05D4 \u05D1\u05DE\u05E7\u05D5\u05DD)");
        k.run();
        kind.setOnClickListener(v -> { meet[0] = !meet[0]; k.run(); });
        final EditText title = new EditText(this);
        title.setText(o.optString("title"));
        final TextView whenT = Ui.text(this, "", 17, Theme.TEXT_PRIMARY, true);
        whenT.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        Runnable wt = () -> whenT.setText("\uD83D\uDD50 " + new java.text.SimpleDateFormat("EEEE d/M \u00B7 HH:mm", new java.util.Locale("he")).format(new java.util.Date(w[0])) + "  \u270F\uFE0F");
        wt.run();
        whenT.setOnClickListener(v -> {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(w[0]);
            new android.app.DatePickerDialog(this, (dp, y, mo, d) -> new android.app.TimePickerDialog(this, (tp, h, mi) -> {
                Calendar n = Calendar.getInstance();
                n.set(y, mo, d, h, mi, 0);
                w[0] = n.getTimeInMillis();
                wt.run();
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show(), c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
        });
        final EditText addr = new EditText(this);
        addr.setHint("\u05DB\u05EA\u05D5\u05D1\u05EA / \u05DE\u05E7\u05D5\u05DD (\u05DC\u05E4\u05D2\u05D9\u05E9\u05D4)");
        addr.setText(o.optString("address").isEmpty() ? o.optString("place") : o.optString("address"));
        f.addView(kind); f.addView(title); f.addView(whenT); f.addView(addr);
        if (!o.optString("src").isEmpty()) f.addView(Ui.text(this, "\uD83D\uDCAC \"" + o.optString("src") + "\"", 13, Theme.TEXT_SECONDARY, false));
        new AlertDialog.Builder(this).setTitle("\u05DE\u05D4\u05E6'\u05D0\u05D8" + (o.optString("who").isEmpty() ? "" : " \u05E2\u05DD " + o.optString("who"))).setView(f)
                .setPositiveButton("\u2705 \u05E6\u05D5\u05E8", (d, x) -> {
                    try {
                        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT), tf = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT);
                        o.put("type", meet[0] ? "meeting" : (o.optString("type").equals("meeting") ? "remind" : o.optString("type")))
                                .put("title", title.getText().toString().trim()).put("address", addr.getText().toString().trim()).put("place", "")
                                .put("date", df.format(new java.util.Date(w[0]))).put("time", tf.format(new java.util.Date(w[0])));
                        String made = ChatCommit.make(this, o);
                        getSharedPreferences("chat_commit", 0).edit().remove(id).apply();
                        if (made != null && made.startsWith("m")) ChatCommit.afterMeeting(this, made, !o.optBoolean("noCal"));   // \uD83D\uDCE8 the invitation to the client
                        if (made != null) startActivity(ChatCommit.openIntent(this, made));
                        android.widget.Toast.makeText(this, made == null ? "\u05DC\u05D0 \u05E0\u05D5\u05E6\u05E8" : meet[0] ? "\uD83D\uDCC5 \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4 \u05E0\u05DB\u05E0\u05E1\u05D4 \u05DC\u05DC\u05D5\"\u05D6" : "\u23F0 \u05D4\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05E0\u05D5\u05E6\u05E8\u05D4", android.widget.Toast.LENGTH_LONG).show();
                    } catch (Exception ignored) { Err.log(ignored); }
                })
                .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", (d, x) -> getSharedPreferences("chat_commit", 0).edit().remove(id).apply())
                .setOnDismissListener(d -> finish()).show();
    }
}
