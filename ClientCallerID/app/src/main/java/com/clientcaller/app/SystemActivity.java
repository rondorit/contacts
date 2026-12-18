package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.List;

/**
 * \u2699\uFE0F System management (the owner): the bots and automations at a glance, users and roles, the WhatsApp bots,
 * the cloud and AI costs, backups and data, updates \u2013 the technical side in one place.
 */
public class SystemActivity extends Activity {
    private LinearLayout page;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Modes.allowed(this, Modes.SYSTEM)) {
            android.widget.Toast.makeText(this, "\u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u05D4\u05DE\u05E2\u05E8\u05DB\u05EA \u2013 \u05DC\u05D1\u05E2\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF \u05D1\u05DC\u05D1\u05D3", android.widget.Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        Modes.set(this, Modes.SYSTEM);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Theme.CANVAS);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        page.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 24));
        sv.addView(page);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (page != null) build();
    }

    private void go(Class<?> k) { startActivity(new Intent(this, k)); }

    private void build() {
        page.removeAllViews();
        OfficeActivity.header(this, page, "\u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u05DE\u05E2\u05E8\u05DB\u05EA", Modes.SYSTEM);

        // the automations, in one line per area
        List<Watchdog.Item> items = Watchdog.scan(this);
        int bad = 0, warn = 0, ok = 0;
        StringBuilder broken = new StringBuilder();
        for (Watchdog.Item i : items) {
            if (i.level == 2) { bad++; broken.append("\u26D4 ").append(i.title).append('\n'); }
            else if (i.level == 1) warn++;
            else if (i.level == 0) ok++;
        }
        page.addView(Ui.sectionTitle(this, "\uD83C\uDF9B\uFE0F \u05D1\u05D5\u05D8\u05D9\u05DD \u05D5\u05D0\u05D5\u05D8\u05D5\u05DE\u05E6\u05D9\u05D5\u05EA"));
        page.addView(Ui.rowCard(this, bad > 0 ? "\u26D4 " + bad + " \u05EA\u05E7\u05DC\u05D5\u05EA" : warn > 0 ? "\u26A0\uFE0F " + warn + " \u05D0\u05D6\u05D4\u05E8\u05D5\u05EA" : "\u2705 \u05D4\u05DB\u05D5\u05DC \u05EA\u05E7\u05D9\u05DF",
                bad > 0 ? broken.toString().trim() : ok + " \u05E8\u05DB\u05D9\u05D1\u05D9\u05DD \u05EA\u05E7\u05D9\u05E0\u05D9\u05DD \u00B7 \u05D1\u05D3\u05D9\u05E7\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 " + Watchdog.ago(CallLogger.prefs(this).getLong("wd_at", 0)),
                "\u05DC\u05D5\u05D7 \u05D1\u05E7\u05E8\u05D4", bad > 0 ? Theme.DANGER : warn > 0 ? Theme.WARNING : Theme.MINT, v -> go(BotHealthActivity.class)));
        // every setting lives in one place - the settings tree (no second menu here)
        page.addView(Ui.sectionTitle(this, "\u2699\uFE0F \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D5\u05E0\u05D9\u05D4\u05D5\u05DC"));
        page.addView(Ui.rowCard(this, "\u2699\uFE0F \u05DB\u05DC \u05D4\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA", "\u05D4\u05DB\u05D5\u05DC \u05D1\u05DE\u05E7\u05D5\u05DD \u05D0\u05D7\u05D3, \u05DC\u05E4\u05D9 \u05E0\u05D5\u05E9\u05D0\u05D9\u05DD \u2013 \u05E2\u05DD \u05D7\u05D9\u05E4\u05D5\u05E9", "\u05E4\u05EA\u05D7", 0,
                v -> startActivity(new Intent(this, MainActivity.class).putExtra("tab", 3))));
    }
}
