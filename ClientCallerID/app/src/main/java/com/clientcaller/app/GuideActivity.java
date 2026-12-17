package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** The user guide, bundled with the app (assets/user-guide.html); extra "page" opens another bundled guide (voice-guide.html). */
public class GuideActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String page = getIntent().getStringExtra("page");
        if (page == null || !page.matches("[a-z-]+\\.html")) page = "user-guide.html";
        setTitle("voice-guide.html".equals(page) ? T.t("\u05DE\u05D3\u05E8\u05D9\u05DA \u05E4\u05E7\u05D5\u05D3\u05D5\u05EA \u05E7\u05D5\u05DC\u05D9\u05D5\u05EA") : T.t("\u05DE\u05D3\u05E8\u05D9\u05DA \u05DC\u05DE\u05E9\u05EA\u05DE\u05E9"));
        WebView w = new WebView(this);
        w.getSettings().setJavaScriptEnabled(true);   // the guide's own smart search (local page only)
        final String q = getIntent().getStringExtra("q");
        w.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView v, String url) {
                if (q != null && !q.trim().isEmpty())
                    v.evaluateJavascript("window.guideSearch && guideSearch(" + org.json.JSONObject.quote(q.trim()) + ")", null);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("file".equals(u.getScheme())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { Err.log(ignored); }
                return true;
            }
        });
        w.loadUrl("file:///android_asset/" + page);
        setContentView(w);
    }
}
