package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * \uD83D\uDEDF Support access: the organisation's owner opens temporary super-user access for the On IT platform manager
 * (orgs/{o}.support.until). The platform manager works in that organisation through the web app (support mode),
 * so this phone's own tickets / tasks never sync into another organisation. Every change is logged in supportLog.
 */
final class SupportAccess {
    static final String WEB = "https://rondorit.github.io/contacts/";
    private static final long DAY = 86400000L;

    private SupportAccess() { }

    private static String when(long ms) {
        return new SimpleDateFormat("dd/MM HH:mm", Locale.ROOT).format(new Date(ms));
    }

    private static long until(DocumentSnapshot d) {
        if (d == null || !d.exists()) return 0;
        Object s = d.get("support.until");
        return s instanceof Number ? ((Number) s).longValue() : 0;
    }

    /** The owner: open / extend / close support access and read the log. */
    static void ownerDialog(final Activity a) {
        final DocumentReference org = Cloud.db().collection("orgs").document(Cloud.org());
        org.get().addOnCompleteListener(t -> {
            final long u = until(t.isSuccessful() ? t.getResult() : null);
            final boolean open = u > System.currentTimeMillis();
            final boolean untilDone = open && t.isSuccessful() && "done".equals(t.getResult().getString("support.mode"));
            final List<String> items = new ArrayList<>();
            final List<Long> days = new ArrayList<>();
            String verb = open ? T.t("\u05D4\u05D0\u05E8\u05DA") : T.t("\u05E4\u05EA\u05D7");
            if (!untilDone) { items.add("\uD83D\uDEDF " + T.t("\u05E4\u05EA\u05D7 \u05E2\u05D3 \u05E9\u05D4\u05EA\u05DE\u05D9\u05DB\u05D4 \u05DE\u05E1\u05D9\u05D9\u05DE\u05EA")); days.add(-3L); }
            items.add("\u23F1\uFE0F " + verb + " " + T.t("\u05DC\u05D9\u05D5\u05DD")); days.add(1L);
            items.add("\uD83D\uDCC5 " + verb + " " + T.t("\u05DC\u05E9\u05D1\u05D5\u05E2")); days.add(7L);
            items.add("\uD83D\uDDD3\uFE0F " + verb + " " + T.t("\u05DC\u05D7\u05D5\u05D3\u05E9")); days.add(30L);
            if (open) { items.add("\u26D4 " + T.t("\u05E1\u05D2\u05D5\u05E8 \u05E2\u05DB\u05E9\u05D9\u05D5")); days.add(0L); }
            items.add("\uD83D\uDCDC " + T.t("\u05D9\u05D5\u05DE\u05DF \u05EA\u05DE\u05D9\u05DB\u05D4")); days.add(-1L);
            items.add("\u2139\uFE0F " + T.t("\u05DE\u05D4 \u05D6\u05D4?")); days.add(-2L);
            String title = "\uD83D\uDEDF " + (untilDone ? T.t("\u05D2\u05D9\u05E9\u05EA \u05EA\u05DE\u05D9\u05DB\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4 \u05E2\u05D3 \u05E9\u05D4\u05EA\u05DE\u05D9\u05DB\u05D4 \u05DE\u05E1\u05D9\u05D9\u05DE\u05EA") : open ? T.t("\u05D2\u05D9\u05E9\u05EA \u05EA\u05DE\u05D9\u05DB\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4 \u05E2\u05D3") + " " + when(u) : T.t("\u05D2\u05D9\u05E9\u05EA \u05EA\u05DE\u05D9\u05DB\u05D4: \u05E1\u05D2\u05D5\u05E8\u05D4"));
            new AlertDialog.Builder(a).setTitle(title)
                    .setItems(items.toArray(new String[0]), (d, i) -> {
                        long n = days.get(i);
                        if (n == -1L) { logDialog(a); return; }
                        if (n == -2L) {
                            new AlertDialog.Builder(a).setTitle("\uD83D\uDEDF " + T.t("\u05D2\u05D9\u05E9\u05EA \u05EA\u05DE\u05D9\u05DB\u05D4"))
                                    .setMessage(T.t("\u05E4\u05D5\u05EA\u05D7\u05D9\u05DD \u05DB\u05D3\u05D9 \u05E9\u05DE\u05E4\u05E2\u05D9\u05DC On IT (Beki Projects) \u05D9\u05D9\u05DB\u05E0\u05E1 \u05DC\u05D0\u05E8\u05D2\u05D5\u05DF \u05E9\u05DC\u05DA \u05E2\u05DD \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05DE\u05E0\u05D4\u05DC-\u05E2\u05DC \u05D5\u05D9\u05E2\u05D6\u05D5\u05E8 \u05D1\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA. \u05D4\u05D5\u05D0 \u05DC\u05D0 \u05DE\u05D5\u05E4\u05D9\u05E2 \u05D1\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05E6\u05D5\u05D5\u05EA \u05D5\u05DC\u05D0 \u05EA\u05D5\u05E4\u05E1 \u05DE\u05E9\u05EA\u05DE\u05E9. \u05D4\u05D2\u05D9\u05E9\u05D4 \u05E0\u05E1\u05D2\u05E8\u05EA \u05DC\u05D1\u05D3 \u05D1\u05EA\u05D5\u05DD \u05D4\u05D6\u05DE\u05DF, \u05D5\u05E8\u05E7 \u05D0\u05EA\u05D4 \u05E4\u05D5\u05EA\u05D7, \u05DE\u05D0\u05E8\u05D9\u05DA \u05D0\u05D5 \u05E1\u05D5\u05D2\u05E8 \u05D0\u05D5\u05EA\u05D4. \u05DB\u05DC \u05E9\u05D9\u05E0\u05D5\u05D9 \u05E9\u05DC\u05D5 \u05E0\u05E8\u05E9\u05DD \u05D1\u05D9\u05D5\u05DE\u05DF \u05D4\u05EA\u05DE\u05D9\u05DB\u05D4."))
                                    .setPositiveButton(T.t("\u05D4\u05D1\u05E0\u05EA\u05D9"), null).show();
                            return;
                        }
                        final boolean done = n == -3L;   // until the support presses "finished" (at most a year)
                        final long newUntil = n == 0 ? 0 : System.currentTimeMillis() + (done ? 365 : n) * DAY;
                        Map<String, Object> s = new HashMap<>();
                        s.put("until", newUntil);
                        if (done) s.put("mode", "done");
                        s.put("by", Cloud.user().getUid());
                        s.put("at", System.currentTimeMillis());
                        org.update("support", s).addOnSuccessListener(x -> {
                            Toast.makeText(a, newUntil == 0 ? T.t("\u05D2\u05D9\u05E9\u05EA \u05D4\u05EA\u05DE\u05D9\u05DB\u05D4 \u05E0\u05E1\u05D2\u05E8\u05D4") : "\uD83D\uDEDF " + (done ? T.t("\u05D2\u05D9\u05E9\u05EA \u05D4\u05EA\u05DE\u05D9\u05DB\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4 \u05E2\u05D3 \u05E9\u05D4\u05EA\u05DE\u05D9\u05DB\u05D4 \u05DE\u05E1\u05D9\u05D9\u05DE\u05EA") : T.t("\u05D2\u05D9\u05E9\u05EA \u05D4\u05EA\u05DE\u05D9\u05DB\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4 \u05E2\u05D3") + " " + when(newUntil)), Toast.LENGTH_LONG).show();
                            if (newUntil == 0) return;
                            String msg = T.t("\u05E4\u05EA\u05D7\u05EA\u05D9 \u05DC\u05DA \u05D2\u05D9\u05E9\u05EA \u05EA\u05DE\u05D9\u05DB\u05D4 \u05DC-On IT \u05D1\u05D0\u05E8\u05D2\u05D5\u05DF") + " " + CallLogger.prefs(a).getString("cloud_org_name", "")
                                    + " " + (done ? T.t("\u05E2\u05D3 \u05E9\u05EA\u05E1\u05D9\u05D9\u05DD") : T.t("\u05E2\u05D3") + " " + when(newUntil)) + ".\n" + T.t("\u05DB\u05E0\u05D9\u05E1\u05D4:") + " " + WEB + " \u2190 \uD83D\uDC64 " + T.t("\u05D7\u05E9\u05D1\u05D5\u05DF") + " \u2190 \uD83D\uDEDF " + T.t("\u05EA\u05DE\u05D9\u05DB\u05D4 \u05D1\u05D0\u05E8\u05D2\u05D5\u05E0\u05D9\u05DD");
                            Intent sh = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg);
                            try { a.startActivity(Intent.createChooser(sh, T.t("\u05E9\u05DC\u05D9\u05D7\u05D4 \u05DC\u05DE\u05E4\u05E2\u05D9\u05DC"))); } catch (Exception ignored) { Err.log(ignored); }
                        }).addOnFailureListener(e -> Toast.makeText(a, T.t("\u05E0\u05DB\u05E9\u05DC:") + " " + e.getMessage(), Toast.LENGTH_LONG).show());
                    })
                    .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
        });
    }

    /** The owner tapped the "support entered" notification: who is inside, until when, and approve / close / log. */
    static void enteredDialog(final Activity a) {
        if (!Cloud.isOwner() || !Sync.on()) return;
        final DocumentReference org = Cloud.db().collection("orgs").document(Cloud.org());
        org.get().addOnCompleteListener(t -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            final long u = until(t.isSuccessful() ? t.getResult() : null);
            final boolean open = u > System.currentTimeMillis();
            final boolean untilDone = open && "done".equals(t.getResult().getString("support.mode"));
            AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle("\uD83D\uDEDF " + (open ? T.t("\u05DE\u05E4\u05E2\u05D9\u05DC On IT \u05E2\u05D5\u05D1\u05D3 \u05E2\u05DB\u05E9\u05D9\u05D5 \u05D1\u05D0\u05E8\u05D2\u05D5\u05DF \u05E9\u05DC\u05DA") : T.t("\u05D2\u05D9\u05E9\u05EA \u05EA\u05DE\u05D9\u05DB\u05D4: \u05E1\u05D2\u05D5\u05E8\u05D4")));
            if (open) {
                b.setMessage(T.t("\u05DE\u05E4\u05E2\u05D9\u05DC On IT \u05E0\u05DB\u05E0\u05E1 \u05DC\u05D0\u05E8\u05D2\u05D5\u05DF \u05D1\u05D2\u05D9\u05E9\u05EA \u05D4\u05EA\u05DE\u05D9\u05DB\u05D4 \u05E9\u05E4\u05EA\u05D7\u05EA, \u05E2\u05DD \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05DE\u05E0\u05D4\u05DC-\u05E2\u05DC. \u05DB\u05DC \u05E9\u05D9\u05E0\u05D5\u05D9 \u05E9\u05DC\u05D5 \u05E0\u05E8\u05E9\u05DD \u05D1\u05D9\u05D5\u05DE\u05DF \u05D4\u05EA\u05DE\u05D9\u05DB\u05D4.")
                        + "\n\n" + (untilDone ? T.t("\u05D4\u05D2\u05D9\u05E9\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4 \u05E2\u05D3 \u05E9\u05D4\u05EA\u05DE\u05D9\u05DB\u05D4 \u05DE\u05E1\u05D9\u05D9\u05DE\u05EA") : T.t("\u05D4\u05D2\u05D9\u05E9\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4 \u05E2\u05D3") + " " + when(u)) + ".");
                b.setPositiveButton("\u2705 " + T.t("\u05DE\u05D0\u05E9\u05E8"), null);
                b.setNegativeButton("\u26D4 " + T.t("\u05E1\u05D2\u05D5\u05E8 \u05D0\u05EA \u05D4\u05D2\u05D9\u05E9\u05D4"), (d, w) -> {
                    Map<String, Object> s = new HashMap<>();
                    s.put("until", 0L);
                    s.put("by", Cloud.user().getUid());
                    s.put("at", System.currentTimeMillis());
                    org.update("support", s)
                            .addOnSuccessListener(x -> Toast.makeText(a, T.t("\u05D2\u05D9\u05E9\u05EA \u05D4\u05EA\u05DE\u05D9\u05DB\u05D4 \u05E0\u05E1\u05D2\u05E8\u05D4"), Toast.LENGTH_LONG).show())
                            .addOnFailureListener(e -> Toast.makeText(a, T.t("\u05E0\u05DB\u05E9\u05DC:") + " " + e.getMessage(), Toast.LENGTH_LONG).show());
                });
            } else {
                b.setMessage(T.t("\u05DE\u05E4\u05E2\u05D9\u05DC On IT \u05DB\u05D1\u05E8 \u05DC\u05D0 \u05D9\u05DB\u05D5\u05DC \u05DC\u05D4\u05D9\u05DB\u05E0\u05E1 \u05DC\u05D0\u05E8\u05D2\u05D5\u05DF. \u05DE\u05D4 \u05E9\u05E2\u05E9\u05D4 \u05E8\u05E9\u05D5\u05DD \u05D1\u05D9\u05D5\u05DE\u05DF \u05D4\u05EA\u05DE\u05D9\u05DB\u05D4."));
                b.setPositiveButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null);
            }
            b.setNeutralButton("\uD83D\uDCDC " + T.t("\u05D9\u05D5\u05DE\u05DF \u05EA\u05DE\u05D9\u05DB\u05D4"), (d, w) -> logDialog(a));
            b.show();
        });
    }

    private static final Map<String, String> OPS = new HashMap<>();
    static {
        OPS.put("set", "\u05E9\u05DE\u05D9\u05E8\u05D4"); OPS.put("update", "\u05E2\u05D3\u05DB\u05D5\u05DF"); OPS.put("add", "\u05D4\u05D5\u05E1\u05E4\u05D4");
        OPS.put("delete", "\u05DE\u05D7\u05D9\u05E7\u05D4"); OPS.put("enter", "\u05DB\u05E0\u05D9\u05E1\u05D4"); OPS.put("exit", "\u05D9\u05E6\u05D9\u05D0\u05D4");
    }

    static void logDialog(final Activity a) {
        Cloud.col("supportLog").orderBy("at", Query.Direction.DESCENDING).limit(50).get().addOnCompleteListener(t -> {
            StringBuilder sb = new StringBuilder();
            if (!t.isSuccessful()) sb.append(T.t("\u05DC\u05D0 \u05E0\u05D8\u05E2\u05DF:")).append(' ').append(t.getException() == null ? "" : t.getException().getMessage());
            else if (t.getResult().isEmpty()) sb.append(T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05E8\u05E9\u05DE\u05D5 \u05E4\u05E2\u05D5\u05DC\u05D5\u05EA"));
            else for (DocumentSnapshot d : t.getResult().getDocuments()) {
                Long at = d.getLong("at");
                String op = d.getString("op"), path = d.getString("path"), what = d.getString("what");
                String[] p = path == null ? new String[0] : path.split("/");
                StringBuilder where = new StringBuilder();
                for (int i = 2; i < p.length; i++) { if (where.length() > 0) where.append('/'); where.append(p[i]); }
                sb.append(at == null ? "" : when(at)).append(" \u00B7 ").append(T.t(OPS.containsKey(op) ? OPS.get(op) : String.valueOf(op)))
                        .append(" \u00B7 ").append(where.length() == 0 ? T.t("\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF") : where);
                if (what != null && !what.isEmpty()) sb.append(" (").append(what).append(')');
                sb.append('\n');
            }
            new AlertDialog.Builder(a).setTitle("\uD83D\uDCDC " + T.t("\u05D9\u05D5\u05DE\u05DF \u05EA\u05DE\u05D9\u05DB\u05D4")).setMessage(sb.toString()).setPositiveButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
        });
    }

    /** The platform manager: organisations whose owners opened support access; entering opens the web app in support mode. */
    static void platformDialog(final Activity a) {
        Cloud.db().collection("orgs").whereGreaterThan("support.until", System.currentTimeMillis()).get().addOnCompleteListener(t -> {
            if (!t.isSuccessful()) {
                Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05D8\u05E2\u05DF:") + " " + (t.getException() == null ? "" : t.getException().getMessage()), Toast.LENGTH_LONG).show();
                return;
            }
            final List<String> ids = new ArrayList<>(), names = new ArrayList<>();
            for (DocumentSnapshot d : t.getResult().getDocuments()) {
                if (d.getId().equals(Cloud.org())) continue;
                ids.add(d.getId());
                String n = d.getString("name");
                Boolean pilot = d.getBoolean("pilot");
                names.add("\uD83C\uDFE2 " + (n == null ? d.getId() : n) + (Boolean.TRUE.equals(pilot) ? " \uD83E\uDDEA" : "") + "  \u00B7 " + T.t("\u05E2\u05D3") + " " + when(until(d)));
            }
            AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle("\uD83D\uDEDF " + T.t("\u05EA\u05DE\u05D9\u05DB\u05D4 \u05D1\u05D0\u05E8\u05D2\u05D5\u05E0\u05D9\u05DD")).setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null);
            if (ids.isEmpty()) b.setMessage(T.t("\u05D0\u05D9\u05DF \u05DB\u05E8\u05D2\u05E2 \u05D0\u05E8\u05D2\u05D5\u05DF \u05E9\u05E4\u05EA\u05D7 \u05DC\u05DA \u05D2\u05D9\u05E9\u05D4. \u05D1\u05E2\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF \u05E4\u05D5\u05EA\u05D7 \u05D0\u05D5\u05EA\u05D4: \u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u2601\uFE0F \u05E2\u05E0\u05DF \u2013 \u05E6\u05D5\u05D5\u05EA \u2190 \uD83D\uDEDF \u05D2\u05D9\u05E9\u05EA \u05EA\u05DE\u05D9\u05DB\u05D4 (\u05D0\u05D5 \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05D4\u05E8\u05E9\u05EA: \uD83D\uDC64 \u05D7\u05E9\u05D1\u05D5\u05DF)."));
            else b.setItems(names.toArray(new String[0]), (d, i) -> {
                Toast.makeText(a, T.t("\u05E0\u05E4\u05EA\u05D7 \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05D4\u05E8\u05E9\u05EA \u2013 \u05D1\u05D0\u05D5\u05EA\u05D5 \u05D7\u05E9\u05D1\u05D5\u05DF Google"), Toast.LENGTH_LONG).show();
                try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(WEB + "?support=" + Uri.encode(ids.get(i))))); } catch (Exception ignored) { Err.log(ignored); }
            });
            b.show();
        });
    }
}
