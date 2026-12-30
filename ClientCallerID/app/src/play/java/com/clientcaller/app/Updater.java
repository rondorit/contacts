package com.clientcaller.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/** Google Play edition: updates come only from the store. */
final class Updater {
    private Updater() { }

    static final String EXTRA_UPDATE = "do_update";

    static int myCode(Context c) {
        try { return (int) c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode(); } catch (Exception e) { Err.log(e); return 0; }
    }

    static String myName(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { Err.log(e); return ""; }
    }

    static void requested(Context c) { }

    static void auto(Activity a) { }

    /** "Check for updates": the app's page in the store. */
    static void check(Activity a, boolean manual) {
        if (!manual) return;
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + a.getPackageName()))); }
        catch (Exception e) { Err.log(e); }
    }
}
