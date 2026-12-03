package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import java.util.ArrayList;
import java.util.List;

/** Pick a client from the list (search by name, phone or any field); the search starts with a hint (e.g. the sender's name). */
final class ClientPick {
    private ClientPick() { }

    interface Cb { void on(String name, String phone); }

    static void show(final Activity a, String hint, final Cb cb) {
        final ClientStore s = Data.get(a);
        int p = Ui.dp(a, 16);
        LinearLayout lay = new LinearLayout(a);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(p, p / 2, p, 0);
        final EditText search = new EditText(a);
        search.setHint(T.t("\uD83D\uDD0D \u05D7\u05D9\u05E4\u05D5\u05E9 \u05DC\u05E4\u05D9 \u05E9\u05DD, \u05D8\u05DC\u05E4\u05D5\u05DF \u05D0\u05D5 \u05DB\u05DC \u05E9\u05D3\u05D4"));
        search.setSingleLine(true);
        lay.addView(search);
        final ListView lv = new ListView(a);
        final List<Integer> shown = new ArrayList<>();
        final ArrayAdapter<String> ad = new ArrayAdapter<>(a, android.R.layout.simple_list_item_1, new ArrayList<>());
        lv.setAdapter(ad);
        lay.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 360)));
        final Runnable filter = () -> {
            shown.clear();
            ad.clear();
            String q = search.getText().toString().trim();
            List<Integer> rows = s.search(q);
            // nothing for the whole hint ("\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF \u2013 \u05D7\u05D1\u05E8\u05EA X"): try its first word
            if (rows.isEmpty() && q.contains(" ")) rows = s.search(q.substring(0, q.indexOf(' ')));
            for (int r : rows) {
                if (shown.size() >= 200) break;
                shown.add(r);
                ad.add(s.name(r) + "   " + s.firstPhone(r));
            }
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int i, int b, int c) { }
            @Override public void onTextChanged(CharSequence x, int i, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { filter.run(); }
        });
        if (hint != null) search.setText(hint.trim());
        filter.run();
        final AlertDialog dlg = new AlertDialog.Builder(a).setTitle("\uD83D\uDC64 " + T.t("\u05D1\u05D7\u05E8 \u05DC\u05E7\u05D5\u05D7")).setView(lay)
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).create();
        lv.setOnItemClickListener((parent, view, pos, id) -> {
            int r = shown.get(pos);
            dlg.dismiss();
            cb.on(s.name(r), s.firstPhone(r));
        });
        dlg.show();
    }
}
