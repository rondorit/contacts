package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QueryDocumentSnapshot;

/** \u2601\uFE0F Cloud (preview): sign in, see your role; the manager invites and manages users. */
public class CloudActivity extends Activity implements Cloud.SignedIn {
    private LinearLayout box;
    private String myRole = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Sync.app = getApplicationContext();
        setTitle(T.t("\u05E2\u05E0\u05DF \u2013 \u05E6\u05D5\u05D5\u05EA"));
        ScrollView sv = new ScrollView(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 12);
        box.setPadding(p, p, p, p);
        sv.addView(box);
        setContentView(sv);
        He.rtl(this);
        refresh();
    }

    private void refresh() {
        box.removeAllViews();
        box.addView(Theme.header(this, T.t("\u2601\uFE0F \u05E2\u05E0\u05DF \u2013 \u05E2\u05D1\u05D5\u05D3\u05EA \u05E6\u05D5\u05D5\u05EA (\u05E0\u05D9\u05E1\u05D9\u05D5\u05E0\u05D9)")));
        FirebaseUser u = Cloud.user();
        if (u == null) {
            box.addView(Ui.text(this, T.t("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05E2\u05DD \u05D7\u05E9\u05D1\u05D5\u05DF Google \u05DE\u05D7\u05D1\u05E8\u05EA \u05D0\u05D5\u05EA\u05DA \u05DC\u05E6\u05D5\u05D5\u05EA \u05E9\u05DC\u05DA. \u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05E0\u05E9\u05D0\u05E8\u05EA \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05E9\u05DC\u05DA \u2013 \u05D1\u05E2\u05E0\u05DF \u05D9\u05D9\u05E9\u05DE\u05E8\u05D5 \u05E8\u05E7 \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D5\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA."), 15, Ui.TEXT, false));
            box.addView(button(T.t("\uD83D\uDD11 \u05DB\u05E0\u05D9\u05E1\u05D4 \u05E2\u05DD Google"), v -> Cloud.startSignIn(this)));
            box.addView(button("\u2709\uFE0F " + T.t("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05D1\u05DE\u05D9\u05D9\u05DC \u05D5\u05E1\u05D9\u05E1\u05DE\u05D4"), v -> Cloud.emailSignIn(this)));
            accountLinks(false);
            return;
        }
        if (Cloud.needsVerify()) {   // e-mail + password, the verification link was not opened yet
            box.addView(Ui.text(this, "\uD83D\uDCEC " + T.t("\u05D4\u05DE\u05D9\u05D9\u05DC") + " " + Cloud.email() + " " + T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D0\u05D5\u05DE\u05EA. \u05E4\u05D5\u05EA\u05D7\u05D9\u05DD \u05D0\u05EA \u05D4\u05E7\u05D9\u05E9\u05D5\u05E8 \u05E9\u05D1\u05DE\u05D9\u05D9\u05DC \u05D4\u05D0\u05D9\u05DE\u05D5\u05EA, \u05D5\u05D0\u05D6 \u05DE\u05DE\u05E9\u05D9\u05DB\u05D9\u05DD."), 15, Ui.TEXT, false));
            box.addView(button("\uD83D\uDCEC " + T.t("\u05D0\u05D9\u05DE\u05D5\u05EA \u05D4\u05DE\u05D9\u05D9\u05DC"), v -> Cloud.verifyDialog(this, false)));
            box.addView(button(T.t("\u05D4\u05EA\u05E0\u05EA\u05E7\u05D5\u05EA"), v -> Cloud.signOut(this, this::refresh)));
            accountLinks(true);
            return;
        }
        box.addView(Ui.text(this, T.t("\u05DE\u05D7\u05D5\u05D1\u05E8: ") + u.getDisplayName() + "\n" + Cloud.email(), 15, Ui.TEXT, true));
        if (Cloud.testUser()) {
            TextView qa = Ui.text(this, "\uD83E\uDDEA " + T.t("\u05DE\u05D7\u05D5\u05D1\u05E8 \u05DB\u05D9\u05D5\u05D6\u05E8 \u05D1\u05D3\u05D9\u05E7\u05D4. \u05DC\u05D7\u05D6\u05E8\u05D4 \u05DC\u05D7\u05E9\u05D1\u05D5\u05DF \u05E9\u05DC\u05DA") + " (" + CallLogger.prefs(this).getString("qa_home_email", "")
                    + "): " + T.t("\u05D4\u05D7\u05DC\u05E4\u05EA \u05D9\u05D5\u05D6\u05E8"), 14, 0xFFB45309, true);
            qa.setBackgroundColor(0x22F59E0B);
            int qp = Ui.dp(this, 8);
            qa.setPadding(qp, qp, qp, qp);
            box.addView(qa);
        }
        final TextView role = Ui.text(this, T.t("\u05D1\u05D5\u05D3\u05E7 \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA\u2026"), 14, Ui.MUTED, false);
        box.addView(role);
        Cloud.join(err -> {
            if (Cloud.NO_ORG.equals(err)) {
                role.setText(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D4\u05D6\u05DE\u05E0\u05D4 \u05DC\u05D7\u05E9\u05D1\u05D5\u05DF \u05D4\u05D6\u05D4."));
                box.addView(Ui.text(this, T.t("\u05D0\u05DD \u05D4\u05D5\u05D6\u05DE\u05E0\u05EA \u2013 \u05D1\u05D3\u05D5\u05E7 \u05E9\u05E0\u05DB\u05E0\u05E1\u05EA \u05E2\u05DD \u05D0\u05D5\u05EA\u05D4 \u05DB\u05EA\u05D5\u05D1\u05EA Gmail. \u05D0\u05E4\u05E9\u05E8 \u05D2\u05DD \u05DC\u05E4\u05EA\u05D5\u05D7 \u05D0\u05E8\u05D2\u05D5\u05DF \u05D7\u05D3\u05E9 (\u05EA\u05D4\u05D9\u05D4 \u05D4\u05DE\u05E0\u05D4\u05DC \u05E9\u05DC\u05D5)."), 14, Ui.MUTED, false), 3);
                box.addView(button(T.t("\uD83C\uDFE2 \u05E4\u05EA\u05D9\u05D7\u05EA \u05D0\u05E8\u05D2\u05D5\u05DF \u05D7\u05D3\u05E9"), v -> newOrgDialog()), 4);
                return;
            }
            if (err != null) { role.setText(err); return; }
            myRole = CallLogger.prefs(this).getString("cloud_role", "");
            Sync.start(this);
            role.setText(T.t("\u05D0\u05E8\u05D2\u05D5\u05DF: ") + CallLogger.prefs(this).getString("cloud_org_name", "") + T.t("  \u2022  \u05EA\u05E4\u05E7\u05D9\u05D3: ") + Cloud.roleHe(myRole));
            if (Cloud.ROLE_ADMIN.equals(myRole)) adminSection();
        });
        final boolean syncOn = CallLogger.prefs(this).getBoolean("cloud_sync", true);
        box.addView(button(syncOn ? T.t("\uD83D\uDD04 \u05E1\u05E0\u05DB\u05E8\u05D5\u05DF \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D5\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA: \u05E4\u05D5\u05E2\u05DC (\u05DC\u05D7\u05E5 \u05DC\u05DB\u05D9\u05D1\u05D5\u05D9)") : T.t("\u23F8\uFE0F \u05E1\u05E0\u05DB\u05E8\u05D5\u05DF \u05DB\u05D1\u05D5\u05D9 (\u05DC\u05D7\u05E5 \u05DC\u05D4\u05E4\u05E2\u05DC\u05D4)"), v -> {
            CallLogger.prefs(this).edit().putBoolean("cloud_sync", !syncOn).apply();
            if (!syncOn) Sync.start(this); else Sync.stop();
            refresh();
        }));
        box.addView(button(T.t("\u2B07\uFE0F \u05E9\u05D7\u05D6\u05D5\u05E8 \u05DE\u05D4\u05E2\u05E0\u05DF \u05DC\u05DE\u05DB\u05E9\u05D9\u05E8 \u05D4\u05D6\u05D4"), v -> new AlertDialog.Builder(this)
                .setTitle(T.t("\u05E9\u05D7\u05D6\u05D5\u05E8 \u05DE\u05D4\u05E2\u05E0\u05DF"))
                .setMessage(T.t("\u05DE\u05D5\u05E8\u05D9\u05D3 \u05DE\u05D4\u05E2\u05E0\u05DF \u05D0\u05EA \u05DB\u05DC \u05D4\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA, \u05D4\u05D4\u05E2\u05E8\u05D5\u05EA, \u05D4\u05EA\u05DE\u05D5\u05E0\u05D5\u05EA \u05D5\u05D4\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05E9\u05DC\u05D0 \u05E7\u05D9\u05D9\u05DE\u05D5\u05EA \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF (\u05DC\u05DE\u05E9\u05DC \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D7\u05D3\u05E9). \u05DE\u05D4 \u05E9\u05DB\u05D1\u05E8 \u05E7\u05D9\u05D9\u05DD \u05DC\u05D0 \u05D9\u05E9\u05D5\u05DB\u05E4\u05DC. \u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05DC\u05D0 \u05D1\u05E2\u05E0\u05DF \u2013 \u05DE\u05E9\u05D7\u05D6\u05E8\u05D9\u05DD \u05D0\u05D5\u05EA\u05D4 \u05DE\u05D2\u05D9\u05D1\u05D5\u05D9."))
                .setPositiveButton(T.t("\u05E9\u05D7\u05D6\u05E8"), (d, w) -> {
                    Sync.restoreAll(this);
                    Toast.makeText(this, T.t("\u05D4\u05E9\u05D7\u05D6\u05D5\u05E8 \u05D4\u05EA\u05D7\u05D9\u05DC \u2013 \u05D4\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D9\u05D5\u05E4\u05D9\u05E2\u05D5 \u05EA\u05D5\u05DA \u05E8\u05D2\u05E2"), Toast.LENGTH_LONG).show();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()));
        final boolean sharing = LocationShare.running(this);
        box.addView(button(sharing ? T.t("\uD83D\uDCCD \u05E9\u05D9\u05EA\u05D5\u05E3 \u05DE\u05D9\u05E7\u05D5\u05DD \u05E2\u05DD \u05D4\u05DE\u05E0\u05D4\u05DC: \u05E4\u05D5\u05E2\u05DC (\u05DC\u05D7\u05E5 \u05DC\u05D4\u05E4\u05E1\u05E7\u05D4)") : T.t("\uD83D\uDCCD \u05E9\u05D9\u05EA\u05D5\u05E3 \u05DE\u05D9\u05E7\u05D5\u05DD \u05E2\u05DD \u05D4\u05DE\u05E0\u05D4\u05DC: \u05DB\u05D1\u05D5\u05D9 (\u05DC\u05D7\u05E5 \u05DC\u05D4\u05E4\u05E2\u05DC\u05D4)"), v -> {
            if (sharing) { LocationShare.stop(this); refresh(); return; }
            if (!LocationShare.canStart(this)) {
                requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION}, 61);
                return;
            }
            LocationShare.start(this);
            refresh();
        }));
        if (Cloud.ROLE_ADMIN.equals(CallLogger.prefs(this).getString("cloud_role", "")))
            box.addView(button(T.t("\uD83D\uDDFA\uFE0F \u05DE\u05E4\u05EA \u05E6\u05D5\u05D5\u05EA"), v -> startActivity(new Intent(this, TeamMapActivity.class))));
        box.addView(button("\uD83D\uDD01 " + T.t("\u05D4\u05D7\u05DC\u05E4\u05EA \u05D9\u05D5\u05D6\u05E8 (\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA)"), v -> switchUserDialog()));
        box.addView(button(T.t("\uD83D\uDEAA \u05D4\u05EA\u05E0\u05EA\u05E7\u05D5\u05EA"), v -> {
            Sync.stop();
            LocationShare.stop(this);
            Push.unregister();
            CallLogger.prefs(this).edit().remove("cloud_role").remove("cloud_org").apply();
            Cloud.signOut(this, this::refresh);
        }));
        accountLinks(true);
    }

    /** The privacy policy, and - when signed in - deleting the account (required inside the app by Google Play). */
    private void accountLinks(boolean signedIn) {
        box.addView(button("\uD83D\uDD12 " + T.t("\u05DE\u05D3\u05D9\u05E0\u05D9\u05D5\u05EA \u05E4\u05E8\u05D8\u05D9\u05D5\u05EA"), v -> AccountDelete.openPrivacy(this)));
        if (signedIn) box.addView(button("\uD83D\uDDD1\uFE0F " + T.t("\u05DE\u05D7\u05D9\u05E7\u05EA \u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05E9\u05DC\u05D9"), v -> AccountDelete.ask(this, this::refresh)));
    }

    private void adminSection() {
        final android.view.View teamHead = Ui.sectionTitle(this, T.t("\uD83D\uDC65 \u05D0\u05E0\u05E9\u05D9 \u05D4\u05E6\u05D5\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF"));
        box.addView(teamHead);
        // \u2699\uFE0F opened from "\u05E6\u05D5\u05D5\u05EA \u05D5\u05D4\u05D6\u05DE\u05E0\u05D5\u05EA" in the settings tree: straight to the team
        if ("team".equals(getIntent().getStringExtra("open")) && box.getParent() instanceof ScrollView)
            box.postDelayed(() -> ((ScrollView) box.getParent()).smoothScrollTo(0, teamHead.getTop()), 400);
        final LinearLayout users = Ui.card(this);
        box.addView(users);
        Cloud.col("members").get().addOnSuccessListener(q -> {
            java.util.List<String[]> cache = new java.util.ArrayList<>();
            for (QueryDocumentSnapshot d0 : q) cache.add(new String[]{d0.getId(), d0.getString("name"), d0.getString("email")});
            Sync.cacheUsers(cache);
            for (QueryDocumentSnapshot d : q) {
                final String uid = d.getId(), name = d.getString("name"), mail = d.getString("email"), r = d.getString("role");
                final boolean top = uid.equals(Cloud.ownerUid());
                TextView tv = Ui.text(this, (top ? "\uD83D\uDC51 " : Cloud.ROLE_ADMIN.equals(r) ? "\u2B50 " : "\uD83D\uDC77 ") + name + "\n" + mail + " \u2022 " + (top ? T.t("\u05DE\u05E0\u05D4\u05DC-\u05E2\u05DC") : Cloud.roleHe(r)), 15, Ui.TEXT, false);
                tv.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
                if (!uid.equals(Cloud.user().getUid()) && !top) tv.setOnClickListener(v -> {
                    if (Cloud.ROLE_ADMIN.equals(r) && !Cloud.isOwner()) {
                        Toast.makeText(this, T.t("\u05E8\u05E7 \u05DE\u05E0\u05D4\u05DC-\u05D4\u05E2\u05DC \u05D9\u05DB\u05D5\u05DC \u05DC\u05E9\u05E0\u05D5\u05EA \u05D0\u05D5 \u05DC\u05D4\u05E1\u05D9\u05E8 \u05DE\u05E0\u05D4\u05DC\u05D9\u05DD"), Toast.LENGTH_LONG).show();
                        return;
                    }
                    userOptions(uid, name, r);
                });
                users.addView(tv);
            }
        });
        box.addView(Ui.sectionTitle(this, T.t("\u2709\uFE0F \u05D4\u05D6\u05DE\u05E0\u05D5\u05EA \u05E9\u05DE\u05DE\u05EA\u05D9\u05E0\u05D5\u05EA")));
        final LinearLayout inv = Ui.card(this);
        box.addView(inv);
        Cloud.db().collection("invites").whereEqualTo("orgId", Cloud.org()).get().addOnSuccessListener(q -> {
            if (q.isEmpty()) inv.addView(Ui.text(this, T.t("\u05D0\u05D9\u05DF \u05D4\u05D6\u05DE\u05E0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), 14, Ui.MUTED, false));
            for (QueryDocumentSnapshot d : q) {
                final String mail = d.getId();
                TextView tv = Ui.text(this, "\u23F3 " + d.getString("name") + " \u2013 " + mail + " \u2022 " + Cloud.roleHe(d.getString("role")), 14, Ui.TEXT, false);
                tv.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
                tv.setOnClickListener(v -> new AlertDialog.Builder(this).setMessage(T.t("\u05DC\u05D1\u05D8\u05DC \u05D0\u05EA \u05D4\u05D4\u05D6\u05DE\u05E0\u05D4 \u05E9\u05DC ") + mail + "?")
                        .setPositiveButton(T.t("\u05D1\u05D8\u05DC \u05D4\u05D6\u05DE\u05E0\u05D4"), (dd, w) -> Cloud.db().collection("invites").document(mail).delete()
                                .addOnSuccessListener(x -> refresh()))
                        .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show());
                inv.addView(tv);
            }
        });
        box.addView(button(T.t("\u2795 \u05D4\u05D6\u05DE\u05DF \u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA"), v -> inviteDialog()));
        // the AI limit, the clients in the cloud and the support access each have one tile in the settings tree (not here too)
        if ("ai".equals(getIntent().getStringExtra("open"))) { getIntent().removeExtra("open"); aiLimitDialog(); }
    }

    private void userOptions(final String uid, final String name, final String role) {
        String[] opts = {Cloud.ROLE_ADMIN.equals(role) ? T.t("\uD83D\uDC77 \u05D4\u05E4\u05D5\u05DA \u05DC\u05D8\u05DB\u05E0\u05D0\u05D9") : T.t("\u2B50 \u05D4\u05E4\u05D5\u05DA \u05DC\u05DE\u05E0\u05D4\u05DC"), T.t("\uD83D\uDDD1\uFE0F \u05D4\u05E1\u05E8 \u05DE\u05D4\u05E6\u05D5\u05D5\u05EA")};
        if (!Cloud.isOwner()) opts = new String[]{opts[1]};   // managers cannot appoint managers
        final boolean canRole = Cloud.isOwner();
        new AlertDialog.Builder(this).setTitle(name).setItems(opts, (d, w0) -> {
            int w = canRole ? w0 : 1;
            if (w == 0) {
                Cloud.col("members").document(uid)
                        .update("role", Cloud.ROLE_ADMIN.equals(role) ? Cloud.ROLE_TECH : Cloud.ROLE_ADMIN)
                        .addOnSuccessListener(x -> refresh());
            } else {
                Auth.confirm(this, T.t("\u05D4\u05E1\u05E8\u05EA ") + name + T.t(" \u05DE\u05D4\u05E6\u05D5\u05D5\u05EA"), () -> Cloud.col("members").document(uid).delete()
                        .addOnSuccessListener(x -> refresh()));
            }
        }).show();
    }

    private void newOrgDialog() {
        final EditText name = new EditText(this);
        name.setHint(T.t("\u05E9\u05DD \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF / \u05D4\u05E2\u05E1\u05E7"));
        new AlertDialog.Builder(this).setTitle(T.t("\u05D0\u05E8\u05D2\u05D5\u05DF \u05D7\u05D3\u05E9")).setView(name)
                .setPositiveButton(T.t("\u05E6\u05D5\u05E8"), (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) return;
                    Cloud.createOrg(n, err -> {
                        if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show();
                        refresh();
                    });
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private void inviteDialog() {
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), 0);
        final EditText name = new EditText(this);
        name.setHint(T.t("\u05E9\u05DD"));
        lay.addView(name);
        final EditText mail = new EditText(this);
        mail.setHint(T.t("\u05DB\u05EA\u05D5\u05D1\u05EA Gmail \u05E9\u05DC\u05D5"));
        mail.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        lay.addView(mail);
        final android.widget.CheckBox admin = new android.widget.CheckBox(this);
        admin.setText(T.t("\u05DE\u05E0\u05D4\u05DC (\u05E8\u05D5\u05D0\u05D4 \u05D5\u05DE\u05E0\u05D4\u05DC \u05D4\u05DB\u05DC)"));
        if (Cloud.isOwner()) lay.addView(admin);   // only the super user adds managers
        // a monitoring agent: a PC at a client's site that sees the monitoring only (no tickets, clients...)
        final android.widget.CheckBox agent = new android.widget.CheckBox(this);
        agent.setText(T.t("\uD83D\uDEF0\uFE0F \u05E1\u05D5\u05DB\u05DF \u05E0\u05D9\u05D8\u05D5\u05E8 \u2013 \u05DE\u05D7\u05E9\u05D1 \u05D0\u05E6\u05DC \u05DC\u05E7\u05D5\u05D7 (\u05E8\u05D5\u05D0\u05D4 \u05E8\u05E7 \u05E0\u05D9\u05D8\u05D5\u05E8)"));
        lay.addView(agent);
        new AlertDialog.Builder(this).setTitle(T.t("\u05D4\u05D6\u05DE\u05E0\u05EA \u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA")).setView(lay)
                .setPositiveButton(T.t("\u05D4\u05D6\u05DE\u05DF"), (d, w) -> {
                    final String e = mail.getText().toString().trim();
                    final String n = name.getText().toString().trim();
                    if (!e.matches("[^@\\s]+@[^@\\s]+\\.[a-zA-Z]{2,}")) { Toast.makeText(this, T.t("\u05DB\u05EA\u05D5\u05D1\u05EA \u05DE\u05D9\u05D9\u05DC \u05DC\u05D0 \u05EA\u05E7\u05D9\u05E0\u05D4"), Toast.LENGTH_SHORT).show(); return; }
                    String dom = e.substring(e.indexOf('@') + 1).toLowerCase(java.util.Locale.ROOT);
                    if (!dom.equals("gmail.com") && (dom.startsWith("gmai") || dom.startsWith("gmial") || dom.startsWith("gamil") || dom.startsWith("gnail") || dom.equals("gmail.co"))) {
                        Toast.makeText(this, T.t("\u05E0\u05E8\u05D0\u05D4 \u05E9\u05D9\u05E9 \u05D8\u05E2\u05D5\u05EA \u05D1\u05DB\u05EA\u05D5\u05D1\u05EA: ") + dom + T.t(" (\u05D4\u05EA\u05DB\u05D5\u05D5\u05E0\u05EA \u05DC-gmail.com?)"), Toast.LENGTH_LONG).show();
                        return;
                    }
                    Cloud.invite(e, n, agent.isChecked() ? Cloud.ROLE_AGENT : admin.isChecked() ? Cloud.ROLE_ADMIN : Cloud.ROLE_TECH, err -> {
                        if (err != null) { Toast.makeText(this, T.t("\u05E0\u05DB\u05E9\u05DC: ") + err, Toast.LENGTH_LONG).show(); return; }
                        refresh();
                        String msg = T.t("\u05D4\u05D9\u05D9 ") + n + T.t(", \u05D4\u05D5\u05D6\u05DE\u05E0\u05EA \u05DC\u05E6\u05D5\u05D5\u05EA \u05E9\u05DC ") + CallLogger.prefs(this).getString("cloud_org_name", "") + T.t(" \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 On IT.\n")
                                + T.t("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05E2\u05DD \u05D7\u05E9\u05D1\u05D5\u05DF Google: ") + e + "\n\n"
                                + T.t("\uD83D\uDCF1 \u05D0\u05E0\u05D3\u05E8\u05D5\u05D0\u05D9\u05D3:\n1. \u05D4\u05EA\u05E7\u05E0\u05D4: https://github.com/rondorit/contacts/releases/tag/preview\n")
                                + T.t("2. \u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u2601\uFE0F \u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05D5\u05D4\u05D0\u05E8\u05D2\u05D5\u05DF \u2190 \u05DB\u05E0\u05D9\u05E1\u05D4 \u05E2\u05DD Google.\n\n")
                                + T.t("\uD83C\uDF4E \u05D0\u05D9\u05D9\u05E4\u05D5\u05DF:\n1. \u05DC\u05E4\u05EA\u05D5\u05D7 \u05D1\u05E1\u05E4\u05D0\u05E8\u05D9: https://rondorit.github.io/contacts\n")
                                + T.t("2. \u05DC\u05DC\u05D7\u05D5\u05E5 \"\u05DB\u05E0\u05D9\u05E1\u05D4 \u05E2\u05DD Google\" \u05D5\u05DC\u05D1\u05D7\u05D5\u05E8 \u05D0\u05EA ") + e + ".\n"
                                + T.t("3. \u05DB\u05E4\u05EA\u05D5\u05E8 \u05D4\u05E9\u05D9\u05EA\u05D5\u05E3 (\u05E8\u05D9\u05D1\u05D5\u05E2 \u05E2\u05DD \u05D7\u05E5) \u2190 \"\u05D4\u05D5\u05E1\u05E3 \u05DC\u05DE\u05E1\u05DA \u05D4\u05D1\u05D9\u05EA\" \u2190 \u05D4\u05D5\u05E1\u05E3.\n")
                                + T.t("4. \u05DC\u05E4\u05EA\u05D5\u05D7 \u05D0\u05EA On IT \u05DE\u05D4\u05D0\u05D9\u05D9\u05E7\u05D5\u05DF \u05D5\u05DC\u05D4\u05D9\u05DB\u05E0\u05E1 \u05E9\u05D5\u05D1 \u05E2\u05DD Google.");
                        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, msg), T.t("\u05E9\u05DC\u05D9\u05D7\u05EA \u05D4\u05D4\u05D6\u05DE\u05E0\u05D4")));
                    });
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    /** QA: sign out, wipe the cloud cache on this phone and open the account picker for another user. */
    private void switchUserDialog() {
        String home = CallLogger.prefs(this).getString("qa_home_email", "");
        new AlertDialog.Builder(this)
                .setTitle("\uD83D\uDD01 " + T.t("\u05D4\u05D7\u05DC\u05E4\u05EA \u05D9\u05D5\u05D6\u05E8 \u05DC\u05D1\u05D3\u05D9\u05E7\u05D4"))
                .setMessage(T.t("\u05DE\u05EA\u05E0\u05EA\u05E7, \u05DE\u05D5\u05D7\u05E7 \u05DE\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05D0\u05EA \u05D4\u05DE\u05D8\u05DE\u05D5\u05DF \u05E9\u05DC \u05D4\u05E2\u05E0\u05DF (\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA, \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05D5\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05E6\u05D5\u05D5\u05EA \u05E9\u05DC \u05D4\u05D9\u05D5\u05D6\u05E8 \u05D4\u05E0\u05D5\u05DB\u05D7\u05D9) \u05D5\u05E4\u05D5\u05EA\u05D7 \u05D1\u05D7\u05D9\u05E8\u05EA \u05D7\u05E9\u05D1\u05D5\u05DF Google. \u05DB\u05D3\u05D9 \u05E9\u05D7\u05E9\u05D1\u05D5\u05DF \u05D9\u05D5\u05E4\u05D9\u05E2 \u05D1\u05E8\u05E9\u05D9\u05DE\u05D4 \u2013 \u05D9\u05E9 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05D0\u05D5\u05EA\u05D5 \u05E7\u05D5\u05D3\u05DD \u05D1\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u2190 \u05D7\u05E9\u05D1\u05D5\u05E0\u05D5\u05EA.")
                        + "\n\n\u26A0\uFE0F " + T.t("\u05D4\u05E0\u05EA\u05D5\u05E0\u05D9\u05DD \u05D4\u05DE\u05E7\u05D5\u05DE\u05D9\u05D9\u05DD \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF (\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D5\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05E9\u05E0\u05E9\u05DE\u05E8\u05D5 \u05D1\u05D5) \u05DC\u05D0 \u05E0\u05DE\u05D7\u05E7\u05D9\u05DD, \u05D5\u05E9\u05D9\u05E0\u05D5\u05D9\u05D9\u05DD \u05E9\u05EA\u05E2\u05E9\u05D4 \u05D9\u05E1\u05D5\u05E0\u05DB\u05E8\u05E0\u05D5 \u05DC\u05D0\u05E8\u05D2\u05D5\u05DF \u05E9\u05DC \u05D4\u05D9\u05D5\u05D6\u05E8 \u05D4\u05DE\u05D7\u05D5\u05D1\u05E8. \u05DC\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05E2\u05DD \u05D0\u05E8\u05D2\u05D5\u05DF \u05D0\u05D7\u05E8 \u05E2\u05D3\u05D9\u05E3 \u05E2\u05D5\u05EA\u05E7 \u05E0\u05E4\u05E8\u05D3 \u05E9\u05DC \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05D1\u05EA\u05D9\u05E7\u05D9\u05D9\u05D4 \u05D4\u05DE\u05D0\u05D5\u05D1\u05D8\u05D7\u05EA (Secure Folder).")
                        + (home.isEmpty() ? "" : "\n\n" + T.t("\u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05D4\u05E8\u05D0\u05E9\u05D9 \u05E9\u05DC\u05DA: ") + home))
                .setPositiveButton(T.t("\u05D4\u05D7\u05DC\u05E3 \u05D9\u05D5\u05D6\u05E8"), (d, w) -> {
                    Toast.makeText(this, T.t("\u05DE\u05E0\u05E7\u05D4 \u05D5\u05DE\u05EA\u05E0\u05EA\u05E7\u2026"), Toast.LENGTH_SHORT).show();
                    Cloud.switchUser(this);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setOnClickListener(l);
        return b;
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == 61 && LocationShare.canStart(this)) {
            LocationShare.start(this);
            refresh();
        }
    }

    /** An e-mail + password sign-in ended. */
    @Override
    public void onSignedIn(String err) {
        if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show();
        refresh();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != Cloud.REQ_SIGN_IN) return;
        Cloud.onSignInResult(data, err -> {
            if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show();
            refresh();
        });
    }

    /** The organisation's daily AI limit (transcripts, meeting summaries, quotes, AI searches): today's use; the super user changes it. */
    static final int AI_DEFAULT = 200;   // same as AI_DAILY_LIMIT in functions/index.js
    private void aiLimitDialog() {
        final boolean plat = "beki".equals(Cloud.org()) && Cloud.isOwner();   // the AI is paid by the platform
        final String day = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT) {{ setTimeZone(java.util.TimeZone.getTimeZone("Asia/Jerusalem")); }}.format(new java.util.Date());   // the server counts by Israel's day
        Cloud.db().collection("orgs").document(Cloud.org()).get().addOnCompleteListener(t0 -> {
            Long l = t0.isSuccessful() && t0.getResult() != null ? t0.getResult().getLong("aiDailyLimit") : null;
            final int limit = l != null && l > 0 ? l.intValue() : AI_DEFAULT;
            Cloud.db().collection("orgs").document(Cloud.org()).collection("meta").document("ai_" + day).get().addOnCompleteListener(t1 -> {
                Long n = t1.isSuccessful() && t1.getResult() != null ? t1.getResult().getLong("n") : null;
                LinearLayout lay = new LinearLayout(this);
                lay.setOrientation(LinearLayout.VERTICAL);
                int pd = Ui.dp(this, 18);
                lay.setPadding(pd, pd / 2, pd, 0);
                lay.addView(Ui.text(this, T.t("\u05D1\u05E9\u05D9\u05DE\u05D5\u05E9 \u05D4\u05D9\u05D5\u05DD:") + " " + (n == null ? 0 : n) + " / " + limit, 16, Ui.TEXT, true));
                lay.addView(Ui.text(this, T.t("\u05EA\u05DE\u05DC\u05D5\u05DC\u05D9\u05DD, \u05E1\u05D9\u05DB\u05D5\u05DE\u05D9 \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA, \u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8 \u05D5\u05D7\u05D9\u05E4\u05D5\u05E9\u05D9 AI \u2013 \u05DC\u05DB\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF \u05D1\u05D9\u05D7\u05D3. \u05DE\u05EA\u05D0\u05E4\u05E1 \u05DB\u05DC \u05D9\u05D5\u05DD."), 13, Ui.MUTED, false));
                final EditText in = new EditText(this);
                in.setInputType(InputType.TYPE_CLASS_NUMBER);
                in.setText(String.valueOf(limit));
                in.setEnabled(plat);
                lay.addView(in);
                if (!plat) lay.addView(Ui.text(this, T.t("\u05D4\u05EA\u05E7\u05E8\u05D4 \u05E0\u05E7\u05D1\u05E2\u05EA \u05E2\u05DC \u05D9\u05D3\u05D9 \u05DE\u05E4\u05E2\u05D9\u05DC \u05D4\u05E4\u05DC\u05D8\u05E4\u05D5\u05E8\u05DE\u05D4 (On IT)"), 13, Ui.MUTED, false));
                AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("\uD83E\uDD16 " + T.t("\u05EA\u05E7\u05E8\u05EA AI \u05D9\u05D5\u05DE\u05D9\u05EA")).setView(lay).setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null);
                if (plat) b.setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    int v;
                    try { v = Integer.parseInt(in.getText().toString().trim()); } catch (Exception ex) { v = 0; }
                    if (v < 1 || v > 5000) { Toast.makeText(this, T.t("\u05DE\u05E1\u05E4\u05E8 \u05D1\u05D9\u05DF 1 \u05DC-5000"), Toast.LENGTH_LONG).show(); return; }
                    final int val = v;
                    Cloud.db().collection("orgs").document(Cloud.org()).update("aiDailyLimit", val)
                            .addOnSuccessListener(x -> Toast.makeText(this, T.t("\u05D4\u05EA\u05E7\u05E8\u05D4 \u05E0\u05E9\u05DE\u05E8\u05D4:") + " " + val, Toast.LENGTH_LONG).show())
                            .addOnFailureListener(ex -> Toast.makeText(this, T.t("\u05D4\u05E9\u05DE\u05D9\u05E8\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4:") + " " + ex.getMessage(), Toast.LENGTH_LONG).show());
                });
                b.show();
            });
        });
    }
}
