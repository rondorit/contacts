package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * The privacy policy link and "delete my account" (both are required inside the app by Google Play).
 * The server function accountDelete removes the sign-in, the profile, the memberships and the last shared location;
 * work records stay with the organisation. The owner of an organisation is sent to a request by e-mail instead.
 */
final class AccountDelete {
    static final String PRIVACY = "https://rondorit.github.io/contacts/privacy.html";
    private static final String MAIL = "solomonroni@gmail.com";
    private static final String FN = "https://europe-west1-bekis-e82cd.cloudfunctions.net/accountDelete";
    private static boolean busy;

    private AccountDelete() { }

    static void openPrivacy(Activity a) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY))); }
        catch (Exception e) { Err.log(e); Toast.makeText(a, PRIVACY, Toast.LENGTH_LONG).show(); }
    }

    /** Asks, then asks for the phone's lock when the app is locked, then deletes. after runs once the phone is signed out. */
    static void ask(final Activity a, final Runnable after) {
        if (Cloud.user() == null) return;
        new AlertDialog.Builder(a)
                .setTitle("\uD83D\uDDD1\uFE0F " + T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05D4\u05D7\u05E9\u05D1\u05D5\u05DF?"))
                .setMessage(Cloud.email() + "\n\n" + T.t("\u05D9\u05D9\u05DE\u05D7\u05E7\u05D5: \u05E4\u05E8\u05D8\u05D9 \u05D4\u05DB\u05E0\u05D9\u05E1\u05D4, \u05D4\u05E4\u05E8\u05D5\u05E4\u05D9\u05DC, \u05D4\u05D7\u05D1\u05E8\u05D5\u05EA \u05D1\u05D0\u05E8\u05D2\u05D5\u05DF \u05D5\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D4\u05D0\u05D7\u05E8\u05D5\u05DF \u05E9\u05E9\u05D5\u05EA\u05E3. \u05D0\u05D9 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D1\u05D8\u05DC \u05D0\u05EA \u05D4\u05DE\u05D7\u05D9\u05E7\u05D4.")
                        + "\n\n" + T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA, \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05D5\u05D3\u05D9\u05D5\u05D5\u05D7\u05D9 \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA \u05E9\u05D9\u05D9\u05DB\u05D9\u05DD \u05DC\u05D0\u05E8\u05D2\u05D5\u05DF \u05D5\u05E0\u05E9\u05D0\u05E8\u05D9\u05DD \u05D0\u05E6\u05DC\u05D5. \u05DE\u05D9\u05D3\u05E2 \u05E9\u05E9\u05DE\u05D5\u05E8 \u05E8\u05E7 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05E0\u05DE\u05D7\u05E7 \u05DB\u05E9\u05DE\u05E1\u05D9\u05E8\u05D9\u05DD \u05D0\u05EA \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4."))
                .setPositiveButton(T.t("\u05DE\u05D7\u05E7 \u05D0\u05EA \u05D4\u05D7\u05E9\u05D1\u05D5\u05DF"), (d, w) -> Auth.confirm(a, T.t("\u05DE\u05D7\u05D9\u05E7\u05EA \u05D4\u05D7\u05E9\u05D1\u05D5\u05DF"), () -> run(a, after)))
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private static void run(final Activity a, final Runnable after) {
        final FirebaseUser u = Cloud.user();
        if (u == null || busy) return;
        busy = true;
        Toast.makeText(a, T.t("\u05DE\u05D5\u05D7\u05E7 \u05D0\u05EA \u05D4\u05D7\u05E9\u05D1\u05D5\u05DF\u2026"), Toast.LENGTH_SHORT).show();
        // a fresh token: the server checks who asks
        u.getIdToken(true).addOnSuccessListener(r -> new Thread(() -> {
            final String err = call(r.getToken());
            a.runOnUiThread(() -> {
                busy = false;
                if (err == null) forget(a, after); else failed(a, err);
            });
        }).start()).addOnFailureListener(e -> { busy = false; failed(a, ""); });
    }

    /** null = deleted, else the server's reason ("" = no connection). */
    private static String call(String token) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(FN).openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + token);
            try (OutputStream o = c.getOutputStream()) {
                o.write("{\"data\":{\"confirm\":\"DELETE\"}}".getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            String body = read(code < 300 ? c.getInputStream() : c.getErrorStream());
            return reason(code, body);
        } catch (Exception e) {
            Err.log(e);
            return "";
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** The answer of the server: null when it really deleted (a 200 with result.ok), else the error's message. */
    static String reason(int code, String body) {
        try {
            JSONObject j = new JSONObject(body);
            JSONObject res = j.optJSONObject("result"), er = j.optJSONObject("error");
            if (code >= 200 && code < 300 && res != null && res.optBoolean("ok")) return null;
            String m = er == null ? "" : er.optString("message");
            return m.isEmpty() ? "http " + code : m;
        } catch (Exception e) {
            Err.log(e);
            return "http " + code;
        }
    }

    private static String read(InputStream in) throws java.io.IOException {
        if (in == null) return "";
        try (InputStream s = in) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] k = new byte[4096];
            for (int n; (n = s.read(k)) > 0; ) b.write(k, 0, n);
            return b.toString("UTF-8");
        }
    }

    private static void failed(final Activity a, String err) {
        if (a.isFinishing() || a.isDestroyed()) return;
        AlertDialog.Builder b = new AlertDialog.Builder(a).setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null);
        if ("owner".equals(err)) {
            b.setTitle(T.t("\u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05D4\u05D6\u05D4 \u05D4\u05D5\u05D0 \u05D4\u05D1\u05E2\u05DC\u05D9\u05DD \u05E9\u05DC \u05D0\u05E8\u05D2\u05D5\u05DF"))
                    .setMessage(T.t("\u05DE\u05D7\u05D9\u05E7\u05D4 \u05EA\u05E1\u05D2\u05D5\u05E8 \u05D0\u05EA \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF \u05DC\u05DB\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA, \u05D5\u05DC\u05DB\u05DF \u05D4\u05D9\u05D0 \u05E0\u05E2\u05E9\u05D9\u05EA \u05DC\u05E4\u05D9 \u05D1\u05E7\u05E9\u05D4 \u05D1\u05DE\u05D9\u05D9\u05DC, \u05EA\u05D5\u05DA 30 \u05D9\u05D5\u05DD."))
                    .setPositiveButton(T.t("\u05E9\u05DC\u05D7 \u05D1\u05E7\u05E9\u05EA \u05DE\u05D7\u05D9\u05E7\u05D4"), (d, w) -> request(a));
        } else {
            b.setTitle(T.t("\u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05DC\u05D0 \u05E0\u05DE\u05D7\u05E7"))
                    .setMessage(err.isEmpty() ? T.t("\u05D0\u05D9\u05DF \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E9\u05E8\u05EA. \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E0\u05E1\u05D5\u05EA \u05E9\u05D5\u05D1 \u05DB\u05E9\u05D9\u05E9 \u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8.") : T.t("\u05D4\u05E9\u05E8\u05EA \u05DC\u05D0 \u05D4\u05E9\u05DC\u05D9\u05DD \u05D0\u05EA \u05D4\u05DE\u05D7\u05D9\u05E7\u05D4. \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E0\u05E1\u05D5\u05EA \u05E9\u05D5\u05D1, \u05D0\u05D5 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05D1\u05E7\u05E9\u05D4 \u05D1\u05DE\u05D9\u05D9\u05DC.") + "\n(" + err + ")")
                    .setPositiveButton(T.t("\u05E9\u05DC\u05D7 \u05D1\u05E7\u05E9\u05EA \u05DE\u05D7\u05D9\u05E7\u05D4"), (d, w) -> request(a));
        }
        b.show();
    }

    private static void request(Activity a) {
        try {
            a.startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + MAIL + "?subject=" + Uri.encode("On IT - account deletion")
                    + "&body=" + Uri.encode(T.t("\u05D0\u05E0\u05D9 \u05DE\u05D1\u05E7\u05E9 \u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05E9\u05DC\u05D9: ") + Cloud.email()))));
        } catch (Exception e) {
            Err.log(e);
            Toast.makeText(a, MAIL, Toast.LENGTH_LONG).show();
        }
    }

    /** The account is gone: signs out and forgets the team on this phone (as in Cloud.switchUser), without writing to the cloud. */
    private static void forget(final Activity a, final Runnable after) {
        Sync.stop();
        a.stopService(new Intent(a, LocationShare.class));
        CallLogger.prefs(a).edit().putBoolean("loc_share", false).remove("cloud_role").remove("cloud_org").remove("cloud_org_name").remove("org_owner")
                .remove("org_modules").remove("org_allowed").remove("org_clients").remove("cloud_users").apply();
        FirebaseAuth.getInstance().signOut();
        final FirebaseFirestore old = Cloud.db();
        old.terminate().continueWithTask(t -> old.clearPersistence()).addOnCompleteListener(t -> Cloud.signOut(a, () -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            Toast.makeText(a, T.t("\u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05E0\u05DE\u05D7\u05E7"), Toast.LENGTH_LONG).show();
            if (after != null) after.run();
        }));
    }
}
