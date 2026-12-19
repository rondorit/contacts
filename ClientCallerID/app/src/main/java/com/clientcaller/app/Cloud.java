package com.clientcaller.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Cloud (multi-user) basics: sign-in (Google, or e-mail + password), the organisation owner (first user = manager),
 * invitations and roles. Client lists stay on the phone; only work items will be shared.
 */
final class Cloud {
    static final int REQ_SIGN_IN = 501;
    static final String WEB_CLIENT_ID = "1065393018022-sdqtmgcvg902v3dr9t3knrmgsiupidnn.apps.googleusercontent.com";
    static final String ROLE_ADMIN = "admin", ROLE_TECH = "tech", ROLE_AGENT = "agent";

    interface Done { void on(String error); }

    private Cloud() { }

    static FirebaseFirestore db() {
        return FirebaseFirestore.getInstance();
    }

    static FirebaseUser user() {
        return FirebaseAuth.getInstance().getCurrentUser();
    }

    static String email() {
        FirebaseUser u = user();
        return u == null || u.getEmail() == null ? "" : u.getEmail().toLowerCase(Locale.ROOT);
    }

    /** The super user: the organisation's owner, above the managers. */
    static boolean isOwner() {
        return user() != null && Sync.app != null && user().getUid().equals(CallLogger.prefs(Sync.app).getString("org_owner", ""));
    }

    static String ownerUid() {
        return Sync.app == null ? "" : CallLogger.prefs(Sync.app).getString("org_owner", "");
    }

    static String roleHe(String r) {
        return ROLE_ADMIN.equals(r) ? T.t("\u05DE\u05E0\u05D4\u05DC") : ROLE_TECH.equals(r) ? T.t("\u05D8\u05DB\u05E0\u05D0\u05D9") : ROLE_AGENT.equals(r) ? "\uD83D\uDEF0\uFE0F " + T.t("\u05E1\u05D5\u05DB\u05DF \u05E0\u05D9\u05D8\u05D5\u05E8") : r;
    }

    private static GoogleSignInClient client(Context c) {
        GoogleSignInOptions o = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(WEB_CLIENT_ID)
                .requestEmail()
                .build();
        return GoogleSignIn.getClient(c, o);
    }

    static void startSignIn(Activity a) {
        a.startActivityForResult(client(a).getSignInIntent(), REQ_SIGN_IN);
    }

    static void signOut(Activity a, Runnable after) {
        FirebaseAuth.getInstance().signOut();
        client(a).signOut().addOnCompleteListener(t -> { if (after != null) after.run(); });
    }

    /**
     * QA: switch to another account on the same phone. Stops listening, removes this phone's push token from
     * the previous user, signs out, wipes Firestore's local cache (so nothing of the previous user can show)
     * and forgets the organisation, role, modules and team list; then the Google account picker opens.
     * The first account that switches away is remembered as the "home" account (banner + way back).
     */
    static void switchUser(final Activity a) {
        final android.content.SharedPreferences p = CallLogger.prefs(a);
        if (p.getString("qa_home_email", "").isEmpty() && !email().isEmpty()) p.edit().putString("qa_home_email", email()).apply();
        Sync.stop();
        LocationShare.stop(a);
        final FirebaseUser u = user();
        final Runnable rest = () -> {
            p.edit().remove("cloud_role").remove("cloud_org").remove("cloud_org_name").remove("org_owner")
                    .remove("org_modules").remove("org_allowed").remove("org_clients").remove("cloud_users").apply();
            FirebaseAuth.getInstance().signOut();
            final FirebaseFirestore old = db();
            old.terminate()
                    .continueWithTask(t -> old.clearPersistence())
                    .addOnCompleteListener(t -> client(a).signOut().addOnCompleteListener(x -> chooseSignIn(a)));
        };
        if (u == null) { rest.run(); return; }
        final String uid = u.getUid();
        com.google.firebase.messaging.FirebaseMessaging.getInstance().getToken()
                .continueWithTask(t -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("fcmTokens", FieldValue.arrayRemove(t.getResult()));
                    return db().collection("users").document(uid).set(m, com.google.firebase.firestore.SetOptions.merge());
                })
                .addOnCompleteListener(t -> rest.run());
    }

    /** True while signed in as a test account other than the phone's home account. */
    static boolean testUser() {
        if (Sync.app == null || user() == null) return false;
        String home = CallLogger.prefs(Sync.app).getString("qa_home_email", "");
        return !home.isEmpty() && !home.equals(email());
    }

    // ------------------------------------------------------------------ e-mail + password (no Google account)

    /** A screen that starts a sign-in hears here how an e-mail + password sign-in ended (null = signed in, address verified). */
    interface SignedIn { void onSignedIn(String error); }

    private static void tell(Activity a, String err) {
        if (a instanceof SignedIn && !a.isFinishing()) ((SignedIn) a).onSignedIn(err);
    }

    /** Before a sign-in: with Google, or by e-mail and password. */
    static void chooseSignIn(final Activity a) {
        if (a.isFinishing()) return;
        new android.app.AlertDialog.Builder(a).setTitle(T.t("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05DC-On IT"))
                .setItems(new String[]{"\uD83D\uDD11 " + T.t("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05E2\u05DD Google"), "\u2709\uFE0F " + T.t("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05D1\u05DE\u05D9\u05D9\u05DC \u05D5\u05E1\u05D9\u05E1\u05DE\u05D4")},
                        (d, w) -> { if (w == 0) startSignIn(a); else emailSignIn(a); })
                .setOnCancelListener(x -> tell(a, T.t("\u05D4\u05DB\u05E0\u05D9\u05E1\u05D4 \u05D1\u05D5\u05D8\u05DC\u05D4")))
                .show();
    }

    /** Signed in by e-mail + password and the address is not verified yet: the cloud does not count the address until it is. */
    static boolean needsVerify() {
        FirebaseUser u = user();
        if (u == null || u.getEmail() == null || u.getEmail().isEmpty() || u.isEmailVerified()) return false;
        for (com.google.firebase.auth.UserInfo i : u.getProviderData()) if ("password".equals(i.getProviderId())) return true;
        return false;
    }

    private static String mailErr(Exception e) {
        String c = e instanceof com.google.firebase.auth.FirebaseAuthException ? ((com.google.firebase.auth.FirebaseAuthException) e).getErrorCode() : "";
        if (e instanceof com.google.firebase.FirebaseNetworkException) return T.t("\u05D0\u05D9\u05DF \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E8\u05E9\u05EA");
        if (c.contains("OPERATION_NOT_ALLOWED")) return T.t("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05D1\u05DE\u05D9\u05D9\u05DC \u05D5\u05E1\u05D9\u05E1\u05DE\u05D4 \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D4\u05D5\u05E4\u05E2\u05DC\u05D4 \u05D1\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 (Firebase \u2190 Authentication \u2190 Sign-in method)");
        if (c.contains("EMAIL_ALREADY_IN_USE")) return T.t("\u05D9\u05E9 \u05DB\u05D1\u05E8 \u05D7\u05E9\u05D1\u05D5\u05DF \u05E2\u05DD \u05D4\u05DE\u05D9\u05D9\u05DC \u05D4\u05D6\u05D4 \u2013 \u05DC\u05D7\u05E5 \"\u05DB\u05E0\u05D9\u05E1\u05D4\" (\u05D0\u05D5 \"\u05E9\u05DB\u05D7\u05EA\u05D9 \u05E1\u05D9\u05E1\u05DE\u05D4\"). \u05D7\u05E9\u05D1\u05D5\u05DF Google \u05E0\u05DB\u05E0\u05E1 \u05D1\u05DB\u05E4\u05EA\u05D5\u05E8 Google");
        if (c.contains("WRONG_PASSWORD") || c.contains("USER_NOT_FOUND") || c.contains("INVALID_CREDENTIAL") || c.contains("INVALID_LOGIN")) return T.t("\u05D4\u05DE\u05D9\u05D9\u05DC \u05D0\u05D5 \u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05DC\u05D0 \u05E0\u05DB\u05D5\u05E0\u05D9\u05DD");
        if (c.contains("WEAK_PASSWORD")) return T.t("\u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05E7\u05E6\u05E8\u05D4 \u05DE\u05D3\u05D9 \u2013 \u05DC\u05E4\u05D7\u05D5\u05EA 6 \u05EA\u05D5\u05D5\u05D9\u05DD");
        if (c.contains("INVALID_EMAIL")) return T.t("\u05DB\u05EA\u05D5\u05D1\u05EA \u05D4\u05DE\u05D9\u05D9\u05DC \u05DC\u05D0 \u05EA\u05E7\u05D9\u05E0\u05D4");
        if (c.contains("TOO_MANY")) return T.t("\u05D9\u05D5\u05EA\u05E8 \u05DE\u05D3\u05D9 \u05E0\u05D9\u05E1\u05D9\u05D5\u05E0\u05D5\u05EA \u2013 \u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1 \u05D1\u05E2\u05D5\u05D3 \u05DB\u05DE\u05D4 \u05D3\u05E7\u05D5\u05EA");
        return T.t("\u05D4\u05DB\u05E0\u05D9\u05E1\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage();
    }

    /**
     * Sign-in / sign-up by e-mail and password: for a team member without a Google account, and for test users
     * (name+test1@gmail.com is a user of its own; its mail reaches name@gmail.com). A new address is verified by mail first.
     */
    static void emailSignIn(final Activity a) {
        if (a.isFinishing()) return;
        android.widget.LinearLayout lay = new android.widget.LinearLayout(a);
        lay.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pd = Ui.dp(a, 20);
        lay.setPadding(pd, pd / 2, pd, 0);
        final android.widget.EditText mail = new android.widget.EditText(a), pass = new android.widget.EditText(a), name = new android.widget.EditText(a);
        mail.setHint(T.t("\u05DE\u05D9\u05D9\u05DC"));
        mail.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        mail.setTextDirection(android.view.View.TEXT_DIRECTION_LTR);
        pass.setHint(T.t("\u05E1\u05D9\u05E1\u05DE\u05D4 (\u05DC\u05E4\u05D7\u05D5\u05EA 6 \u05EA\u05D5\u05D5\u05D9\u05DD)"));
        pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass.setTextDirection(android.view.View.TEXT_DIRECTION_LTR);
        name.setHint(T.t("\u05E9\u05DD \u05DE\u05DC\u05D0 (\u05E8\u05E7 \u05DC\u05D4\u05E8\u05E9\u05DE\u05D4)"));
        name.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME);
        lay.addView(mail);
        lay.addView(pass);
        lay.addView(name);
        final android.app.AlertDialog d = new android.app.AlertDialog.Builder(a).setTitle("\u2709\uFE0F " + T.t("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05D1\u05DE\u05D9\u05D9\u05DC \u05D5\u05E1\u05D9\u05E1\u05DE\u05D4")).setView(lay)
                .setPositiveButton(T.t("\u05DB\u05E0\u05D9\u05E1\u05D4"), null).setNeutralButton(T.t("\u05D4\u05E8\u05E9\u05DE\u05D4"), null).setNegativeButton(T.t("\u05E9\u05DB\u05D7\u05EA\u05D9 \u05E1\u05D9\u05E1\u05DE\u05D4"), null).create();
        d.show();   // the buttons are set after show(), so a wrong password leaves the dialog open
        final FirebaseAuth auth = FirebaseAuth.getInstance();
        final Runnable ok = () -> {
            d.dismiss();
            if (needsVerify()) verifyDialog(a, true); else tell(a, null);
        };
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String e = mail.getText().toString().trim().toLowerCase(Locale.ROOT), p = pass.getText().toString();
            if (e.isEmpty() || p.isEmpty()) { toast(a, T.t("\u05DE\u05E7\u05DC\u05D9\u05D3\u05D9\u05DD \u05DE\u05D9\u05D9\u05DC \u05D5\u05E1\u05D9\u05E1\u05DE\u05D4")); return; }
            auth.signInWithEmailAndPassword(e, p).addOnSuccessListener(r -> ok.run()).addOnFailureListener(x -> toast(a, mailErr(x)));
        });
        d.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            String e = mail.getText().toString().trim().toLowerCase(Locale.ROOT), p = pass.getText().toString();
            final String n = name.getText().toString().trim();
            if (e.isEmpty() || p.isEmpty()) { toast(a, T.t("\u05DE\u05E7\u05DC\u05D9\u05D3\u05D9\u05DD \u05DE\u05D9\u05D9\u05DC \u05D5\u05E1\u05D9\u05E1\u05DE\u05D4")); return; }
            auth.createUserWithEmailAndPassword(e, p).addOnSuccessListener(r -> {
                FirebaseUser u = r.getUser();
                if (u == null || n.isEmpty()) { ok.run(); return; }
                u.updateProfile(new com.google.firebase.auth.UserProfileChangeRequest.Builder().setDisplayName(n).build()).addOnCompleteListener(t -> ok.run());
            }).addOnFailureListener(x -> toast(a, mailErr(x)));
        });
        d.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
            String e = mail.getText().toString().trim().toLowerCase(Locale.ROOT);
            if (e.isEmpty()) { toast(a, T.t("\u05DE\u05E7\u05DC\u05D9\u05D3\u05D9\u05DD \u05D0\u05EA \u05D4\u05DE\u05D9\u05D9\u05DC \u05D5\u05DC\u05D5\u05D7\u05E6\u05D9\u05DD \u05E9\u05D5\u05D1")); return; }
            auth.sendPasswordResetEmail(e).addOnSuccessListener(r -> toast(a, T.t("\u05D0\u05DD \u05D9\u05E9 \u05D7\u05E9\u05D1\u05D5\u05DF \u05D1\u05DE\u05D9\u05D9\u05DC \u05D4\u05D6\u05D4 \u2013 \u05E0\u05E9\u05DC\u05D7 \u05D0\u05DC\u05D9\u05D5 \u05E7\u05D9\u05E9\u05D5\u05E8 \u05DC\u05E1\u05D9\u05E1\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4")))
                    .addOnFailureListener(x -> toast(a, mailErr(x)));
        });
    }

    private static void toast(Activity a, String s) {
        android.widget.Toast.makeText(a, s, android.widget.Toast.LENGTH_LONG).show();
    }

    /** "We sent you a verification mail": waits for the link to be opened. send = send the mail now. */
    static void verifyDialog(final Activity a, boolean send) {
        final FirebaseUser u = user();
        if (u == null || a.isFinishing()) return;
        if (send) u.sendEmailVerification().addOnFailureListener(x -> toast(a, mailErr(x)));
        final android.app.AlertDialog d = new android.app.AlertDialog.Builder(a).setTitle("\uD83D\uDCEC " + T.t("\u05DE\u05D0\u05DE\u05EA\u05D9\u05DD \u05D0\u05EA \u05D4\u05DE\u05D9\u05D9\u05DC"))
                .setMessage(T.t("\u05E9\u05DC\u05D7\u05E0\u05D5 \u05DE\u05D9\u05D9\u05DC \u05D0\u05D9\u05DE\u05D5\u05EA \u05DC-") + u.getEmail() + "\n\n" + T.t("\u05E4\u05D5\u05EA\u05D7\u05D9\u05DD \u05D0\u05EA \u05D4\u05E7\u05D9\u05E9\u05D5\u05E8 \u05E9\u05D1\u05DE\u05D9\u05D9\u05DC (\u05D0\u05D5\u05DC\u05D9 \u05D1\u05E1\u05E4\u05D0\u05DD), \u05D7\u05D5\u05D6\u05E8\u05D9\u05DD \u05DC\u05DB\u05D0\u05DF \u05D5\u05DC\u05D5\u05D7\u05E6\u05D9\u05DD \"\u05D0\u05D9\u05DE\u05EA\u05EA\u05D9\"."))
                .setPositiveButton("\u2705 " + T.t("\u05D0\u05D9\u05DE\u05EA\u05EA\u05D9 \u2013 \u05D4\u05DE\u05E9\u05DA"), null).setNeutralButton(T.t("\u05E9\u05DC\u05D7 \u05E9\u05D5\u05D1"), null)
                .setNegativeButton(T.t("\u05D4\u05EA\u05E0\u05EA\u05E7\u05D5\u05EA"), (x, w) -> signOut(a, () -> tell(a, T.t("\u05D4\u05EA\u05E0\u05EA\u05E7\u05EA \u2013 \u05D4\u05DE\u05D9\u05D9\u05DC \u05DC\u05D0 \u05D0\u05D5\u05DE\u05EA"))))
                .setCancelable(false).create();
        d.show();
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> u.reload().addOnCompleteListener(t -> {
            if (!t.isSuccessful()) { toast(a, mailErr(t.getException())); return; }
            FirebaseUser now = user();
            if (now == null || !now.isEmailVerified()) { toast(a, T.t("\u05D4\u05DE\u05D9\u05D9\u05DC \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D0\u05D5\u05DE\u05EA \u2013 \u05E4\u05D5\u05EA\u05D7\u05D9\u05DD \u05D0\u05EA \u05D4\u05E7\u05D9\u05E9\u05D5\u05E8 \u05E9\u05D1\u05DE\u05D9\u05D9\u05DC")); return; }
            // a fresh sign-in token says "verified": the database rules and the server go by it
            now.getIdToken(true).addOnCompleteListener(k -> { d.dismiss(); tell(a, null); });
        }));
        d.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                u.sendEmailVerification().addOnSuccessListener(r -> toast(a, T.t("\u05E0\u05E9\u05DC\u05D7 \u05E9\u05D5\u05D1"))).addOnFailureListener(x -> toast(a, mailErr(x))));
    }

    /** Handles the Google sign-in result, then joins the organisation. */
    static void onSignInResult(Intent data, Done done) {
        try {
            GoogleSignInAccount acc = GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException.class);
            FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(acc.getIdToken(), null))
                    .addOnSuccessListener(r -> done.on(null))
                    .addOnFailureListener(e -> done.on(T.t("\u05D4\u05DB\u05E0\u05D9\u05E1\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage()));
        } catch (ApiException e) {
            done.on(T.t("\u05D4\u05DB\u05E0\u05D9\u05E1\u05D4 \u05E2\u05DD Google \u05D1\u05D5\u05D8\u05DC\u05D4 \u05D0\u05D5 \u05E0\u05DB\u05E9\u05DC\u05D4 (\u05E7\u05D5\u05D3 ") + e.getStatusCode() + ")");
        }
    }

    // ------------------------------------------------------------------ organisations

    static final String LEGACY_ORG = "beki";

    /** The organisation this phone works with (empty until joined). */
    static String org() {
        return Sync.app == null ? "" : CallLogger.prefs(Sync.app).getString("cloud_org", "");
    }

    static com.google.firebase.firestore.CollectionReference col(String name) {
        return db().collection("orgs").document(org()).collection(name);
    }

    private static void setOrg(String orgId, String role, String orgName) {
        CallLogger.prefs(Sync.app).edit().putString("cloud_org", orgId).putString("cloud_role", role == null ? "" : role)
                .putString("cloud_org_name", orgName == null ? "" : orgName).apply();
        Map<String, Object> m = new HashMap<>();
        m.put("currentOrg", orgId);
        m.put("orgs", FieldValue.arrayUnion(orgId));
        m.put("email", email());
        db().collection("users").document(user().getUid()).set(m, com.google.firebase.firestore.SetOptions.merge());
    }

    /** Result codes for join(). */
    static final String NO_ORG = "NO_ORG";

    /**
     * After sign-in: find this user's organisation, migrate the old single-team data if this is its manager,
     * accept an invitation, or report NO_ORG so the screen can offer to create a new organisation.
     */
    static void join(Done done) {
        final FirebaseUser u = user();
        if (u == null) { done.on(T.t("\u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8")); return; }
        db().collection("users").document(u.getUid()).get().addOnCompleteListener(t -> {
            DocumentSnapshot ud = t.isSuccessful() ? t.getResult() : null;
            String cur = ud != null && ud.exists() ? ud.getString("currentOrg") : null;
            if (cur != null && !cur.isEmpty()) { useOrg(cur, done); return; }
            // Old single-team data?
            db().collection("org").document("main").get().addOnCompleteListener(o -> {
                DocumentSnapshot old = o.isSuccessful() ? o.getResult() : null;
                if (old != null && old.exists() && u.getUid().equals(old.getString("admin"))) {
                    Migrate.run(done);
                    return;
                }
                // A member of the migrated team?
                db().collection("orgs").document(LEGACY_ORG).collection("members").document(u.getUid()).get()
                        .addOnCompleteListener(lm -> {
                            if (lm.isSuccessful() && lm.getResult() != null && lm.getResult().exists()) {
                                useOrg(LEGACY_ORG, done);
                                return;
                            }
                            acceptInvite(done);
                        });
            });
        });
    }

    private static void useOrg(final String orgId, final Done done) {
        db().collection("orgs").document(orgId).collection("members").document(user().getUid()).get().addOnCompleteListener(m -> {
            if (!m.isSuccessful() || m.getResult() == null || !m.getResult().exists()) { acceptInvite(done); return; }
            final String role = m.getResult().getString("role");
            db().collection("orgs").document(orgId).get().addOnCompleteListener(o -> {
                String name = o.isSuccessful() && o.getResult() != null ? o.getResult().getString("name") : "";
                setOrg(orgId, role, name);
                done.on(null);
            });
        });
    }

    private static void acceptInvite(final Done done) {
        db().collection("invites").document(email()).get().addOnCompleteListener(inv -> {
            DocumentSnapshot d = inv.isSuccessful() ? inv.getResult() : null;
            if (d == null || !d.exists() || d.getString("orgId") == null) { done.on(NO_ORG); return; }
            final String orgId = d.getString("orgId"), role = d.getString("role") == null ? ROLE_TECH : d.getString("role");
            final String orgName = d.getString("orgName");
            Map<String, Object> m = new HashMap<>();
            m.put("email", email());
            m.put("name", user().getDisplayName() == null ? email() : user().getDisplayName());
            m.put("role", role);
            m.put("joined", FieldValue.serverTimestamp());
            db().collection("orgs").document(orgId).collection("members").document(user().getUid()).set(m)
                    .addOnSuccessListener(x -> {
                        db().collection("invites").document(email()).delete();
                        setOrg(orgId, role, orgName);
                        done.on(null);
                    })
                    .addOnFailureListener(e -> done.on(T.t("\u05D4\u05D4\u05E6\u05D8\u05E8\u05E4\u05D5\u05EA \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage()));
        });
    }

    /** Creates a new organisation with this user as its manager. */
    static void createOrg(final String name, final Done done) {
        final String id = db().collection("orgs").document().getId();
        Map<String, Object> o = new HashMap<>();
        o.put("name", name);
        o.put("owner", user().getUid());
        o.put("created", FieldValue.serverTimestamp());
        db().collection("orgs").document(id).set(o).addOnSuccessListener(x -> {
            Map<String, Object> m = new HashMap<>();
            m.put("email", email());
            m.put("name", user().getDisplayName() == null ? email() : user().getDisplayName());
            m.put("role", ROLE_ADMIN);
            m.put("joined", FieldValue.serverTimestamp());
            db().collection("orgs").document(id).collection("members").document(user().getUid()).set(m)
                    .addOnSuccessListener(y -> { setOrg(id, ROLE_ADMIN, name); done.on(null); })
                    .addOnFailureListener(e -> done.on(e.getMessage()));
        }).addOnFailureListener(e -> done.on(T.t("\u05D9\u05E6\u05D9\u05E8\u05EA \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage()));
    }

    static void invite(String email, String name, String role, Done done) {
        Map<String, Object> m = new HashMap<>();
        m.put("name", name);
        m.put("role", role);
        m.put("orgId", org());
        m.put("orgName", CallLogger.prefs(Sync.app).getString("cloud_org_name", ""));
        m.put("by", email());
        m.put("created", FieldValue.serverTimestamp());
        db().collection("invites").document(email.trim().toLowerCase(Locale.ROOT)).set(m)
                .addOnSuccessListener(x -> done.on(null))
                .addOnFailureListener(e -> done.on(e.getMessage()));
    }
}
