package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * WhatsApp message to a group of clients, one chat after another.
 * WhatsApp doesn't allow sending automatically, so each chat opens with the text ready.
 */
public class GroupSendActivity extends Activity {
    static final String EXTRA_ROWS = "rows";
    static final String EXTRA_TITLE = "title";

    private final List<Integer> rows = new ArrayList<>();
    private final List<CheckBox> boxes = new ArrayList<>();
    private final List<Integer> queue = new ArrayList<>();
    private List<Templates.Tpl> tpls;
    private EditText message;
    private Spinner tplSpinner;
    private boolean editingTemplates;
    private TextView progress;
    private Button next;
    private int pos = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ClientStore s = Data.get(this);
        int[] arr = getIntent().getIntArrayExtra(EXTRA_ROWS);
        if (arr != null) for (int r : arr) if (r >= 0 && r < s.rows.size()) rows.add(r);
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        setTitle(title == null ? T.t("\u05E9\u05DC\u05D9\u05D7\u05D4 \u05E7\u05D1\u05D5\u05E6\u05EA\u05D9\u05EA \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4") : title);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        box.setPadding(p, p, p, p);

        TextView head = new TextView(this);
        head.setText(title == null ? T.t("\u05E9\u05DC\u05D9\u05D7\u05D4 \u05E7\u05D1\u05D5\u05E6\u05EA\u05D9\u05EA \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4") : title);
        head.setTextSize(20);
        head.setTypeface(null, Typeface.BOLD);
        box.addView(head);

        label(box, T.t("\u05E0\u05DE\u05E2\u05E0\u05D9\u05DD (") + rows.size() + ")");
        for (int r : rows) {
            CheckBox cb = new CheckBox(this);
            String ph = s.firstPhone(r);
            cb.setText(s.name(r) + (ph.isEmpty() ? T.t("  (\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF)") : "   " + ph));
            cb.setChecked(!ph.isEmpty());
            cb.setEnabled(!ph.isEmpty());
            box.addView(cb);
            boxes.add(cb);
        }

        label(box, T.t("\u05EA\u05D1\u05E0\u05D9\u05EA"));
        Spinner sp = new Spinner(this);
        tpls = Templates.list(this);
        List<String> names = new ArrayList<>();
        names.add(T.t("\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D7\u05D5\u05E4\u05E9\u05D9\u05EA"));
        for (Templates.Tpl t : tpls) names.add(t.name);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(a);
        box.addView(sp);
        Button editTpl = new Button(this);
        editTpl.setAllCaps(false);
        editTpl.setText(T.t("\u05E2\u05E8\u05D9\u05DB\u05EA \u05EA\u05D1\u05E0\u05D9\u05D5\u05EA"));
        editTpl.setOnClickListener(v -> {
            editingTemplates = true;
            startActivity(new Intent(this, TemplatesActivity.class));
        });
        box.addView(editTpl);
        tplSpinner = sp;

        label(box, T.t("\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 (\u05E9\u05D3\u05D5\u05EA \u05DB\u05DE\u05D5 {\u05DC\u05E7\u05D5\u05D7} \u05D9\u05D5\u05D7\u05DC\u05E4\u05D5 \u05DC\u05DB\u05DC \u05E0\u05DE\u05E2\u05DF)"));
        message = new EditText(this);
        message.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        message.setMinLines(5);
        box.addView(message);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position > 0) message.setText(tpls.get(position - 1).body);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });

        Button start = new Button(this);
        start.setAllCaps(false);
        start.setTextSize(18);
        start.setText(T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 - \u05E4\u05EA\u05D7 \u05E6'\u05D0\u05D8 \u05DC\u05DB\u05DC \u05E0\u05DE\u05E2\u05DF"));
        start.setOnClickListener(v -> { bySms = false; startSending(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        box.addView(start, lp);

        Button sms = new Button(this);
        sms.setAllCaps(false);
        sms.setTextSize(18);
        if (BuildConfig.PLAY) sms.setText(T.t("SMS - \u05E4\u05EA\u05D7 \u05D4\u05D5\u05D3\u05E2\u05D4 \u05DC\u05DB\u05DC \u05E0\u05DE\u05E2\u05DF"));
        else sms.setText(T.t("SMS - \u05E9\u05DC\u05D7 \u05DC\u05DB\u05D5\u05DC\u05DD \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA"));
        sms.setOnClickListener(v -> { if (BuildConfig.PLAY) { bySms = true; startSending(); } else confirmSms(); });
        box.addView(sms);

        progress = new TextView(this);
        progress.setTextSize(16);
        progress.setPadding(0, dp(12), 0, 0);
        box.addView(progress);

        next = new Button(this);
        next.setAllCaps(false);
        next.setTextSize(18);
        next.setVisibility(View.GONE);
        next.setOnClickListener(v -> openNext());
        box.addView(next);

        ScrollView sv = new ScrollView(this);
        sv.addView(Ui.wrapCard(this, box));
        setContentView(sv);
        He.rtl(this);
    }

    /** Google Play edition: SMS goes one by one through the phone's messages app (no permission to send by itself). */
    private boolean bySms;

    private void startSending() {
        if (message.getText().toString().trim().isEmpty()) {
            Toast.makeText(this, T.t("\u05DB\u05EA\u05D5\u05D1 \u05D4\u05D5\u05D3\u05E2\u05D4 \u05D0\u05D5 \u05D1\u05D7\u05E8 \u05EA\u05D1\u05E0\u05D9\u05EA"), Toast.LENGTH_SHORT).show();
            return;
        }
        queue.clear();
        for (int i = 0; i < rows.size(); i++) if (boxes.get(i).isChecked()) queue.add(rows.get(i));
        if (queue.isEmpty()) {
            Toast.makeText(this, T.t("\u05DC\u05D0 \u05E0\u05D1\u05D7\u05E8\u05D5 \u05E0\u05DE\u05E2\u05E0\u05D9\u05DD"), Toast.LENGTH_SHORT).show();
            return;
        }
        pos = 0;
        openNext();
    }

    // ------------------------------------------------------------------ SMS

    private List<Integer> selected() {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) if (boxes.get(i).isChecked()) out.add(rows.get(i));
        return out;
    }

    private void confirmSms() {
        if (message.getText().toString().trim().isEmpty()) {
            Toast.makeText(this, T.t("\u05DB\u05EA\u05D5\u05D1 \u05D4\u05D5\u05D3\u05E2\u05D4 \u05D0\u05D5 \u05D1\u05D7\u05E8 \u05EA\u05D1\u05E0\u05D9\u05EA"), Toast.LENGTH_SHORT).show();
            return;
        }
        final List<Integer> to = selected();
        if (to.isEmpty()) {
            Toast.makeText(this, T.t("\u05DC\u05D0 \u05E0\u05D1\u05D7\u05E8\u05D5 \u05E0\u05DE\u05E2\u05E0\u05D9\u05DD"), Toast.LENGTH_SHORT).show();
            return;
        }
        String preview = Templates.fillClient(this, to.get(0), message.getText().toString());
        new android.app.AlertDialog.Builder(this)
                .setTitle(T.t("\u05DC\u05E9\u05DC\u05D5\u05D7 ") + to.size() + T.t(" \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA SMS?"))
                .setMessage(T.t("\u05DB\u05DC \u05E0\u05DE\u05E2\u05DF \u05D9\u05E7\u05D1\u05DC \u05D4\u05D5\u05D3\u05E2\u05D4 \u05E0\u05E4\u05E8\u05D3\u05EA \u05DE\u05D4\u05DE\u05E1\u05E4\u05E8 \u05E9\u05DC\u05DA (\u05E2\u05DC\u05D5\u05EA \u05DC\u05E4\u05D9 \u05D4\u05D7\u05D1\u05D9\u05DC\u05D4 \u05E9\u05DC\u05DA).\n\n\u05D3\u05D5\u05D2\u05DE\u05D4 \u05DC\u05DE\u05D4 \u05E9\u05D9\u05D9\u05E9\u05DC\u05D7:\n") + preview)
                .setPositiveButton(T.t("\u05E9\u05DC\u05D7"), (d, w) -> {
                    if (checkSelfPermission(android.Manifest.permission.SEND_SMS)
                            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{android.Manifest.permission.SEND_SMS}, 7);
                    } else {
                        sendSms(to);
                    }
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == 7 && results.length > 0
                && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            sendSms(selected());
        } else if (requestCode == 7) {
            Toast.makeText(this, T.t("\u05D1\u05DC\u05D9 \u05D4\u05E8\u05E9\u05D0\u05EA SMS \u05D0\u05D9 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E9\u05DC\u05D5\u05D7"), Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    private void sendSms(final List<Integer> to) {
        final String template = message.getText().toString();
        progress.setText(T.t("\u05E9\u05D5\u05DC\u05D7 SMS\u2026"));
        new Thread(() -> {
            android.telephony.SmsManager sm = android.os.Build.VERSION.SDK_INT >= 31
                    ? getSystemService(android.telephony.SmsManager.class)
                    : android.telephony.SmsManager.getDefault();
            ClientStore s = Data.get(this);
            int ok = 0;
            StringBuilder failed = new StringBuilder();
            for (int i = 0; i < to.size(); i++) {
                int r = to.get(i);
                String phone = s.firstPhone(r).replaceAll("[^0-9+]", "");
                try {
                    String text = Templates.fillClient(this, r, template);
                    ArrayList<String> parts = sm.divideMessage(text);
                    sm.sendMultipartTextMessage(phone, null, parts, null, null);
                    ok++;
                } catch (Exception e) {
                    failed.append("\n").append(s.name(r));
                }
                final int done = i + 1;
                runOnUiThread(() -> progress.setText(T.t("\u05E9\u05D5\u05DC\u05D7 SMS\u2026 ") + done + T.t(" \u05DE\u05EA\u05D5\u05DA ") + to.size()));
                try { Thread.sleep(700); } catch (InterruptedException ignored) { }
            }
            final String msg = T.t("\u2713 \u05E0\u05E9\u05DC\u05D7\u05D5 ") + ok + T.t(" \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA SMS \u05DE\u05EA\u05D5\u05DA ") + to.size()
                    + (failed.length() == 0 ? "" : T.t("\n\u05E0\u05DB\u05E9\u05DC\u05D5:") + failed);
            runOnUiThread(() -> progress.setText(msg));
        }).start();
    }

    private void openNext() {
        if (pos < 0 || pos >= queue.size()) return;
        ClientStore s = Data.get(this);
        int r = queue.get(pos);
        String text = Templates.fillClient(this, r, message.getText().toString());
        String num = DetailActivity.whatsAppNumber(s.firstPhone(r));
        pos++;
        try {
            if (bySms) startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + s.firstPhone(r).replaceAll("[^0-9+]", ""))).putExtra("sms_body", text));
            else startActivity(WaApp.view(Uri.parse("https://wa.me/" + num + "?text=" + Uri.encode(text))));
        } catch (Exception e) {
            Toast.makeText(this, T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0"), Toast.LENGTH_SHORT).show();
        }
        showProgress();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (editingTemplates) {
            editingTemplates = false;
            reloadTemplates();
        }
        showProgress();
    }

    /** After editing templates, refresh the list (keeps the current selection by name). */
    private void reloadTemplates() {
        if (tplSpinner == null) return;
        int sel = tplSpinner.getSelectedItemPosition();
        String selName = sel > 0 && sel <= tpls.size() ? tpls.get(sel - 1).name : "";
        tpls = Templates.list(this);
        List<String> names = new ArrayList<>();
        names.add(T.t("\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D7\u05D5\u05E4\u05E9\u05D9\u05EA"));
        int newSel = 0;
        for (int i = 0; i < tpls.size(); i++) {
            names.add(tpls.get(i).name);
            if (tpls.get(i).name.equals(selName)) newSel = i + 1;
        }
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        String keep = message.getText().toString();
        tplSpinner.setAdapter(a);
        tplSpinner.setSelection(newSel, false);
        if (newSel > 0) message.setText(tpls.get(newSel - 1).body); else message.setText(keep);
    }

    private void showProgress() {
        if (progress == null || pos < 0) return;
        ClientStore s = Data.get(this);
        if (pos >= queue.size()) {
            progress.setText(T.t("\u2713 \u05E0\u05E4\u05EA\u05D7\u05D5 \u05DB\u05DC ") + queue.size() + T.t(" \u05D4\u05E6'\u05D0\u05D8\u05D9\u05DD. \u05D4\u05E9\u05DC\u05D9\u05D7\u05D4 \u05D4\u05E1\u05EA\u05D9\u05D9\u05DE\u05D4."));
            next.setVisibility(View.GONE);
        } else {
            progress.setText(T.t("\u05E0\u05E4\u05EA\u05D7\u05D5 ") + pos + T.t(" \u05DE\u05EA\u05D5\u05DA ") + queue.size()
                    + T.t(". \u05DC\u05D7\u05E5 \"\u05E9\u05DC\u05D7\" \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4, \u05D7\u05D6\u05D5\u05E8 \u05DC\u05DB\u05D0\u05DF \u05D5\u05D4\u05DE\u05E9\u05DA:"));
            next.setText(T.t("\u05D4\u05D1\u05D0: ") + s.name(queue.get(pos)));
            next.setVisibility(View.VISIBLE);
        }
    }

    private void label(LinearLayout box, String text) {
        TextView l = Theme.label(this, text, Theme.TEXT_SECONDARY);
        l.setPadding(0, dp(16), 0, 0);
        box.addView(l);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
