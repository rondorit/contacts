package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.firestore.ListenerRegistration;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A project described in words -> the AI (server, Claude + web search) builds a work plan and a priced bill of
 * quantities (using the user's own price list where it fits). The user checks and edits the lines and the margin,
 * then makes a real quote (QuoteDb) and/or a project with a Gantt (ProjectsActivity) from it.
 */
public class ProjectQuoteActivity extends Activity {
    static final String EXTRA_AT = "pq_at";
    /** Compare mode, from a price quote: its lines [{name, qty, price}], title and client; the chosen prices go back as the result. */
    static final String EXTRA_LINES = "pq_lines", EXTRA_TITLE = "pq_title", EXTRA_CLIENT = "pq_client", EXTRA_RESULT = "pq_result";
    private JSONArray given;
    private boolean compare;
    private static final int REQ_VOICE = 71;
    private LinearLayout page;
    private ListenerRegistration reg;
    private EditText descField;

    // the plan on screen
    private JSONObject plan;
    private String title = "", client = "", desc = "", extra = "";
    private long at;
    private double margin;
    private boolean useCat;
    /** Project type: the AI works as an estimator of that trade (server: PROJ_DOMAINS). */
    private static final String[] DOM_KEYS = {"auto","net","cctv","elec","it","sw","av","solar","hvac","reno","plumb","maint","other"};
    private String domain = "auto";
    private double costIls, costUsd;   // AI cost of this plan, questions round included
    private int searches;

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
        margin = CallLogger.prefs(this).getFloat("pq_margin", 15f);
        long a = getIntent().getLongExtra(EXTRA_AT, 0);
        JSONObject h = a == 0 ? null : find(this, a);
        if (getIntent().hasExtra(EXTRA_LINES)) {
            given = Store.arr(getIntent().getStringExtra(EXTRA_LINES));
            compare = true;
            title = s(getIntent().getStringExtra(EXTRA_TITLE));
            client = s(getIntent().getStringExtra(EXTRA_CLIENT));
            desc = "\u05D4\u05E9\u05D5\u05D5\u05D0\u05EA \u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05DC\u05D4\u05E6\u05E2\u05D4" + (title.isEmpty() ? "" : ": " + title);
            margin = 0;
            useCat = QuoteDb.get(this).catalog().size() > 0;
            costIls = 0; costUsd = 0; searches = 0; at = 0;
            if (aiOn()) build(true);
            else fail(T.t("\u05E6\u05E8\u05D9\u05DA \u05E2\u05E0\u05DF \u05E6\u05D5\u05D5\u05EA \u05D5\u05DE\u05D5\u05D3\u05D5\u05DC AI \u05E4\u05E2\u05D9\u05DC"));
        } else if (h != null) open(h);
        else input();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (reg != null) reg.remove();
    }

    private boolean aiOn() { return Sync.on() && Modules.on(this, Modules.AI) && Cloud.user() != null; }

    // ------------------------------------------------------------------ input

    private EditText field(String hint, String value, boolean multi) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setTextColor(Theme.TEXT_PRIMARY);
        e.setHintTextColor(Theme.TEXT_SECONDARY);
        e.setTextSize(15);
        e.setBackground(Theme.fieldBg(this));
        e.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        if (multi) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setGravity(Gravity.TOP | Gravity.START);
        } else e.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 8);
        e.setLayoutParams(lp);
        return e;
    }

    private void input() {
        compare = false;
        given = null;
        page.removeAllViews();
        page.addView(Theme.header(this, "\uD83E\uDD16 " + T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05DC\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8")));
        page.addView(Ui.text(this, T.t("\u05DE\u05EA\u05D0\u05E8\u05D9\u05DD \u05D0\u05EA \u05D4\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 \u05D1\u05DE\u05D9\u05DC\u05D9\u05DD (\u05D0\u05D5 \u05D1\u05E7\u05D5\u05DC), \u05D5\u05D4-AI \u05D1\u05D5\u05E0\u05D4 \u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05E2\u05D1\u05D5\u05D3\u05D4 \u05D5\u05DB\u05EA\u05D1 \u05DB\u05DE\u05D5\u05D9\u05D5\u05EA \u05E2\u05DD \u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u2013 \u05DC\u05E4\u05D9 \u05D4\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF \u05E9\u05DC\u05DA \u05DB\u05E9\u05D9\u05E9 \u05E4\u05E8\u05D9\u05D8 \u05DE\u05EA\u05D0\u05D9\u05DD, \u05D5\u05DC\u05E4\u05D9 \u05DE\u05D7\u05D9\u05E8\u05D9 \u05D4\u05E9\u05D5\u05E7 \u05D1\u05D0\u05E8\u05E5 \u05DC\u05E9\u05D0\u05E8. \u05D1\u05D5\u05D3\u05E7\u05D9\u05DD, \u05DE\u05EA\u05E7\u05E0\u05D9\u05DD, \u05D5\u05D1\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D9\u05D5\u05E6\u05D0\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 (\u05D5\u05D0\u05DD \u05E8\u05D5\u05E6\u05D9\u05DD \u2013 \u05D2\u05DD \u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 \u05E2\u05DD \u05D2\u05D0\u05E0\u05D8)."), 14, Theme.TEXT_SECONDARY, false));
        final EditText t = field(T.t("\u05E9\u05DD \u05D4\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)"), title, false);
        final EditText cl = field(T.t("\u05DC\u05E7\u05D5\u05D7 (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)"), client, false);
        descField = field(T.t("\u05EA\u05D9\u05D0\u05D5\u05E8: \u05DC\u05DE\u05E9\u05DC \"30 \u05E0\u05E7\u05D5\u05D3\u05D5\u05EA \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA \u05D1\u05D1\u05D9\u05EA \u05DE\u05E9\u05E8\u05D3\u05D9\u05DD, \u05DB-20 \u05DE' \u05DE\u05D4\u05D0\u05E8\u05D5\u05DF, \u05DB\u05D5\u05DC\u05DC \u05D0\u05E8\u05D5\u05DF \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA \u05D5\u05E1\u05D5\u05D5\u05D9\u05E5'\""), desc, true);
        descField.setMinLines(5);
        final EditText ex = field(T.t("\u05E4\u05E8\u05D8\u05D9\u05DD \u05E0\u05D5\u05E1\u05E4\u05D9\u05DD (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4): \u05E7\u05D5\u05DE\u05D5\u05EA, \u05E1\u05D5\u05D2 \u05EA\u05E7\u05E8\u05D4, \u05E6\u05D9\u05D5\u05D3 \u05E7\u05D9\u05D9\u05DD, PoE, \u05EA\u05E7\u05E6\u05D9\u05D1, \u05DC\u05D5\u05D7 \u05D6\u05DE\u05E0\u05D9\u05DD\u2026"), extra, true);
        ex.setMinLines(2);
        final String[] domLabels = {"\uD83D\uDD0E " + T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9 \u05DE\u05D4\u05EA\u05D9\u05D0\u05D5\u05E8"),"\uD83C\uDF10 " + T.t("\u05EA\u05E7\u05E9\u05D5\u05E8\u05EA \u05D5\u05E8\u05E9\u05EA\u05D5\u05EA"),"\uD83D\uDCF9 " + T.t("\u05DE\u05E6\u05DC\u05DE\u05D5\u05EA, \u05D1\u05E7\u05E8\u05EA \u05DB\u05E0\u05D9\u05E1\u05D4 \u05D5\u05D0\u05D6\u05E2\u05E7\u05D4"),"\u26A1 " + T.t("\u05D7\u05E9\u05DE\u05DC \u05D5\u05EA\u05D0\u05D5\u05E8\u05D4"),"\uD83D\uDDA5\uFE0F " + T.t("\u05DE\u05D7\u05E9\u05D5\u05D1, \u05E9\u05E8\u05EA\u05D9\u05DD \u05D5\u05E2\u05E0\u05DF"),"\uD83D\uDCBB " + T.t("\u05E4\u05D9\u05EA\u05D5\u05D7 \u05EA\u05D5\u05DB\u05E0\u05D4, \u05D0\u05EA\u05E8\u05D9\u05DD \u05D5\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA"),"\uD83C\uDFA6 " + T.t("\u05DE\u05D5\u05DC\u05D8\u05D9\u05DE\u05D3\u05D9\u05D4 \u05D5\u05D7\u05D3\u05E8\u05D9 \u05D9\u05E9\u05D9\u05D1\u05D5\u05EA"),"\u2600\uFE0F " + T.t("\u05DE\u05E2\u05E8\u05DB\u05D5\u05EA \u05E1\u05D5\u05DC\u05D0\u05E8\u05D9\u05D5\u05EA"),"\u2744\uFE0F " + T.t("\u05DE\u05D9\u05D6\u05D5\u05D2 \u05D0\u05D5\u05D5\u05D9\u05E8"),"\uD83E\uDDF1 " + T.t("\u05E9\u05D9\u05E4\u05D5\u05E5 \u05D5\u05D1\u05E0\u05D9\u05D9\u05D4"),"\uD83D\uDEB0 " + T.t("\u05D0\u05D9\u05E0\u05E1\u05D8\u05DC\u05E6\u05D9\u05D4"),"\uD83D\uDEE0\uFE0F " + T.t("\u05D7\u05D5\u05D6\u05D4 \u05E9\u05D9\u05E8\u05D5\u05EA \u05D5\u05EA\u05D7\u05D6\u05D5\u05E7\u05D4"),"\uD83D\uDCE6 " + T.t("\u05D0\u05D7\u05E8")};
        final String[] domHints = {T.t("\u05DC\u05DE\u05E9\u05DC \u201D\u05E9\u05D9\u05E4\u05D5\u05E5 \u05DE\u05D8\u05D1\u05D7 12 \u05DE\u05F4\u05E8\u201C \u05D0\u05D5 \u201D30 \u05E0\u05E7\u05D5\u05D3\u05D5\u05EA \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA \u05D1\u05D1\u05D9\u05EA \u05DE\u05E9\u05E8\u05D3\u05D9\u05DD\u201C"),T.t("\u05DC\u05DE\u05E9\u05DC \u201D30 \u05E0\u05E7\u05D5\u05D3\u05D5\u05EA \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA \u05D1\u05D1\u05D9\u05EA \u05DE\u05E9\u05E8\u05D3\u05D9\u05DD, \u05DB-20 \u05DE' \u05DE\u05D4\u05D0\u05E8\u05D5\u05DF, \u05DB\u05D5\u05DC\u05DC \u05D0\u05E8\u05D5\u05DF \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA \u05D5\u05E1\u05D5\u05D5\u05D9\u05E5'\u201C"),T.t("\u05DC\u05DE\u05E9\u05DC \u201D8 \u05DE\u05E6\u05DC\u05DE\u05D5\u05EA IP \u05D7\u05D5\u05E5 \u05D5\u05E4\u05E0\u05D9\u05DD \u05D1\u05DE\u05D7\u05E1\u05DF, \u05D4\u05E7\u05DC\u05D8\u05D4 \u05DC-30 \u05D9\u05D5\u05DD \u05D5\u05E6\u05E4\u05D9\u05D9\u05D4 \u05DE\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF\u201C"),T.t("\u05DC\u05DE\u05E9\u05DC \u201D\u05D4\u05D7\u05DC\u05E4\u05EA \u05DC\u05D5\u05D7 \u05D7\u05E9\u05DE\u05DC \u05D1\u05D3\u05D9\u05E8\u05EA 4 \u05D7\u05D3\u05E8\u05D9\u05DD \u05D5\u05D4\u05D5\u05E1\u05E4\u05EA 6 \u05E9\u05E7\u05E2\u05D9\u05DD \u05D5-2 \u05DE\u05E2\u05D2\u05DC\u05D9 \u05DE\u05D6\u05D2\u05DF\u201C"),T.t("\u05DC\u05DE\u05E9\u05DC \u201D\u05DE\u05E2\u05D1\u05E8 \u05E9\u05DC 15 \u05DE\u05E9\u05EA\u05DE\u05E9\u05D9\u05DD \u05DC-Microsoft 365, \u05E9\u05E8\u05EA \u05E7\u05D1\u05E6\u05D9\u05DD \u05D5\u05D2\u05D9\u05D1\u05D5\u05D9 \u05DC\u05E2\u05E0\u05DF\u201C"),T.t("\u05DC\u05DE\u05E9\u05DC \u201D\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DC\u05D4\u05D6\u05DE\u05E0\u05EA \u05EA\u05D5\u05E8\u05D9\u05DD \u05DC\u05D0\u05D9\u05D9\u05E4\u05D5\u05DF \u05D5\u05D0\u05E0\u05D3\u05E8\u05D5\u05D0\u05D9\u05D3 \u05E2\u05DD \u05EA\u05E9\u05DC\u05D5\u05DD \u05D5\u05E0\u05D9\u05D4\u05D5\u05DC\u201C"),T.t("\u05DC\u05DE\u05E9\u05DC \u201D3 \u05D7\u05D3\u05E8\u05D9 \u05D9\u05E9\u05D9\u05D1\u05D5\u05EA \u05E2\u05DD \u05DE\u05E1\u05DA 75 \u05D0\u05D9\u05E0\u05E5', \u05DE\u05E6\u05DC\u05DE\u05D4 \u05D5\u05E8\u05DE\u05E7\u05D5\u05DC\u05D9\u05DD \u05DC-Teams\u201C"),T.t("\u05DC\u05DE\u05E9\u05DC \u201D\u05DE\u05E2\u05E8\u05DB\u05EA \u05E1\u05D5\u05DC\u05D0\u05E8\u05D9\u05EA 15kW \u05E2\u05DC \u05D2\u05D2 \u05D1\u05D8\u05D5\u05DF, \u05D7\u05D9\u05D1\u05D5\u05E8 \u05EA\u05DC\u05EA-\u05E4\u05D0\u05D6\u05D9\u201C"),T.t("\u05DC\u05DE\u05E9\u05DC \u201D\u05DE\u05D9\u05E0\u05D9-\u05DE\u05E8\u05DB\u05D6\u05D9 \u05DC\u05D3\u05D9\u05E8\u05EA 5 \u05D7\u05D3\u05E8\u05D9\u05DD, 120 \u05DE\u05F4\u05E8, \u05DB\u05D5\u05DC\u05DC \u05E4\u05D9\u05E8\u05D5\u05E7 \u05DE\u05D6\u05D2\u05E0\u05D9\u05DD \u05D9\u05E9\u05E0\u05D9\u05DD\u201C"),T.t("\u05DC\u05DE\u05E9\u05DC \u201D\u05E9\u05D9\u05E4\u05D5\u05E5 \u05D7\u05D3\u05E8 \u05E8\u05D7\u05E6\u05D4 6 \u05DE\u05F4\u05E8: \u05D4\u05E8\u05D9\u05E1\u05D4, \u05D0\u05D9\u05D8\u05D5\u05DD, \u05E8\u05D9\u05E6\u05D5\u05E3, \u05DB\u05DC\u05D9\u05DD \u05E1\u05E0\u05D9\u05D8\u05E8\u05D9\u05D9\u05DD\u201C"),T.t("\u05DC\u05DE\u05E9\u05DC \u201D\u05D4\u05D7\u05DC\u05E4\u05EA \u05E6\u05E0\u05E8\u05EA \u05DE\u05D9\u05DD \u05D1\u05D3\u05D9\u05E8\u05D4 \u05D9\u05E9\u05E0\u05D4, 2 \u05D7\u05D3\u05E8\u05D9 \u05E8\u05D7\u05E6\u05D4 \u05D5\u05DE\u05D8\u05D1\u05D7\u201C"),T.t("\u05DC\u05DE\u05E9\u05DC \u201D\u05EA\u05D7\u05D6\u05D5\u05E7\u05D4 \u05D7\u05D5\u05D3\u05E9\u05D9\u05EA \u05DC-25 \u05E2\u05DE\u05D3\u05D5\u05EA, \u05E9\u05E8\u05EA \u05D5\u05E8\u05E9\u05EA, \u05D6\u05DE\u05DF \u05EA\u05D2\u05D5\u05D1\u05D4 4 \u05E9\u05E2\u05D5\u05EA\u201C"),T.t("\u05EA\u05D0\u05E8 \u05D0\u05EA \u05D4\u05E2\u05D1\u05D5\u05D3\u05D4, \u05D4\u05DB\u05DE\u05D5\u05D9\u05D5\u05EA \u05D5\u05D4\u05D0\u05EA\u05E8")};
        if (domain.equals("auto")) domain = CallLogger.prefs(this).getString("projq_domain", "auto");
        int di = 0;
        for (int i = 0; i < DOM_KEYS.length; i++) if (DOM_KEYS[i].equals(domain)) di = i;
        page.addView(Ui.text(this, T.t("\u05E1\u05D5\u05D2 \u05D4\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8"), 13, Theme.TEXT_SECONDARY, true));
        final Button dom = Theme.secondaryButton(this, domLabels[di] + "  \u25BE");
        descField.setHint(T.t("\u05EA\u05D9\u05D0\u05D5\u05E8: ") + domHints[di]);
        dom.setOnClickListener(v -> {
            int cur = 0;
            for (int i = 0; i < DOM_KEYS.length; i++) if (DOM_KEYS[i].equals(domain)) cur = i;
            new AlertDialog.Builder(this).setTitle(T.t("\u05E1\u05D5\u05D2 \u05D4\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8"))
                    .setSingleChoiceItems(domLabels, cur, (dd, pos) -> {
                        dd.dismiss();
                        domain = DOM_KEYS[pos];
                        CallLogger.prefs(this).edit().putString("projq_domain", domain).apply();
                        dom.setText(domLabels[pos] + "  \u25BE");
                        descField.setHint(T.t("\u05EA\u05D9\u05D0\u05D5\u05E8: ") + domHints[pos]);
                    }).show();
        });
        page.addView(dom);
        page.addView(t);
        page.addView(cl);
        page.addView(descField);
        Button mic = Theme.secondaryButton(this, "\uD83C\uDFA4 " + T.t("\u05D4\u05DB\u05EA\u05D1\u05D4 \u05DC\u05EA\u05D9\u05D0\u05D5\u05E8"));
        mic.setOnClickListener(v -> {
            try { startActivityForResult(ListenActivity.intent(this, T.t("\u05EA\u05D0\u05E8 \u05D0\u05EA \u05D4\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8")), REQ_VOICE); }
            catch (Exception e) { Toast.makeText(this, String.valueOf(e.getMessage()), Toast.LENGTH_SHORT).show(); }
        });
        page.addView(mic);
        page.addView(ex);
        final int catN = QuoteDb.get(this).catalog().size();
        final CheckBox useCat = new CheckBox(this);
        useCat.setText(T.t("\u05DC\u05D4\u05E9\u05EA\u05DE\u05E9 \u05D1\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF \u05E9\u05DC\u05D9") + " (" + catN + T.t(" \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD") + ")");
        useCat.setTextColor(Theme.TEXT_PRIMARY);
        useCat.setChecked(catN > 0);
        useCat.setEnabled(catN > 0);
        page.addView(useCat);
        Button go = Theme.primaryButton(this, "\uD83E\uDD16 " + T.t("\u05D1\u05E0\u05D4 \u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05D5\u05EA\u05DE\u05D7\u05D5\u05E8"));
        go.setOnClickListener(v -> {
            title = t.getText().toString().trim();
            client = cl.getText().toString().trim();
            desc = descField.getText().toString().trim();
            extra = ex.getText().toString().trim();
            if (desc.length() < 10) { descField.setError(T.t("\u05EA\u05D0\u05E8 \u05D0\u05EA \u05D4\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 \u05D1\u05DB\u05DE\u05D4 \u05DE\u05D9\u05DC\u05D9\u05DD")); return; }
            ProjectQuoteActivity.this.useCat = useCat.isChecked();
            costIls = 0; costUsd = 0; searches = 0; at = 0;
            build(false);
        });
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, -2);
        gl.topMargin = Ui.dp(this, 12);
        page.addView(go, gl);
        page.addView(Ui.text(this, "\uD83D\uDCB8 " + T.t("\u05E2\u05DC\u05D5\u05EA AI \u05DE\u05E9\u05D5\u05E2\u05E8\u05EA: \u05DB-\u20AA0.3\u20131.5 \u05DC\u05EA\u05DE\u05D7\u05D5\u05E8 (\u05EA\u05DC\u05D5\u05D9 \u05D1\u05D2\u05D5\u05D3\u05DC \u05D4\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 \u05D5\u05D1\u05DE\u05E1\u05E4\u05E8 \u05D7\u05D9\u05E4\u05D5\u05E9\u05D9 \u05D4\u05DE\u05D7\u05D9\u05E8\u05D9\u05DD). \u05D0\u05DD \u05D7\u05E1\u05E8\u05D9\u05DD \u05E4\u05E8\u05D8\u05D9\u05DD \u2013 \u05E7\u05D5\u05D3\u05DD \u05E9\u05D0\u05DC\u05D5\u05EA \u05D4\u05E9\u05DC\u05DE\u05D4, \u05D1\u05DB-\u20AA0.05. \u05D4\u05E2\u05DC\u05D5\u05EA \u05D4\u05DE\u05D3\u05D5\u05D9\u05E7\u05EA \u05DE\u05D5\u05E6\u05D2\u05EA \u05D1\u05DB\u05DC \u05EA\u05DE\u05D7\u05D5\u05E8."), 12, Theme.TEXT_TERTIARY, false));
        if (!aiOn()) page.addView(Ui.text(this, "\u26A0\uFE0F " + T.t("\u05D4-AI \u05E2\u05D5\u05D1\u05D3 \u05D3\u05E8\u05DA \u05E2\u05E0\u05DF \u05D4\u05E6\u05D5\u05D5\u05EA: \u05E6\u05E8\u05D9\u05DA \u05DC\u05D4\u05D9\u05D5\u05EA \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC\u05E2\u05E0\u05DF \u05D5\u05E9\u05DE\u05D5\u05D3\u05D5\u05DC \u05D4-AI \u05E4\u05E2\u05D9\u05DC (\u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \uD83E\uDDE9 \u05DE\u05D5\u05D3\u05D5\u05DC\u05D9\u05DD)."), 13, Theme.WARNING, false));

        JSONArray h = history(this);
        if (h.length() > 0) {
            page.addView(Theme.sectionHeader(this, T.t("\u05EA\u05DE\u05D7\u05D5\u05E8\u05D9\u05DD \u05E7\u05D5\u05D3\u05DE\u05D9\u05DD")));
            for (int i = 0; i < h.length(); i++) {
                final JSONObject x = h.optJSONObject(i);
                if (x == null) continue;
                JSONObject p = Store.obj(x.optString("json"));
                String sub = new java.text.SimpleDateFormat("dd/MM/yy", Locale.ROOT).format(new java.util.Date(x.optLong("at")))
                        + (x.optString("client").isEmpty() ? "" : " \u00B7 " + x.optString("client")) + " \u00B7 " + QuoteDb.money(totals(p, x.optDouble("margin", margin))[5])
                        + (p.optJSONObject("_cost") == null ? "" : " \u00B7 \uD83D\uDCB8 \u20AA" + String.format(Locale.ROOT, "%.2f", p.optJSONObject("_cost").optDouble("ils")));
                page.addView(Ui.rowCard(this, x.optString("title").isEmpty() ? p.optString("title") : x.optString("title"), sub, "\uD83E\uDD16", Theme.MINT, v -> open(x)));
            }
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_VOICE || res != RESULT_OK || data == null || descField == null) return;
        ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (r == null || r.isEmpty()) return;
        String cur = descField.getText().toString().trim();
        descField.setText(cur.isEmpty() ? r.get(0) : cur + " " + r.get(0));
        descField.setSelection(descField.getText().length());
    }

    // ------------------------------------------------------------------ build (server)

    private void build(boolean force) {
        boolean useCatalog = useCat;
        if (!aiOn()) { Toast.makeText(this, T.t("\u05E6\u05E8\u05D9\u05DA \u05E2\u05E0\u05DF \u05E6\u05D5\u05D5\u05EA \u05D5\u05DE\u05D5\u05D3\u05D5\u05DC AI \u05E4\u05E2\u05D9\u05DC"), Toast.LENGTH_LONG).show(); return; }
        String d = desc, more = extra;
        if (d.length() > 1000) { more = d.substring(1000) + (more.isEmpty() ? "" : "\n" + more); d = d.substring(0, 1000); }
        StringBuilder q = new StringBuilder();
        if (!title.isEmpty()) q.append(T.t("\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8: ")).append(title).append("\n");
        if (!client.isEmpty()) q.append(T.t("\u05DC\u05E7\u05D5\u05D7: ")).append(client).append("\n");
        q.append(more);
        StringBuilder cat = new StringBuilder();
        if (useCatalog) for (QuoteDb.Item it : QuoteDb.get(this).catalog()) {
            String line = it.name + " | " + it.unit + " | " + QuoteDb.round(it.price) + "\n";
            if (cat.length() + line.length() > 8900) break;
            cat.append(line);
        }
        Map<String, Object> m = new HashMap<>();
        m.put("text", d);
        m.put("q", q.length() > 1500 ? q.substring(0, 1500) : q.toString());
        if (cat.length() > 0) m.put("items", cat.toString());
        m.put("kind", "projplan");
        m.put("cat", domain);
        if (compare && given != null) {
            StringBuilder c = new StringBuilder();
            for (int i = 0; i < given.length(); i++) {
                JSONObject g = given.optJSONObject(i);
                if (g == null) continue;
                String line = i + " | " + g.optString("name").replace("|", "/") + " | " + fmt(g.optDouble("qty", 1)) + " |  | " + fmt(g.optDouble("price", 0)) + "\n";
                if (c.length() + line.length() > 11900) break;
                c.append(line);
            }
            m.put("type", "compare");
            m.put("cands", c.toString());
        } else if (force) m.put("type", "force");
        m.put("lang", T.lang());
        m.put("by", Cloud.user().getUid());
        m.put("at", System.currentTimeMillis());
        progress(compare ? T.t("\u05D4-AI \u05DE\u05E9\u05D5\u05D5\u05D4 \u05DB\u05DC \u05E4\u05E8\u05D9\u05D8: \u05D4\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF \u05E9\u05DC\u05DA, \u05DE\u05D7\u05D9\u05E8\u05D9 \u05D4\u05E9\u05D5\u05E7 \u05D5\u05DE\u05D3\u05E8\u05D2\u2026 (\u05E2\u05D3 2\u20133 \u05D3\u05E7\u05D5\u05EA)")
                : T.t("\u05D4-AI \u05D1\u05D5\u05D3\u05E7 \u05D0\u05EA \u05D4\u05EA\u05D9\u05D0\u05D5\u05E8, \u05D1\u05D5\u05E0\u05D4 \u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05E2\u05D1\u05D5\u05D3\u05D4 \u05D5\u05D1\u05D5\u05D3\u05E7 \u05DE\u05D7\u05D9\u05E8\u05D9\u05DD\u2026 (\u05E2\u05D3 2\u20133 \u05D3\u05E7\u05D5\u05EA)"));
        Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> reg = ref.addSnapshotListener((doc, e) -> {
            if (doc == null || doc.getString("status") == null) return;
            if (reg != null) { reg.remove(); reg = null; }
            Double ci = doc.getDouble("costIls"), cu = doc.getDouble("costUsd");
            Long sr = doc.getLong("searches");
            costIls += ci == null ? 0 : ci;
            costUsd += cu == null ? 0 : cu;
            searches += sr == null ? 0 : sr.intValue();
            if (doc.getString("needJson") != null) {
                try { showNeed(new JSONArray(doc.getString("needJson"))); } catch (Exception x) { fail(String.valueOf(x.getMessage())); }
                return;
            }
            if ("error".equals(doc.getString("status"))) {
                String er = String.valueOf(doc.getString("error"));
                fail("daily_limit".equals(er) ? T.t("\u05D4\u05D2\u05E2\u05EA\u05DD \u05DC\u05EA\u05E7\u05E8\u05EA \u05D4-AI \u05D4\u05D9\u05D5\u05DE\u05D9\u05EA") : "not_configured".equals(er) ? T.t("\u05D4-AI \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D4\u05D5\u05D2\u05D3\u05E8 \u05D1\u05E9\u05E8\u05EA")
                        : "not_built".equals(er) ? T.t("\u05D4-AI \u05DC\u05D0 \u05D4\u05E6\u05DC\u05D9\u05D7 \u05DC\u05D1\u05E0\u05D5\u05EA \u05DB\u05EA\u05D1 \u05DB\u05DE\u05D5\u05D9\u05D5\u05EA \u2013 \u05E0\u05E1\u05D4 \u05DC\u05E4\u05E8\u05D8 \u05D9\u05D5\u05EA\u05E8")
                        : "not_read".equals(er) ? T.t("\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9 \u05DC\u05E7\u05E8\u05D5\u05D0 \u05D0\u05EA \u05EA\u05E9\u05D5\u05D1\u05EA \u05D4-AI \u2013 \u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1")
                        : "too_long".equals(er) ? T.t("\u05D4\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 \u05D2\u05D3\u05D5\u05DC \u05DE\u05D3\u05D9 \u05DC\u05EA\u05DE\u05D7\u05D5\u05E8 \u05D0\u05D7\u05D3 \u2013 \u05E4\u05E6\u05DC \u05D0\u05D5\u05EA\u05D5 \u05DC\u05D7\u05DC\u05E7\u05D9\u05DD") : er);
                return;
            }
            plan = Store.obj(doc.getString("planJson") == null ? "{}" : doc.getString("planJson"));
            Long mu = doc.getLong("memUsed");
            try { plan.put("_cost", new JSONObject().put("ils", Math.round(costIls * 100) / 100.0).put("usd", Math.round(costUsd * 10000) / 10000.0).put("searches", searches).put("mem", mu == null ? 0 : mu)); } catch (Exception ignored) { Err.log(ignored); }
            if (title.isEmpty()) title = plan.optString("title");
            if (at == 0) at = System.currentTimeMillis();
            persist();
            show();
        })).addOnFailureListener(e -> fail(String.valueOf(e.getMessage())));
    }

    /** The description is not enough: the AI's questions, with typical answers to tap; then build again with the answers. */
    /** Questions may come as text (older plans) or as {q, why, options, default}. */
    private static JSONArray asQuestions(JSONArray a) {
        JSONArray out = new JSONArray();
        if (a != null) for (int i = 0; i < a.length(); i++) {
            Object o = a.opt(i);
            if (o instanceof JSONObject) out.put(o);
            else if (o != null && !String.valueOf(o).trim().isEmpty()) try { out.put(new JSONObject().put("q", String.valueOf(o))); } catch (Exception ignored) { Err.log(ignored); }
        }
        return out;
    }

    private void showNeed(JSONArray need) {
        need = asQuestions(need);
        page.removeAllViews();
        page.addView(Theme.header(this, "\uD83D\uDCDD " + T.t("\u05D7\u05E1\u05E8\u05D9\u05DD \u05E4\u05E8\u05D8\u05D9\u05DD \u05DC\u05EA\u05DE\u05D7\u05D5\u05E8")));
        page.addView(Ui.text(this, T.t("\u05DB\u05D3\u05D9 \u05E9\u05D4\u05D4\u05E6\u05E2\u05D4 \u05EA\u05D4\u05D9\u05D4 \u05DE\u05D3\u05D5\u05D9\u05E7\u05EA, \u05D4-AI \u05E6\u05E8\u05D9\u05DA \u05E2\u05D5\u05D3 \u05DB\u05DE\u05D4 \u05E4\u05E8\u05D8\u05D9\u05DD. \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D1\u05D7\u05D5\u05E8 \u05EA\u05E9\u05D5\u05D1\u05D4 \u05DE\u05D5\u05DB\u05E0\u05D4, \u05DC\u05DB\u05EA\u05D5\u05D1, \u05D0\u05D5 \u05DC\u05D4\u05E9\u05D0\u05D9\u05E8 \u05E8\u05D9\u05E7 (\u05EA\u05D9\u05DC\u05E7\u05D7 \u05D1\u05E8\u05D9\u05E8\u05EA \u05D4\u05DE\u05D7\u05D3\u05DC)."), 14, Theme.TEXT_SECONDARY, false));
        final List<EditText> answers = new ArrayList<>();
        final List<JSONObject> qs = new ArrayList<>();
        for (int i = 0; i < need.length(); i++) {
            final JSONObject x = need.optJSONObject(i);
            if (x == null) continue;
            LinearLayout c = card(0);
            c.addView(Ui.text(this, (qs.size() + 1) + ". " + x.optString("q"), 15, Theme.TEXT_PRIMARY, true));
            if (!x.optString("why").isEmpty()) c.addView(Ui.text(this, "\uD83D\uDCA1 " + x.optString("why"), 12, Theme.TEXT_SECONDARY, false));
            final EditText a = field(x.optString("default").isEmpty() ? T.t("\u05EA\u05E9\u05D5\u05D1\u05D4") : T.t("\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC: ") + x.optString("default"), "", false);
            JSONArray op = x.optJSONArray("options");
            if (op != null && op.length() > 0) {
                android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
                hs.setHorizontalScrollBarEnabled(false);
                LinearLayout chips = new LinearLayout(this);
                for (int k = 0; k < op.length(); k++) {
                    final String o = op.optString(k);
                    TextView chip = Ui.text(this, o, 13, Theme.TEXT_PRIMARY, false);
                    chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
                    GradientDrawable g = new GradientDrawable();
                    g.setColor(Theme.MINT_CONTAINER);
                    g.setCornerRadius(Ui.dp(this, 14));
                    chip.setBackground(g);
                    chip.setOnClickListener(v -> { a.setText(o); a.setSelection(o.length()); });
                    LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
                    cl.setMarginEnd(Ui.dp(this, 6));
                    chips.addView(chip, cl);
                }
                hs.addView(chips);
                LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
                hl.topMargin = Ui.dp(this, 6);
                c.addView(hs, hl);
            }
            c.addView(a);
            page.addView(c);
            answers.add(a);
            qs.add(x);
        }
        Button go = Theme.primaryButton(this, "\uD83E\uDD16 " + T.t("\u05D1\u05E0\u05D4 \u05E2\u05DD \u05D4\u05EA\u05E9\u05D5\u05D1\u05D5\u05EA"));
        go.setOnClickListener(v -> {
            StringBuilder b = new StringBuilder(T.t("\u05EA\u05E9\u05D5\u05D1\u05D5\u05EA \u05DC\u05D4\u05E9\u05DC\u05DE\u05EA \u05D4\u05E4\u05E8\u05D8\u05D9\u05DD:"));
            for (int i = 0; i < qs.size(); i++) {
                String ans = answers.get(i).getText().toString().trim();
                if (ans.isEmpty()) ans = qs.get(i).optString("default");
                if (ans.isEmpty()) ans = T.t("\u05DC\u05D0 \u05D9\u05D3\u05D5\u05E2 \u2013 \u05DC\u05D4\u05E0\u05D9\u05D7 \u05D0\u05EA \u05D4\u05DE\u05E7\u05D5\u05D1\u05DC");
                b.append("\n\u2022 ").append(qs.get(i).optString("q")).append(" ").append(ans);
            }
            extra = (extra.isEmpty() ? "" : extra + "\n") + b;
            build(true);
        });
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, -2);
        gl.topMargin = Ui.dp(this, 12);
        page.addView(go, gl);
        Button skip = Theme.secondaryButton(this, "\u23ED " + T.t("\u05D1\u05E0\u05D4 \u05E2\u05DB\u05E9\u05D9\u05D5 \u05E2\u05DD \u05D4\u05E0\u05D7\u05D5\u05EA \u05E1\u05D1\u05D9\u05E8\u05D5\u05EA"));
        skip.setOnClickListener(v -> build(true));
        page.addView(skip);
        Button back = Theme.secondaryButton(this, "\u270F\uFE0F " + T.t("\u05D7\u05D6\u05E8\u05D4 \u05DC\u05EA\u05D9\u05D0\u05D5\u05E8"));
        back.setOnClickListener(v -> input());
        page.addView(back);
        page.addView(Ui.text(this, "\uD83D\uDCB8 " + T.t("\u05E2\u05DC\u05D5\u05EA \u05D4\u05E9\u05D0\u05DC\u05D5\u05EA: \u05DB-\u20AA") + String.format(Locale.ROOT, "%.2f", costIls), 12, Theme.TEXT_TERTIARY, false));
    }

    private void progress(String msg) {
        page.removeAllViews();
        page.addView(Theme.header(this, "\uD83E\uDD16 " + T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05DC\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8")));
        page.addView(Ui.text(this, desc, 14, Theme.TEXT_SECONDARY, false));
        android.widget.ProgressBar pb = new android.widget.ProgressBar(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = Ui.dp(this, 24);
        page.addView(pb, lp);
        TextView t = Ui.text(this, msg, 14, Theme.TEXT_SECONDARY, false);
        t.setGravity(Gravity.CENTER);
        page.addView(t);
    }

    private void fail(String msg) {
        page.removeAllViews();
        page.addView(Theme.header(this, "\uD83E\uDD16 " + T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05DC\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8")));
        page.addView(Ui.text(this, "\u26A0\uFE0F " + msg, 15, Theme.DANGER, false));
        if (!desc.isEmpty()) {
            Button again = Theme.primaryButton(this, "\uD83D\uDD01 " + T.t("\u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1"));
            again.setOnClickListener(v -> build(false));
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, -2);
            al.topMargin = Ui.dp(this, 12);
            page.addView(again, al);
        }
        Button back = Theme.secondaryButton(this, "\u270F\uFE0F " + T.t("\u05D7\u05D6\u05E8\u05D4 \u05DC\u05EA\u05D9\u05D0\u05D5\u05E8"));
        back.setOnClickListener(v -> input());
        page.addView(back);
    }

    // ------------------------------------------------------------------ the plan: totals, lines, phases

    /** [materials, labor, margin, net, vat, total] - materials get the margin. */
    static double[] totals(JSONObject p, double marginPct) {
        double mat = 0, lab = 0;
        JSONArray a = p.optJSONArray("lines");
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject l = a.optJSONObject(i);
            if (l == null) continue;
            double v = l.optDouble("qty", 0) * l.optDouble("price", 0);
            if ("labor".equals(l.optString("kind"))) lab += v; else mat += v;
        }
        double mg = mat * marginPct / 100.0, net = mat + lab + mg, vat = net * QuoteDb.VAT;
        return new double[]{QuoteDb.round(mat), QuoteDb.round(lab), QuoteDb.round(mg), QuoteDb.round(net), QuoteDb.round(vat), QuoteDb.round(net + vat)};
    }

    private LinearLayout card(int stroke) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Theme.SURFACE_RAISED);
        g.setCornerRadius(Ui.dp(this, 12));
        if (stroke != 0) g.setStroke(Ui.dp(this, 1), stroke);
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 8);
        c.setLayoutParams(lp);
        return c;
    }

    private void row(LinearLayout c, String label, double v, boolean bold) {
        LinearLayout r = new LinearLayout(this);
        TextView a = Ui.text(this, label, bold ? 15 : 13, bold ? Theme.TEXT_PRIMARY : Theme.TEXT_SECONDARY, bold);
        r.addView(a, new LinearLayout.LayoutParams(0, -2, 1f));
        r.addView(Ui.text(this, QuoteDb.money(v), bold ? 15 : 13, bold ? Theme.MINT : Theme.TEXT_PRIMARY, bold));
        c.addView(r);
    }

    private void open(JSONObject h) {
        title = h.optString("title");
        client = h.optString("client");
        desc = h.optString("desc");
        extra = h.optString("extra");
        at = h.optLong("at");
        margin = h.optDouble("margin", margin);
        plan = Store.obj(h.optString("json"));
        compare = plan.optInt("compare") == 1;
        show();
    }

    private void show() {
        page.removeAllViews();
        page.addView(Theme.header(this, "\uD83E\uDD16 " + (title.isEmpty() ? T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05DC\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8") : title)));
        if (!client.isEmpty()) page.addView(Ui.text(this, "\uD83D\uDC64 " + client, 14, Theme.TEXT_SECONDARY, false));
        if (!plan.optString("summary").isEmpty()) {
            LinearLayout s = card(0);
            s.addView(Ui.text(this, plan.optString("summary"), 14, Theme.TEXT_PRIMARY, false));
            page.addView(s);
        }

        // the open details: at the top, to answer and price again
        final JSONArray qs = asQuestions(plan.optJSONArray("questions"));
        if (qs.length() > 0) {
            LinearLayout qc = card(Theme.WARNING);
            qc.addView(Ui.text(this, "\uD83D\uDCDD " + T.t("\u05E4\u05E8\u05D8\u05D9\u05DD \u05DC\u05D4\u05E9\u05DC\u05DE\u05D4") + " (" + qs.length() + ")" + T.t(" \u2013 \u05DE\u05E9\u05E4\u05D9\u05E2\u05D9\u05DD \u05E2\u05DC \u05D4\u05DE\u05D7\u05D9\u05E8"), 15, Theme.WARNING, true));
            for (int i = 0; i < qs.length(); i++) {
                JSONObject x = qs.optJSONObject(i);
                qc.addView(Ui.text(this, "\u2022 " + x.optString("q") + (x.optString("default").isEmpty() ? "" : "  (" + T.t("\u05D4\u05E0\u05D7\u05EA\u05D9: ") + x.optString("default") + ")"), 13, Theme.TEXT_PRIMARY, false));
            }
            Button ans = Theme.secondaryButton(this, "\u270D\uFE0F " + T.t("\u05E2\u05E0\u05D4 \u05D5\u05E2\u05D3\u05DB\u05DF \u05D0\u05EA \u05D4\u05EA\u05DE\u05D7\u05D5\u05E8"));
            ans.setOnClickListener(v -> showNeed(qs));
            LinearLayout.LayoutParams al0 = new LinearLayout.LayoutParams(-1, -2);
            al0.topMargin = Ui.dp(this, 6);
            qc.addView(ans, al0);
            page.addView(qc);
        }

        double[] t = totals(plan, margin);
        LinearLayout tc = card(Theme.MINT);
        row(tc, "\uD83E\uDDF0 " + T.t("\u05E6\u05D9\u05D5\u05D3 \u05D5\u05D7\u05D5\u05DE\u05E8\u05D9\u05DD"), t[0], false);
        row(tc, "\uD83D\uDC77 " + T.t("\u05E2\u05D1\u05D5\u05D3\u05D4"), t[1], false);
        LinearLayout mr = new LinearLayout(this);
        TextView ml = Ui.text(this, "\uD83D\uDCC8 " + T.t("\u05E8\u05D5\u05D5\u05D7 \u05E2\u05DC \u05E6\u05D9\u05D5\u05D3: ") + fmt(margin) + "%  \u270F\uFE0F", 13, Theme.CALL_FG, false);
        ml.setOnClickListener(v -> editMargin());
        mr.addView(ml, new LinearLayout.LayoutParams(0, -2, 1f));
        mr.addView(Ui.text(this, QuoteDb.money(t[2]), 13, Theme.TEXT_PRIMARY, false));
        tc.addView(mr);
        row(tc, T.t("\u05E1\u05D4\u05F4\u05DB \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\u05F4\u05DE"), t[3], true);
        row(tc, T.t("\u05DE\u05E2\u05F4\u05DE"), t[4], false);
        row(tc, T.t("\u05E1\u05D4\u05F4\u05DB \u05DB\u05D5\u05DC\u05DC \u05DE\u05E2\u05F4\u05DE"), t[5], true);
        JSONObject ct = plan.optJSONObject("_cost");
        if (ct != null) tc.addView(Ui.text(this, "\uD83D\uDCB8 " + T.t("\u05E2\u05DC\u05D5\u05EA \u05D4-AI \u05DC\u05EA\u05DE\u05D7\u05D5\u05E8 \u05D4\u05D6\u05D4: \u05DB-\u20AA") + String.format(Locale.ROOT, "%.2f", ct.optDouble("ils"))
                + " ($" + String.format(Locale.ROOT, "%.3f", ct.optDouble("usd")) + ")" + (ct.optInt("searches") > 0 ? " \u00B7 " + ct.optInt("searches") + T.t(" \u05D7\u05D9\u05E4\u05D5\u05E9\u05D9 \u05DE\u05D7\u05D9\u05E8") : "")
                + (ct.optInt("mem") > 0 ? " \u00B7 \uD83E\uDDE0 " + ct.optInt("mem") + T.t(" \u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05DE\u05D4\u05D6\u05D9\u05DB\u05E8\u05D5\u05DF") : ""), 12, Theme.TEXT_TERTIARY, false));
        page.addView(tc);

        LinearLayout acts = new LinearLayout(this);
        final boolean back = compare && given != null && getCallingActivity() != null;
        Button mkQuote = Theme.primaryButton(this, back ? "\u2705 " + T.t("\u05E2\u05D3\u05DB\u05DF \u05D0\u05EA \u05D4\u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05D1\u05D4\u05E6\u05E2\u05D4") : "\uD83D\uDCB0 " + T.t("\u05E6\u05D5\u05E8 \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8"));
        mkQuote.setOnClickListener(v -> { if (back) returnPrices(); else makeQuote(); });
        Button mkProj = Theme.secondaryButton(this, "\uD83D\uDCCA " + T.t("\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 + \u05D2\u05D0\u05E0\u05D8"));
        mkProj.setOnClickListener(v -> makeProject());
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(0, -2, 1f);
        al.setMarginEnd(Ui.dp(this, 6));
        acts.addView(mkQuote, al);
        if (!compare) acts.addView(mkProj, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams accl = new LinearLayout.LayoutParams(-1, -2);
        accl.topMargin = Ui.dp(this, 10);
        page.addView(acts, accl);

        // lines
        JSONArray lines = plan.optJSONArray("lines");
        if (hasCompare(lines)) {
            LinearLayout cb = card(Theme.CALL_FG);
            cb.addView(Ui.text(this, "\u2696\uFE0F " + T.t("\u05D4\u05E9\u05D5\u05D5\u05D0\u05EA \u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u2013 \u05DC\u05DB\u05DC \u05D4\u05E9\u05D5\u05E8\u05D5\u05EA:"), 14, Theme.TEXT_PRIMARY, true));
            LinearLayout r1 = new LinearLayout(this), r2 = new LinearLayout(this);
            bulk(r1, "\uD83C\uDFF7\uFE0F " + T.t("\u05D4\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF \u05E9\u05DC\u05D9"), "my");
            bulk(r1, "\uD83C\uDF10 " + T.t("\u05E9\u05D5\u05E7"), "market");
            bulk(r2, "\uD83D\uDD28 " + T.t("\u05DE\u05D3\u05E8\u05D2"), "midrag");
            bulk(r2, "\u2B07\uFE0F " + T.t("\u05D4\u05D6\u05D5\u05DC \u05D1\u05E9\u05D5\u05E7"), "low");
            cb.addView(r1);
            cb.addView(r2);
            cb.addView(Ui.text(this, T.t("\u05E9\u05D5\u05E8\u05D4 \u05D1\u05DC\u05D9 \u05DE\u05D7\u05D9\u05E8 \u05D1\u05DE\u05E7\u05D5\u05E8 \u05E9\u05E0\u05D1\u05D7\u05E8 \u05E0\u05E9\u05D0\u05E8\u05EA \u05DB\u05DE\u05D5 \u05E9\u05D4\u05D9\u05D0. \u05D1\u05DB\u05DC \u05E9\u05D5\u05E8\u05D4 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D1\u05D7\u05D5\u05E8 \u05DE\u05D7\u05D9\u05E8 \u05D0\u05D7\u05E8 \u05D1\u05E0\u05D2\u05D9\u05E2\u05D4."), 11, Theme.TEXT_TERTIARY, false));
            page.addView(cb);
        }
        page.addView(Theme.sectionHeader(this, T.t("\u05DB\u05EA\u05D1 \u05DB\u05DE\u05D5\u05D9\u05D5\u05EA") + " (" + (lines == null ? 0 : lines.length()) + ")  \u00B7  " + T.t("\u05E0\u05D2\u05D9\u05E2\u05D4 \u05D1\u05E9\u05D5\u05E8\u05D4 \u2013 \u05E2\u05E8\u05D9\u05DB\u05D4")));
        if (lines != null) for (int i = 0; i < lines.length(); i++) {
            final JSONObject l = lines.optJSONObject(i);
            if (l == null) continue;
            boolean lab = "labor".equals(l.optString("kind"));
            LinearLayout c = card(0);
            c.addView(Ui.text(this, (lab ? "\uD83D\uDC77 " : "\uD83E\uDDF0 ") + l.optString("name") + (l.optInt("cat") == 1 ? "  \uD83C\uDFF7\uFE0F" : l.optInt("mem") == 1 ? "  \uD83E\uDDE0" : ""), 15, Theme.TEXT_PRIMARY, true));
            c.addView(Ui.text(this, fmt(l.optDouble("qty", 0)) + " " + l.optString("unit") + " \u00D7 " + QuoteDb.money(l.optDouble("price", 0))
                    + " = " + QuoteDb.money(l.optDouble("qty", 0) * l.optDouble("price", 0)), 13, Theme.MINT, false));
            if (!l.optString("source").isEmpty()) c.addView(Ui.text(this, "\uD83C\uDF10 " + l.optString("source"), 11, Theme.TEXT_TERTIARY, false));
            chips(c, l);
            c.setOnClickListener(v -> editLine(l));
            page.addView(c);
        }
        Button add = Theme.secondaryButton(this, "\u2795 " + T.t("\u05D4\u05D5\u05E1\u05E3 \u05E9\u05D5\u05E8\u05D4"));
        add.setOnClickListener(v -> editLine(null));
        page.addView(add);
        final List<JSONObject> fresh = new ArrayList<>();
        if (lines != null) for (int i = 0; i < lines.length(); i++) {
            JSONObject l = lines.optJSONObject(i);
            if (l != null && l.optInt("cat") != 1 && l.optDouble("price", 0) > 0) fresh.add(l);
        }
        if (!fresh.isEmpty()) {
            Button keep = Theme.secondaryButton(this, "\uD83D\uDCCC " + T.t("\u05E9\u05DE\u05D5\u05E8 \u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05DC\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF") + " (" + fresh.size() + ")");
            keep.setOnClickListener(v -> saveToCatalog(fresh));
            page.addView(keep);
        }

        // phases
        JSONArray ph = plan.optJSONArray("phases");
        if (ph != null && ph.length() > 0) {
            double days = 0;
            for (int i = 0; i < ph.length(); i++) days += ph.optJSONObject(i) == null ? 0 : ph.optJSONObject(i).optDouble("days", 0);
            page.addView(Theme.sectionHeader(this, "\uD83D\uDDD3 " + T.t("\u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05E2\u05D1\u05D5\u05D3\u05D4") + " \u00B7 " + fmt(days) + T.t(" \u05D9\u05DE\u05D9 \u05E2\u05D1\u05D5\u05D3\u05D4")));
            LinearLayout c = card(0);
            for (int i = 0; i < ph.length(); i++) {
                JSONObject x = ph.optJSONObject(i);
                if (x == null) continue;
                c.addView(Ui.text(this, (i + 1) + ". " + x.optString("name") + "  \u00B7  " + fmt(x.optDouble("days", 1)) + T.t(" \u05D9\u05DE\u05D9\u05DD") + (x.optString("crew").isEmpty() ? "" : "  \u00B7  " + x.optString("crew")), 14, Theme.TEXT_PRIMARY, true));
                if (!x.optString("work").isEmpty()) c.addView(Ui.text(this, x.optString("work"), 13, Theme.TEXT_SECONDARY, false));
            }
            page.addView(c);
        }
        list("\uD83D\uDCCC " + T.t("\u05D4\u05E0\u05D7\u05D5\u05EA"), plan.optJSONArray("assumptions"));
        list("\u26A0\uFE0F " + T.t("\u05E1\u05D9\u05DB\u05D5\u05E0\u05D9\u05DD"), plan.optJSONArray("risks"));
        page.addView(Ui.text(this, "\uD83C\uDF10 " + T.t("\u05D4\u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05E9\u05DC\u05D0 \u05DE\u05D4\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF \u05D4\u05DD \u05D4\u05E2\u05E8\u05DB\u05D4 \u05E9\u05DC AI \u05DE\u05DE\u05D7\u05D9\u05E8\u05D9 \u05D4\u05E9\u05D5\u05E7 \u2013 \u05DC\u05D1\u05D3\u05D5\u05E7 \u05DC\u05E4\u05E0\u05D9 \u05E9\u05DC\u05D9\u05D7\u05D4. \uD83C\uDFF7\uFE0F = \u05DE\u05D4\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF \u05E9\u05DC\u05DA \u00B7 \uD83E\uDDE0 = \u05DE\u05D6\u05D9\u05DB\u05E8\u05D5\u05DF \u05D4\u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05E9\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA (\u05E0\u05DE\u05E6\u05D0 \u05D1\u05D7\u05D9\u05E4\u05D5\u05E9 \u05E7\u05D5\u05D3\u05DD, \u05D1\u05DC\u05D9 \u05D7\u05D9\u05E4\u05D5\u05E9 \u05D5\u05EA\u05E9\u05DC\u05D5\u05DD \u05E0\u05D5\u05E1\u05E3)."), 12, Theme.TEXT_TERTIARY, false));

        LinearLayout more = new LinearLayout(this);
        Button share = Theme.secondaryButton(this, "\uD83D\uDCE4 " + T.t("\u05E9\u05EA\u05E3"));
        share.setOnClickListener(v -> WebLinks.share(this, text()));
        Button again = Theme.secondaryButton(this, "\u270F\uFE0F " + T.t("\u05E9\u05E0\u05D4 \u05D5\u05D1\u05E0\u05D4 \u05DE\u05D7\u05D3\u05E9"));
        again.setOnClickListener(v -> input());
        LinearLayout.LayoutParams ml2 = new LinearLayout.LayoutParams(0, -2, 1f);
        ml2.setMarginEnd(Ui.dp(this, 6));
        more.addView(share, ml2);
        more.addView(again, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams mol = new LinearLayout.LayoutParams(-1, -2);
        mol.topMargin = Ui.dp(this, 12);
        page.addView(more, mol);
    }

    private void list(String head, JSONArray a) {
        if (a == null || a.length() == 0) return;
        LinearLayout c = card(0);
        c.addView(Ui.text(this, head, 15, Theme.TEXT_PRIMARY, true));
        for (int i = 0; i < a.length(); i++) c.addView(Ui.text(this, "\u2022 " + a.optString(i), 13, Theme.TEXT_PRIMARY, false));
        page.addView(c);
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v);
    }

    private static double num(String s, double dflt) {
        try { return Double.parseDouble(s.trim().replace(",", "")); } catch (Exception e) { return dflt; }
    }

    private void editMargin() {
        final EditText e = field("%", fmt(margin), false);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        LinearLayout f = new LinearLayout(this);
        f.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        f.addView(e);
        new AlertDialog.Builder(this).setTitle(T.t("\u05E8\u05D5\u05D5\u05D7 \u05E2\u05DC \u05E6\u05D9\u05D5\u05D3 \u05D5\u05D7\u05D5\u05DE\u05E8\u05D9\u05DD (%)")).setMessage(T.t("\u05E0\u05DB\u05E0\u05E1 \u05DC\u05DE\u05D7\u05D9\u05E8\u05D9 \u05D4\u05E6\u05D9\u05D5\u05D3 \u05D1\u05D4\u05E6\u05E2\u05D4. 0 = \u05DE\u05D7\u05D9\u05E8 \u05E2\u05DC\u05D5\u05EA."))
                .setView(f).setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), (d, w) -> {
                    margin = Math.max(0, num(e.getText().toString(), margin));
                    if (!compare) CallLogger.prefs(this).edit().putFloat("pq_margin", (float) margin).apply();
                    persist();
                    show();
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private void editLine(final JSONObject l) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        final EditText name = field(T.t("\u05E4\u05E8\u05D9\u05D8"), l == null ? "" : l.optString("name"), false);
        final EditText qty = field(T.t("\u05DB\u05DE\u05D5\u05EA"), l == null ? "1" : fmt(l.optDouble("qty", 1)), false);
        qty.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final EditText unit = field(T.t("\u05D9\u05D7\u05D9\u05D3\u05D4"), l == null ? T.t("\u05D9\u05D7\u05F3") : l.optString("unit"), false);
        final EditText price = field(T.t("\u05DE\u05D7\u05D9\u05E8 \u05DC\u05D9\u05D7\u05D9\u05D3\u05D4 \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\u05F4\u05DE"), l == null ? "" : fmt(l.optDouble("price", 0)), false);
        price.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final CheckBox labor = new CheckBox(this);
        labor.setText("\uD83D\uDC77 " + T.t("\u05E2\u05D1\u05D5\u05D3\u05D4 (\u05D1\u05DC\u05D9 \u05E8\u05D5\u05D5\u05D7 \u05E2\u05DC \u05E6\u05D9\u05D5\u05D3)"));
        labor.setTextColor(Theme.TEXT_PRIMARY);
        labor.setChecked(l != null && "labor".equals(l.optString("kind")));
        f.addView(name);
        f.addView(qty);
        f.addView(unit);
        f.addView(price);
        f.addView(labor);
        final CheckBox toCat = new CheckBox(this);
        toCat.setText("\uD83D\uDCCC " + T.t("\u05D2\u05DD \u05DC\u05E9\u05DE\u05D5\u05E8 \u05D1\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF"));
        toCat.setTextColor(Theme.TEXT_PRIMARY);
        if (l == null || l.optInt("cat") != 1) f.addView(toCat);
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(l == null ? "\u2795 " + T.t("\u05E9\u05D5\u05E8\u05D4 \u05D7\u05D3\u05E9\u05D4") : "\u270F\uFE0F " + T.t("\u05E2\u05E8\u05D9\u05DB\u05EA \u05E9\u05D5\u05E8\u05D4")).setView(f)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) return;
                    JSONObject x = l != null ? l : new JSONObject();
                    try {
                        x.put("name", n);
                        x.put("qty", num(qty.getText().toString(), 1));
                        x.put("unit", unit.getText().toString().trim());
                        x.put("price", num(price.getText().toString(), 0));
                        x.put("kind", labor.isChecked() ? "labor" : "material");
                        if (l == null) {
                            x.put("source", T.t("\u05D9\u05D3\u05E0\u05D9"));
                            JSONArray a = plan.optJSONArray("lines");
                            if (a == null) { a = new JSONArray(); plan.put("lines", a); }
                            a.put(x);
                        }
                        if (toCat.isChecked()) { catalogPut(x); x.put("cat", 1); }
                    } catch (Exception ignored) { Err.log(ignored); }
                    persist();
                    show();
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null);
        if (l != null) b.setNeutralButton("\uD83D\uDDD1 " + T.t("\u05DE\u05D7\u05E7"), (d, w) -> {
            JSONArray a = plan.optJSONArray("lines");
            if (a != null) for (int i = a.length() - 1; i >= 0; i--) if (a.opt(i) == l) a.remove(i);
            persist();
            show();
        });
        b.show();
    }

    // ------------------------------------------------------------------ the price list

    /** Adds a line to the price list, or updates the item with the same name (cost price, before the margin). */
    private void catalogPut(JSONObject l) {
        QuoteDb db = QuoteDb.get(this);
        String name = l.optString("name").trim();
        QuoteDb.Item it = null;
        for (QuoteDb.Item x : db.catalog()) if (x.name.trim().equalsIgnoreCase(name)) { it = x; break; }
        if (it == null) { it = new QuoteDb.Item(); it.category = T.t("\u05DE\u05EA\u05DE\u05D7\u05D5\u05E8 AI"); }
        it.name = name;
        it.unit = l.optString("unit");
        it.price = QuoteDb.round(l.optDouble("price", 0));
        db.saveItem(it);
    }

    private void saveToCatalog(final List<JSONObject> fresh) {
        final String[] names = new String[fresh.size()];
        final boolean[] on = new boolean[fresh.size()];
        for (int i = 0; i < fresh.size(); i++) {
            JSONObject l = fresh.get(i);
            names[i] = l.optString("name") + " \u2013 " + QuoteDb.money(l.optDouble("price", 0)) + (l.optString("unit").isEmpty() ? "" : " / " + l.optString("unit"));
            on[i] = true;
        }
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCCC " + T.t("\u05DC\u05E9\u05DE\u05D5\u05E8 \u05D1\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF?"))
                .setMultiChoiceItems(names, on, (d, w, c) -> on[w] = c)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    int n = 0;
                    for (int i = 0; i < fresh.size(); i++) if (on[i]) {
                        catalogPut(fresh.get(i));
                        try { fresh.get(i).put("cat", 1); } catch (Exception ignored) { Err.log(ignored); }
                        n++;
                    }
                    persist();
                    Toast.makeText(this, "\uD83D\uDCCC " + n + T.t(" \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05E0\u05E9\u05DE\u05E8\u05D5 \u05D1\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF \u2013 \u05D9\u05E9\u05DE\u05E9\u05D5 \u05D1\u05EA\u05DE\u05D7\u05D5\u05E8\u05D9\u05DD \u05D4\u05D1\u05D0\u05D9\u05DD \u05D1\u05DC\u05D9 \u05D7\u05D9\u05E4\u05D5\u05E9"), Toast.LENGTH_LONG).show();
                    show();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    // ------------------------------------------------------------------ outputs

    private String planText() {
        StringBuilder s = new StringBuilder();
        if (!plan.optString("summary").isEmpty()) s.append(plan.optString("summary")).append("\n");
        JSONArray ph = plan.optJSONArray("phases");
        if (ph != null && ph.length() > 0) {
            s.append("\n").append(T.t("\u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05E2\u05D1\u05D5\u05D3\u05D4:")).append("\n");
            for (int i = 0; i < ph.length(); i++) {
                JSONObject x = ph.optJSONObject(i);
                if (x != null) s.append(i + 1).append(". ").append(x.optString("name")).append(" \u2013 ").append(fmt(x.optDouble("days", 1))).append(T.t(" \u05D9\u05DE\u05D9 \u05E2\u05D1\u05D5\u05D3\u05D4")).append("\n");
            }
        }
        JSONArray as = plan.optJSONArray("assumptions");
        if (as != null && as.length() > 0) {
            s.append("\n").append(T.t("\u05D4\u05E0\u05D7\u05D5\u05EA:")).append("\n");
            for (int i = 0; i < as.length(); i++) s.append("\u2022 ").append(as.optString(i)).append("\n");
        }
        return s.toString().trim();
    }

    private String text() {
        double[] t = totals(plan, margin);
        StringBuilder s = new StringBuilder("\uD83E\uDD16 " + (title.isEmpty() ? T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05DC\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8") : title) + "\n");
        if (!client.isEmpty()) s.append("\uD83D\uDC64 ").append(client).append("\n");
        s.append("\n").append(planText()).append("\n\n").append(T.t("\u05DB\u05EA\u05D1 \u05DB\u05DE\u05D5\u05D9\u05D5\u05EA:")).append("\n");
        JSONArray a = plan.optJSONArray("lines");
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject l = a.optJSONObject(i);
            if (l == null) continue;
            s.append("\u2022 ").append(l.optString("name")).append(" \u2013 ").append(fmt(l.optDouble("qty", 0))).append(" ").append(l.optString("unit"))
                    .append(" \u00D7 ").append(QuoteDb.money(price(l))).append(cmpText(l)).append("\n");
        }
        s.append("\n").append(T.t("\u05E1\u05D4\u05F4\u05DB \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\u05F4\u05DE: ")).append(QuoteDb.money(t[3])).append("\n").append(T.t("\u05E1\u05D4\u05F4\u05DB \u05DB\u05D5\u05DC\u05DC \u05DE\u05E2\u05F4\u05DE: ")).append(QuoteDb.money(t[5]));
        return s.toString();
    }

    /** The price that goes to the client: materials with the margin. */
    private double price(JSONObject l) {
        double p = l.optDouble("price", 0);
        return QuoteDb.round("labor".equals(l.optString("kind")) ? p : p * (1 + margin / 100.0));
    }

    // ------------------------------------------------------------------ price comparison (catalog / market / Midrag)

    private static String s(String v) { return v == null ? "" : v; }

    private static boolean hasCompare(JSONArray a) {
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject l = a.optJSONObject(i);
            if (l != null && (l.optDouble("market", 0) > 0 || l.optDouble("midrag", 0) > 0 || l.optDouble("my", 0) > 0)) return true;
        }
        return false;
    }

    /** One line: tap a source to use its price. */
    private void chips(LinearLayout c, final JSONObject l) {
        double my = l.optDouble("my", 0), mk = l.optDouble("market", 0), lo = l.optDouble("low", 0), hi = l.optDouble("high", 0), md = l.optDouble("midrag", 0);
        if (my <= 0 && mk <= 0 && md <= 0) return;
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, Ui.dp(this, 6), 0, 0);
        double cur = l.optDouble("price", 0);
        if (my > 0) chip(row, "\uD83C\uDFF7\uFE0F " + T.t("\u05E9\u05DC\u05D9") + " " + QuoteDb.money(my), my, cur, l);
        if (mk > 0) chip(row, "\uD83C\uDF10 " + T.t("\u05E9\u05D5\u05E7") + " " + QuoteDb.money(mk), mk, cur, l);
        if (md > 0) chip(row, "\uD83D\uDD28 " + T.t("\u05DE\u05D3\u05E8\u05D2") + " " + QuoteDb.money(md), md, cur, l);
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        c.addView(hs);
        StringBuilder sb = new StringBuilder();
        if (lo > 0 && hi > 0) sb.append("\uD83D\uDCCA ").append(T.t("\u05D8\u05D5\u05D5\u05D7 \u05D1\u05E9\u05D5\u05E7: ")).append(QuoteDb.money(lo)).append(" \u2013 ").append(QuoteDb.money(hi));
        if (md > 0 && !l.optString("msrc").isEmpty()) sb.append(sb.length() > 0 ? "\n" : "").append("\uD83D\uDD28 ").append(l.optString("msrc"));
        if (my > 0 && mk > 0) {
            double d = (my - mk) / mk * 100;
            if (Math.abs(d) >= 15) sb.append(sb.length() > 0 ? "\n" : "").append(d > 0 ? "\u26A0\uFE0F " + T.t("\u05D4\u05DE\u05D7\u05D9\u05E8 \u05E9\u05DC\u05DA \u05D2\u05D1\u05D5\u05D4 \u05DE\u05D4\u05E9\u05D5\u05E7 \u05D1-") : "\uD83D\uDCA1 " + T.t("\u05D4\u05DE\u05D7\u05D9\u05E8 \u05E9\u05DC\u05DA \u05E0\u05DE\u05D5\u05DA \u05DE\u05D4\u05E9\u05D5\u05E7 \u05D1-")).append(Math.round(Math.abs(d))).append("%");
        }
        if (sb.length() > 0) c.addView(Ui.text(this, sb.toString(), 11, Theme.TEXT_TERTIARY, false));
    }

    private void chip(LinearLayout row, String text, final double v, double cur, final JSONObject l) {
        boolean on = Math.abs(v - cur) < 0.005;
        TextView t = Ui.text(this, (on ? "\u2713 " : "") + text, 13, on ? Theme.CANVAS : Theme.TEXT_PRIMARY, on);
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dp(this, 14));
        if (on) g.setColor(Theme.MINT); else { g.setColor(Theme.SURFACE_RAISED); g.setStroke(Ui.dp(this, 1), Theme.HAIRLINE); }
        t.setBackground(g);
        t.setOnClickListener(x -> {
            try { l.put("price", QuoteDb.round(v)); } catch (Exception ignored) { Err.log(ignored); }
            persist();
            show();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(Ui.dp(this, 6));
        row.addView(t, lp);
    }

    private void bulk(LinearLayout row, String label, final String key) {
        Button b = Theme.secondaryButton(this, label);
        b.setOnClickListener(v -> {
            JSONArray a = plan.optJSONArray("lines");
            int n = 0;
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject l = a.optJSONObject(i);
                double x = l == null ? 0 : l.optDouble(key, 0);
                if (x > 0) { try { l.put("price", QuoteDb.round(x)); n++; } catch (Exception ignored) { Err.log(ignored); } }
            }
            persist();
            show();
            Toast.makeText(this, n + T.t(" \u05E9\u05D5\u05E8\u05D5\u05EA \u05E2\u05D5\u05D3\u05DB\u05E0\u05D5"), Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMarginEnd(Ui.dp(this, 6));
        row.addView(b, lp);
    }

    private String cmpText(JSONObject l) {
        StringBuilder sb = new StringBuilder();
        if (l.optDouble("my", 0) > 0) sb.append(T.t("\u05E9\u05DC\u05D9 ")).append(QuoteDb.money(l.optDouble("my", 0)));
        if (l.optDouble("market", 0) > 0) sb.append(sb.length() > 0 ? " \u00B7 " : "").append(T.t("\u05E9\u05D5\u05E7 ")).append(QuoteDb.money(l.optDouble("market", 0)));
        if (l.optDouble("midrag", 0) > 0) sb.append(sb.length() > 0 ? " \u00B7 " : "").append(T.t("\u05DE\u05D3\u05E8\u05D2 ")).append(QuoteDb.money(l.optDouble("midrag", 0)));
        return sb.length() == 0 ? "" : "  (" + sb + ")";
    }

    /** Compare mode: the chosen prices back to the quote screen, by line index. */
    private void returnPrices() {
        JSONArray a = plan.optJSONArray("lines"), out = new JSONArray();
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject l = a.optJSONObject(i);
            if (l == null) continue;
            try { out.put(new JSONObject().put("i", l.has("i") ? l.optInt("i") : -1).put("name", l.optString("name")).put("qty", l.optDouble("qty", 1)).put("price", price(l))); } catch (Exception ignored) { Err.log(ignored); }
        }
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_RESULT, out.toString()));
        finish();
    }

    private void makeQuote() {
        JSONArray a = plan.optJSONArray("lines");
        if (a == null || a.length() == 0) { Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05E9\u05D5\u05E8\u05D5\u05EA"), Toast.LENGTH_SHORT).show(); return; }
        QuoteDb.Quote q = new QuoteDb.Quote();
        q.title = title.isEmpty() ? plan.optString("title") : title;
        q.clientName = client;
        q.notes = planText();
        for (int i = 0; i < a.length(); i++) {
            JSONObject l = a.optJSONObject(i);
            if (l == null) continue;
            QuoteDb.Line ln = new QuoteDb.Line();
            ln.name = l.optString("name") + (l.optString("unit").isEmpty() ? "" : " (" + l.optString("unit") + ")");
            ln.qty = l.optDouble("qty", 1);
            ln.price = price(l);
            q.lines.add(ln);
        }
        QuoteDb.get(this).save(q);
        try {
            JSONObject h = find(this, at);
            if (h != null) { h.put("quoteId", q.id); saveHistory(this, replace(history(this), h)); }
        } catch (Exception ignored) { Err.log(ignored); }
        Toast.makeText(this, "\uD83D\uDCB0 " + T.t("\u05E0\u05D5\u05E6\u05E8\u05D4 \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u2013 \u05D1\u05D3\u05D5\u05E7 \u05D0\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7 \u05D5\u05E9\u05DC\u05D7"), Toast.LENGTH_LONG).show();
        startActivity(new Intent(this, QuoteActivity.class).putExtra(QuoteActivity.EXTRA_QUOTE, q.id));
    }

    private static boolean workday(Calendar c) {
        int d = c.get(Calendar.DAY_OF_WEEK);
        return d != Calendar.FRIDAY && d != Calendar.SATURDAY;
    }

    /** The date of working day n (0 = the first working day from tomorrow). */
    private static String dayAt(int n) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, 1);
        while (!workday(c)) c.add(Calendar.DAY_OF_YEAR, 1);
        for (int i = 0; i < n; i++) {
            c.add(Calendar.DAY_OF_YEAR, 1);
            while (!workday(c)) c.add(Calendar.DAY_OF_YEAR, 1);
        }
        return String.format(Locale.ROOT, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    private void makeProject() {
        JSONArray ph = plan.optJSONArray("phases");
        if (ph == null || ph.length() == 0) { Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05E2\u05D1\u05D5\u05D3\u05D4"), Toast.LENGTH_SHORT).show(); return; }
        try {
            long now = System.currentTimeMillis();
            String pid = "p" + Long.toString(now, 36);
            JSONObject p = new JSONObject();
            p.put("id", pid);
            p.put("name", title.isEmpty() ? plan.optString("title") : title);
            p.put("client", client);
            p.put("status", "active");
            p.put("budget", totals(plan, margin)[3]);
            p.put("notes", planText());
            p.put("start", dayAt(0));
            p.put("created", now);
            p.put("updated", now);
            p.put("tickets", new JSONArray());
            JSONArray items = new JSONArray();
            double cum = 0;
            String prev = null;
            for (int i = 0; i < ph.length(); i++) {
                JSONObject x = ph.optJSONObject(i);
                if (x == null) continue;
                double d = Math.max(0.5, x.optDouble("days", 1));
                int s = (int) Math.floor(cum), e = Math.max(s, (int) Math.ceil(cum + d) - 1);
                cum += d;
                String id = "i" + Long.toString(now, 36) + i;
                JSONObject it = new JSONObject().put("id", id).put("type", "phase").put("name", x.optString("name"))
                        .put("start", dayAt(s)).put("end", dayAt(e)).put("progress", 0)
                        .put("deps", prev == null ? new JSONArray() : new JSONArray().put(prev))
                        .put("owner", x.optString("crew")).put("cost", "").put("actual", "").put("notes", x.optString("work"));
                items.put(it);
                prev = id;
            }
            int last = (int) Math.max(0, Math.ceil(cum) - 1);
            items.put(new JSONObject().put("id", "i" + Long.toString(now, 36) + "m").put("type", "milestone").put("name", T.t("\u05DE\u05E1\u05D9\u05E8\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7"))
                    .put("start", dayAt(last)).put("end", dayAt(last)).put("progress", 0).put("deps", prev == null ? new JSONArray() : new JSONArray().put(prev)));
            p.put("items", items);
            ProjectsActivity.Store.save(this, p.toString());
            Toast.makeText(this, "\uD83D\uDCCA " + T.t("\u05E0\u05D5\u05E6\u05E8 \u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 \u05E2\u05DD \u05D2\u05D0\u05E0\u05D8"), Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, ProjectsActivity.class).putExtra("id", pid));
        } catch (Exception e) {
            Toast.makeText(this, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------------ history (last 20, on the phone)

    static JSONArray history(Context c) {
        try { return new JSONArray(CallLogger.prefs(c).getString("proj_quotes", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    private static void saveHistory(Context c, JSONArray a) {
        CallLogger.prefs(c).edit().putString("proj_quotes", a.toString()).apply();
    }

    private static JSONObject find(Context c, long at) {
        JSONArray a = history(c);
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null && a.optJSONObject(i).optLong("at") == at) return a.optJSONObject(i);
        return null;
    }

    private static JSONArray replace(JSONArray a, JSONObject h) {
        JSONArray out = new JSONArray();
        out.put(h);
        for (int i = 0; i < a.length() && out.length() < 20; i++) {
            JSONObject x = a.optJSONObject(i);
            if (x != null && x.optLong("at") != h.optLong("at")) out.put(x);
        }
        return out;
    }

    private void persist() {
        try {
            JSONObject h = find(this, at);
            if (h == null) h = new JSONObject().put("at", at);
            h.put("title", title).put("client", client).put("desc", desc).put("extra", extra).put("margin", margin).put("json", plan.toString());
            saveHistory(this, replace(history(this), h));
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** JSON helper. */
    static final class Store {
        static JSONObject obj(String s) { try { return new JSONObject(s); } catch (Exception e) { return new JSONObject(); } }
        static JSONArray arr(String s) { try { return new JSONArray(s); } catch (Exception e) { return new JSONArray(); } }
    }
}
