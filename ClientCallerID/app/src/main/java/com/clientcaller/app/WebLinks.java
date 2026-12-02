package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

/** Links in the app's web screens (maps, Waze, WhatsApp, tel:) open in their own apps, not inside the screen. */
final class WebLinks {
    private WebLinks() { }

    static void attach(final Activity a, WebView web) {
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                if (u.startsWith("file:///android_asset/") || u.startsWith("about:") || u.startsWith("data:")) return false;
                open(a, u);
                return true;
            }
        });
    }

    static void open(Activity a, String url) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E9\u05E4\u05D5\u05EA\u05D7\u05EA \u05D0\u05EA \u05D4\u05E7\u05D9\u05E9\u05D5\u05E8"), Toast.LENGTH_SHORT).show();
        }
    }

    /** The phone's share sheet (WhatsApp, SMS, mail\u2026) with the text. */
    static void share(Activity a, String text) {
        a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), T.t("\u05E9\u05D9\u05EA\u05D5\u05E3")));
    }
}
