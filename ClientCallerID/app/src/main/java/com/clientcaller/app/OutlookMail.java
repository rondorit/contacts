package com.clientcaller.app;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The Outlook mailbox itself (Microsoft Graph, read only): e-mails with a ticket / task tag ("[#T12]", "[#K19]")
 * \u2013 received or sent \u2013 go into that ticket's / task's history, with their attachments as files.
 * Sign-in: Microsoft's device code (enter a code at microsoft.com/devicelogin); the app registration (client ID)
 * is the user's own, made once in the Azure portal. The tokens stay on the phone.
 */
final class OutlookMail {
    private OutlookMail() { }

    private static final String SCOPE = "offline_access Mail.Read User.Read";
    /** New sign-ins also ask to read the calendar (for the day's route). Older sign-ins keep their own scope (ol_scope). */
    private static final String SCOPE_CAL = "offline_access Mail.Read Calendars.Read User.Read";
    private static final String GRAPH = "https://graph.microsoft.com/v1.0";
    private static final long MAX_FILE = 25L * 1024 * 1024;
    private static long lastSync;

    private static SharedPreferences sp(Context c) { return CallLogger.prefs(c); }

    static boolean on(Context c) { return !sp(c).getString("ol_refresh", "").isEmpty(); }

    static String summary(Context c) {
        if (!on(c)) return T.t("\u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8");
        long at = sp(c).getLong("ol_sync_at", 0);
        return "\u2713 " + sp(c).getString("ol_user", "") + (at > 0 ? " \u00B7 " + TicketDb.fmt(at) : "");
    }

    // ------------------------------------------------------------------ settings

    static void manage(final Activity a, final Runnable changed) {
        if (!on(a)) { askClient(a, changed); return; }
        String err = sp(a).getString("ol_err", "");
        new AlertDialog.Builder(a)
                .setTitle("\uD83D\uDCE7 Outlook")
                .setMessage(T.t("\u05DE\u05D7\u05D5\u05D1\u05E8: ") + sp(a).getString("ol_user", "") + "\n"
                        + T.t("\u05D1\u05D3\u05D9\u05E7\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4: ") + (sp(a).getLong("ol_sync_at", 0) > 0 ? TicketDb.fmt(sp(a).getLong("ol_sync_at", 0)) : T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0"))
                        + "\n" + T.t("\u05E0\u05E7\u05DC\u05D8\u05D5: ") + sp(a).getInt("ol_count", 0) + T.t(" \u05DE\u05D9\u05D9\u05DC\u05D9\u05DD, ") + sp(a).getInt("ol_files", 0) + T.t(" \u05E7\u05D1\u05E6\u05D9\u05DD")
                        + (err.isEmpty() ? "" : "\n\u26A0\uFE0F " + err)
                        + "\n\n" + T.t("\u05DE\u05D9\u05D9\u05DC\u05D9\u05DD \u05E2\u05DD \u05EA\u05D2 \u05E9\u05DC \u05E7\u05E8\u05D9\u05D0\u05D4 / \u05DE\u05E9\u05D9\u05DE\u05D4 \u05D1\u05E0\u05D5\u05E9\u05D0 \u2013 \u200E[#T12] / \u200E[#K19] \u2013 \u05E0\u05DB\u05E0\u05E1\u05D9\u05DD \u05DC\u05D4\u05D9\u05E1\u05D8\u05D5\u05E8\u05D9\u05D4 \u05E9\u05DC\u05D4 \u05E2\u05DD \u05D4\u05E7\u05D1\u05E6\u05D9\u05DD \u05D4\u05DE\u05E6\u05D5\u05E8\u05E4\u05D9\u05DD (\u05DB\u05DC \u05D7\u05E6\u05D9 \u05E9\u05E2\u05D4, \u05D5\u05DE\u05D9\u05D3 \u05DB\u05E9\u05DE\u05D2\u05D9\u05E2\u05D4 \u05D4\u05EA\u05E8\u05D0\u05D4 \u05DE-Outlook)."))
                .setPositiveButton(T.t("\u05D1\u05D3\u05D5\u05E7 \u05E2\u05DB\u05E9\u05D9\u05D5"), (d, w) -> {
                    Toast.makeText(a, T.t("\u05D1\u05D5\u05D3\u05E7 \u05D0\u05EA \u05EA\u05D9\u05D1\u05EA \u05D4\u05D3\u05D5\u05D0\u05E8\u2026"), Toast.LENGTH_SHORT).show();
                    new Thread(() -> {
                        String r = sync(a, true);
                        a.runOnUiThread(() -> { Toast.makeText(a, r, Toast.LENGTH_LONG).show(); if (changed != null) changed.run(); });
                    }).start();
                })
                .setNeutralButton(T.t("\u05E0\u05EA\u05E7"), (d, w) -> {
                    sp(a).edit().remove("ol_refresh").remove("ol_access").remove("ol_exp").remove("ol_user").apply();
                    schedule(a);
                    if (changed != null) changed.run();
                })
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null)
                .show();
    }

    private static void askClient(final Activity a, final Runnable changed) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (16 * a.getResources().getDisplayMetrics().density);
        box.setPadding(p, p / 2, p, 0);
        TextView info = new TextView(a);
        info.setText(T.t("\u05DE\u05D6\u05D4\u05D4 \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 (Application / client ID) \u05DE\u05D4\u05E8\u05D9\u05E9\u05D5\u05DD \u05D1-Azure \u2013 \u05E4\u05E2\u05DD \u05D0\u05D7\u05EA. \u05D4\u05D4\u05E1\u05D1\u05E8 \u05D1\u05DE\u05D3\u05E8\u05D9\u05DA: \"\u05D7\u05D9\u05D1\u05D5\u05E8 Outlook\"."));
        box.addView(info);
        final EditText id = new EditText(a);
        id.setHint("xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx");
        id.setSingleLine(true);
        id.setText(sp(a).getString("ol_client", ""));
        box.addView(id);
        final EditText ten = new EditText(a);
        ten.setHint(T.t("Tenant \u2013 \u05E8\u05D9\u05E7 = common"));
        ten.setSingleLine(true);
        ten.setText(sp(a).getString("ol_tenant", ""));
        box.addView(ten);
        new AlertDialog.Builder(a)
                .setTitle("\uD83D\uDCE7 " + T.t("\u05D7\u05D9\u05D1\u05D5\u05E8 Outlook"))
                .setView(box)
                .setPositiveButton(T.t("\u05D4\u05EA\u05D7\u05D1\u05E8"), (d, w) -> {
                    String cid = id.getText().toString().trim();
                    if (!cid.matches("[0-9a-fA-F-]{36}")) { Toast.makeText(a, T.t("\u05DE\u05D6\u05D4\u05D4 \u05DC\u05D0 \u05EA\u05E7\u05D9\u05DF"), Toast.LENGTH_LONG).show(); return; }
                    sp(a).edit().putString("ol_client", cid).putString("ol_tenant", ten.getText().toString().trim()).apply();
                    deviceLogin(a, changed);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    private static String tenant(Context c) {
        String t = sp(c).getString("ol_tenant", "").trim();
        return t.isEmpty() ? "common" : t;
    }

    /** Microsoft's device code sign-in: show the code, open the page, wait for the tokens. */
    private static void deviceLogin(final Activity a, final Runnable changed) {
        final String cid = sp(a).getString("ol_client", "");
        new Thread(() -> {
            try {
                JSONObject dc = post("https://login.microsoftonline.com/" + tenant(a) + "/oauth2/v2.0/devicecode",
                        "client_id=" + enc(cid) + "&scope=" + enc(SCOPE_CAL));
                if (!dc.has("user_code")) throw new Exception(dc.optString("error_description", dc.toString()));
                final String code = dc.getString("user_code"), url = dc.optString("verification_uri", "https://microsoft.com/devicelogin");
                final boolean[] stop = {false};
                final AlertDialog[] dlg = new AlertDialog[1];
                a.runOnUiThread(() -> {
                    TextView v = new TextView(a);
                    v.setText(T.t("1. \u05D4\u05E2\u05EA\u05E7 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D3:") + "\n\n" + code + "\n\n" + T.t("2. \u05D1\u05D3\u05E3 \u05E9\u05DC Microsoft \u2013 \u05D4\u05D3\u05D1\u05E7, \u05D5\u05D4\u05EA\u05D7\u05D1\u05E8 \u05DC\u05D7\u05E9\u05D1\u05D5\u05DF \u05E9\u05DC Outlook.\n3. \u05D7\u05D6\u05D5\u05E8 \u05DC\u05DB\u05D0\u05DF \u2013 \u05D4\u05D7\u05D9\u05D1\u05D5\u05E8 \u05D9\u05E1\u05EA\u05D9\u05D9\u05DD \u05DC\u05D1\u05D3."));
                    v.setTextSize(18);
                    v.setTextIsSelectable(true);
                    int p = (int) (20 * a.getResources().getDisplayMetrics().density);
                    v.setPadding(p, p, p, 0);
                    dlg[0] = new AlertDialog.Builder(a).setTitle("\uD83D\uDCE7 " + T.t("\u05D4\u05EA\u05D7\u05D1\u05E8\u05D5\u05EA \u05DC-Microsoft")).setView(v)
                            .setPositiveButton(T.t("\u05D4\u05E2\u05EA\u05E7 \u05D5\u05E4\u05EA\u05D7"), null)
                            .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), (d, w) -> stop[0] = true)
                            .setOnCancelListener(d -> stop[0] = true).show();
                    dlg[0].getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
                        ((android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("code", code));
                        a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                    });
                });
                long until = System.currentTimeMillis() + dc.optLong("expires_in", 900) * 1000;
                long wait = Math.max(5, dc.optLong("interval", 5)) * 1000;
                while (!stop[0] && System.currentTimeMillis() < until) {
                    Thread.sleep(wait);
                    JSONObject t = post("https://login.microsoftonline.com/" + tenant(a) + "/oauth2/v2.0/token",
                            "grant_type=urn:ietf:params:oauth:grant-type:device_code&client_id=" + enc(cid) + "&device_code=" + enc(dc.getString("device_code")));
                    if (t.has("access_token")) {
                        keep(a, t);
                        sp(a).edit().putString("ol_scope", SCOPE_CAL).apply();
                        JSONObject me = get(a, GRAPH + "/me?$select=mail,userPrincipalName,displayName");
                        String user = me.optString("mail", "");
                        if (user.isEmpty() || "null".equals(user)) user = me.optString("userPrincipalName");
                        // the first check: the last 3 days
                        sp(a).edit().putString("ol_user", user).putLong("ol_since", System.currentTimeMillis() - 3L * 24 * 3600 * 1000).remove("ol_err").apply();
                        schedule(a);
                        final String r = sync(a, true);
                        a.runOnUiThread(() -> {
                            if (dlg[0] != null) dlg[0].dismiss();
                            new AlertDialog.Builder(a).setTitle("\u2705 " + T.t("Outlook \u05DE\u05D7\u05D5\u05D1\u05E8")).setMessage(r).setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), null).show();
                            if (changed != null) changed.run();
                        });
                        return;
                    }
                    String e = t.optString("error");
                    if ("slow_down".equals(e)) wait += 5000;
                    else if (!"authorization_pending".equals(e)) throw new Exception(t.optString("error_description", e));
                }
                a.runOnUiThread(() -> { if (dlg[0] != null) dlg[0].dismiss(); });
            } catch (final Exception e) {
                a.runOnUiThread(() -> new AlertDialog.Builder(a).setTitle("\u26A0\uFE0F " + T.t("\u05D4\u05D7\u05D9\u05D1\u05D5\u05E8 \u05E0\u05DB\u05E9\u05DC"))
                        .setMessage(String.valueOf(e.getMessage())).setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), null).show());
            }
        }).start();
    }

    private static void keep(Context c, JSONObject t) {
        SharedPreferences.Editor e = sp(c).edit().putString("ol_access", t.optString("access_token"))
                .putLong("ol_exp", System.currentTimeMillis() + (t.optLong("expires_in", 3600) - 120) * 1000);
        if (!t.optString("refresh_token").isEmpty()) e.putString("ol_refresh", t.optString("refresh_token"));
        e.apply();
    }

    private static String token(Context c) throws Exception {
        if (System.currentTimeMillis() < sp(c).getLong("ol_exp", 0)) return sp(c).getString("ol_access", "");
        JSONObject t = post("https://login.microsoftonline.com/" + tenant(c) + "/oauth2/v2.0/token",
                "grant_type=refresh_token&client_id=" + enc(sp(c).getString("ol_client", "")) + "&refresh_token=" + enc(sp(c).getString("ol_refresh", ""))
                        + "&scope=" + enc(sp(c).getString("ol_scope", SCOPE)));
        if (!t.has("access_token")) throw new Exception(T.t("\u05D4\u05D4\u05EA\u05D7\u05D1\u05E8\u05D5\u05EA \u05E4\u05D2\u05D4 \u2013 \u05D4\u05EA\u05D7\u05D1\u05E8 \u05E9\u05D5\u05D1 (") + t.optString("error") + ")");
        keep(c, t);
        return t.getString("access_token");
    }

    // ------------------------------------------------------------------ the check

    /** New e-mails with a tag -> history + files. Returns a short result line. Runs off the UI thread. */
    static synchronized String sync(Context c, boolean force) {
        if (!on(c)) return T.t("Outlook \u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8");
        if (!force && System.currentTimeMillis() - lastSync < 60_000) return "";
        lastSync = System.currentTimeMillis();
        int mails = 0, files = 0;
        try {
            long since = sp(c).getLong("ol_since", System.currentTimeMillis() - 24L * 3600 * 1000);
            SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            iso.setTimeZone(TimeZone.getTimeZone("UTC"));
            JSONArray seen = new JSONArray(sp(c).getString("ol_seen", "[]"));
            java.util.Set<String> seenSet = new java.util.HashSet<>();
            for (int i = 0; i < seen.length(); i++) seenSet.add(seen.optString(i));
            String me = sp(c).getString("ol_user", "").toLowerCase(Locale.ROOT);
            String url = GRAPH + "/me/messages?$top=50&$orderby=receivedDateTime%20asc"
                    + "&$select=id,subject,from,receivedDateTime,hasAttachments,uniqueBody,bodyPreview"
                    + "&$filter=" + enc("receivedDateTime ge " + iso.format(new Date(since - 5 * 60_000)));
            long newest = since;
            for (int page = 0; page < 6 && url != null; page++) {
                JSONObject r = get(c, url);
                JSONArray v = r.optJSONArray("value");
                if (v == null) throw new Exception(r.optJSONObject("error") != null ? r.optJSONObject("error").optString("message") : r.toString());
                for (int i = 0; i < v.length(); i++) {
                    JSONObject m = v.getJSONObject(i);
                    String id = m.optString("id");
                    long at = parse(m.optString("receivedDateTime"));
                    if (at > newest) newest = at;
                    if (seenSet.contains(id)) continue;
                    seenSet.add(id);
                    seen.put(id);
                    String subject = m.optString("subject");
                    String target = MailReplies.target(subject);
                    if (target == null) continue;
                    long tid = Long.parseLong(target.substring(2));
                    if (target.startsWith("t:") ? TicketDb.get(c).load(tid) == null : Tasks.load(c, tid) == null) continue;
                    JSONObject fr = m.optJSONObject("from") == null ? null : m.optJSONObject("from").optJSONObject("emailAddress");
                    String who = fr == null ? "" : fr.optString("name", fr.optString("address"));
                    boolean mine = fr != null && fr.optString("address").equalsIgnoreCase(me);
                    String body = m.optJSONObject("uniqueBody") != null ? m.optJSONObject("uniqueBody").optString("content") : m.optString("bodyPreview");
                    body = clean(body);
                    StringBuilder line = new StringBuilder("\u2709\uFE0F ").append(mine ? T.t("\u05E0\u05E9\u05DC\u05D7 \u05D1\u05DE\u05D9\u05D9\u05DC") : who + T.t(" \u05D1\u05DE\u05D9\u05D9\u05DC"))
                            .append(" (Outlook): ").append(subject.replaceAll("\\s*\\[#[TK]\\d+\\]", "").trim());
                    if (!body.isEmpty()) line.append("\n").append(body);
                    int got = 0;
                    if (m.optBoolean("hasAttachments")) got = attachments(c, id, (target.startsWith("t:") ? "t" : "k") + tid, line);
                    files += got;
                    Ask.log(c, target, line.toString());
                    mails++;
                    if (!mine) MailReplies.notifyReply(c, target, who, (body.isEmpty() ? subject : body) + (got > 0 ? "\n\uD83D\uDCCE " + got : ""));
                }
                url = r.optString("@odata.nextLink", null);
            }
            JSONArray keep = new JSONArray();
            for (int i = Math.max(0, seen.length() - 500); i < seen.length(); i++) keep.put(seen.optString(i));
            sp(c).edit().putString("ol_seen", keep.toString()).putLong("ol_since", newest).putLong("ol_sync_at", System.currentTimeMillis())
                    .putInt("ol_count", sp(c).getInt("ol_count", 0) + mails).putInt("ol_files", sp(c).getInt("ol_files", 0) + files).remove("ol_err").apply();
            return mails == 0 ? T.t("\u05D0\u05D9\u05DF \u05DE\u05D9\u05D9\u05DC\u05D9\u05DD \u05D7\u05D3\u05E9\u05D9\u05DD \u05E2\u05DD \u05EA\u05D2 \u05E9\u05DC \u05E7\u05E8\u05D9\u05D0\u05D4 / \u05DE\u05E9\u05D9\u05DE\u05D4") : T.t("\u05E0\u05E7\u05DC\u05D8\u05D5 ") + mails + T.t(" \u05DE\u05D9\u05D9\u05DC\u05D9\u05DD") + (files > 0 ? ", " + files + T.t(" \u05E7\u05D1\u05E6\u05D9\u05DD") : "");
        } catch (Exception e) {
            sp(c).edit().putString("ol_err", String.valueOf(e.getMessage())).putLong("ol_sync_at", System.currentTimeMillis()).apply();
            return "\u26A0\uFE0F " + e.getMessage();
        }
    }

    /** The message's files (not the inline pictures of the signature) into the ticket's / task's attached files. */
    private static int attachments(Context c, String mid, String prefix, StringBuilder line) {
        int n = 0;
        try {
            JSONObject r = get(c, GRAPH + "/me/messages/" + Uri.encode(mid) + "/attachments?$select=id,name,size,isInline,contentType");
            JSONArray v = r.optJSONArray("value");
            if (v == null) return 0;
            for (int i = 0; i < v.length(); i++) {
                JSONObject at = v.getJSONObject(i);
                if (at.optBoolean("isInline") || at.optLong("size") > MAX_FILE) continue;
                if (!"#microsoft.graph.fileAttachment".equals(at.optString("@odata.type"))) continue;
                String name = at.optString("name", "file").replaceAll("[\\\\/:*?\"<>|]", "_");
                File out = new File(TaskFiles.dir(c), prefix + "__" + System.currentTimeMillis() + "__" + name);
                HttpURLConnection h = open(c, GRAPH + "/me/messages/" + Uri.encode(mid) + "/attachments/" + Uri.encode(at.optString("id")) + "/$value");
                if (h.getResponseCode() != 200) continue;
                try (InputStream in = h.getInputStream(); OutputStream os = new FileOutputStream(out)) {
                    byte[] buf = new byte[64 * 1024];
                    int k;
                    while ((k = in.read(buf)) > 0) os.write(buf, 0, k);
                }
                line.append("\n\uD83D\uDCCE ").append(name);
                n++;
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return n;
    }

    /** The reply text: without the quoted e-mail, short. */
    private static String clean(String s) {
        if (s == null) return "";
        String t = s.replace("\r", "");
        String[] cut = {"\nFrom:", "\n\u05DE\u05D0\u05EA:", "\n-----Original", "\n________________", "\nSent from", "\nOn ", "\n\u05D1\u05EA\u05D0\u05E8\u05D9\u05DA"};
        for (String k : cut) { int i = t.indexOf(k); if (i > 0) t = t.substring(0, i); }
        t = t.replaceAll("\n{3,}", "\n\n").trim();
        return t.length() > 800 ? t.substring(0, 797) + "\u2026" : t;
    }

    private static long parse(String s) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            return f.parse(s.length() > 19 ? s.substring(0, 19) : s).getTime();
        } catch (Exception e) { return 0; }
    }

    /** The sender {name, address} of the latest message with this subject (a shared e-mail without its headers); null if none. Off the UI thread. */
    static String[] senderOf(Context c, String subject) {
        if (!on(c) || subject == null || subject.trim().length() < 3) return null;
        String sub = subject.trim().replaceAll("^(?i)((re|fw|fwd)\\s*:\\s*)+", "");
        try {
            String q = sub.replace("\"", " ").replace("\\", " ");
            JSONObject r = get(c, GRAPH + "/me/messages?$top=5&$select=from,subject,receivedDateTime&$search=" + enc("\"" + q + "\""));
            JSONArray v = r.optJSONArray("value");
            if (v == null) return null;
            String me = sp(c).getString("ol_user", "");
            for (int i = 0; i < v.length(); i++) {
                JSONObject f = v.getJSONObject(i).optJSONObject("from");
                JSONObject e = f == null ? null : f.optJSONObject("emailAddress");
                if (e == null || e.optString("address").equalsIgnoreCase(me)) continue;
                return new String[]{e.optString("name"), e.optString("address")};
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return null;
    }

    /** A person's address from the mailbox: messages from / to someone whose name matches (EmailFind.sameName). */
    static String[] emailOfName(Context c, String name) {
        if (!on(c) || name == null || name.trim().length() < 2) return null;
        String me = sp(c).getString("ol_user", "");
        String[] w = name.trim().split("\\s+");
        for (String q : w.length > 1 ? new String[]{name.trim(), w[0]} : new String[]{w[0]}) {
            try {
                JSONObject r = get(c, GRAPH + "/me/messages?$top=25&$select=from,toRecipients,ccRecipients&$search=" + enc("\"" + q.replace("\"", " ") + "\""));
                JSONArray v = r.optJSONArray("value");
                if (v == null) continue;
                String found = null, fname = null;
                for (int i = 0; i < v.length(); i++) {
                    JSONObject m = v.getJSONObject(i);
                    JSONArray all = new JSONArray();
                    if (m.optJSONObject("from") != null) all.put(m.optJSONObject("from"));
                    for (String k : new String[]{"toRecipients", "ccRecipients"}) {
                        JSONArray a = m.optJSONArray(k);
                        if (a != null) for (int j = 0; j < a.length(); j++) all.put(a.get(j));
                    }
                    for (int j = 0; j < all.length(); j++) {
                        JSONObject e = all.getJSONObject(j).optJSONObject("emailAddress");
                        if (e == null) continue;
                        String ad = e.optString("address").trim();
                        if (ad.isEmpty() || ad.equalsIgnoreCase(me) || !EmailFind.sameName(name, e.optString("name"))) continue;
                        if (found == null) { found = ad; fname = e.optString("name"); }
                        else if (!found.equalsIgnoreCase(ad)) return null;   // two different people: don't guess
                    }
                }
                if (found != null) return new String[]{fname, found};
            } catch (Exception ignored) { Err.log(ignored); }
        }
        return null;
    }

    // ------------------------------------------------------------------ every half hour, and on an Outlook notification

    static void schedule(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 880001, new Intent(c, Receiver.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        if (on(c)) am.setInexactRepeating(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + AlarmManager.INTERVAL_HALF_HOUR, AlarmManager.INTERVAL_HALF_HOUR, pi);
    }

    /** An Outlook notification arrived: check in a few seconds (the mail is on the server by then). */
    static void soon(final Context c) {
        if (!on(c)) return;
        final Context ac = c.getApplicationContext();
        new Thread(() -> { try { Thread.sleep(8000); } catch (InterruptedException ignored) { } sync(ac, false); }).start();
    }

    public static class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            final PendingResult pr = goAsync();
            final Context ac = c.getApplicationContext();
            new Thread(() -> { try { sync(ac, false); } finally { pr.finish(); } }).start();
        }
    }

    // ------------------------------------------------------------------ http

    // ------------------------------------------------------------------ the calendar (for the day's route)

    /** Connected with permission to read the calendar. */
    static boolean calendarOn(Context c) { return on(c) && sp(c).getString("ol_scope", "").contains("Calendars.Read"); }

    /** Connects Outlook, or signs in again to add the calendar permission (mail keeps working). */
    static void connectCalendar(final Activity a, final Runnable changed) {
        if (!on(a)) askClient(a, changed);
        else deviceLogin(a, changed);
    }

    /** The events between d0 and d1 (off the UI thread): [{id, title, start, end, loc, lat, lng}]. */
    static JSONArray events(Context c, long d0, long d1) throws Exception {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        java.text.SimpleDateFormat p = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US);
        p.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        JSONObject r = get(c, GRAPH + "/me/calendarView?startDateTime=" + enc(f.format(new java.util.Date(d0))) + "&endDateTime=" + enc(f.format(new java.util.Date(d1)))
                + "&$select=id,subject,start,end,location,isAllDay,isCancelled,webLink&$top=100");
        if (r.has("error")) {
            Object e = r.opt("error");
            throw new Exception(e instanceof JSONObject ? ((JSONObject) e).optString("message", e.toString()) : String.valueOf(e));
        }
        JSONArray out = new JSONArray(), v = r.optJSONArray("value");
        if (v != null) for (int i = 0; i < v.length(); i++) {
            JSONObject x = v.optJSONObject(i);
            if (x == null || x.optBoolean("isAllDay") || x.optBoolean("isCancelled")) continue;
            JSONObject loc = x.optJSONObject("location");
            String where = loc == null ? "" : loc.optString("displayName");
            JSONObject ad = loc == null ? null : loc.optJSONObject("address");
            if (ad != null) {
                String s = (ad.optString("street") + " " + ad.optString("city")).trim();
                if (!s.isEmpty() && !where.contains(s)) where = where.isEmpty() ? s : where + ", " + s;
            }
            JSONObject co = loc == null ? null : loc.optJSONObject("coordinates");
            long s0 = 0, s1 = 0;
            try { s0 = p.parse(x.getJSONObject("start").getString("dateTime")).getTime(); s1 = p.parse(x.getJSONObject("end").getString("dateTime")).getTime(); } catch (Exception ignored) { Err.log(ignored); }
            if (s0 == 0) continue;
            out.put(new JSONObject().put("id", x.optString("id")).put("title", x.optString("subject")).put("start", s0).put("end", s1).put("loc", where.trim()).put("link", x.optString("webLink"))
                    .put("lat", co == null ? 0 : co.optDouble("latitude", 0)).put("lng", co == null ? 0 : co.optDouble("longitude", 0)));
        }
        return out;
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (Exception e) { return s; }
    }

    private static HttpURLConnection open(Context c, String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(20000);
        h.setReadTimeout(60000);
        h.setRequestProperty("Authorization", "Bearer " + token(c));
        h.setRequestProperty("Prefer", "outlook.body-content-type=\"text\"");
        return h;
    }

    private static JSONObject get(Context c, String url) throws Exception {
        HttpURLConnection h = open(c, url);
        return read(h);
    }

    private static JSONObject post(String url, String form) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(20000);
        h.setReadTimeout(30000);
        h.setDoOutput(true);
        h.setRequestMethod("POST");
        h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream os = h.getOutputStream()) { os.write(form.getBytes(StandardCharsets.UTF_8)); }
        return read(h);
    }

    private static JSONObject read(HttpURLConnection h) throws Exception {
        int code = h.getResponseCode();
        InputStream in = code < 400 ? h.getInputStream() : h.getErrorStream();
        if (in == null) return new JSONObject().put("error", "http_" + code);
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        String s = b.toString("UTF-8");
        try { return new JSONObject(s); } catch (Exception e) { return new JSONObject().put("error", "http_" + code).put("error_description", s.length() > 200 ? s.substring(0, 200) : s); }
    }
}
